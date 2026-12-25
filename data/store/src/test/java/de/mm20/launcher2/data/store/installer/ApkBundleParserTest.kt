package de.mm20.launcher2.data.store.installer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ApkBundleParserTest {

    @Test
    fun detectBundleFormat_recognizesExtensionsAndManifests() {
        assertEquals(BundleFormat.APK, ApkBundleParser.detectBundleFormat("app.apk"))
        assertEquals(BundleFormat.APKS, ApkBundleParser.detectBundleFormat("app.apks"))
        assertEquals(BundleFormat.APKM, ApkBundleParser.detectBundleFormat("app.apkm"))
        assertEquals(BundleFormat.XAPK, ApkBundleParser.detectBundleFormat("app.xapk"))
        assertEquals(BundleFormat.APKM, ApkBundleParser.detectBundleFormat("download.bin", listOf("base.apk", "info.json")))
        assertEquals(BundleFormat.XAPK, ApkBundleParser.detectBundleFormat("download.bin", listOf("base.apk", "manifest.json")))
    }

    @Test
    fun classifySplit_identifiesBaseAbiDpiLocaleAndFeature() {
        assertEquals(SplitKind.Base to null, ApkBundleParser.classifySplit("base.apk"))
        assertEquals(SplitKind.Abi to "arm64-v8a", ApkBundleParser.classifySplit("split_config.arm64_v8a.apk"))
        assertEquals(SplitKind.Dpi to "xxhdpi", ApkBundleParser.classifySplit("split_config.xxhdpi.apk"))
        assertEquals(SplitKind.Locale to "el", ApkBundleParser.classifySplit("split_config.el.apk"))
        assertEquals(SplitKind.Feature to "split_dynamic_camera", ApkBundleParser.classifySplit("split_dynamic_camera.apk"))
    }

    @Test
    fun selectCompatibleSplits_picksBestAbiDpiAndLocale() {
        val dummy = File("dummy")
        val splits = listOf(
            SplitApkEntry(dummy, "base.apk", null, SplitKind.Base, null, 1000, true, true),
            SplitApkEntry(dummy, "split_config.arm64_v8a.apk", "config.arm64_v8a", SplitKind.Abi, "arm64-v8a", 500, true, true),
            SplitApkEntry(dummy, "split_config.armeabi_v7a.apk", "config.armeabi_v7a", SplitKind.Abi, "armeabi-v7a", 500, true, false),
            SplitApkEntry(dummy, "split_config.xxhdpi.apk", "config.xxhdpi", SplitKind.Dpi, "xxhdpi", 300, true, true),
            SplitApkEntry(dummy, "split_config.hdpi.apk", "config.hdpi", SplitKind.Dpi, "hdpi", 200, false, false),
            SplitApkEntry(dummy, "split_config.el.apk", "config.el", SplitKind.Locale, "el", 100, true, true),
            SplitApkEntry(dummy, "split_config.de.apk", "config.de", SplitKind.Locale, "de", 100, false, false),
        )
        val selected = ApkBundleParser.selectCompatibleSplits(
            splits = splits,
            supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
            deviceDpiBucket = "xxhdpi",
            deviceLocales = setOf("el", "en"),
        )
        assertTrue("base.apk" in selected)
        assertTrue("split_config.arm64_v8a.apk" in selected)
        assertFalse("split_config.armeabi_v7a.apk" in selected)
        assertTrue("split_config.xxhdpi.apk" in selected)
        assertFalse("split_config.hdpi.apk" in selected)
        assertTrue("split_config.el.apk" in selected)
        assertFalse("split_config.de.apk" in selected)
    }

    @Test
    fun densityToDpiBucket_mapsStandardBuckets() {
        assertEquals("mdpi", ApkBundleParser.densityToDpiBucket(160))
        assertEquals("xhdpi", ApkBundleParser.densityToDpiBucket(320))
        assertEquals("xxhdpi", ApkBundleParser.densityToDpiBucket(440))
        assertEquals("xxxhdpi", ApkBundleParser.densityToDpiBucket(560))
    }
}
