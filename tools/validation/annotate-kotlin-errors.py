#!/usr/bin/env python3
"""Expose Kotlin compiler locations in GitHub checks when a Gradle command fails."""
import re
import sys
from pathlib import Path


def escape(value):
    return value.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


if len(sys.argv) < 2:
    print("usage: annotate-kotlin-errors.py <gradle-log-file>", file=sys.stderr)
    raise SystemExit(2)

root = Path.cwd().resolve()
pattern = re.compile(r"^e: file://(.+\.kts?):(\d+):(\d+) (.+)$")
seen = set()
with Path(sys.argv[1]).open(errors="replace") as log:
    for row in log:
        match = pattern.match(row)
        if not match:
            continue
        path, line, column, message = match.groups()
        try:
            relative = Path(path).resolve().relative_to(root).as_posix()
        except ValueError:
            continue
        error = (relative, line, column, message)
        if error in seen:
            continue
        seen.add(error)
        file_property = escape(relative).replace(":", "%3A").replace(",", "%2C")
        print(f"::error file={file_property},line={line},col={column}::{escape(message)}")
        if len(seen) == 10:
            break
