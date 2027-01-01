# Telos Launcher — Validation & Security Tools

This directory contains automated validation tools, security release gates, and CI health scripts.

## Key Scripts

- `check_github_security_gate.py`: Queries open Code Scanning, Secret Scanning, and Dependabot alerts for `koukomin/Telos-Launcher`. Supports `--advisory` and `--require-full-access` modes.
  - Usage: `python3 tools/validation/check_github_security_gate.py [--repo owner/repo] [--advisory] [--require-full-access]`
- `ai-audit.py`: Pre-push AI audit runner executing diff safety checks, file size checks, Koin DI graph audits, GitHub Health, Security Release Gate, and core unit tests.
  - Usage: `python3 tools/validation/ai-audit.py [--strict-security]` or via `python3 tools/ai-cli.py audit --strict-security`
- `check-koin-graph.py`: Validates Koin dependency injection module definitions.
- `check-diff-safety.py`: Scans git diff for anti-patterns or hardcoded secrets.
- `security-dependencies.init.gradle`: Enforces transitive security dependency resolution rules.

- `affected-unit-tests.py`: Prints the unit-test Gradle tasks for modules touched by a git
  diff (flavor-aware: `testDefaultDebugUnitTest` for compose-convention modules,
  `testDebugUnitTest` for flavorless libraries, `test` for JVM modules).
  - Usage: `python3 tools/validation/affected-unit-tests.py <base-ref> [head-ref]`
- `check-api-dependencies.py`: Reports `api(...)` declarations; `--strict` fails on uses
  not in `api-dependencies-allowlist.txt`. Stale allowlist entries are reported.
- `check-layering.py`: Checks module-group layering rules (core/data/services/libs/feature
  must not depend on `app`, etc.); `--strict` fails on violations not in
  `layering-allowlist.txt`. Stale allowlist entries are reported.
- `check-file-sizes.py`: Reports changed (including untracked) Kotlin files over 500 lines.
- `annotate-kotlin-errors.py`: Turns Kotlin compiler errors in a Gradle log into GitHub
  `::error` annotations.
- `check-github-health.py`: Summarizes the current branch's latest CI failures via `gh`.
- `audit_hardcoded_theme.py`: Theme-uniformity audit + ratchet gate. Counts hardcoded/neon styling and host-chrome scatter (`raw_scaffold`, `raw_material_theme`, `window_flag_scatter`, `neon_default_param`, `dot_matrix`, `xml_hex_color`, plus the colour/shape/font categories) per file. Existing debt is recorded in `theme-audit-baseline.json`; permanent exceptions live in `theme-audit-allowlist.json` (path glob + categories + mandatory reason).
  - Gate (fails on any increase vs the wired baseline): `python3 tools/validation/audit_hardcoded_theme.py --root . --check-baseline`
  - Refresh the baseline only after a migration batch lands, and review the diff: `python3 tools/validation/audit_hardcoded_theme.py --root . --write-baseline tools/validation/theme-audit-baseline.json`
  - Tests: `python3 tools/validation/test_audit_hardcoded_theme.py`
