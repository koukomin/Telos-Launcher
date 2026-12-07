#!/usr/bin/env python3
"""Check the upstreams for Telos Network and the separate Arti test client."""

import json
import os
import re
import tomllib
import xml.etree.ElementTree as ET
from pathlib import Path
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[2]
ARTI = ROOT / "libs/amethyst/tools/arti-build"
MAVEN = "https://repo.maven.apache.org/maven2/info/guardianproject/tor-android"
ADVISORY = "https://github.com/advisories/GHSA-c38w-74pg-36hr"


def read(url):
    with urlopen(Request(url, headers={"User-Agent": "Telos-Upstream-Sentinel"}), timeout=15) as response:
        return response.read()


def version(text):
    return tuple(map(int, text.split(".")))


def stable_crates(name):
    index = f"{name[:2]}/{name[2:4]}/{name}" if len(name) >= 4 else f"3/{name[0]}/{name}"
    releases = (json.loads(row) for row in read(f"https://index.crates.io/{index}").splitlines())
    return sorted(
        (release for release in releases if not release["yanked"] and re.fullmatch(r"\d+(?:\.\d+)+", release["vers"])),
        key=lambda release: version(release["vers"]),
    )


def main():
    network = (ROOT / "services/network/build.gradle.kts").read_text()
    pinned = re.search(r'"info\.guardianproject:tor-android:([\d.]+)"', network).group(1)
    metadata = ET.fromstring(read(f"{MAVEN}/maven-metadata.xml"))
    published = (node.text for node in metadata.findall("./versioning/versions/version"))
    latest = max((value for value in published if value and re.fullmatch(r"\d+(?:\.\d+)+", value)), key=version)
    packages = tomllib.loads((ARTI / "Cargo.lock").read_text())["package"]
    arti_versions = sorted({pkg["version"] for pkg in packages if pkg["name"] == "arti-client"})
    rsa_versions = sorted({pkg["version"] for pkg in packages if pkg["name"] == "rsa"})
    if not arti_versions:
        raise ValueError("Arti lockfile has no arti-client entry")
    arti_latest = stable_crates("arti-client")[-1]["vers"]
    report = [
        "## Tor upstream checks",
        f"- Telos Network tor-android: pinned {pinned}, Maven Central {latest}. [Artifact]({MAVEN}/)",
        f"- Standalone Arti: pinned {', '.join(arti_versions)}, latest stable {arti_latest}. [Arti releases](https://crates.io/crates/arti-client)",
        f"- Standalone RSA: {', '.join(rsa_versions) or 'absent'}. [Marvin advisory]({ADVISORY})",
    ]
    advisory = json.loads(read("https://api.github.com/advisories/GHSA-c38w-74pg-36hr"))
    fixed = next((entry["first_patched_version"] for entry in advisory["vulnerabilities"]
                  if entry["package"]["name"] == "rsa"), None)
    if fixed and any(version(value) < version(fixed) for value in rsa_versions):
        report.append(f"- Advisory remediation needs RSA {fixed} or later. Check Arti’s constraints before changing the lockfile.")
    result = "\n".join(report)
    print(result)
    if summary := os.environ.get("GITHUB_STEP_SUMMARY"):
        with Path(summary).open("a", encoding="utf-8") as output:
            print(result, file=output)


if __name__ == "__main__":
    main()
