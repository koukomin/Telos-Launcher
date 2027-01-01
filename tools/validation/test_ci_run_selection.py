"""Safety boundaries for automatic cancellation of obsolete CI runs."""
from datetime import datetime, timezone
import importlib.util
import subprocess
from pathlib import Path
import unittest

source = Path(__file__).resolve().parents[2] / ".github/scripts/cancel_obsolete_ci.py"
spec = importlib.util.spec_from_file_location("ci_cleanup", source)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class RunSelectionTest(unittest.TestCase):
    def reason(self, event="push", branch="main", sha="old", pulls=(), associated=(), path=""):
        run = dict(event=event, head_branch=branch, head_sha=sha, pull_requests=list(associated), path=path)
        if event == "dynamic":
            run["path"] = "dynamic/dependency-graph/auto-submission"
        return module.cancellation_reason(run, "main", "current", list(pulls),
                                          lambda old, new: old == "old" and new == "current")

    def test_current_main_is_preserved(self):
        self.assertIsNone(self.reason(sha="current"))

    def test_older_main_and_managed_submission_are_cancelled(self):
        self.assertIsNotNone(self.reason())
        self.assertIsNotNone(self.reason(event="dynamic"))

    def test_newer_or_diverged_history_is_preserved(self):
        self.assertIsNone(self.reason(sha="newer"))

    def test_releases_schedules_and_manual_runs_are_preserved(self):
        self.assertIsNone(self.reason(branch="v1.45.71"))
        self.assertIsNone(self.reason(event="workflow_dispatch"))
        self.assertIsNone(self.reason(event="schedule"))
        self.assertIsNone(self.reason(path=".github/workflows/build-release.yml@main"))
        self.assertIsNone(self.reason(path=".github/workflows/fdroid-release.yml"))
        self.assertIsNone(self.reason(path=".github/workflows/build-desktop-vm.yml"))
        self.assertIsNone(self.reason(path=".github/workflows/build-linux-de.yml"))
        self.assertIsNone(self.reason(path=".github/workflows/build-windows-vm.yml"))

    def test_closed_pull_request_is_cancelled(self):
        self.assertIsNotNone(self.reason(event="pull_request", associated=[{"number": 1}],
                                         pulls=[{"number": 1, "state": "closed"}]))

    def test_open_or_unknown_pull_request_is_preserved(self):
        self.assertIsNone(self.reason(event="pull_request", associated=[{"number": 1}],
                                      pulls=[{"number": 1, "state": "open"}]))
        self.assertIsNone(self.reason(event="pull_request", associated=[{"number": 2}]))
        self.assertIsNone(self.reason(event="pull_request", associated=[{"number": 1}],
                                      pulls=[{"number": 1, "state": "open", "head": {"sha": "old"}}]))

    def test_superseded_open_pr_commit_is_cancelled(self):
        self.assertIsNotNone(self.reason(
            event="pull_request",
            associated=[{"number": 1}],
            pulls=[{"number": 1, "state": "open", "head": {"sha": "current"}}],
        ))

    def test_same_commit_on_an_open_pr_protects_a_run_without_association(self):
        self.assertIsNone(self.reason(event="pull_request", pulls=[
            {"number": 1, "state": "closed", "head": {"sha": "old"}},
            {"number": 2, "state": "open", "head": {"sha": "old"}},
        ]))

    def test_managed_submission_for_closed_pr_is_cancelled(self):
        closed = {"number": 1, "state": "closed", "head": {"sha": "old"}}
        self.assertEqual(module.CLOSED_PR, self.reason(event="dynamic", branch="pr", pulls=[closed]))
        opened = {"number": 2, "state": "open", "head": {"sha": "old"}}
        self.assertIsNone(self.reason(event="dynamic", branch="pr", pulls=[closed, opened]))

    def test_default_branch_run_without_replacement_is_preserved(self):
        run = {
            "id": 10, "workflow_id": 42, "event": "push", "head_branch": "main",
            "head_sha": "old", "pull_requests": [], "path": ".github/workflows/codeql-security-scan.yml",
        }
        is_ancestor = lambda old, new: old == "old" and new == "current"
        # Auto Release Bump advances main without triggering CodeQL on "current".
        branch_runs = [run]
        self.assertIsNone(module.cancellation_reason(
            run, "main", "current", [], is_ancestor,
            lambda r: module.has_newer_default_branch_run(r, branch_runs, is_ancestor),
        ))
        # Cancelled/skipped runs on "current" also do not count as a replacement.
        cancelled_newer = dict(run, id=11, head_sha="current", conclusion="cancelled")
        self.assertIsNone(module.cancellation_reason(
            run, "main", "current", [], is_ancestor,
            lambda r: module.has_newer_default_branch_run(r, [run, cancelled_newer], is_ancestor),
        ))
        # Pull request runs (e.g. from a fork branch named "main") do not replace default-branch runs.
        fork_pr_newer = dict(run, id=13, event="pull_request", head_sha="current", conclusion=None)
        self.assertIsNone(module.cancellation_reason(
            run, "main", "current", [], is_ancestor,
            lambda r: module.has_newer_default_branch_run(r, [run, fork_pr_newer], is_ancestor),
        ))
        # A real active or completed run on "current" supersedes the older run.
        active_newer = dict(run, id=12, head_sha="current", conclusion=None)
        self.assertIsNotNone(module.cancellation_reason(
            run, "main", "current", [], is_ancestor,
            lambda r: module.has_newer_default_branch_run(r, [run, active_newer], is_ancestor),
        ))


class CancellationRequestTest(unittest.TestCase):
    def setUp(self):
        self.now = datetime(2026, 12, 7, 20, 0, tzinfo=timezone.utc)
        self.run_state = {
            "id": 123, "status": "queued", "head_sha": "pr-sha",
            "created_at": "2026-12-07T19:00:00Z",
        }
        self.calls = []
        self.reason = module.CLOSED_PR

    def request(self, status_code="409", state=None, recheck=None):
        def api(path, method="GET"):
            self.calls.append((path, method))
            if path.endswith("/cancel"):
                raise subprocess.CalledProcessError(1, ["gh"], stderr=f"HTTP {status_code}")
            if method == "GET":
                return state if state is not None else self.run_state
            return {}
        return module.request_cancellation(api, self.run_state, self.reason,
                                           recheck or (lambda run: self.reason), self.now)

    def test_normal_cancellation_success_does_not_force(self):
        def api(path, method="GET"):
            self.calls.append((path, method))
            return {}
        self.assertEqual("requested", module.request_cancellation(
            api, self.run_state, self.reason, lambda run: self.reason, self.now))
        self.assertEqual([("actions/runs/123/cancel", "POST")], self.calls)

    def test_force_only_after_normal_request_still_queued_and_old(self):
        self.assertEqual("force_requested", self.request())
        self.assertEqual([("actions/runs/123/cancel", "POST"), ("actions/runs/123", "GET"),
                          ("actions/runs/123/force-cancel", "POST")], self.calls)

    def test_completed_and_recent_or_running_are_not_forced(self):
        self.assertEqual("already_finished", self.request(state=dict(self.run_state, status="completed")))
        self.assertEqual("still_active", self.request(state=dict(self.run_state, status="in_progress")))
        self.assertEqual("still_active", self.request(state=dict(self.run_state, created_at="2026-12-07T19:59:00Z")))
        self.assertFalse(any("force-cancel" in path for path, _ in self.calls))

    def test_non_closed_and_permission_errors_are_not_forced(self):
        self.reason = "newer commit"
        self.assertEqual("still_active", self.request())
        with self.assertRaises(subprocess.CalledProcessError):
            self.request(status_code="403")
        self.assertFalse(any("force-cancel" in path for path, _ in self.calls))

    def test_changed_identity_or_attempt_never_forces(self):
        for changed in (
            {"id": 124}, {"head_sha": "different"}, {"head_sha": None},
            {"run_attempt": 2},
            {"run_started_at": "2026-12-07T19:58:00Z"},
        ):
            with self.subTest(changed=changed):
                self.assertEqual("still_active", self.request(state=dict(self.run_state, **changed)))
        self.assertFalse(any("force-cancel" in path or method == "DELETE" for path, method in self.calls))

    def test_reopened_or_ambiguous_pr_never_forces(self):
        for new_reason in (None, "superseded by another commit"):
            self.assertEqual("still_active", self.request(recheck=lambda run: new_reason))
        self.assertFalse(any("force-cancel" in path for path, _ in self.calls))

    def test_missing_and_malformed_timestamps_never_force(self):
        for timestamp in (None, "", "invalid", "2026-12-07T19:00:00"):
            with self.subTest(timestamp=timestamp):
                self.assertEqual("still_active", self.request(state=dict(self.run_state, created_at=timestamp)))
        self.assertEqual("still_active", self.request(state=[]))
        self.assertFalse(any("force-cancel" in path for path, _ in self.calls))

    def test_ambiguous_successful_get_does_not_count_as_finished_or_force(self):
        def api(path, method="GET"):
            self.calls.append((path, method))
            if path.endswith("/cancel"):
                raise subprocess.CalledProcessError(1, ["gh"], stderr="HTTP 409")
            return None
        self.assertEqual("still_active", module.request_cancellation(
            api, self.run_state, self.reason, lambda run: self.reason, self.now))
        self.assertFalse(any("force-cancel" in path for path, _ in self.calls))

    def test_missing_run_after_normal_conflict_is_already_finished(self):
        def api(path, method="GET"):
            self.calls.append((path, method))
            raise subprocess.CalledProcessError(1, ["gh"], stderr="HTTP 404")
        self.assertEqual("already_finished", module.request_cancellation(
            api, self.run_state, self.reason, lambda run: self.reason, self.now))
        self.assertEqual([("actions/runs/123/cancel", "POST"), ("actions/runs/123", "GET")], self.calls)

    def test_force_failure_is_not_reported_as_success(self):
        def api(path, method="GET"):
            self.calls.append((path, method))
            if path.endswith("/cancel"):
                raise subprocess.CalledProcessError(1, ["gh"], stderr="HTTP 409")
            if path.endswith("/force-cancel"):
                raise subprocess.CalledProcessError(1, ["gh"], stderr="HTTP 403")
            return self.run_state
        with self.assertRaises(subprocess.CalledProcessError):
            module.request_cancellation(api, self.run_state, self.reason, lambda run: self.reason, self.now)
        self.assertEqual([("actions/runs/123/cancel", "POST"), ("actions/runs/123", "GET"),
                          ("actions/runs/123/force-cancel", "POST")], self.calls)

    def test_force_conflict_rechecks_only_and_never_deletes_run(self):
        for final_state, expected in (
            (dict(self.run_state, status="completed"), "already_finished"),
            (None, "already_finished"),
            (self.run_state, "error"),
        ):
            with self.subTest(expected=expected, final_state=final_state):
                self.calls.clear()
                snapshots = iter([self.run_state, final_state])
                def api(path, method="GET"):
                    self.calls.append((path, method))
                    if method == "POST":
                        raise subprocess.CalledProcessError(1, ["gh"], stderr="HTTP 409")
                    state = next(snapshots)
                    if state is None:
                        raise subprocess.CalledProcessError(1, ["gh"], stderr="HTTP 404")
                    return state
                if expected == "error":
                    with self.assertRaises(subprocess.CalledProcessError):
                        module.request_cancellation(api, self.run_state, self.reason, lambda run: self.reason, self.now)
                else:
                    self.assertEqual(expected, module.request_cancellation(
                        api, self.run_state, self.reason, lambda run: self.reason, self.now))
                self.assertEqual([("actions/runs/123/cancel", "POST"), ("actions/runs/123", "GET"),
                                  ("actions/runs/123/force-cancel", "POST"), ("actions/runs/123", "GET")],
                                 self.calls)


if __name__ == "__main__":
    unittest.main()
