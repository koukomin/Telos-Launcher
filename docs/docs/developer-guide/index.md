---
sidebar_position: 0
---

# Developer Guide

Start with the [build environment setup](./setup.md) to clone Telos, configure Android Studio and build a debug APK.

New Telos virtual apps include a [Rondo icon](./rondo-icons.md) in the same change. The visual templates are in [ICON_DESIGN.md](/ICON_DESIGN.md).

Agents fetch open [Dependabot alerts](./dependabot.md) and apply patched versions in CRITICAL → HIGH order without waiting for a separate request.

Telos is **100% AI-Agent-Native**. Run `python3 tools/ai-cli.py audit` before pushing, `python3 tools/ai-cli.py upstream` for third-party releases, or `python3 tools/ai-cli.py locate <feature>` to find domain files.

