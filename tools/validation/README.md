# Telos Launcher — Validation & Security Tools

This directory contains automated validation tools, security release gates, and CI health scripts.

## Key Scripts

- `check_github_security_gate.py`: Queries open Code Scanning, Secret Scanning, and Dependabot alerts for `koukomin/Telos-Launcher`. Supports `--advisory` and `--require-full-access` modes.
  - Usage: `python3 tools/validation/check_github_security_gate.py [--repo owner/repo] [--advisory] [--require-full-access]`
<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:f608654ce872d6ee00392b3dab9fcc90a13be3b1c121cfe8ba22bf32134cb1a9 -->

- `ai-audit.py`: Checks diff safety, file sizes, Koin wiring, GitHub health, security and release metadata. The pre-push hook selects Gradle checks from the files changed across all pushed branches. Manual runs use local changes. If no module rule matches, it runs `:core:base:test`.

<!-- /coderabbit-ai-generated:v1 -->
  - Usage: `python3 tools/validation/ai-audit.py [--strict-security]` or via `python3 tools/ai-cli.py audit --strict-security`
- `check-koin-graph.py`: Validates Koin dependency injection module definitions.
- `check-diff-safety.py`: Scans git diff for anti-patterns or hardcoded secrets.
- `security-dependencies.init.gradle`: Enforces transitive security dependency resolution rules.
