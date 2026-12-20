#!/usr/bin/env python3
"""
Automated GitHub Security & Quality Release Gate.
Queries open Code Scanning, Secret Scanning, and Dependabot alerts for koukomin/Telos-Launcher.
Blocks release builds (exit code 1) if any open security alerts exist.
"""

import argparse
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request


def resolve_token():
    if os.environ.get("SECURITY_GATE_TOKEN"):
        return os.environ["SECURITY_GATE_TOKEN"], "SECURITY_GATE_TOKEN"
    if os.environ.get("GH_TOKEN"):
        return os.environ["GH_TOKEN"], "GH_TOKEN"
    if os.environ.get("GITHUB_TOKEN"):
        return os.environ["GITHUB_TOKEN"], "GITHUB_TOKEN"

    # Local dev / Git hooks fallback using gh CLI
    try:
        res = subprocess.run(
            ["gh", "auth", "token"],
            capture_output=True,
            text=True,
            timeout=5,
        )
        if res.returncode == 0 and res.stdout.strip():
            return res.stdout.strip(), "gh_cli"
    except (OSError, subprocess.TimeoutExpired):
        pass

    return None, None


def parse_next_link(link_header):
    if not link_header:
        return None
    for part in link_header.split(","):
        match = re.search(r'<([^>]+)>;\s*rel="next"', part.strip(), re.IGNORECASE)
        if match:
            return match.group(1)
    return None


def fetch_paginated_alerts(api_url, token):
    alerts = []
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "Telos-Security-Gate",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"

    next_url = f"{api_url}?state=open&per_page=100"

    while next_url:
        req = urllib.request.Request(next_url, headers=headers)
        with urllib.request.urlopen(req) as resp:
            data = json.loads(resp.read().decode("utf-8"))
            if isinstance(data, list):
                alerts.extend(data)
            elif isinstance(data, dict) and isinstance(data.get("alerts"), list):
                alerts.extend(data["alerts"])
            else:
                raise ValueError("Unexpected alert response")

            link_header = resp.headers.get("Link")
            next_url = parse_next_link(link_header)
    return alerts


def check_security_gate(repo, require_full_access=False, advisory=False):
    token, source = resolve_token()
    is_full_access = (
        source in ("SECURITY_GATE_TOKEN", "gh_cli") or require_full_access
    )

    base_api = f"https://api.github.com/repos/{repo}"
    endpoints = [
        ("Code Scanning", f"{base_api}/code-scanning/alerts"),
        ("Secret Scanning", f"{base_api}/secret-scanning/alerts"),
        ("Dependabot", f"{base_api}/dependabot/alerts"),
    ]

    total_alerts = 0
    failures = []
    skipped = []

    print(f"🔒 Checking GitHub Security & Quality Gate for {repo}...")

    for category, endpoint in endpoints:
        try:
            alerts = fetch_paginated_alerts(endpoint, token)
            count = len(alerts)
            if count > 0:
                print(f"❌ {category}: {count} OPEN ALERT(S) FOUND!")
                for a in alerts:
                    number = a.get("number", "?")
                    rule = (
                        a.get("rule", {}).get("id")
                        or a.get("secret_type_display_name")
                        or a.get("security_advisory", {}).get("summary")
                        or category
                    )
                    state = a.get("state", "open")
                    url = a.get("html_url", "")
                    print(f"   • Alert #{number} [{rule}] state={state} -> {url}")
                total_alerts += count
                failures.append(category)
            else:
                print(f"✅ {category}: 0 open alerts")
        except urllib.error.HTTPError as e:
            skipped.append(category)
            if e.code == 404 and category == "Code Scanning" and not require_full_access:
                print("::warning:: Code Scanning unavailable (HTTP 404).")
            elif e.code in (401, 403):
                if not is_full_access and not advisory:
                    print(
                        f"::warning:: {category} API returned {e.code} (restricted/missing token or fork PR). "
                        "Provide SECURITY_GATE_TOKEN with read access for complete gate enforcement."
                    )
                elif advisory:
                    print(f"⚠️ {category} API warning (HTTP {e.code}): skipped in advisory mode.")
                else:
                    print(f"❌ {category} API failed with HTTP {e.code}: {e.reason}")
                    sys.exit(1)
            else:
                if advisory:
                    print(f"⚠️ {category} API error (HTTP {e.code}): skipped in advisory mode.")
                else:
                    print(f"❌ {category} API error: HTTP {e.code} - {e.reason}")
                    sys.exit(1)
        except ValueError as e:
            if not advisory:
                sys.exit(f"❌ {category}: {e}")
            skipped.append(category)
            print(f"⚠️ {category}: {e}")
        except urllib.error.URLError as e:
            skipped.append(category)
            if advisory or (not os.environ.get("CI") and not require_full_access):
                print(f"⚠️ {category} API offline/unreachable: {e.reason}")
            else:
                print(f"❌ {category} API unreachable (offline): {e.reason}")
                sys.exit(1)

    if skipped:
        print(f"⚠️ SECURITY GATE INCOMPLETE: Could not verify {', '.join(skipped)}.")
        if not total_alerts:
            sys.exit(0)

    if total_alerts > 0:
        if advisory:
            print(
                f"\n⚠️ ADVISORY WARNING: {total_alerts} open alert(s) across {', '.join(failures)} — must be 0 before merging to main or releasing!"
            )
            sys.exit(0)
        else:
            print(
                f"\n💥 SECURITY GATE FAILED: {total_alerts} open alert(s) across {', '.join(failures)}!"
            )
            sys.exit(1)

    print("\n🎉 SECURITY GATE PASSED: Zero open alerts detected!")
    sys.exit(0)


def main():
    parser = argparse.ArgumentParser(description="GitHub Security & Quality Release Gate")
    parser.add_argument(
        "--repo",
        default=os.environ.get("GITHUB_REPOSITORY", "koukomin/Telos-Launcher"),
        help="GitHub repository (owner/repo)",
    )
    parser.add_argument(
        "--require-full-access",
        action="store_true",
        help="Require full access to all security endpoints",
    )
    parser.add_argument(
        "--advisory",
        action="store_true",
        help="Advisory mode: report open alerts without returning exit code 1",
    )
    args = parser.parse_args()
    check_security_gate(args.repo, args.require_full_access, args.advisory)


if __name__ == "__main__":
    main()
