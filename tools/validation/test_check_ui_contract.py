#!/usr/bin/env python3
"""Unit tests for tools/validation/check-ui-contract.py."""

import importlib.util
import pathlib
import unittest

SCRIPT = pathlib.Path(__file__).resolve().parent / "check-ui-contract.py"
SPEC = importlib.util.spec_from_file_location("check_ui_contract", SCRIPT)
MOD = importlib.util.module_from_spec(SPEC)
assert SPEC and SPEC.loader
SPEC.loader.exec_module(MOD)


class CheckUiContractTest(unittest.TestCase):
    def test_valid_canonical_primitives_pass(self):
        code = """
        @Composable
        fun GoodScreen() {
            TelosBottomSheet(onDismissRequest = {}) { Text("ok") }
            TelosDialog(title = "Hi", onDismissRequest = {}, confirmButton = {}) {}
            AlertDialog(
                containerColor = virtualAppPopup(),
                onDismissRequest = {},
                confirmButton = {},
            )
            TelosDropdownMenu(expanded = true, onDismissRequest = {}) {}
            val wide = LocalWindowInfo.current.containerSize.let { it.width > it.height }
            if (canShowTelosBackButton(backStack.size, isEmbedded)) {
                IconButton(onClick = {}) { Icon(arrow_back, null) }
            }
        }
        """
        self.assertEqual(MOD.check_kotlin_source(pathlib.Path("GoodScreen.kt"), code), [])

    def test_raw_modal_bottom_sheet_fails(self):
        code = "ModalBottomSheet(onDismissRequest = {}) {}"
        v = MOD.check_kotlin_source(pathlib.Path("BadSheet.kt"), code)
        self.assertEqual(len(v), 1)
        self.assertIn("TelosBottomSheet", v[0])

    def test_alert_dialog_without_container_color_fails(self):
        code = "AlertDialog(onDismissRequest = {}, confirmButton = {})"
        v = MOD.check_kotlin_source(pathlib.Path("BadDialog.kt"), code)
        self.assertEqual(len(v), 1)
        self.assertIn("virtualAppPopup", v[0])

    def test_dropdown_menu_without_container_color_fails(self):
        code = "DropdownMenu(expanded = true, onDismissRequest = {}) {}"
        v = MOD.check_kotlin_source(pathlib.Path("BadMenu.kt"), code)
        self.assertEqual(len(v), 1)
        self.assertIn("TelosDropdownMenu", v[0])

    def test_orientation_check_fails(self):
        code = "val land = LocalConfiguration.current.orientation == 2"
        v = MOD.check_kotlin_source(pathlib.Path("BadOrientation.kt"), code)
        self.assertEqual(len(v), 1)
        self.assertIn("orientation", v[0])

    def test_phantom_back_arrow_check_fails(self):
        code = """
        if (backStack.isNotEmpty()) {
            IconButton(onClick = { backStack.removeLastOrNull() }) { Icon(arrow_back, null) }
        }
        """
        v = MOD.check_kotlin_source(pathlib.Path("BadBack.kt"), code)
        self.assertEqual(len(v), 1)
        self.assertIn("canShowTelosBackButton", v[0])

    def test_file_selection_bar_requires_nav_bar_padding(self):
        v = MOD.check_kotlin_source(
            pathlib.Path("FileSelectionBar.kt"),
            "@Composable fun FileSelectionBar() { Surface {} }",
        )
        self.assertEqual(len(v), 1)
        self.assertIn("navigationBarsPadding", v[0])

    def test_photo_kind_filters_must_use_hud(self):
        v = MOD.check_kotlin_source(
            pathlib.Path("PhotosScreen.kt"),
            "MediaLibraryFilters { MediaFilterButton(true, {}, \"All\") }",
        )
        self.assertEqual(len(v), 1)
        self.assertIn("TelosCommandHud", v[0])


if __name__ == "__main__":
    unittest.main()
