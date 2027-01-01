#!/usr/bin/env python3
"""Check module layering rules from project dependencies in build files.

Rules (module group = first path segment):
  core     must not depend on data, services or app
  data     must not depend on services or app
  services must not depend on app
  libs     must not depend on core, data, services or app
  feature  must not depend on app (the shell depends on features, not vice versa)

Known exceptions go in layering-allowlist.txt next to this script, one
`from-module -> to-module` per line.

Usage:
    check-layering.py            # report only, always exits 0
    check-layering.py --strict   # exit 1 on unlisted violations
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
ALLOWLIST = pathlib.Path(__file__).with_name("layering-allowlist.txt")
PROJECT_RE = re.compile(r'project\("(:[^"]+)"\)')
FORBIDDEN = {
    "core": {"data", "services", "app"},
    "data": {"services", "app"},
    "services": {"app"},
    "libs": {"core", "data", "services", "app"},
    "feature": {"app"},
}
SKIP_PARTS = {"build-logic", "build", ".gradle", "node_modules", ".git"}


def group(module: str) -> str:
    return module.lstrip(":").split(":")[0]


def main() -> int:
    strict = "--strict" in sys.argv[1:]
    allowed = set()
    if ALLOWLIST.exists():
        allowed = {
            line.strip()
            for line in ALLOWLIST.read_text(encoding="utf-8").splitlines()
            if line.strip() and not line.strip().startswith("#")
        }
    violations = []
    for build_file in sorted(ROOT.rglob("build.gradle.kts")):
        if SKIP_PARTS & set(build_file.relative_to(ROOT).parts):
            continue
        rel_dir = build_file.parent.relative_to(ROOT).as_posix()
        if rel_dir == ".":
            continue
        from_module = ":" + rel_dir.replace("/", ":")
        from_group = group(from_module)
        if from_group not in FORBIDDEN:
            continue
        text = "\n".join(
            line for line in build_file.read_text(
                encoding="utf-8", errors="ignore").splitlines()
            if not line.lstrip().startswith("//")
        )
        for to_module in PROJECT_RE.findall(text):
            if group(to_module) in FORBIDDEN[from_group]:
                violations.append(f"{from_module} -> {to_module}")
    violations = sorted(set(violations))
    unlisted = [v for v in violations if v not in allowed]
    stale = sorted(allowed - set(violations))
    for entry in stale:
        print(f"[stale] {entry} (in allowlist but no longer a violation)")
    for violation in violations:
        mark = "ok " if violation in allowed else "NEW"
        print(f"[{mark}] {violation}")
    print(f"{len(violations)} layering violations, {len(unlisted)} not in allowlist, "
          f"{len(stale)} stale allowlist entries")
    if strict and unlisted:
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
