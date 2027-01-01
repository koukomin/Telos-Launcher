#!/usr/bin/env python3
"""Summarize current branch's latest CI results, Actions, PRs, and Pages status."""

import json
import subprocess
from pathlib import Path

ROOT_DIR = Path(__file__).resolve().parents[2]


def run(*args: str) -> str:
    try:
        result = subprocess.run(args, cwd=ROOT_DIR, capture_output=True, text=True, timeout=20)
    except (OSError, subprocess.TimeoutExpired):
        return ""
    return result.stdout.strip() if result.returncode == 0 else ""


def audit() -> None:
    branch = run("git", "branch", "--show-current")
    if branch:
        raw = run("gh", "run", "list", "--branch", branch, "--limit", "20",
                  "--json", "databaseId,headSha,name,status,conclusion,url")
        try:
            runs = json.loads(raw) if raw else []
        except json.JSONDecodeError:
            runs = []
        if runs:
            latest_head = runs[0].get("headSha", "")
            latest_by_name = {}
            for item in runs:
                if item.get("headSha") == latest_head:
                    latest_by_name.setdefault(item.get("name", "?"), item)
            failures = [item for item in latest_by_name.values() if item.get("conclusion") == "failure"]
            for item in failures[:3]:
                print(f"CI failure on {branch}@{latest_head[:8]}: {item.get('name', '?')} {item.get('url', '')}")
            if failures and failures[0].get("databaseId"):
                log = run("gh", "run", "view", str(failures[0]["databaseId"]), "--log-failed")
                diagnostics = list(dict.fromkeys(
                    line.split("\t")[-1].strip() for line in log.splitlines()
                    if "##[error]" in line or "\te: " in line
                ))
                for diagnostic in diagnostics[:3]:
                    print(diagnostic[:300])


if __name__ == "__main__":
    audit()
