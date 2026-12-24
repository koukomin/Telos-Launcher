package de.mm20.launcher2.appmanagement.shizuku

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import java.util.ArrayDeque
import de.mm20.launcher2.i18n.R as I18nR
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Reads the Wireless debugging pairing dialog (Shizuku-Next style) and pairs
 * without leaving Settings. Manual input is owned by SystemUI notification RemoteInput;
 * this service never creates windows or requests keyboard focus.
 */
class TelosAdbPairingAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pairing = false
    private var lastAttempt: String? = null
    private var readsLeft = 0
    private var readScheduled = false
    private var lastNavigationAttempt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = true
        de.mm20.launcher2.ktx.AccessibilityServiceRegistry.register(this)
        scope.launch {
            TelosShizukuHost.status.collect { status ->
                if (status.pairing.phase == TelosShizukuHost.PairingPhase.Searching) lastAttempt = null
                if (status.pairing.phase !in setOf(TelosShizukuHost.PairingPhase.Searching, TelosShizukuHost.PairingPhase.WaitingForCode)) {
                    handler.removeCallbacks(readAgain)
                    readScheduled = false
                    readsLeft = 0
                }
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || pairing) return
        val pkg = event.packageName?.toString()
        if (!PairingCodeParser.hostsPairingDialog(pkg)) return
        val age = android.os.SystemClock.elapsedRealtime() - TelosShizukuHost.wirelessNavigationRequestedAt
        val now = android.os.SystemClock.elapsedRealtime()
        if (age in 0..20_000 && TelosShizukuHost.wirelessNavigationRequestedAt != 0L && now - lastNavigationAttempt >= 500) {
            lastNavigationAttempt = now
            rootInActiveWindow?.takeIf { PairingCodeParser.hostsPairingDialog(it.packageName?.toString()) }?.let { root ->
                val texts = mutableListOf<String>()
                collectText(root, texts)
                if (!WirelessDebuggingNavigator.pairingDialogOpen(texts)) {
                    clickWirelessDebuggingRow(root)
                    clickEnableWirelessSwitch(root)
                    if (TelosShizukuHost.status.value.pairing.automatic) clickPairDeviceRow(root)
                }
            }
        }
        val phase = TelosShizukuHost.status.value.pairing.phase
        if (!TelosShizukuHost.status.value.pairing.automatic) return
        if (phase != TelosShizukuHost.PairingPhase.Searching && phase != TelosShizukuHost.PairingPhase.WaitingForCode) return
        if (readScheduled) return
        readsLeft = 20
        readScheduled = true
        handler.postDelayed(readAgain, 120)
    }

    private fun clickWirelessDebuggingRow(root: AccessibilityNodeInfo) {
        clickByResourceNames(root, WirelessDebuggingNavigator.wirelessToggleResourceNames) { row ->
            row.isCheckable == false && row.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        val label = getString(I18nR.string.telos_shizuku_wireless)
        clickLabeled(root, label) { row ->
            row.isCheckable == false && row.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
    }

    private fun clickEnableWirelessSwitch(root: AccessibilityNodeInfo) {
        clickByResourceNames(root, WirelessDebuggingNavigator.wirelessToggleResourceNames) { row ->
            clickUncheckedSwitch(row)
        }
        val label = getString(I18nR.string.telos_shizuku_wireless)
        clickLabeled(root, label) { row -> clickUncheckedSwitch(row) }
    }

    private fun clickPairDeviceRow(root: AccessibilityNodeInfo) {
        if (clickByResourceNames(root, WirelessDebuggingNavigator.pairDeviceResourceNames) { row ->
                row.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
        ) return
        val nodes = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        while (nodes.isNotEmpty()) {
            val node = nodes.removeFirst()
            val text = listOfNotNull(node.text?.toString(), node.contentDescription?.toString())
            if (text.any { WirelessDebuggingNavigator.looksLikePairDeviceRow(it) }) {
                var row: AccessibilityNodeInfo? = node
                while (row != null && !row.isClickable) row = row.parent
                if (row != null && row.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            }
            for (i in 0 until node.childCount) node.getChild(i)?.let(nodes::add)
        }
    }

    private fun clickByResourceNames(
        root: AccessibilityNodeInfo,
        names: List<String>,
        action: (AccessibilityNodeInfo) -> Boolean,
    ): Boolean {
        val packages = listOf("com.android.settings", root.packageName?.toString().orEmpty())
        for (pkg in packages.distinct()) {
            if (pkg.isEmpty()) continue
            val resources = runCatching { packageManager.getResourcesForApplication(pkg) }.getOrNull() ?: continue
            for (name in names) {
                val id = resources.getIdentifier(name, "string", pkg)
                if (id == 0) continue
                val label = resources.getString(id)
                if (clickLabeled(root, label, action)) return true
            }
        }
        return false
    }

    private fun clickLabeled(
        root: AccessibilityNodeInfo,
        label: String,
        action: (AccessibilityNodeInfo) -> Boolean,
    ): Boolean {
        for (node in root.findAccessibilityNodeInfosByText(label)) {
            if (node.text?.toString() != label && node.contentDescription?.toString() != label) continue
            var row: AccessibilityNodeInfo? = node
            while (row != null && !row.isClickable) row = row.parent
            if (row != null && action(row)) return true
        }
        return false
    }

    private fun clickUncheckedSwitch(row: AccessibilityNodeInfo): Boolean {
        if (row.isCheckable && !row.isChecked) return row.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val nodes = ArrayDeque<AccessibilityNodeInfo>().apply { add(row) }
        while (nodes.isNotEmpty()) {
            val node = nodes.removeFirst()
            if (node.isCheckable && !node.isChecked) return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            for (i in 0 until node.childCount) node.getChild(i)?.let(nodes::add)
        }
        return false
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        de.mm20.launcher2.ktx.AccessibilityServiceRegistry.unregister(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = false
        de.mm20.launcher2.ktx.AccessibilityServiceRegistry.unregister(this)
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        super.onDestroy()
    }

    private val readAgain = object : Runnable {
        override fun run() {
            if (!TelosShizukuHost.status.value.pairing.automatic) { readScheduled = false; return }
            if (pairing || TelosShizukuHost.status.value.pairing.phase !in setOf(TelosShizukuHost.PairingPhase.Searching, TelosShizukuHost.PairingPhase.WaitingForCode)) { readScheduled = false; return }
            val dialog = readPairingDialog()
            if (dialog == null) {
                if (readsLeft-- > 0) handler.postDelayed(this, 250) else readScheduled = false
                return
            }
            readScheduled = false
            val signature = listOfNotNull(dialog.code, dialog.host, dialog.port?.toString()).joinToString(":")
            if (signature == lastAttempt) return
            if (dialog.code.length != 6) return
            lastAttempt = signature
            pairing = true
            TelosShizukuHost.onPairingCodeRead(this@TelosAdbPairingAccessibilityService, dialog.code, dialog.host, dialog.port)
            scope.launch {
                val r = TelosShizukuHost.submitPairingCode(
                    this@TelosAdbPairingAccessibilityService,
                    dialog.code,
                    dialog.host,
                    dialog.port,
                )
                Toast.makeText(
                    applicationContext,
                    if (r.isSuccess) getString(I18nR.string.telos_shizuku_pair_ok)
                    else r.exceptionOrNull()?.message ?: getString(I18nR.string.telos_shizuku_pair_fail),
                    Toast.LENGTH_LONG,
                ).show()
                pairing = false
            }
        }
    }

    private data class Dialog(val code: String, val host: String?, val port: Int?)

    private fun readPairingDialog(): Dialog? {
        val windows = runCatching { windows }.getOrNull().orEmpty()
        for (window in windows) {
            val root = window?.root ?: continue
            if (!PairingCodeParser.hostsPairingDialog(root.packageName?.toString())) continue
            val texts = mutableListOf<String>()
            collectText(root, texts)
            if (texts.none { PairingCodeParser.looksLikePairingDialog(it) }) continue
            val code = extractCode(texts).orEmpty()
            val hostPort = texts.asSequence().mapNotNull { HOST_PORT.find(it) }.firstOrNull()
            return Dialog(
                code = code,
                host = hostPort?.groupValues?.get(1),
                port = hostPort?.groupValues?.get(2)?.toIntOrNull(),
            )
        }
        return null
    }

    private fun extractCode(texts: List<String>): String? = PairingCodeParser.extract(texts)

    private fun collectText(node: AccessibilityNodeInfo, out: MutableList<String>) {
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out += it }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out += it }
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            node.hintText?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out += it }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectText(child, out)
            child.recycle()
        }
    }

    companion object {
        @Volatile internal var connected = false
            private set
        private val HOST_PORT = Regex("(\\d{1,3}(?:\\.\\d{1,3}){3}):(\\d{2,5})")
    }
}
