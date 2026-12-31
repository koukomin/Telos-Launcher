#!/usr/bin/env python3
"""Require the core accessibility and authorization regressions to execute without skips."""

from pathlib import Path
import xml.etree.ElementTree as ET

def result_cases(module):
    files = (Path(module) / "build/outputs/androidTest-results").rglob("TEST-*.xml")
    return [case for path in files for case in ET.parse(path).getroot().iter("testcase")]

OWNERS = {
    "de.mm20.launcher2.ui.sync.SyncUiTest": "feature/sync",
    "de.mm20.launcher2.ui.notes.NotesSyncStatusTest": "feature/notes",
    "de.mm20.launcher2.ui.files.ListDensityTest": "feature/files",
    "de.mm20.launcher2.ui.files.FileErrorPageTest": "feature/files",
    "de.mm20.launcher2.ui.store.StoreDensityHudTest": "feature/store",
    "de.mm20.launcher2.ui.system.ShizukuAuthorizationButtonTest": "feature/system",
}
cases = result_cases("app/ui")
expected = {
    "de.mm20.launcher2.ui.performance.DrawerBaselineStoreTest": 1,
    "de.mm20.launcher2.ui.performance.DrawerFrameMonitorTest": 1,
    "de.mm20.launcher2.ui.launcher.search.DrawerAlphabetBarTest": 2,
    "de.mm20.launcher2.ui.launcher.search.common.grid.GridResultsIdentityTest": 2,
    "de.mm20.launcher2.ui.launcher.search.DrawerAdaptiveContentTest": 2,
    "de.mm20.launcher2.ui.sync.SyncUiTest": 9,
    "de.mm20.launcher2.ui.component.AdaptiveTelosIconTest": 1,
    "de.mm20.launcher2.ui.component.SearchEmptyStateTest": 1,
    "de.mm20.launcher2.ui.component.HudDiscoveryTest": 3,
    "de.mm20.launcher2.ui.ermis.ErmisComposeSubmissionTest": 4,
    "de.mm20.launcher2.ui.notes.NotesSyncStatusTest": 1,
    "de.mm20.launcher2.ui.voice.VoicePermissionGuideTest": 1,
    "de.mm20.launcher2.ui.files.ListDensityTest": 2,
    "de.mm20.launcher2.ui.store.StoreDensityHudTest": 1,
    "de.mm20.launcher2.ui.files.FileErrorPageTest": 1,
    "de.mm20.launcher2.ui.component.TelosCommandHudAdaptiveTest": 2,
    "de.mm20.launcher2.ui.freeze.IslandIntentContractTest": 3,
    "de.mm20.launcher2.ui.system.ShizukuAuthorizationButtonTest": 1,
}
for name, count in expected.items():
    selected = [case for case in result_cases(OWNERS.get(name, "app/ui")) if case.get("classname") == name]
    if len(selected) != count or any(
        case.find(tag) is not None for case in selected for tag in ("failure", "error", "skipped")
    ):
        raise SystemExit(f"{name}: expected {count} successful tests without skips")
    print(f"{name}: {count} passed")

for name in (
    "navigationLabelsGrowAndSelectedStateIsExposed",
    "dialpadDigitsAndLettersGrowWithSystemFontScale",
    "ermisSearchAndAccountActionFitCompactLargeText",
):
    selected = [
        case for case in cases
        if case.get("classname") == "de.mm20.launcher2.ui.layout.PreferenceAdaptiveTest"
        and case.get("name") == name
    ]
    if len(selected) != 1 or any(selected[0].find(tag) is not None for tag in ("failure", "error", "skipped")):
        raise SystemExit(f"{name}: expected one successful test without skips")
    print(f"{name}: passed")
