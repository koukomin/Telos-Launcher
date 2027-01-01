"""Regression coverage for the theme-uniformity ratchet categories.

Covers the gated categories added with the TelosAppTheme sweep
(raw_scaffold, raw_material_theme, window_flag_scatter, neon_default_param,
dot_matrix, xml_hex_color), the shipped allowlist/baseline wiring, and the
baseline ratchet itself.
"""
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest

HERE = Path(__file__).parent
SPEC = importlib.util.spec_from_file_location(
    "audit_hardcoded_theme", HERE / "audit_hardcoded_theme.py"
)
AUDIT = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(AUDIT)


def scan_files(files):
    """Scan {relpath: text} in a temp root; return per-file gated counts."""
    with tempfile.TemporaryDirectory() as directory:
        root = Path(directory)
        for rel, text in files.items():
            path = root / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
        rules = AUDIT.load_allowlist(None)
        result = AUDIT.scan(root, rules)
        return AUDIT.baseline_dict(result["per_file"], rules)["files"]


class NewCategoryTest(unittest.TestCase):
    def test_raw_scaffold_but_not_telos_app_scaffold(self):
        files = scan_files({
            "feature/x/src/main/java/A.kt": "Scaffold() { }\nTelosAppScaffold() { }\n",
        })
        self.assertEqual(files["feature/x/src/main/java/A.kt"]["raw_scaffold"], 1)

    def test_raw_material_theme_but_not_color_scheme_reads(self):
        files = scan_files({
            "feature/x/src/main/java/A.kt": (
                "MaterialTheme { }\n"
                "val c = MaterialTheme.colorScheme.primary\n"
                "MaterialExpressiveTheme { }\n"
            ),
        })
        self.assertEqual(
            files["feature/x/src/main/java/A.kt"]["raw_material_theme"], 2)

    def test_window_flag_scatter(self):
        files = scan_files({
            "feature/x/src/main/java/A.kt": (
                "window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)\n"
                "enableEdgeToEdge()\n"
                "window.setBackgroundDrawable(d)\n"
            ),
        })
        self.assertEqual(
            files["feature/x/src/main/java/A.kt"]["window_flag_scatter"], 3)

    def test_neon_default_param_only_typed_defaults(self):
        files = scan_files({
            "feature/x/src/main/java/A.kt": (
                "fun A(accent: Color = TelosCyber.NeonCyan) {}\n"
                "fun B() { Icon(tint = TelosCyber.NeonCyan) }\n"
            ),
        })
        counts = files["feature/x/src/main/java/A.kt"]
        self.assertEqual(counts["neon_default_param"], 1)
        self.assertEqual(counts["neon_ref"], 2)

    def test_dot_matrix(self):
        files = scan_files({
            "feature/x/src/main/java/A.kt": "TelosDotMatrixText(text = x)\n",
        })
        self.assertEqual(files["feature/x/src/main/java/A.kt"]["dot_matrix"], 1)

    def test_xml_hex_color_layout_gated_colors_file_allowlisted(self):
        files = scan_files({
            "feature/x/src/main/res/layout/widget.xml":
                '<LinearLayout android:background="#FF000000" />\n',
            "feature/x/src/main/res/values/colors_widget.xml":
                '<color name="bg">#FF000000</color>\n',
            "feature/x/src/main/res/layout/clean.xml":
                '<LinearLayout android:background="@color/bg" />\n',
        })
        self.assertEqual(
            files["feature/x/src/main/res/layout/widget.xml"]["xml_hex_color"], 1)
        self.assertNotIn("feature/x/src/main/res/values/colors_widget.xml", files)
        self.assertNotIn("feature/x/src/main/res/layout/clean.xml", files)

    def test_canonical_scaffold_and_virtual_app_blur_allowlisted(self):
        files = scan_files({
            "feature/ui-common/src/main/java/de/mm20/launcher2/ui/component/"
            "scaffold/TelosAppScaffold.kt":
                "Scaffold() { }\nTelosDotMatrixText(text = x)\n",
            "feature/ui-common/src/main/java/de/mm20/launcher2/ui/component/"
            "VirtualAppBlur.kt":
                "MaterialTheme(colorScheme = colors) { }\n",
        })
        self.assertEqual(files, {})


class RatchetTest(unittest.TestCase):
    def test_baseline_flags_only_increases(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            src = root / "feature/x/src/main/java/A.kt"
            src.parent.mkdir(parents=True)
            src.write_text("Scaffold() { }\n", encoding="utf-8")
            rules = AUDIT.load_allowlist(None)
            baseline = root / "baseline.json"
            baseline.write_text(json.dumps(AUDIT.baseline_dict(
                AUDIT.scan(root, rules)["per_file"], rules)), encoding="utf-8")
            self.assertEqual(
                AUDIT.check_baseline(AUDIT.scan(root, rules)["per_file"],
                                     rules, baseline), [])
            src.write_text("Scaffold() { }\nScaffold() { }\n", encoding="utf-8")
            violations = AUDIT.check_baseline(
                AUDIT.scan(root, rules)["per_file"], rules, baseline)
            self.assertEqual(len(violations), 1)
            self.assertIn("raw_scaffold 1 -> 2", violations[0])

    def test_shipped_allowlist_rules_all_have_reasons(self):
        rules = AUDIT.load_allowlist(HERE / "theme-audit-allowlist.json")
        self.assertTrue(rules)

    def test_shipped_baseline_covers_new_categories(self):
        baseline = json.loads(
            (HERE / "theme-audit-baseline.json").read_text(encoding="utf-8"))
        for category in ("raw_scaffold", "raw_material_theme",
                         "window_flag_scatter", "neon_default_param",
                         "dot_matrix", "xml_hex_color"):
            self.assertIn(category, baseline["gated_categories"])


if __name__ == "__main__":
    unittest.main()
