package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.CameraCode

import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import com.google.zxing.Result
import com.google.zxing.client.result.ResultParser
import com.google.zxing.client.result.WifiParsedResult
import de.mm20.launcher2.appmanagement.TelosUrlSanitizer

internal data class CameraCodeAction(
    val preview: String,
    val web: Uri? = null,
    val store: String? = null,
    val wifi: WifiParsedResult? = null,
    val product: String? = null,
)

internal fun cameraCodeAction(code: CameraCode): CameraCodeAction {
    val parsed = ResultParser.parseResult(Result(code.text, null, null, code.format))
    if (parsed is WifiParsedResult) {
        return CameraCodeAction("${parsed.ssid}\n${parsed.networkEncryption}", wifi = parsed)
    }
    val product = when (code.format) {
        com.google.zxing.BarcodeFormat.UPC_E ->
            com.google.zxing.oned.UPCEReader.convertUPCEtoUPCA(code.text)
        com.google.zxing.BarcodeFormat.UPC_A, com.google.zxing.BarcodeFormat.EAN_8,
        com.google.zxing.BarcodeFormat.EAN_13 -> code.text
        else -> null
    }
    if (product != null) return CameraCodeAction(code.text, product = product)
    val raw = runCatching { java.net.URI(code.text) }.getOrNull()
    if (raw?.scheme.equals("obtainium", true) && raw?.host?.lowercase() in setOf("add", "app", "apps")) {
        return CameraCodeAction(code.text, store = code.text)
    }
    if (raw?.scheme?.lowercase() !in setOf("http", "https") || raw?.host.isNullOrBlank() ||
        raw?.userInfo != null) return CameraCodeAction(code.text)
    val clean = TelosUrlSanitizer.sanitizeUrl(code.text)
    val store = when (raw?.host?.lowercase()) {
        "github.com" -> clean.takeIf { raw?.path.orEmpty().split('/').filter(String::isNotBlank).size >= 2 }
        "f-droid.org", "www.f-droid.org" -> clean.takeIf { "/packages/" in raw?.path.orEmpty() }
        else -> null
    }
    return CameraCodeAction(clean, Uri.parse(clean), store)
}

internal fun WifiParsedResult.intent(): Intent {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && networkEncryption in setOf("nopass", "WPA", "SAE")) {
        val network = WifiNetworkSuggestion.Builder().setSsid(ssid).setIsHiddenSsid(isHidden)
        when (networkEncryption) {
            "WPA" -> network.setWpa2Passphrase(password)
            "SAE" -> network.setWpa3Passphrase(password)
        }
        return Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
            .putParcelableArrayListExtra(Settings.EXTRA_WIFI_NETWORK_LIST, arrayListOf(network.build()))
    }
    return Intent(Settings.ACTION_WIFI_SETTINGS)
}
