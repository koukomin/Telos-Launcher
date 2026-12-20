#!/usr/bin/env python3
"""
Static UI Contract Linter for Telos Launcher (:app:ui).

Enforces the unified UI, theme, and responsive architecture rules in AGENTS.md:
1. No raw ModalBottomSheet(...) outside TelosPopups.kt (must use TelosBottomSheet).
2. No raw AlertDialog(...) without an explicit containerColor (use TelosDialog or virtualAppPopup()).
3. No raw DropdownMenu(...) without an explicit containerColor outside TelosPopups.kt (use TelosDropdownMenu).
4. No LocalConfiguration.current.orientation layout checks (use BoxWithConstraints / LocalWindowInfo / AdaptiveLayoutPolicy).
5. No phantom back-button checks using `backStack.isNotEmpty()` in UI screens (use canShowTelosBackButton / rememberTelosNavigateBack).
"""

from __future__ import annotations

import pathlib
import re
import sys

ROOT_DIR = pathlib.Path(__file__).resolve().parents[2]
DEFAULT_UI_ROOT = ROOT_DIR / "app" / "ui" / "src" / "main" / "java"


# Keep offsets and line numbers stable for diagnostics and argument parsing.
_NON_CODE = re.compile(
    r'//[^\n]*|/\*.*?\*/|""".*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])*\'',
    re.DOTALL,
)


def _find_matching_paren(source: str, open_idx: int) -> int:
    depth = 0
    for i in range(open_idx, len(source)):
        if source[i] == "(":
            depth += 1
        elif source[i] == ")":
            depth -= 1
            if depth == 0:
                return i
    return -1


def _has_top_level_named_arg(args: str, name: str) -> bool:
    depth = 0
    i = 0
    n = len(args)
    while i < n:
        c = args[i]
        if c in "({[":
            depth += 1
        elif c in ")}]":
            depth -= 1
        elif depth == 0 and args.startswith(name, i):
            before_ok = i == 0 or not (args[i - 1].isalnum() or args[i - 1] == "_")
            after = i + len(name)
            while after < n and args[after] in " \t\n":
                after += 1
            if before_ok and after < n and args[after] == "=":
                return True
        i += 1
    return False


def _line_number(source: str, offset: int) -> int:
    return source.count("\n", 0, offset) + 1


def check_kotlin_source(path: pathlib.Path, source: str) -> list[str]:
    source = _NON_CODE.sub(lambda m: re.sub(r"[^\n]", " ", m.group()), source)
    violations: list[str] = []
    name = path.name
    is_popups = name == "TelosPopups.kt"

    # 1. Raw ModalBottomSheet outside TelosPopups.kt
    if not is_popups:
        for m in re.finditer(r"(?<!fun )(?<![A-Za-z0-9_])ModalBottomSheet\s*\(", source):
            line = _line_number(source, m.start())
            violations.append(
                f"{path}:{line}: raw ModalBottomSheet(...) forbidden; use TelosBottomSheet(...)"
            )

    # 2. Raw AlertDialog without containerColor
    if not is_popups:
        for m in re.finditer(r"(?<!fun )(?<![A-Za-z0-9_])AlertDialog\s*\(", source):
            open_idx = m.end() - 1
            close_idx = _find_matching_paren(source, open_idx)
            if close_idx == -1:
                continue
            args = source[open_idx + 1 : close_idx]
            if "=" in args and not _has_top_level_named_arg(args, "containerColor"):
                line = _line_number(source, m.start())
                violations.append(
                    f"{path}:{line}: AlertDialog(...) missing containerColor = virtualAppPopup(); prefer TelosDialog(...)"
                )

    # 3. Raw DropdownMenu without containerColor outside TelosPopups.kt
    if not is_popups:
        for m in re.finditer(r"(?<!fun )(?<![A-Za-z0-9_.])(?:androidx\.compose\.material3\.)?DropdownMenu\s*\(", source):
            open_idx = m.end() - 1
            close_idx = _find_matching_paren(source, open_idx)
            if close_idx == -1:
                continue
            args = source[open_idx + 1 : close_idx]
            if not _has_top_level_named_arg(args, "containerColor"):
                line = _line_number(source, m.start())
                violations.append(
                    f"{path}:{line}: DropdownMenu(...) missing containerColor; use TelosDropdownMenu(...)"
                )

    # 4. LocalConfiguration.current.orientation
    for m in re.finditer(r"LocalConfiguration\.current\.orientation\b", source):
        line = _line_number(source, m.start())
        violations.append(
            f"{path}:{line}: LocalConfiguration.current.orientation forbidden; use BoxWithConstraints / LocalWindowInfo / AdaptiveLayoutPolicy"
        )

    # 5. Phantom back arrow check via backStack.isNotEmpty() inside navigation/back expressions
    for m in re.finditer(r"\bif\s*\(\s*backStack\.isNotEmpty\(\)\s*\)", source):
        snippet = source[m.start() : m.start() + 300]
        if any(tok in snippet for tok in ("IconButton", "arrow_back", "navigate_back", "navigationIcon")):
            line = _line_number(source, m.start())
            violations.append(
                f"{path}:{line}: backStack.isNotEmpty() shows phantom back arrows on embedded launcher pages; use canShowTelosBackButton(...)"
            )

    return violations


def scan_directory(ui_root: pathlib.Path) -> list[str]:
    violations: list[str] = []
    if not ui_root.exists():
        return violations
    for kt_file in sorted(ui_root.rglob("*.kt")):
        violations.extend(check_kotlin_source(kt_file, kt_file.read_text(encoding="utf-8")))
    return violations


def main(argv: list[str] | None = None) -> int:
    args = argv if argv is not None else sys.argv[1:]
    if args:
        violations: list[str] = []
        for raw in args:
            p = pathlib.Path(raw)
            if not p.is_absolute():
                p = ROOT_DIR / p
            if p.is_dir():
                violations.extend(scan_directory(p))
            elif p.is_file() and p.suffix == ".kt":
                violations.extend(check_kotlin_source(p, p.read_text(encoding="utf-8")))
    else:
        violations = scan_directory(DEFAULT_UI_ROOT)

    if violations:
        print(f"❌ UI Contract Violations Found ({len(violations)}):")
        for v in violations[:50]:
            print(f"  - {v}")
        if len(violations) > 50:
            print(f"  ... and {len(violations) - 50} more.")
        return 1

    print("✅ UI Contract Audit Passed (0 popup, orientation, or phantom back-button violations).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
