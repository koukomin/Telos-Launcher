package de.mm20.launcher2.ui.network.nextdns

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceError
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

/**
 * In-app NextDNS Account WebView that navigates to `https://my.nextdns.io/account` (or `/login`
 * with optional pre-filled email/password fallback) and automatically captures the 40-char API key
 * and optional Profile ID without manual copy/paste.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun NextDnsAutoConnectDialog(
    initialEmail: String? = null,
    initialPassword: String? = null,
    onCaptured: (apiKey: String, profileId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var capturedProfileId by remember { mutableStateOf<String?>(null) }
    var capturedDone by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var pageError by remember { mutableStateOf(false) }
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
                            modifier = Modifier.semantics { heading() },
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
                    Text(
                        text = stringResource(I18nR.string.netui_c_autoconnect_loading),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (pageError) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(I18nR.string.netui_c_autoconnect_error),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                                .semantics { liveRegion = LiveRegionMode.Assertive },
                        )
                        TextButton(
                            onClick = {
                                pageError = false
                                loading = true
                                webViewRef?.reload()
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(I18nR.string.netui_c_retry)) }
                    }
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

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?,
                                ) {
                                    // Main-frame failures only; subresource errors
                                    // must not blank a working sign-in page. The
                                    // failing URL is never shown or logged.
                                    if (request?.isForMainFrame == true) {
                                        loading = false
                                        pageError = true
                                    }
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    loading = true
                                    pageError = false
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    loading = false
                                    val u = url.orEmpty()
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
fun NextDnsPasswordLoginDialog(
    onSubmit: (email: String, password: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    val emailValid = email.contains("@") && email.substringAfter("@").contains(".")
    TelosDialog(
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
                    isError = email.isNotEmpty() && !emailValid,
                    supportingText = if (email.isNotEmpty() && !emailValid) {
                        { Text(stringResource(I18nR.string.netui_c_email_invalid)) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(I18nR.string.nd_login_password)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    visualTransformation = if (passwordVisible) VisualTransformation.None
                    else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { passwordVisible = !passwordVisible }) {
                            Text(
                                stringResource(
                                    if (passwordVisible) I18nR.string.netui_c_hide
                                    else I18nR.string.netui_c_show,
                                ),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = emailValid && password.isNotBlank(),
                onClick = {
                    val submitted = password
                    password = ""
                    passwordVisible = false
                    onSubmit(email, submitted)
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(I18nR.string.nd_connect))
            }
        },
        dismissButton = {
            TextButton(
                onClick = { password = ""; onDismiss() },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(I18nR.string.hc_cancel))
            }
        },
    )
}
