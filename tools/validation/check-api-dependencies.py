#!/usr/bin/env python3
"""Report `api(...)` dependency declarations across Gradle modules.

`api` leaks the dependency onto every consumer's compile classpath, so each
use should be deliberate (the type appears in the module's public API).
Known, justified uses are listed in api-dependencies-allowlist.txt next to
this script, one `path:dependency` per line.

Usage:
    check-api-dependencies.py            # report only, always exits 0
    check-api-dependencies.py --strict   # exit 1 on unlisted api() uses
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
ALLOWLIST = pathlib.Path(__file__).with_name("api-dependencies-allowlist.txt")
API_RE = re.compile(r"^\s*api\((.+)\)\s*(?://.*)?$")
SKIP_PARTS = {"build-logic", "build", ".gradle", "node_modules", ".git"}


def main() -> int:
    strict = "--strict" in sys.argv[1:]
    allowed = set()
    if ALLOWLIST.exists():
        allowed = {
            line.strip()
            for line in ALLOWLIST.read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.strip().startswith("#")
        }
    found = []
    for build_file in sorted(ROOT.rglob("build.gradle.kts")):
        if SKIP_PARTS & set(build_file.relative_to(ROOT).parts):
            continue
        rel = build_file.relative_to(ROOT).as_posix()
        for line in build_file.read_text(encoding="utf-8", errors="ignore").splitlines():
            match = API_RE.match(line)
            if match:
                found.append(f"{rel}:{match.group(1).strip()}")
    unlisted = [entry for entry in found if entry not in allowed]
    for entry in found:
        mark = "ok " if entry in allowed else "NEW"
        print(f"[{mark}] {entry}")
    stale = sorted(allowed - set(found))
    for entry in stale:
        print(f"[stale] {entry} (in allowlist but no longer declared)")
    print(f"{len(found)} api() declarations, {len(unlisted)} not in allowlist, "
          f"{len(stale)} stale allowlist entries")
    if strict and unlisted:
        print("Add a justification to the allowlist or switch to implementation().")
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
