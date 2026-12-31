#!/usr/bin/env python3
import sys
import subprocess
from pathlib import Path

ROOT_DIR = Path(__file__).resolve().parents[1]
VERSION_FILE = ROOT_DIR / "version.properties"
CHANGELOG_DIR_EN = ROOT_DIR / "fastlane/metadata/android/en-US/changelogs"
CHANGELOG_DIR_EL = ROOT_DIR / "fastlane/metadata/android/el-GR/changelogs"

def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT_DIR, text=True).strip()

def main():
    if not VERSION_FILE.exists():
        print("version.properties not found.")
        sys.exit(1)

    # Read current version
    lines = VERSION_FILE.read_text().splitlines()
    version_data = {}
    for line in lines:
        if "=" in line and not line.startswith("#"):
            k, v = line.split("=", 1)
            version_data[k.strip()] = v.strip()

    v_name = version_data.get("versionName", "1.0.0")
    v_code = int(version_data.get("versionCode", "1000"))

    # Determine highest tag
    try:
        tags = git("tag", "--list", "v*").splitlines()
        valid_tags = []
        for t in tags:
            try:
                parts = t[1:].split(".")
                if len(parts) == 3 and int(parts[2]) < 10000:
                    valid_tags.append(list(map(int, parts)))
            except ValueError:
                pass

        if valid_tags:
            highest_tag = max(valid_tags)
            curr_parts = list(map(int, v_name.split(".")))
            if curr_parts <= highest_tag:
                # Need to bump. Parallel bump runs can leave orphan tags
                # whose versionCode is ahead of this checkout's file, so
                # derive the next code from the tags as well; otherwise
                # release-version.py rejects a non-increasing versionCode.
                tag_codes = []
                for parts in sorted(valid_tags, reverse=True)[:20]:
                    tag = "v" + ".".join(map(str, parts))
                    try:
                        props = git("show", f"{tag}:version.properties")
                    except subprocess.CalledProcessError:
                        continue
                    for line in props.splitlines():
                        if line.startswith("versionCode="):
                            tag_codes.append(int(line.split("=", 1)[1]))
                # Need to bump
                new_parts = highest_tag[:]
                new_parts[2] += 1
                v_name = f"{new_parts[0]}.{new_parts[1]}.{new_parts[2]}"
                v_code = max([v_code] + tag_codes) + 1
    except subprocess.CalledProcessError:
        pass

    # Collect commits since last tag
    try:
        last_tag = git("describe", "--tags", "--abbrev=0")
        commits = git("log", f"{last_tag}..HEAD", "--oneline", "--no-merges").splitlines()
    except subprocess.CalledProcessError:
        commits = git("log", "-n", "10", "--oneline", "--no-merges").splitlines()

    changelog_text = []
    for c in commits:
        parts = c.split(" ", 1)
        if len(parts) == 2:
            changelog_text.append(f"- {parts[1]}")

    if not changelog_text:
        changelog_text = ["- Routine fixes and improvements."]

    changelog_str = "\n".join(changelog_text)[:500]

    # Write version
    VERSION_FILE.write_text(f"versionName={v_name}\nversionCode={v_code}\n")

    # Write changelogs
    CHANGELOG_DIR_EN.mkdir(parents=True, exist_ok=True)
    CHANGELOG_DIR_EL.mkdir(parents=True, exist_ok=True)
    (CHANGELOG_DIR_EN / f"{v_code}.txt").write_text(changelog_str, encoding="utf-8")
    (CHANGELOG_DIR_EL / f"{v_code}.txt").write_text(changelog_str, encoding="utf-8")

    print(f"Bumped to {v_name} ({v_code})")

if __name__ == "__main__":
    main()
