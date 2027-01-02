#!/usr/bin/env python3
"""Telos theme-migration audit + ratchet gate (stdlib only, no Android SDK).

Counts hardcoded / neon styling in Kotlin sources per module/feature and
enforces a *ratchet*: existing debt is recorded in a baseline, but any NEW
hardcoded occurrence (new file, or a higher count in an existing file) fails.

Usage:
  # Report (Markdown + JSON + CSV into --out-dir, summary on stdout)
  python3 tools/validation/audit_hardcoded_theme.py --root . --out-dir reports

  # Create/refresh the baseline AFTER a migration batch lands (review the diff!)
  python3 tools/validation/audit_hardcoded_theme.py --root . \
      --write-baseline tools/validation/theme-audit-baseline.json

  # CI gate: fail on any increase vs the wired baseline (new hardcoded = red).
  # With no FILE argument, --check-baseline uses the baseline shipped next to
  # this script (theme-audit-baseline.json); the allowlist likewise defaults
  # to theme-audit-allowlist.json next to this script when present.
  python3 tools/validation/audit_hardcoded_theme.py --root . --check-baseline

  # CI gate on added lines only (needs a git checkout; --base defaults to HEAD~1)
  python3 tools/validation/audit_hardcoded_theme.py --root . \
      --check-added-lines --base origin/main

  # Strict: fail on ANY gated occurrence outside the allowlist (end-state goal)
  python3 tools/validation/audit_hardcoded_theme.py --root . --strict

Exit codes: 0 ok, 1 gate violation, 2 usage/io error.

Categories
  GATED (ratchet/strict): hex_color, argb_int, neon_ref, cyber_chrome,
                          named_color, hardcoded_shape, hardcoded_font_size,
                          raw_scaffold (raw Material Scaffold( instead of
                            TelosAppScaffold/PreferenceScreen),
                          raw_material_theme (MaterialTheme(/MaterialExpressiveTheme(
                            outside the theme host; use TelosAppTheme),
                          window_flag_scatter (FLAG_SHOW_WALLPAPER, translucent
                            flags, setBackgroundDrawable, enableEdgeToEdge,
                            decor-fits / bar-appearance / bar-colour pokes
                            outside enableTelosWindow/LauncherTheme),
                          neon_default_param (accent: Color = TelosCyber.Neon*
                            typed defaults baking neon into callers),
                          dot_matrix (TelosDotMatrixText/DotMatrix outside the
                            LegacyNeon-gated scaffold subtitle),
                          xml_hex_color (#RRGGBB literals in res/*.xml layouts,
                            drawables and themes; values/colors*.xml token
                            definitions are allowlisted)
  INFO only (legitimate in layout code, tracked for adoption trends):
                          dp_literal, sp_literal, alpha_copy, brush_gradient,
                          theme_color_scheme, theme_shapes, theme_typography,
                          ui_spacing

Allowlist: theme-audit-allowlist.json next to this script (or --allowlist)
with path globs + categories + a mandatory human reason. Allowlisted
occurrences are still COUNTED and shown separately; they just do not fail
the gate. Theme-definition files are allowlisted by default (tokens must be
defined *somewhere*).
"""
from __future__ import annotations

import argparse
import csv
import fnmatch
import json
import re
import subprocess
import sys
from collections import Counter, defaultdict
from pathlib import Path

# ---------------------------------------------------------------- patterns
# Order matters only for readability; each pattern is counted independently,
# so one line can contribute to several categories (e.g. a neon hex literal
# assigned to `neonCyan` counts as hex_color; its uses count as neon_ref).
PATTERNS: dict[str, re.Pattern] = {
    # Color(0xFF00F0FF), Color(0xFF_00F0FF), also fully-qualified / spaced.
    "hex_color": re.compile(r"\bColor\s*\(\s*0[xX][0-9A-Fa-f_]+\s*\)"),
    # Raw ARGB ints used as colors: 0xFFB3261E.toInt() / .toInt() colour args.
    "argb_int": re.compile(r"\b0[xX][0-9A-Fa-f]{6,8}\s*\.\s*toInt\s*\(\s*\)"),
    # TelosCyber.Neon*, bare identifiers containing Neon/neon (neonCyan,
    # CyanNeon, NeonStops, ...). Word-boundary-ish to avoid matching prose
    # inside strings as much as a regex reasonably can.
    "neon_ref": re.compile(r"\b[A-Za-z_]*[Nn]eon[A-Za-z_]*\b"),
    # Cyber chrome entry points that bake in the neon look even when the
    # caller passes no colour (defaults are NeonCyan).
    "cyber_chrome": re.compile(
        r"\b(?:TelosCyber[A-Za-z]*|telosTechCard|telosTechSurface|CyberGauges?|"
        r"TelosCyberIcon|TelosRadialGauge|TelosCommandHud|TelosTechBorder)\b"
    ),
    # Color.White / Black / Red / ... (Transparent excluded: it is a
    # legitimate "no colour" value, tracked separately below).
    "named_color": re.compile(
        r"\bColor\.(?:White|Black|Red|Green|Blue|Yellow|Cyan|Magenta|Gray|"
        r"LightGray|DarkGray|DarkGrey|LightGrey)\b"
    ),
    "color_transparent": re.compile(r"\bColor\.Transparent\b"),
    # RoundedCornerShape(18.dp) / CutCornerShape(12.dp) instead of
    # MaterialTheme.shapes.* or UiRadius.*.
    "hardcoded_shape": re.compile(
        r"\b(?:RoundedCornerShape|CutCornerShape)\s*\(\s*[0-9]"
    ),
    "hardcoded_font_size": re.compile(r"\bfontSize\s*=\s*[0-9]"),
    # Raw Material Scaffold( instead of TelosAppScaffold / PreferenceScreen.
    # \b keeps TelosAppScaffold( from matching.
    "raw_scaffold": re.compile(r"\bScaffold\s*(?:\(|\{)"),
    # Scoped MaterialTheme( / MaterialExpressiveTheme( outside the canonical
    # host (TelosAppTheme -> LauncherTheme). MaterialTheme.colorScheme etc.
    # do not match (no paren directly after the name).
    "raw_material_theme": re.compile(
        r"\b(?:MaterialTheme|MaterialExpressiveTheme)\s*(?:\(|\{)"),
    # Window setup scattered in hosts instead of enableTelosWindow(surface) /
    # LauncherTheme's status-bar policy.
    "window_flag_scatter": re.compile(
        r"\b(?:FLAG_SHOW_WALLPAPER|FLAG_TRANSLUCENT_STATUS|"
        r"FLAG_TRANSLUCENT_NAVIGATION|setBackgroundDrawable|enableEdgeToEdge|"
        r"setDecorFitsSystemWindows|isAppearanceLightStatusBars|"
        r"isAppearanceLightNavigationBars|isStatusBarContrastEnforced|"
        r"isNavigationBarContrastEnforced|statusBarColor|navigationBarColor)\b"),
    # Neon baked into a typed parameter/property default:
    # `accent: Color = TelosCyber.NeonCyan`. Callers that pass nothing get
    # neon in every style; defaults must resolve from
    # LocalTelosTheme/MaterialTheme instead. (Named-argument call sites like
    # `tint = NeonCyan` are neon_ref, not defaults, and do not match.)
    "neon_default_param": re.compile(
        r":\s*[A-Za-z0-9_.<>? ]+?=\s*(?:TelosCyber\.)?Neon[A-Za-z]*\b"),
    # Dot-matrix type is a LegacyNeon signature; outside the style-gated
    # scaffold subtitle it leaks the neon look into Calm/Monochrome/Liquid.
    "dot_matrix": re.compile(r"\b[A-Za-z]*DotMatrix[A-Za-z]*\b"),
    # ---- informational / adoption metrics ----
    "dp_literal": re.compile(r"\b[0-9]+(?:\.[0-9]+)?\.dp\b"),
    "sp_literal": re.compile(r"\b[0-9]+(?:\.[0-9]+)?\.sp\b"),
    "alpha_copy": re.compile(r"\.copy\s*\(\s*alpha\s*="),
    "brush_gradient": re.compile(r"\bBrush\.[A-Za-z]*Gradient\b"),
    "theme_color_scheme": re.compile(r"\bMaterialTheme\.colorScheme\b"),
    "theme_shapes": re.compile(r"\bMaterialTheme\.shapes\b"),
    "theme_typography": re.compile(r"\bMaterialTheme\.typography\b"),
    "ui_spacing": re.compile(r"\bUi(?:Spacing|Radius|Motion)\."),
    # ---- component-unification adoption metrics (informational until the
    # migration batches land; then promote to GATED with a fresh baseline) ----
    # Raw Material search/text fields outside the canonical TelosSearchBar.
    "raw_search_field": re.compile(
        r"\b(?:DockedSearchBar|SearchBarDefaults\.InputField)\s*\("),
    "raw_text_field": re.compile(r"\b(?:OutlinedTextField|TextField)\s*\("),
    "raw_card": re.compile(r"\b(?:ElevatedCard|OutlinedCard|Card)\s*(?:\(|\{)"),
    "raw_chip": re.compile(
        r"\b(?:FilterChip|AssistChip|InputChip|SuggestionChip)\s*\("),
    "raw_alert_dialog": re.compile(r"\bAlertDialog\s*\("),
    "raw_top_app_bar": re.compile(
        r"\b(?:CenterAlignedTopAppBar|MediumTopAppBar|LargeTopAppBar|TopAppBar)\s*\("),
    "raw_tab_segmented": re.compile(
        r"\b(?:TabRow|PrimaryTabRow|SecondaryTabRow|SingleChoiceSegmentedButtonRow|SegmentedButton)\s*\("),
    "raw_switch_slider": re.compile(r"\b(?:Switch|Slider|Checkbox)\s*\("),
    "raw_progress": re.compile(
        r"\b(?:CircularProgressIndicator|LinearProgressIndicator)\s*\("),
    "canonical_search": re.compile(r"\bTelosSearchBar\s*\("),
    "canonical_dialog_sheet": re.compile(r"\b(?:TelosDialog|TelosBottomSheet)\s*\("),
}

# Hex literals in Android resources: android:background="#FF000000",
# fillColor="#00F0FF", windowBackground items, ... Counted only in res/*.xml.
XML_HEX_COLOR = re.compile(r"#[0-9A-Fa-f]{3,8}\b")

GATED = ["hex_color", "argb_int", "neon_ref", "cyber_chrome",
         "named_color", "hardcoded_shape", "hardcoded_font_size",
         "raw_scaffold", "raw_material_theme", "window_flag_scatter",
         "neon_default_param", "dot_matrix", "xml_hex_color"]

# Files where literal colours ARE the product (token definitions, user-facing
# palettes). Still counted; never gated. Keep this list short and justified.
DEFAULT_ALLOWLIST = [
    {"glob": "*/ui/theme/**", "categories": ["*"],
     "reason": "Theme/token definitions: literals belong here, nowhere else."},
    {"glob": "*/component/TelosCyber.kt", "categories": ["*"],
     "reason": "Current neon palette definition; becomes one selectable theme."},
    {"glob": "*/component/TelosSurfaceTokens.kt", "categories": ["*"],
     "reason": "Surface token definitions."},
    {"glob": "*/component/TelosTechBorder.kt", "categories": ["*"],
     "reason": "Border effect definition (NeonStops); theme-driven in migration."},
    {"glob": "data/themes/**", "categories": ["*"],
     "reason": "User theme data / built-in theme definitions."},
    {"glob": "*/component/scaffold/TelosAppScaffold.kt",
     "categories": ["raw_scaffold", "dot_matrix"],
     "reason": "Canonical scaffold: owns the one raw Scaffold; its dot-matrix "
               "subtitle is LegacyNeon-gated."},
    {"glob": "*/component/VirtualAppBlur.kt",
     "categories": ["raw_material_theme"],
     "reason": "VirtualAppTheme re-provides the derived (alpha-cleared) "
               "scheme from the host theme; not a new theme root."},
    {"glob": "**/res/values*/colors*.xml", "categories": ["xml_hex_color"],
     "reason": "Colour token definitions: literals belong here, layouts and "
               "drawables must reference @color/... instead."},
    {"glob": "**/src/test/**", "categories": ["*"], "reason": "Tests."},
    {"glob": "**/src/androidTest/**", "categories": ["*"], "reason": "Tests."},
    {"glob": "baselineprofile/**", "categories": ["*"], "reason": "Baseline profile."},
]

SKIP_DIRS = {".git", "build", ".gradle", ".idea", "node_modules", "__pycache__"}


def feature_of(rel: str) -> str:
    """Map a repo-relative path to a module/feature bucket."""
    parts = rel.split("/")
    if parts[0] == "feature" and len(parts) > 1:
        return f"feature/{parts[1]}"
    if parts[:2] == ["app", "ui"]:
        # Bucket legacy monolith by UI sub-package: app/ui/<subpackage>
        marker = "de/mm20/launcher2/ui/"
        if marker in rel:
            sub = rel.split(marker, 1)[1].split("/")[0]
            return f"app/ui/{sub}" if sub.endswith(".kt") is False else "app/ui/(root)"
        return "app/ui"
    if parts[0] in ("app", "core", "data", "services", "libs", "plugins") and len(parts) > 1:
        return f"{parts[0]}/{parts[1]}"
    return parts[0]


def load_allowlist(path: Path | None) -> list[dict]:
    rules = list(DEFAULT_ALLOWLIST)
    if path and path.exists():
        extra = json.loads(path.read_text(encoding="utf-8"))
        for rule in extra:
            if not rule.get("reason"):
                sys.exit(f"allowlist rule without reason: {rule}")
            rules.append(rule)
    return rules


def is_allowlisted(rel: str, category: str, rules: list[dict]) -> bool:
    for rule in rules:
        cats = rule.get("categories", ["*"])
        if ("*" in cats or category in cats) and fnmatch.fnmatch(rel, rule["glob"]):
            return True
    return False


def strip_comments_and_strings(line: str) -> str:
    """Best-effort: drop // comments and simple string literals so prose like
    \"neon\" in a label does not count. Block comments are handled by caller."""
    line = re.sub(r'"(?:\\.|[^"\\])*"', '""', line)
    if "//" in line:
        line = line.split("//", 1)[0]
    return line


def scan(root: Path, rules: list[dict]) -> dict:
    per_file: dict[str, Counter] = {}
    hex_values: Counter = Counter()
    sources = sorted(root.rglob("*.kt")) + sorted(
        p for p in root.rglob("*.xml") if "/res/" in p.as_posix())
    for path in sources:
        rel = path.relative_to(root).as_posix()
        if any(part in SKIP_DIRS for part in path.parts):
            continue
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue
        counts: Counter = Counter()
        if path.suffix == ".xml":
            # Resource hex literals live inside attribute strings, so the
            # Kotlin string/comment stripping must not run here.
            text = re.sub(r"<!--.*?-->", "", text, flags=re.S)
            n = len(XML_HEX_COLOR.findall(text))
            if n:
                counts["xml_hex_color"] += n
            if counts:
                per_file[rel] = counts
            continue
        # Remove block comments (non-nested approximation is fine for audit).
        text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
        for raw in text.splitlines():
            line = strip_comments_and_strings(raw)
            if not line.strip():
                continue
            for name, pat in PATTERNS.items():
                n = len(pat.findall(line))
                if n:
                    counts[name] += n
            for m in re.finditer(r"Color\s*\(\s*(0[xX][0-9A-Fa-f_]+)\s*\)", line):
                hex_values[m.group(1).upper().replace("_", "")] += 1
        if counts:
            per_file[rel] = counts
    return {"per_file": per_file, "hex_values": hex_values}


def summarise(scan_result: dict, rules: list[dict]) -> dict:
    per_file = scan_result["per_file"]
    totals, gated_totals, allowlisted_totals = Counter(), Counter(), Counter()
    by_feature: dict[str, Counter] = defaultdict(Counter)
    files_by_feature: dict[str, set] = defaultdict(set)
    gated_files: set[str] = set()
    for rel, counts in per_file.items():
        feat = feature_of(rel)
        for cat, n in counts.items():
            totals[cat] += n
            by_feature[feat][cat] += n
            files_by_feature[feat].add(rel)
            if cat in GATED:
                if is_allowlisted(rel, cat, rules):
                    allowlisted_totals[cat] += n
                else:
                    gated_totals[cat] += n
                    gated_files.add(rel)
    return {
        "totals": totals, "gated": gated_totals, "allowlisted": allowlisted_totals,
        "by_feature": by_feature, "files_by_feature": files_by_feature,
        "gated_files": gated_files, "hex_values": scan_result["hex_values"],
        "per_file": per_file,
    }


def baseline_dict(per_file: dict[str, Counter], rules: list[dict]) -> dict:
    """Per-file gated counts outside the allowlist = the ratchet ceiling."""
    out = {}
    for rel in sorted(per_file):
        cats = {c: per_file[rel][c] for c in GATED
                if per_file[rel].get(c) and not is_allowlisted(rel, c, rules)}
        if cats:
            out[rel] = cats
    return {"version": 2, "gated_categories": GATED, "files": out}


def check_baseline(per_file, rules, baseline_path: Path) -> list[str]:
    base = json.loads(baseline_path.read_text(encoding="utf-8"))["files"]
    current = baseline_dict(per_file, rules)["files"]
    violations = []
    for rel in sorted(current):
        for cat, n in sorted(current[rel].items()):
            allowed = base.get(rel, {}).get(cat, 0)
            if n > allowed:
                violations.append(
                    f"{rel}: {cat} {allowed} -> {n} (+{n - allowed}) "
                    f"[new hardcoded; use theme tokens or justify in allowlist.json]"
                )
    return violations


def check_added_lines(root: Path, base_ref: str, rules: list[dict]) -> list[str]:
    diff = subprocess.run(
        ["git", "-C", str(root), "diff", "--unified=0", f"{base_ref}...HEAD",
         "--", "*.kt", "*.xml"],
        capture_output=True, text=True)
    if diff.returncode != 0:
        sys.exit(f"git diff failed (is --root a git checkout?): {diff.stderr.strip()}")
    violations, current_file = [], None
    for line in diff.stdout.splitlines():
        if line.startswith("+++ b/"):
            current_file = line[6:]
        elif line.startswith("+") and not line.startswith("+++") and current_file:
            if current_file.endswith(".xml"):
                if "/res/" in current_file and XML_HEX_COLOR.search(line[1:]) \
                        and not is_allowlisted(current_file, "xml_hex_color", rules):
                    violations.append(
                        f"{current_file}: added xml_hex_color: {line[1:].strip()[:120]}")
                continue
            code = strip_comments_and_strings(line[1:])
            for cat in GATED:
                if cat == "xml_hex_color":
                    continue
                if PATTERNS[cat].search(code) and not is_allowlisted(current_file, cat, rules):
                    violations.append(f"{current_file}: added {cat}: {line[1:].strip()[:120]}")
    return violations


def write_reports(summary: dict, out_dir: Path, root: Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    by_feature, totals = summary["by_feature"], summary["totals"]
    cols = ["hex_color", "neon_ref", "cyber_chrome", "named_color",
            "hardcoded_shape", "hardcoded_font_size", "raw_scaffold",
            "raw_material_theme", "window_flag_scatter", "neon_default_param",
            "dot_matrix", "xml_hex_color", "theme_color_scheme",
            "theme_shapes", "dp_literal"]
    rows = []
    for feat in sorted(by_feature, key=lambda f: -sum(by_feature[f][c] for c in GATED)):
        c = by_feature[feat]
        rows.append([feat, len(summary["files_by_feature"][feat])]
                    + [c[col] for col in cols]
                    + [sum(c[g] for g in GATED)])
    header = ["feature", "files_with_hits"] + cols + ["gated_total_raw"]

    with (out_dir / "per-feature.csv").open("w", newline="", encoding="utf-8") as fh:
        w = csv.writer(fh)
        w.writerow(header)
        w.writerows(rows)

    payload = {
        "root": str(root),
        "totals_raw": dict(totals),
        "gated_outside_allowlist": dict(summary["gated"]),
        "allowlisted": dict(summary["allowlisted"]),
        "gated_files_outside_allowlist": len(summary["gated_files"]),
        "per_feature": {f: dict(by_feature[f]) for f in sorted(by_feature)},
        "top_hex_values": summary["hex_values"].most_common(40),
        "unique_hex_values": len(summary["hex_values"]),
        "top_files_gated": sorted(
            ((rel, sum(n for c, n in counts.items() if c in GATED))
             for rel, counts in summary["per_file"].items()),
            key=lambda x: -x[1])[:40],
    }
    (out_dir / "audit.json").write_text(json.dumps(payload, indent=2), encoding="utf-8")

    md = ["# Telos hardcoded/neon audit", "",
          f"Root: `{root}`  ", "Raw counts include allowlisted token-definition files; "
          "see `audit.json` for the gated (outside-allowlist) split.", "",
          "## Totals (raw)", "", "| category | count |", "|---|---:|"]
    md += [f"| {c} | {totals[c]} |" for c in PATTERNS if totals[c]]
    md += ["", "## Gated outside allowlist", "", "| category | count |", "|---|---:|"]
    md += [f"| {c} | {summary['gated'][c]} |" for c in GATED]
    md += [f"\nFiles with gated hits outside allowlist: "
           f"**{len(summary['gated_files'])}**",
           f"Unique hex colour values: **{len(summary['hex_values'])}**",
           "", "## Per feature (raw, sorted by gated total)", "",
           "| " + " | ".join(header) + " |",
           "|" + "---|" * len(header)]
    md += ["| " + " | ".join(str(x) for x in r) + " |" for r in rows]
    md += ["", "## Top hex values", "", "| value | count |", "|---|---:|"]
    md += [f"| `{v}` | {n} |" for v, n in summary["hex_values"].most_common(25)]
    md += ["", "## Top files (gated raw)", "", "| file | gated |", "|---|---:|"]
    md += [f"| `{rel}` | {n} |" for rel, n in payload["top_files_gated"][:25]]
    (out_dir / "audit.md").write_text("\n".join(md) + "\n", encoding="utf-8")


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--root", default=".", help="repo root to scan")
    ap.add_argument("--out-dir", help="write audit.md/.json + per-feature.csv here")
    ap.add_argument("--allowlist",
                    help="extra allowlist JSON (default: theme-audit-allowlist.json "
                         "next to this script, when present)")
    ap.add_argument("--write-baseline", metavar="FILE")
    ap.add_argument("--check-baseline", metavar="FILE", nargs="?", const="",
                    help="ratchet gate vs FILE (default: theme-audit-baseline.json "
                         "next to this script)")
    ap.add_argument("--check-added-lines", action="store_true")
    ap.add_argument("--base", default="HEAD~1", help="base ref for --check-added-lines")
    ap.add_argument("--strict", action="store_true",
                    help="fail on any gated hit outside allowlist")
    args = ap.parse_args()

    root = Path(args.root).resolve()
    if not root.is_dir():
        print(f"error: --root {root} is not a directory", file=sys.stderr)
        return 2
    script_dir = Path(__file__).resolve().parent
    allowlist_path = Path(args.allowlist) if args.allowlist else (
        script_dir / "theme-audit-allowlist.json")
    rules = load_allowlist(allowlist_path if allowlist_path.exists() else None)
    result = scan(root, rules)
    summary = summarise(result, rules)

    print(f"scanned root: {root}")
    for cat in list(PATTERNS) + ["xml_hex_color"]:
        if summary["totals"][cat]:
            print(f"  {cat:22s} raw={summary['totals'][cat]:6d}"
                  + (f"  gated={summary['gated'][cat]:6d}  allowlisted={summary['allowlisted'][cat]}"
                     if cat in GATED else ""))
    print(f"  files with gated hits outside allowlist: {len(summary['gated_files'])}")
    print(f"  unique hex values: {len(summary['hex_values'])}")

    if args.out_dir:
        write_reports(summary, Path(args.out_dir), root)
        print(f"reports written to {args.out_dir}/ (audit.md, audit.json, per-feature.csv)")

    if args.write_baseline:
        Path(args.write_baseline).write_text(
            json.dumps(baseline_dict(result["per_file"], rules), indent=2) + "\n",
            encoding="utf-8")
        print(f"baseline written: {args.write_baseline} "
              f"({len(baseline_dict(result['per_file'], rules)['files'])} files)")

    violations: list[str] = []
    if args.check_baseline is not None:
        baseline_path = Path(args.check_baseline) if args.check_baseline else (
            script_dir / "theme-audit-baseline.json")
        if not baseline_path.exists():
            print(f"error: baseline {baseline_path} does not exist; create it with "
                  f"--write-baseline after reviewing the counts", file=sys.stderr)
            return 2
        violations += check_baseline(result["per_file"], rules, baseline_path)
    if args.check_added_lines:
        violations += check_added_lines(root, args.base, rules)
    if args.strict:
        for rel in sorted(summary["gated_files"]):
            cats = {c: result["per_file"][rel][c] for c in GATED
                    if result["per_file"][rel].get(c)
                    and not is_allowlisted(rel, c, rules)}
            violations.append(f"{rel}: {cats}")
    if violations:
        print(f"\nFAIL: {len(violations)} new-hardcoded violation(s):", file=sys.stderr)
        for v in violations[:100]:
            print(f"  {v}", file=sys.stderr)
        if len(violations) > 100:
            print(f"  ... and {len(violations) - 100} more", file=sys.stderr)
        return 1
    if args.check_baseline is not None or args.check_added_lines or args.strict:
        print("gate: OK (no new hardcoded)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
