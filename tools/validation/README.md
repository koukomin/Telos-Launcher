# Telos Launcher — Validation & Security Tools

This directory contains automated validation tools, security release gates, and CI health scripts.

## Key Scripts

- `check_github_security_gate.py`: Queries open Code Scanning, Secret Scanning, and Dependabot alerts for `koukomin/Telos-Launcher`. Exits with code `1` if any open security alerts exist.
  - Usage: `python3 tools/validation/check_github_security_gate.py [--repo owner/repo]`
- `ai-audit.py`: Pre-push AI audit runner executing diff safety checks, file size checks, and core unit tests.
- `check-koin-graph.py`: Validates Koin dependency injection module definitions.
- `check-diff-safety.py`: Scans git diff for anti-patterns or hardcoded secrets.
- `security-dependencies.init.gradle`: Enforces transitive security dependency resolution rules.
