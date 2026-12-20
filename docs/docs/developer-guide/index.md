---
sidebar_position: 0
---

# Developer Guide

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:082c2279432b14f24e216a4fbb927f22dc1ec6c5a21b16469feff024c5d0990d -->

Start with the [build setup](./setup.md) to clone Telos Launcher, configure Android Studio and build a debug APK. The rest of this guide covers the project structure, integrations and plugin APIs.

<!-- /coderabbit-ai-generated:v1 -->

New Telos virtual apps include a [Rondo icon](./rondo-icons.md) in the same change. The visual templates are in [ICON_DESIGN.md](/ICON_DESIGN.md).

Agents fetch open [Dependabot alerts](./dependabot.md) and apply patched versions in CRITICAL → HIGH order without waiting for a separate request.

Telos is **100% AI-Agent-Native**. Run `python3 tools/ai-cli.py audit` before pushing, `python3 tools/ai-cli.py upstream` for third-party releases, or `python3 tools/ai-cli.py locate <feature>` to find domain files.

