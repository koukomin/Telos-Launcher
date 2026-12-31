#!/usr/bin/env python3
"""Require the relocated media instrumentation regressions to execute."""
from pathlib import Path
import xml.etree.ElementTree as ET

EXPECTED = {
    "media-hub": {"de.mm20.launcher2.ui.media.hub.MediaChromeTest": 3},
    "media-video": {
        "de.mm20.launcher2.ui.media.video.VideoTransportControlsTest": 1,
        "de.mm20.launcher2.ui.media.stremio.StremioLibraryIsolationTest": 5,
    },
    "media-photos": {
        "de.mm20.launcher2.ui.media.photos.PhotoSharingDeviceTest": 1,
        "de.mm20.launcher2.ui.media.photos.PhotoEditorCropTest": 1,
        "de.mm20.launcher2.ui.media.photos.PhotoViewerSessionTest": 1,
    },
}

for module, expected in EXPECTED.items():
    root = Path("feature") / module / "build/outputs/androidTest-results"
    cases = [
        case
        for path in root.rglob("TEST-*.xml")
        for case in ET.parse(path).getroot().iter("testcase")
    ]
    for name, count in expected.items():
        selected = [case for case in cases if case.get("classname") == name]
        if len(selected) != count or any(
            case.find(tag) is not None
            for case in selected
            for tag in ("failure", "error", "skipped")
        ):
            raise SystemExit(f"{module}: {name}: expected {count} successful tests without skips")
        print(f"{module}: {name}: {count} passed")
