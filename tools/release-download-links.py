#!/usr/bin/env python3
"""Discover verified independent host releases without rebuilding or mirroring them."""
import json
import os
from pathlib import Path
import runpy
import subprocess
import sys
import time

assets = runpy.run_path(str(Path(__file__).with_name("release-assets.py")))


DEADLINE = None


def run(*command):
    timeout = 10 if DEADLINE is None else min(10, DEADLINE - time.monotonic())
    if timeout <= 0:
        raise subprocess.TimeoutExpired(command, 0)
    return subprocess.check_output(command, timeout=timeout)


def candidates(refs, channel):
    """Use only the exact immutable source SHA encoded in the tag name."""
    result = []
    for line in refs.splitlines():
        try:
            sha, ref = line.split()
            tag = ref.removeprefix("refs/tags/")
            if ref != "refs/tags/" + tag:
                continue
            kind, version, source = assets["release_identity"](tag)
            if kind == channel and sha == source:
                result.append((tuple(map(int, version.split("."))), tag))
        except ValueError:
            continue
    return [tag for _, tag in sorted(result, reverse=True)]


def verified_release(repo, tag):
    """Check release state, channel and every remote asset digest before linking."""
    release = json.loads(run("gh", "api", f"repos/{repo}/releases/tags/{tag}"))
    if (release.get("tag_name") != tag or release.get("draft") is not False
            or release.get("prerelease") is not True):
        raise ValueError("Not a published independent desktop release")
    release_id = release.get("id")
    if type(release_id) is not int or release_id <= 0:
        raise ValueError("Invalid release ID")
    manifest = run("gh", "release", "download", tag, "--repo", repo,
                   "--pattern", assets["MANIFEST"], "--output", "-")
    pages = json.loads(run("gh", "api", f"repos/{repo}/releases/{release_id}/assets?per_page=100",
                           "--paginate", "--slurp"))
    assets["verify_remote"](tag, manifest, [entry for page in pages for entry in page])
    return tag


def discover(repo, channel):
    refs = run("git", "ls-remote", "origin", f"refs/tags/{channel}-v*").decode("ascii")
    # A long sequence of drafts or API failures must not delay Android publication.
    for tag in candidates(refs, channel)[:3]:
        try:
            return verified_release(repo, tag)
        except (ValueError, KeyError, TypeError, subprocess.SubprocessError) as error:
            print(f"Skipping unverified {tag}: {type(error).__name__}", file=sys.stderr)
    return None


def render(repo, selected):
    url = f"https://github.com/{repo}/releases"
    lines = ["", "## Desktop VM & Native Linux downloads / Λήψεις υπολογιστή", "",
             "Released independently from Android; installers are not rebuilt for each APK update.",
             "The latest verified packages at publication time are linked below.",
             "Upgrading a legacy 1.x VM host? Install the new 2.0.x host manually once using a link below.", ""]
    for channel, title in (("desktop", "Telos Desktop VM"), ("linux-de", "Native Linux DE")):
        tag = selected.get(channel)
        if not tag:
            lines.append(f"- **{title}:** no verified independent package could be confirmed at publication. [Check releases]({url}).")
            continue
        _, version, _ = assets["release_identity"](tag)
        lines.append(f"### [{title} {version}]({url}/tag/{tag})")
        for name in sorted(assets["expected_files"](tag)):
            lines.append(f"- [{name}]({url}/download/{tag}/{name})")
        lines.append(f"- [SHA256SUMS.txt]({url}/download/{tag}/SHA256SUMS.txt)")
    lines += ["", f"[All releases (including later desktop versions)]({url}) · [Setup guide](https://koukomin.github.io/Telos-Launcher/docs/user-guide/desktop-and-linux.html)", ""]
    return "\n".join(lines)


def main():
    global DEADLINE
    DEADLINE = time.monotonic() + 25
    repo = os.environ.get("GITHUB_REPOSITORY", "koukomin/Telos-Launcher")
    selected = {}
    for channel in ("desktop", "linux-de"):
        try:
            selected[channel] = discover(repo, channel)
        except (ValueError, KeyError, TypeError, subprocess.SubprocessError, OSError) as error:
            # Android publication must not wait for or depend on desktop builds.
            # Do not advertise missing/unverified assets on a transient API failure.
            print(f"Desktop discovery unavailable ({channel}): {type(error).__name__}", file=sys.stderr)
    print(render(repo, selected))


if __name__ == "__main__":
    main()
