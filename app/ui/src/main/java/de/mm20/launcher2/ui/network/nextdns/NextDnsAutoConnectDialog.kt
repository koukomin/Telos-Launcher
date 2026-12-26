package de.mm20.launcher2.ui.network.nextdns

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.nextdns.NextDnsAutoExtractor
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * In-app NextDNS Account WebView that navigates to `https://my.nextdns.io/account` (or `/login`
 * with optional pre-filled email/password fallback) and automatically captures the 40-char API key
 * and optional Profile ID without manual copy/paste.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun NextDnsAutoConnectDialog(
    initialEmail: String? = null,
    initialPassword: String? = null,
    onCaptured: (apiKey: String, profileId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf("https://my.nextdns.io/account") }
    var capturedProfileId by remember { mutableStateOf<String?>(null) }
    var capturedDone by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var credentialsSubmitted by remember { mutableStateOf(false) }

    fun scanDom(view: WebView) {
        if (capturedDone) return
        val js = """
            (function() {
                var text = (document.body && document.body.innerText) ? document.body.innerText : '';
                var inputs = Array.from(document.querySelectorAll('input,code,pre')).map(function(e) {
                    return (e.value || e.textContent || '');
                }).join(' ');
                return text + ' ' + inputs;
            })();
        """.trimIndent()
        view.evaluateJavascript(js) { raw ->
            if (capturedDone || raw.isNullOrBlank() || raw == "null") return@evaluateJavascript
            val key = NextDnsAutoExtractor.extractApiKey(raw)
            if (key != null) {
                capturedDone = true
                onCaptured(key, capturedProfileId)
            }
        }
    }

    fun tryAutoFillLogin(view: WebView, url: String) {
        if (credentialsSubmitted || initialEmail.isNullOrBlank() || initialPassword.isNullOrBlank()) return
        if (!url.contains("/login", ignoreCase = true)) return
        credentialsSubmitted = true
        val emailJson = JSONObject.quote(initialEmail)
        val passJson = JSONObject.quote(initialPassword)
        val js = """
            (function() {
                var e = document.querySelector('input[type="email"], input[name="email"]');
                var p = document.querySelector('input[type="password"], input[name="password"]');
                if (!e || !p) return false;
                var setVal = function(el, val) {
                    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                    setter.call(el, val);
                    el.dispatchEvent(new Event('input', { bubbles: true }));
                    el.dispatchEvent(new Event('change', { bubbles: true }));
                };
                setVal(e, $emailJson);
                setVal(p, $passJson);
                var btn = document.querySelector('button[type="submit"]');
                if (btn) btn.click();
                return true;
            })();
        """.trimIndent()
        view.evaluateJavascript(js, null)
    }

    LaunchedEffect(webViewRef, capturedDone) {
        while (!capturedDone) {
            delay(1200L)
            val wv = webViewRef ?: continue
            val url = wv.url.orEmpty()
            NextDnsAutoExtractor.extractProfileIdFromUrl(url)?.let { capturedProfileId = it }
            if (url.contains("my.nextdns.io", ignoreCase = true)) {
                scanDom(wv)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.clearHistory()
                webViewRef?.clearCache(true)
                CookieManager.getInstance().removeAllCookies(null)
                webViewRef?.destroy()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            shape = MaterialTheme.shapes.large,
            color = virtualAppPopup(),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(I18nR.string.nd_autoconnect_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(I18nR.string.nd_autoconnect_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(painterResource(BaseR.drawable.close_24px), contentDescription = stringResource(I18nR.string.hc_close))
                    }
                }
                if (loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                AndroidView(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val target = request?.url?.toString() ?: return true
                                    return !NextDnsAutoExtractor.isAllowedNextDnsHost(target)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loading = false
                                    val u = url.orEmpty()
                                    currentUrl = u
                                    NextDnsAutoExtractor.extractProfileIdFromUrl(u)?.let { capturedProfileId = it }
                                    if (view != null) {
                                        tryAutoFillLogin(view, u)
                                        if (u.contains("/account", ignoreCase = true)) {
                                            scanDom(view)
                                        }
                                    }
                                }
                            }
                            webViewRef = this
                            val startUrl = if (!initialEmail.isNullOrBlank()) {
                                "https://my.nextdns.io/login?redirect=/account"
                            } else {
                                "https://my.nextdns.io/account"
                            }
                            loadUrl(startUrl)
                        }
                    },
                )
            }
        }
    }
}

/** Fallback Email & Password login dialog (similar to NextDNS Manager) that hands off to NextDNS login. */
@Composable
internal fun NextDnsPasswordLoginDialog(
    onSubmit: (email: String, password: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    AlertDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = onDismiss,
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.nd_login_fallback_title)) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(I18nR.string.nd_login_fallback_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it.trim() },
                    label = { Text(stringResource(I18nR.string.nd_login_email)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(I18nR.string.nd_login_password)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = email.contains("@") && password.isNotBlank(),
                onClick = { onSubmit(email, password) },
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text(stringResource(I18nR.string.nd_connect))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(I18nR.string.hc_cancel))
            }
        },
    )
}
