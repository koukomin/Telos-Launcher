---
sidebar_position: 0
---

# Developer Guide

Build Telos from source, fix bugs, develop features, or explore its architecture. Start with [Setup](./setup) and [Release procedure](./releases). Telos is a fork of Kvaesitso and retains its source namespace and plugin compatibility.

New Telos virtual apps include a [Rondo icon](./rondo-icons.md) in the same change. The visual templates are in [ICON_DESIGN.md](/ICON_DESIGN.md).

Agents fetch open [Dependabot alerts](./dependabot.md) and apply patched versions in CRITICAL → HIGH order without waiting for a separate request.

Telos is **100% AI-Agent-Native**. Run `python3 tools/ai-cli.py audit` before pushing, `python3 tools/ai-cli.py upstream` for third-party releases, or `python3 tools/ai-cli.py locate <feature>` to find domain files.


## Camera RAW HDR

CameraScreen gates RAW HDR on manual exposure, a supported Bayer sensor, burst capability and a bounded image size. CameraRawCapture requests four images with one JPEG at normal exposure. A timestamp map pairs each RAW image with its capture result. The reader permits all four images to arrive before metadata. RawFusion scales by measured sensitivity and exposure, aligns in even-pixel steps, rejects clipping and motion, and writes a linear DNG referenced to the shortest exposure. On Android 10 and newer the two MediaStore rows remain pending until both writes finish.

CameraImageSizing ranks JPEGs within 1% of the sensor aspect ratio first under 12.6 MP. For quarter-turn orientations, the renderer retains EXIF rotation only if the decoded pixels still follow the source axes. The base and companion HDR frames share the same 3.2 MP decoding budget.

RawRenderWorker serializes optional JPEG derivatives with WorkManager. It checks for its own published work ID before retrying. It uses the platform DNG decoder, a bounded output size and the N17 display LUT. The originals remain independent of work scheduling and decode support. Test against a physical device before drawing conclusions about color, latency or sensor noise.
