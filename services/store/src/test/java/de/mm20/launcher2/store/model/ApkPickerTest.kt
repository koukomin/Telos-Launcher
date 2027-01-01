package de.mm20.launcher2.store.model

import de.mm20.launcher2.store.catalog.RecommendedApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** CPU-independent cases and explicit simulated device ABI order. */
class ApkPickerTest {

    private fun asset(name: String) = ReleaseAsset(name, "https://example.org/$name")

    @Test
    fun onlyApkFilesAreCandidates() {
        val picked = ApkPicker.pick(listOf(asset("notes.txt"), asset("app.apk"), asset("app.apk.sig")), null)
        assertEquals("app.apk", picked?.name)
    }

    @Test
    fun noApkMeansNothingToInstall() {
        assertNull(ApkPicker.pick(listOf(asset("source.zip")), null))
        assertNull(ApkPicker.pick(emptyList(), null))
    }

    @Test
    fun theFilterNarrowsTheCandidates() {
        val assets = listOf(asset("app-play.apk"), asset("app-foss.apk"))
        assertEquals("app-foss.apk", ApkPicker.pick(assets, "foss")?.name)
    }

    @Test
    fun officialMicrogOnlySelectsTheStandardServicesApk() {
        val recommended = RecommendedApps.all.single {
            (it.source as? AppSource.GitHub)?.owner == "microg"
        }
        val source = recommended.source as AppSource.GitHub
        assertEquals("GmsCore", source.repo)
        val standard = asset("com.google.android.gms-252432036.apk")
        val alternatives = listOf(
            asset("com.android.vending-84022636.apk"),
            asset("com.google.android.gms-252432036-hw.apk"),
            asset("org.microg.gms-252432036-user.apk"),
            asset("com.google.android.gms-252432036.apk.asc"),
        )
        assertEquals(standard, ApkPicker.pick(alternatives + standard, source.assetNameRegex))
        assertNull(ApkPicker.pick(alternatives, source.assetNameRegex))
    }

    @Test
    fun aBrokenFilterIsIgnored() {
        assertEquals("app.apk", ApkPicker.pick(listOf(asset("app.apk")), "(")?.name)
    }

    @Test
    fun explicitlyIncompatibleSingleOrMultipleAssetsAreRejected() {
        val arm = listOf("arm64-v8a")
        assertNull(ApkPicker.pick(listOf(asset("app-x86_64.apk")), null, arm))
        assertNull(ApkPicker.pick(listOf(asset("app-x86.apk"), asset("app-armeabi-v7a.apk")), null, arm))
        assertNull(ApkPicker.pick(listOf(asset("app-arm64-v8a.apk"), asset("app-x64.apk")), "x64", arm))
    }

    @Test
    fun x86AndX86_64MustNotMatchEachOther() {
        val x86 = asset("app-x86.apk")
        val x64 = asset("app-x86_64.apk")
        assertEquals(x86, ApkPicker.pick(listOf(x64, x86), null, listOf("x86")))
        assertNull(ApkPicker.pick(listOf(x64), null, listOf("x86")))
        assertNull(ApkPicker.pick(listOf(x86), null, listOf("x86_64")))
        assertEquals(x64, ApkPicker.pick(listOf(x86, x64), null, listOf("x86_64", "x86")))
    }

    @Test
    fun prefersNativeThenUniversalThenOtherSupportedAbi() {
        val arm = listOf("arm64-v8a", "armeabi-v7a")
        val arm64 = asset("app-aarch64.apk")
        val armv7 = asset("app-armv7.apk")
        val universal = asset("app-universal.apk")
        val unknown = asset("app-release.apk")
        assertEquals(arm64, ApkPicker.pick(listOf(armv7, unknown, universal, arm64), null, arm))
        assertEquals(universal, ApkPicker.pick(listOf(armv7, universal), null, arm))
        assertEquals(armv7, ApkPicker.pick(listOf(asset("app-x64.apk"), armv7), null, arm))
        assertEquals(unknown, ApkPicker.pick(listOf(asset("app-x64.apk"), unknown), null, arm))
        assertEquals(asset("myfarm.apk"), ApkPicker.pick(listOf(asset("myfarm.apk")), null, listOf("x86")))
        assertNull(ApkPicker.pick(listOf(arm64), null, emptyList()))
        assertEquals(unknown, ApkPicker.pick(listOf(unknown), null, emptyList()))
    }

    @Test
    fun usesActualApkUrlBasenameButNotDirectoriesOrQueryHints() {
        val arm = listOf("arm64-v8a")
        val genericLabel = ReleaseAsset("app.apk", "https://example.org/releases/app-x86_64.apk")
        assertNull(ApkPicker.pick(listOf(genericLabel), null, arm))
        val conflicting = ReleaseAsset("app-arm64-v8a.apk", "https://example.org/app-x86_64.apk")
        assertNull(ApkPicker.pick(listOf(conflicting), null, arm))
        val directory = ReleaseAsset("app.apk", "https://example.org/x86_64/app.apk?abi=x86")
        assertEquals(directory, ApkPicker.pick(listOf(directory), null, arm))
        val opaque = ReleaseAsset("app.apk", "https://example.org/download?id=x86_64")
        assertEquals(opaque, ApkPicker.pick(listOf(opaque), null, arm))
        val urlAbi = ReleaseAsset("app.apk", "https://example.org/files/app%2Daarch64.apk")
        assertEquals(urlAbi, ApkPicker.pick(listOf(urlAbi), null, arm))
    }
}
