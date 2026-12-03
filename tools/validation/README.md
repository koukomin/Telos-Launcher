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
