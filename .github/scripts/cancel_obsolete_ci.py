"""Cancel obsolete checks without touching releases, manual runs or current main."""
import json
import os
import subprocess
import sys
from datetime import datetime, timedelta, timezone
from functools import lru_cache


ACTIVE = ("in_progress", "queued", "pending", "waiting")
CLOSED_PR = "pull request is already closed or merged"


def is_managed_dependency_submission(run):
    return run.get("event") == "dynamic" and (
        run.get("path", "").split("@", 1)[0] == "dynamic/dependency-graph/auto-submission"
    )


def workflow_identity(run):
    if run.get("workflow_id") is not None:
        return ("workflow_id", run["workflow_id"])
    path = run.get("path", "").split("@", 1)[0]
    if path:
        return ("path", path)
    return None


def has_newer_default_branch_run(run, branch_runs, is_ancestor):
    """Return True when the same workflow has a non-cancelled run on a newer commit."""
    identity = workflow_identity(run)
    run_sha = run.get("head_sha")
    if not identity or not run_sha:
        return False
    for other in branch_runs:
        if other.get("id") == run.get("id"):
            continue
        if other.get("conclusion") in ("cancelled", "skipped", "startup_failure"):
            continue
        if other.get("event") in ("pull_request", "pull_request_target"):
            continue
        if workflow_identity(other) != identity:
            continue
        other_sha = other.get("head_sha")
        if other_sha and other_sha != run_sha and is_ancestor(run_sha, other_sha):
            return True
    return False


def cancellation_reason(run, default_branch, latest_sha, pulls, is_ancestor, has_replacement=None):
    path = run.get("path", "").split("@", 1)[0]
    if run.get("event") != "pull_request" and path in {
        ".github/workflows/build-release.yml", ".github/workflows/fdroid-release.yml",
        ".github/workflows/build-desktop-vm.yml", ".github/workflows/build-linux-de.yml",
        ".github/workflows/build-windows-vm.yml",
    }:
        return None
    event = run.get("event")
    branch = run.get("head_branch")
    if event == "pull_request" or (is_managed_dependency_submission(run) and branch and branch != default_branch):
        numbers = {p["number"] for p in run.get("pull_requests", [])}
        if numbers:
            candidates = [p for p in pulls if p["number"] in numbers]
            if len(candidates) != len(numbers):
                return None
        else:
            candidates = [p for p in pulls if run.get("head_sha") in
                          (p.get("head", {}).get("sha"), p.get("merge_commit_sha"))]
        if candidates and all(p["state"] == "closed" for p in candidates):
            return CLOSED_PR
        if event != "pull_request":
            # Never cancel a managed dependency submission for an active or ambiguous PR.
            return None
        open_heads = {
            p.get("head", {}).get("sha")
            for p in candidates
            if p.get("state") == "open" and p.get("head", {}).get("sha")
        }
        if open_heads and run.get("head_sha") not in open_heads:
            return "superseded by a newer commit on the open pull request"
    elif (run.get("head_branch") == default_branch
          and (run.get("event") == "push" or run.get("path", "").startswith("dynamic/dependency-graph/"))
          and run.get("head_sha") and run["head_sha"] != latest_sha
          and is_ancestor(run["head_sha"], latest_sha)):
        # Do not cancel a default-branch run (e.g. CodeQL) when HEAD moved via a
        # GITHUB_TOKEN bot commit (such as Auto Release Bump) that did not trigger
        # a replacement run of the same workflow.
        if has_replacement is not None and not has_replacement(run):
            return None
        return "older default-branch commit superseded by current main"
    return None


def request_cancellation(api, run, reason, recheck, now):
    """Request normal cancellation; force only a freshly verified stale closed-PR queue.

    A successful API request is not proof the run already stopped. Never erase
    the workflow run or its logs, and never force a run based on the initial
    listing alone (the PR may have reopened or the run may have started).
    """
    path = f"actions/runs/{run['id']}"
    retryable_conflicts = ("HTTP 404", "HTTP 409", "HTTP 422")
    try:
        api(f"{path}/cancel", "POST")
        return "requested"
    except subprocess.CalledProcessError as error:
        if not any(code in (error.stderr or "") for code in retryable_conflicts):
            raise

    not_found = object()

    def current_run():
        try:
            return api(path)
        except subprocess.CalledProcessError as error:
            if "HTTP 404" in (error.stderr or ""):
                return not_found
            raise

    current = current_run()
    if current is not_found:
        return "already_finished"
    if not isinstance(current, dict):
        return "still_active"
    if current.get("status") == "completed":
        return "already_finished"
    if (
        reason != CLOSED_PR or current.get("status") != "queued"
        or current.get("id") != run["id"]
        or not run.get("head_sha") or current.get("head_sha") != run["head_sha"]
        or current.get("run_attempt") != run.get("run_attempt")
    ):
        return "still_active"
    try:
        # A retry of an old run must not inherit the original attempt's age.
        timestamps = [current.get("created_at")]
        if current.get("run_started_at") is not None:
            timestamps.append(current["run_started_at"])
        if not all(isinstance(value, str) for value in timestamps):
            return "still_active"
        age = now - max(datetime.fromisoformat(value.replace("Z", "+00:00")) for value in timestamps)
    except (ValueError, TypeError):
        return "still_active"
    if age < timedelta(minutes=30) or recheck(current) != CLOSED_PR:
        return "still_active"

    try:
        api(f"{path}/force-cancel", "POST")
        return "force_requested"
    except subprocess.CalledProcessError as error:
        if any(code in (error.stderr or "") for code in retryable_conflicts):
            current = current_run()
            if current is not_found or (isinstance(current, dict) and current.get("status") == "completed"):
                return "already_finished"
        # Permission/transport failures and unresolved conflicts must be reported
        # as failures by the caller, not as successful force requests.
        raise


def main():
    repo = os.environ["GITHUB_REPOSITORY"]

    def api(path, method="GET"):
        result = subprocess.run(
            ["gh", "api", "--method", method, f"repos/{repo}" + (f"/{path}" if path else "")],
            capture_output=True, text=True, check=True,
        )
        return json.loads(result.stdout) if result.stdout.strip() else {}

    def pages(path, key=None):
        result = []
        for page in range(1, 11):
            data = api(path + ("&" if "?" in path else "?") + f"per_page=100&page={page}")
            items = data[key] if key else data
            result.extend(items)
            if len(items) < 100:
                break
        return result

    @lru_cache(maxsize=100)
    def is_ancestor(old, new):
        try:
            return api(f"compare/{old}...{new}").get("merge_base_commit", {}).get("sha") == old
        except subprocess.CalledProcessError:
            # Unknown/diverged history is not sufficient evidence to cancel a run.
            return False

    branch = api("")["default_branch"]
    latest = api(f"commits/{branch}")["sha"]
    pulls = pages("pulls?state=all")
    branch_runs = api(f"actions/runs?branch={branch}&per_page=100").get("workflow_runs", [])
    runs = {}
    for status in ACTIVE:
        runs.update({r["id"]: r for r in pages(f"actions/runs?status={status}", "workflow_runs")})
    cancelled = []
    forced = []
    failures = []
    already_finished = []
    checked = 0

    def has_replacement(run):
        return has_newer_default_branch_run(run, branch_runs, is_ancestor)

    def recheck(run):
        return cancellation_reason(run, branch, api(f"commits/{branch}")["sha"],
                                   pages("pulls?state=all"), is_ancestor, has_replacement)
    for run in runs.values():
        if str(run["id"]) == os.environ.get("GITHUB_RUN_ID"):
            continue
        reason = cancellation_reason(run, branch, latest, pulls, is_ancestor, has_replacement)
        if not reason:
            continue
        checked += 1
        if "--dry-run" not in sys.argv:
            try:
                outcome = request_cancellation(api, run, reason, recheck, datetime.now(timezone.utc))
            except subprocess.CalledProcessError:
                failures.append(run["id"])
                continue
            if outcome == "already_finished":
                already_finished.append(run["id"])
                continue
            if outcome == "still_active":
                failures.append(run["id"])
                continue
            if outcome == "force_requested":
                forced.append(run["id"])
        cancelled.append((run["id"], reason))
    summary = {"cancel_requested": cancelled, "force_requested": forced, "failed": failures,
               "already_finished": already_finished, "candidates": checked,
               "active_runs": len(runs), "current_main": latest}
    message = json.dumps(summary).replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
    print("::notice title=Obsolete CI cleanup::" + message)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as output:
            output.write(f"Kept current `{branch}` at `{latest}`. Requested cancellation for {len(cancelled)} obsolete runs.\n")
            for run_id, reason in cancelled:
                output.write(f"- Run {run_id}: {reason}\n")
            if failures:
                output.write(f"\n⚠️ Failed to cancel {len(failures)} runs: {failures}\n")
    # Return 0 (success) because this is a best-effort maintenance task
    # and shouldn't fail the workflow if some runs couldn't be cancelled (e.g. due to permissions)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
