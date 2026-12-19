#!/usr/bin/env python3
"""
Pre-Push AI Audit Script for Telos Launcher.
Executes token budget check, git diff safety, Koin DI audit, GitHub health (PRs, Actions, Pages),
GitHub Security & Quality Gate (Code Scanning, Secret Scanning, Dependabot), release notes validation,
and smart module-scoped unit tests/compilation before git push operations.
"""

import argparse
import os
import subprocess
import sys
from pathlib import Path

ROOT_DIR = Path(__file__).resolve().parents[2]


def run_command(description: str, cmd: list, *, show_summary: bool = False) -> bool:
    result = subprocess.run(cmd, cwd=ROOT_DIR, capture_output=True, text=True)
    print(f"{description}: {'PASS' if result.returncode == 0 else 'FAIL'}")
    if result.returncode:
        lines = (result.stdout + "\n" + result.stderr).strip().splitlines()
        errors = [line for line in lines if line.startswith("e: ") or "::error" in line or "❌" in line or "💥" in line]
        print("\n".join((*errors[:5], *lines[-18:])))
    elif show_summary and result.stdout.strip():
        print(result.stdout.strip())
    return result.returncode == 0


def git(*args: str) -> str:
    try:
        return subprocess.check_output(["git", *args], cwd=ROOT_DIR, text=True).rstrip("\n")
    except Exception:
        return ""


def pushed_ranges(remote: str) -> list[tuple[str, str]]:
    ranges = []
    for line in sys.stdin:
        local_ref, local_sha, _, remote_sha = line.split()
        if not local_ref.startswith("refs/heads/"):
            continue
        if set(remote_sha) == {"0"}:
            default = subprocess.run(
                ["git", "symbolic-ref", f"refs/remotes/{remote}/HEAD"],
                cwd=ROOT_DIR, capture_output=True, text=True,
            ).stdout.strip() or f"refs/remotes/{remote}/main"
            remote_sha = git("merge-base", default, local_sha)
        ranges.append((remote_sha, local_sha))
    return ranges


def main():
    parser = argparse.ArgumentParser(description="Run Telos development checks.")
    parser.add_argument("--pre-push", action="store_true")
    parser.add_argument("--remote", default="origin")
    parser.add_argument("--strict-security", action="store_true", help="Enforce strict blocking security gate")
    args = parser.parse_args()

    success = True
    validation = ROOT_DIR / "tools" / "validation"
    if args.pre_push:
        paths = set()
        for base, head in pushed_ranges(args.remote):
            paths.update(git("diff", "--name-only", "-z", base, head, "--").split("\0"))
            success &= run_command(
                "Committed diff safety",
                [sys.executable, str(validation / "check-diff-safety.py"), "--base", base, "--head", head],
                show_summary=True,
            )
        if paths:
            success &= run_command(
                "Changed Kotlin file sizes",
                [sys.executable, str(validation / "check-file-sizes.py"), *sorted(paths - {""})],
                show_summary=True,
            )
    else:
        success &= run_command(
            "Working tree diff safety",
            [sys.executable, str(validation / "check-diff-safety.py")],
            show_summary=True,
        )
        success &= run_command(
            "Changed Kotlin file sizes",
            [sys.executable, str(validation / "check-file-sizes.py")],
            show_summary=True,
        )

    # 3. Koin DI Graph Audit
    koin_script = validation / "check-koin-graph.py"
    if koin_script.exists():
        if not run_command("Auditing Koin Dependency Injection Graph", [sys.executable, str(koin_script)]):
            success = False

    # 3b. Unified UI & Theme Contract Audit
    ui_contract_script = validation / "check-ui-contract.py"
    if ui_contract_script.exists():
        if not run_command("Auditing Unified UI & Theme Contract", [sys.executable, str(ui_contract_script)], show_summary=True):
            success = False

    # 4. GitHub Health (Actions, PRs, Pages)
    gh_health_script = validation / "check-github-health.py"
    if gh_health_script.exists():
        if not run_command("Auditing GitHub Actions, PRs & Pages Status", [sys.executable, str(gh_health_script)], show_summary=True):
            success = False

    # 5. GitHub Security & Quality Gate (Code Scanning, Secret Scanning, Dependabot)
    gate_script = validation / "check_github_security_gate.py"
    if gate_script.exists():
        branch = git("rev-parse", "--abbrev-ref", "HEAD")
        diff_v = git("diff", "--name-only", "origin/main...HEAD", "--", "version.properties")
        wt_diff_v = git("diff", "--name-only", "HEAD", "--", "version.properties")
        version_bumped = bool(diff_v or wt_diff_v)

        tags = git("tag", "--points-at", "HEAD")
        has_release_tag = any(t.startswith("v") for t in tags.splitlines() if t.strip())

        pushing_security_fix = os.environ.get("TELOS_PUSHING_SECURITY_FIX") == "1"

        strict_security = args.strict_security or version_bumped or has_release_tag or (branch == "main" and not pushing_security_fix)

        gate_cmd = [sys.executable, str(gate_script)]
        if strict_security:
            gate_cmd.append("--require-full-access")
        else:
            gate_cmd.append("--advisory")

        gate_pass = run_command("Auditing GitHub Security & Quality Gate", gate_cmd, show_summary=True)
        if not gate_pass:
            if strict_security and branch == "main" and not version_bumped and not has_release_tag:
                print("\n💡 HINT: Fix open alerts via a PR branch, or if pushing the security fix commit itself directly to main without bumping version.properties, run: TELOS_PUSHING_SECURITY_FIX=1 git push (never use --no-verify).")
            success = False

    # 6. Fastlane release notes check
    validator_code = """
import os, sys
from pathlib import Path
version = dict(line.split('=', 1) for line in Path('version.properties').read_text().splitlines() if '=' in line and not line.startswith('#'))
code = version['versionCode']
assert code.isdigit(), 'Release versionCode must be numeric'
for locale in ['en-US', 'el-GR']:
    path = Path('fastlane/metadata/android') / locale / 'changelogs' / (code + '.txt')
    assert path.exists(), f'Missing changelog: {path}'
    text = path.read_text().strip()
    assert text and len(text) <= 500, f'{path}: expected 1–500 characters'
    print(f'Verified {locale} release changelog: {version["versionName"]} ({code})')
"""
    if not run_command("Validating Release Metadata", [sys.executable, "-c", validator_code]):
        success = False

    # 7. Smart Module-Scoped Unit Tests / Compilation
    gradlew = ROOT_DIR / "gradlew"
    if gradlew.exists():
        changed_paths = set()
        if args.pre_push:
            for base, head in pushed_ranges(args.remote):
                changed_paths.update(git("diff", "--name-only", base, head, "--").splitlines())
        else:
            changed_paths.update(git("diff", "--name-only", "HEAD", "--").splitlines())
            changed_paths.update(git("diff", "--name-only", "--cached", "--").splitlines())

        tasks = set()
        for p in changed_paths:
            if p.startswith("core/base/"):
                tasks.add(":core:base:test")
            elif p.startswith("core/preferences/"):
                tasks.add(":core:preferences:test")
            elif p.startswith("services/freeze/"):
                tasks.add(":services:freeze:testDebugUnitTest")
            elif p.startswith("services/comms/"):
                tasks.add(":services:comms:test")
            elif p.startswith("services/store/"):
                tasks.add(":services:store:test")
            elif p.startswith("data/locations/"):
                tasks.add(":data:locations:test")
            elif p.startswith("app/ui/"):
                tasks.add(":app:ui:compileDefaultDebugKotlin")

        if not tasks:
            tasks.add(":core:base:test")

        target_tasks = sorted(tasks)
        if not run_command(f"Running Smart Module Tests ({', '.join(target_tasks)})", [str(gradlew), *target_tasks]):
            success = False

    print("\n" + "=" * 60)
    if success:
        print("🎉 All AI Pre-Push Audits Passed! Ready to push.")
        print("=" * 60)
        sys.exit(0)
    else:
        print("💥 AI Pre-Push Audit Failed! Please fix the errors before pushing.")
        print("=" * 60)
        sys.exit(1)


if __name__ == "__main__":
    main()
