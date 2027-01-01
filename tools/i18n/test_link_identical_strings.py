#!/usr/bin/env python3
"""Regression tests for the conservative resource linker."""
import unittest
from link_identical_strings import analyze

BASE = "core/i18n/src/main/res/"


def f(q, entries):
    return BASE + q + "/strings.xml", ("<resources>\n" + entries + "\n</resources>\n").encode()


def s(key, value, attrs=""):
    return f'    <string name="{key}"{attrs}>{value}</string>'


class LinkerTest(unittest.TestCase):
    def test_constant_overrides_remove_without_changing_keys(self):
        files = dict([f("values", s("k","Telos")),f("values-pt",s("k","Telos")),
                      f("values-pt-rBR",s("k","Telos")),f("values-pt-rBR-feminine",s("k","Telos"))])
        updated, stats = analyze(files)
        self.assertEqual(stats["identical_overrides_removed"],3)
        self.assertNotIn(BASE+"values/strings.xml",updated)
        self.assertTrue(all(b'name="k"' not in data for data in updated.values()))

    def test_region_and_gender_variant_disagreement_protects_every_override(self):
        files = dict([f("values",s("k","Home")),f("values-pt",s("k","Casa")),
                      f("values-pt-rBR",s("k","Home")),f("values-pt-rBR-feminine",s("k","Lar"))])
        self.assertEqual(analyze(files)[0],{})

    def test_legacy_and_other_qualifiers_never_assume_fallback(self):
        files = dict([f("values",s("k","Home")),f("values-iw",s("k","Home")),
                      f("values-he",s("k","בית")),f("values-night",s("k","Evening"))])
        self.assertEqual(analyze(files)[0],{})

    def test_alias_default_report_only(self):
        files = dict([f("values",s("a","One")+"\n"+s("b","One")),
                      f("values-tr",s("a","Bir")+"\n"+s("b","Bir"))])
        updated, stats = analyze(files)
        self.assertFalse(updated)
        self.assertEqual(stats["equivalent_alias_key_candidates"],1)
        self.assertEqual(stats["alias_definitions_rewritten"],0)
        updated,stats=analyze(files,{"b":"a"})
        self.assertEqual(stats["alias_definitions_rewritten"],2)
        self.assertTrue(all(b'<string name="b">@string/a</string>' in v for v in updated.values()))

    def test_same_english_different_locale_not_aliased(self):
        files=dict([f("values",s("a","Free")+"\n"+s("b","Free")),
                    f("values-de",s("a","Kostenlos")+"\n"+s("b","Frei"))])
        self.assertFalse(analyze(files)[0])
        with self.assertRaisesRegex(ValueError,"qualifier/literal mismatch"):
            analyze(files,{"b":"a"})

    def test_same_text_but_different_qualifier_topology(self):
        files=dict([f("values",s("a","Go")+"\n"+s("b","Go")),
                    f("values-pt",s("a","Ir")),f("values-pt-rBR",s("b","Ir"))])
        with self.assertRaisesRegex(ValueError,"qualifier/literal mismatch"):
            analyze(files,{"b":"a"})

    def test_existing_alias_target_is_protected(self):
        files=dict([f("values",s("a","Safe")+"\n"+s("b","@string/a")),
                    f("values-el",s("a","Safe")+ "\n"+s("b","Safe"))])
        self.assertEqual(analyze(files)[0],{})

    def test_existing_cycles_untouched(self):
        files=dict([f("values",s("a","@string/b")+"\n"+s("b","@string/a")),
                    f("values-el",s("a","A")+"\n"+s("b","B"))])
        self.assertEqual(analyze(files)[0],{})

    def test_reviewed_cycle_rejected(self):
        files=dict([f("values",s("a","Same")+"\n"+s("b","Same"))])
        with self.assertRaisesRegex(ValueError,"chain/cycle"):
            analyze(files,{"a":"b","b":"a"})

    def test_attributes_markup_escapes_formats_whitespace_protected(self):
        block="\n".join([s("a","Same",' formatted="false"'),s("b","Same",' translatable="false"'),
                         s("c","<b>Same</b>"),s("d",'%1$s'),
                         s("e","\\@string/a"),s("f"," Same "),s("g","a  b"),
                         s("h","One<!-- keep -->Two"),
                         s("i","<![CDATA[value]]>"),s("j","?attr/name")])
        files=dict([f("values",block),f("values-el",block)])
        self.assertEqual(analyze(files)[0],{})

    def test_context_optout(self):
        files=dict([f("values",s("dialer_title","Telos")),f("values-el",s("dialer_title","Telos"))])
        self.assertEqual(analyze(files,protect=["dialer_*"])[0],{})

    def test_non_catalog_overlap_protected(self):
        files=dict([f("values",s("k","Telos")),f("values-el",s("k","Telos"))])
        files["app/app/src/debug/res/values/strings.xml"]=b'<resources><string name="k">Different</string></resources>'
        self.assertEqual(analyze(files)[0],{})

    def test_generated_resources_fail_closed(self):
        files=dict([f("values",s("k","Telos")),f("values-el",s("k","Telos"))])
        files["app/app/build.gradle.kts"]=b'resValue("string", "k", dynamicName)'
        with self.assertRaisesRegex(ValueError,"generated resource declaration"):
            analyze(files)

    def test_duplicate_rejected(self):
        files=dict([f("values",s("k","X")+"\n"+s("k","X"))])
        with self.assertRaisesRegex(ValueError,"duplicate"):
            analyze(files)

    def test_missing_default_protected(self):
        files=dict([f("values-el",s("k","Telos")), f("values-tr",s("k","Telos"))])
        self.assertEqual(analyze(files)[0],{})

    def test_exact_xml_body_not_normalized(self):
        files=dict([f("values",s("k","A &amp; B")),f("values-el",s("k","A &#38; B"))])
        self.assertEqual(analyze(files)[0],{})

    def test_markup_namespace_excluded(self):
        text=b'<resources xmlns:xliff="urn:oasis:names:tc:xliff:document:1.2"><string name="k"><xliff:g id="n">%1$s</xliff:g></string></resources>'
        files={BASE+"values/strings.xml":text,BASE+"values-el/strings.xml":text}
        self.assertEqual(analyze(files)[0],{})

    def test_unrelated_bytes_comments_and_items_preserved(self):
        src=b'<resources>\r\n<!-- keep -->\r\n<string name="k">Same</string>\r\n<item type="string" name="p">Other</item>\r\n</resources>'
        files={BASE+"values/strings.xml":src,BASE+"values-el/strings.xml":src}
        updated,_=analyze(files)
        self.assertEqual(updated[BASE+"values-el/strings.xml"],src.replace(b'<string name="k">Same</string>',b""))


if __name__=="__main__":
    unittest.main()
