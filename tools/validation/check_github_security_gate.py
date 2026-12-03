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
import sys
import urllib.error
import urllib.request


def resolve_token():
    return (
        os.environ.get("SECURITY_GATE_TOKEN")
        or os.environ.get("GH_TOKEN")
        or os.environ.get("GITHUB_TOKEN")
    )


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
        try:
            with urllib.request.urlopen(req) as resp:
                data = json.loads(resp.read().decode("utf-8"))
                if isinstance(data, list):
                    alerts.extend(data)
                elif isinstance(data, dict) and "alerts" in data:
                    alerts.extend(data.get("alerts", []))
                else:
                    break

                link_header = resp.headers.get("Link")
                next_url = parse_next_link(link_header)
        except urllib.error.HTTPError as e:
            if e.code == 404 and "code-scanning" in api_url:
                # CodeQL not initialized yet
                break
            raise e
    return alerts


def check_security_gate(repo, require_full_access=False):
    token = resolve_token()
    has_custom_token = bool(
        os.environ.get("SECURITY_GATE_TOKEN") or require_full_access
    )

    base_api = f"https://api.github.com/repos/{repo}"
    endpoints = [
        ("Code Scanning", f"{base_api}/code-scanning/alerts"),
        ("Secret Scanning", f"{base_api}/secret-scanning/alerts"),
        ("Dependabot", f"{base_api}/dependabot/alerts"),
    ]

    total_alerts = 0
    failures = []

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
            if e.code in (401, 403):
                if not has_custom_token:
                    print(
                        f"::warning:: {category} API returned {e.code} (restricted/missing token or fork PR). "
                        "Provide SECURITY_GATE_TOKEN with read access for complete gate enforcement."
                    )
                else:
                    print(f"❌ {category} API failed with HTTP {e.code}: {e.reason}")
                    sys.exit(1)
            else:
                print(f"❌ {category} API error: HTTP {e.code} - {e.reason}")
                sys.exit(1)

    if total_alerts > 0:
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
    args = parser.parse_args()
    check_security_gate(args.repo, args.require_full_access)


if __name__ == "__main__":
    main()
