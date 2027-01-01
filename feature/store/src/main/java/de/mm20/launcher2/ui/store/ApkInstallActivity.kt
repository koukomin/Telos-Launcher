package de.mm20.launcher2.ui.store

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import de.mm20.launcher2.data.store.installer.ApkBundleParser
import de.mm20.launcher2.data.store.installer.BundleFormat
import de.mm20.launcher2.data.store.installer.BundleParseResult
import de.mm20.launcher2.data.store.installer.ParsedApkBundle
import de.mm20.launcher2.data.store.installer.SplitKind
import de.mm20.launcher2.data.store.installer.TelosPackageInstaller
import de.mm20.launcher2.data.store.security.ApkSecurityReport
import de.mm20.launcher2.data.store.security.ApkSecurityScanner
import de.mm20.launcher2.freeze.AutoFreezeController
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.store.installer.InstallOptions
import de.mm20.launcher2.store.installer.InstallResult
import de.mm20.launcher2.store.options.StoreOptions
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.theme.TelosAppSurface
import de.mm20.launcher2.ui.theme.TelosAppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

class ApkInstallActivity : BaseActivity() {

    companion object {
        const val EXTRA_URIS = "de.mm20.launcher2.store.EXTRA_URIS"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = extractUris(intent)

        setContent {
            TelosAppTheme(surface = TelosAppSurface.Opaque) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    if (uris.isNotEmpty()) {
                        ApkInstallerScreen(
                            uris = uris,
                            onClose = { finish() },
                        )
                    } else {
                        finish()
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractUris(intent: Intent): List<Uri> {
        val list = mutableListOf<Uri>()
        intent.getParcelableArrayListExtra<Uri>(EXTRA_URIS)?.let { list.addAll(it) }
        if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { list.addAll(it) }
        } else {
            intent.data?.let { list.add(it) }
            intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { list.add(it) }
        }
        val clip = intent.clipData
        if (list.isEmpty() && clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { list.add(it) }
            }
        }
        return list.distinct()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApkInstallerScreen(
    uris: List<Uri>,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val freezeManager: FreezeManager = koinInject()
    val autoFreeze: AutoFreezeController = koinInject()
    val storeOptions: StoreOptions = koinInject()
    val profileManager: de.mm20.launcher2.profiles.ProfileManager = koinInject()
    val profiles by profileManager.profiles.collectAsStateWithLifecycle(emptyList())
    val workProfiles = profiles.filter { it.type == de.mm20.launcher2.profiles.Profile.Type.Work }

    var queueIndex by remember { mutableIntStateOf(0) }
    val currentUri = uris.getOrNull(queueIndex) ?: return

    var parseResult by remember(currentUri) { mutableStateOf<BundleParseResult?>(null) }
    var reportState by remember(currentUri) { mutableStateOf<ApkSecurityReport?>(null) }
    var selectedSplits by remember(currentUri) { mutableStateOf<Set<String>>(emptySet()) }
    var isScanning by remember(currentUri) { mutableStateOf(true) }
    var isInstalling by remember { mutableStateOf(false) }
    var statusMessage by remember(currentUri) { mutableStateOf<String?>(null) }

    // Install options
    var allowDowngrade by remember { mutableStateOf(storeOptions.global.value.allowDowngrade) }
    var grantAllPermissions by remember { mutableStateOf(false) }
    var replaceExisting by remember { mutableStateOf(true) }
    var spoofPlayStore by remember { mutableStateOf(false) }
    var installAllUsers by remember { mutableStateOf(false) }
    var showAdvancedOptions by remember { mutableStateOf(false) }

    LaunchedEffect(currentUri) {
        isScanning = true
        statusMessage = null
        val parsed = ApkBundleParser.parseUri(context, currentUri)
        parseResult = parsed
        if (parsed is BundleParseResult.Success) {
            selectedSplits = parsed.bundle.splits.filter { it.recommended }.map { it.entryName }.toSet()
            val baseFile = parsed.bundle.baseApk?.file
            if (baseFile != null) {
                reportState = withContext(Dispatchers.IO) {
                    runCatching { ApkSecurityScanner.scanApk(context, baseFile) }.getOrNull()
                }
            }
        }
        isScanning = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(I18nR.string.store_installer_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            if (uris.size > 1) {
                AssistChip(
                    onClick = {},
                    label = { Text(stringResource(I18nR.string.store_installer_queue_progress, queueIndex + 1, uris.size)) },
                )
            }
        }

        if (isScanning) {
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator()
            Text(stringResource(I18nR.string.store_installer_scanning))
        } else {
            when (val res = parseResult) {
                is BundleParseResult.EncryptedApkm -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(I18nR.string.store_installer_encrypted_apkm_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = stringResource(I18nR.string.store_installer_encrypted_apkm_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                is BundleParseResult.Invalid -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(I18nR.string.au9_share_apk_failed),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = res.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                is BundleParseResult.Success -> {
                    val bundle: ParsedApkBundle = res.bundle
                    val report = reportState
                    val selectedFiles = bundle.splits.filter { it.entryName in selectedSplits }.map { it.file }
                    val selectedSize = bundle.splits.filter { it.entryName in selectedSplits }.sumOf { it.sizeBytes } +
                        bundle.obbFiles.sumOf { it.sizeBytes }

                    // Package summary card
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = bundle.appLabel,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                AssistChip(onClick = {}, label = { Text(bundle.format.label) })
                            }
                            Text(
                                text = bundle.packageName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            val versionText = bundle.versionName?.let { "$it (${bundle.versionCode})" } ?: "${bundle.versionCode}"
                            val versionDiff = when {
                                bundle.isUpgrade -> stringResource(
                                    I18nR.string.store_installer_version_upgrade,
                                    bundle.installedVersionName ?: bundle.installedVersionCode.toString(),
                                    versionText,
                                )
                                bundle.isDowngrade -> stringResource(
                                    I18nR.string.store_installer_version_downgrade,
                                    bundle.installedVersionName ?: bundle.installedVersionCode.toString(),
                                    versionText,
                                )
                                bundle.isReinstall -> stringResource(I18nR.string.store_installer_version_reinstall, versionText)
                                else -> stringResource(I18nR.string.store_installer_version_new, versionText)
                            }
                            Text(versionDiff, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                AssistChip(
                                    onClick = {},
                                    label = { Text(Formatter.formatShortFileSize(context, selectedSize)) },
                                )
                                bundle.minSdk?.let { sdk ->
                                    val compatible = Build.VERSION.SDK_INT >= sdk
                                    AssistChip(
                                        onClick = {},
                                        label = {
                                            Text(
                                                if (compatible) "API $sdk+"
                                                else stringResource(I18nR.string.store_installer_min_sdk_incompatible, sdk),
                                            )
                                        },
                                    )
                                }
                                if (bundle.obbFiles.isNotEmpty()) {
                                    AssistChip(
                                        onClick = {},
                                        label = { Text(stringResource(I18nR.string.store_installer_obb_count, bundle.obbFiles.size)) },
                                    )
                                }
                            }

                            if (report != null) {
                                HorizontalDivider()
                                val riskColor = when (report.riskLevel) {
                                    ApkSecurityReport.RiskLevel.CLEAN -> MaterialTheme.colorScheme.primary
                                    ApkSecurityReport.RiskLevel.LOW -> MaterialTheme.colorScheme.secondary
                                    ApkSecurityReport.RiskLevel.MODERATE -> MaterialTheme.colorScheme.tertiary
                                    ApkSecurityReport.RiskLevel.HIGH -> MaterialTheme.colorScheme.error
                                }
                                Text(
                                    text = stringResource(I18nR.string.hf_appinfo_permissions) + ": ${report.dangerousPermissions.size}",
                                    color = riskColor,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    text = "SHA-256: ${report.sha256.take(24)}…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (report.dangerousPermissions.isNotEmpty()) {
                                    report.dangerousPermissions.take(5).forEach { perm ->
                                        Text("• ${perm.substringAfterLast('.')}", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }

                    // Split APK selector card (shown for multi-APK bundles)
                    if (bundle.splits.size > 1) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(I18nR.string.store_installer_splits_title, selectedSplits.size, bundle.splits.size),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    TextButton(
                                        onClick = {
                                            selectedSplits = bundle.splits.filter { it.recommended }.map { it.entryName }.toSet()
                                        },
                                    ) {
                                        Text(stringResource(I18nR.string.store_installer_auto_select))
                                    }
                                }
                                bundle.splits.forEach { split ->
                                    val isBase = split.kind == SplitKind.Base
                                    val checked = split.entryName in selectedSplits
                                    Row(
                                        modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            enabled = !isBase,
                                            onCheckedChange = { on ->
                                                selectedSplits = if (on) selectedSplits + split.entryName else selectedSplits - split.entryName
                                            },
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = split.entryName.substringAfterLast('/'),
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val kindLabel = when (split.kind) {
                                                SplitKind.Base -> stringResource(I18nR.string.store_installer_split_base)
                                                SplitKind.Abi -> "ABI: ${split.qualifier.orEmpty()}"
                                                SplitKind.Dpi -> "DPI: ${split.qualifier.orEmpty()}"
                                                SplitKind.Locale -> "Lang: ${split.qualifier.orEmpty()}"
                                                SplitKind.Feature -> stringResource(I18nR.string.store_installer_split_feature)
                                                SplitKind.Unknown -> "APK"
                                            }
                                            Text(
                                                text = "$kindLabel • ${Formatter.formatShortFileSize(context, split.sizeBytes)}" +
                                                    if (!split.compatible) " • ${stringResource(I18nR.string.store_installer_split_incompatible)}" else "",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (split.compatible) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Advanced install options
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(I18nR.string.store_installer_options_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                TextButton(onClick = { showAdvancedOptions = !showAdvancedOptions }) {
                                    Text(if (showAdvancedOptions) "−" else "+")
                                }
                            }
                            if (showAdvancedOptions) {
                                OptionSwitchRow(
                                    label = stringResource(I18nR.string.store_installer_opt_downgrade),
                                    checked = allowDowngrade,
                                    onCheckedChange = { allowDowngrade = it },
                                )
                                OptionSwitchRow(
                                    label = stringResource(I18nR.string.store_installer_opt_grant_perms),
                                    checked = grantAllPermissions,
                                    onCheckedChange = { grantAllPermissions = it },
                                )
                                OptionSwitchRow(
                                    label = stringResource(I18nR.string.store_installer_opt_replace),
                                    checked = replaceExisting,
                                    onCheckedChange = { replaceExisting = it },
                                )
                                OptionSwitchRow(
                                    label = stringResource(I18nR.string.store_installer_opt_spoof_play),
                                    checked = spoofPlayStore,
                                    onCheckedChange = { spoofPlayStore = it },
                                )
                                OptionSwitchRow(
                                    label = stringResource(I18nR.string.store_installer_opt_all_users),
                                    checked = installAllUsers,
                                    onCheckedChange = { installAllUsers = it },
                                )
                            }
                        }
                    }

                    statusMessage?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }

                    if (isInstalling) {
                        CircularProgressIndicator()
                        Text(stringResource(I18nR.string.hf_store_installing_dots))
                    } else {
                        Button(
                            onClick = {
                                if (selectedFiles.isEmpty()) return@Button
                                isInstalling = true
                                statusMessage = null
                                scope.launch {
                                    val installer = TelosPackageInstaller(context, freezeManager, storeOptions, autoFreeze)
                                    val opts = InstallOptions(
                                        allowDowngrade = allowDowngrade,
                                        replaceExisting = replaceExisting,
                                        grantAllPermissions = grantAllPermissions,
                                        allUsers = installAllUsers,
                                        installerPackageName = if (spoofPlayStore) "com.android.vending" else null,
                                    )
                                    val result = installer.installSplits(selectedFiles, bundle.packageName, opts)
                                    if (result is InstallResult.Success && bundle.obbFiles.isNotEmpty()) {
                                        ApkBundleParser.installObbFiles(bundle.obbFiles, bundle.packageName)
                                    }
                                    isInstalling = false
                                    when (result) {
                                        is InstallResult.Success -> {
                                            Toast.makeText(context, I18nR.string.store_installer_success, Toast.LENGTH_SHORT).show()
                                            if (queueIndex + 1 < uris.size) {
                                                queueIndex++
                                            } else {
                                                onClose()
                                            }
                                        }
                                        is InstallResult.Pending -> {
                                            Toast.makeText(context, I18nR.string.store_installer_pending, Toast.LENGTH_SHORT).show()
                                            if (queueIndex + 1 < uris.size) {
                                                queueIndex++
                                            } else {
                                                onClose()
                                            }
                                        }
                                        is InstallResult.Failed -> {
                                            statusMessage = result.reason
                                            Toast.makeText(context, result.reason, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            },
                            enabled = selectedFiles.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp),
                        ) {
                            Text(
                                if (bundle.splits.size > 1) {
                                    stringResource(I18nR.string.store_installer_install_bundle_btn, selectedFiles.size)
                                } else {
                                    stringResource(I18nR.string.installerx_install_btn)
                                },
                            )
                        }

                        if (bundle.format == BundleFormat.APK && bundle.baseApk != null) {
                            OutlinedButton(
                                onClick = {
                                    val apk = bundle.baseApk!!.file
                                    val fileUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
                                    val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(fileUri, "application/vnd.android.package-archive")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(fallbackIntent)
                                    onClose()
                                },
                                modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp),
                            ) {
                                Text(stringResource(I18nR.string.installerx_fallback_btn))
                            }
                        }

                        if (bundle.format == BundleFormat.APK && bundle.baseApk != null && workProfiles.isNotEmpty()) {
                            Text(stringResource(I18nR.string.work_install_hint), style = MaterialTheme.typography.bodySmall)
                            workProfiles.forEach { profile ->
                                OutlinedButton(
                                    onClick = {
                                        isInstalling = true
                                        scope.launch {
                                            try {
                                                val apk = bundle.baseApk?.file ?: return@launch
                                                val current = profileManager.getProfile(de.mm20.launcher2.profiles.Profile.Type.Work)
                                                if (profiles.none { it == profile } || current == null) {
                                                    Toast.makeText(context, I18nR.string.work_install_no_profile, Toast.LENGTH_LONG).show()
                                                    return@launch
                                                }
                                                val result = de.mm20.launcher2.data.store.installer.WorkProfileApkInstaller(context)
                                                    .install(apk, bundle.packageName, profile.userHandle)
                                                when (result) {
                                                    de.mm20.launcher2.data.store.installer.WorkProfileInstallResult.Success -> {
                                                        Toast.makeText(context, I18nR.string.work_install_success, Toast.LENGTH_LONG).show()
                                                        onClose()
                                                    }
                                                    is de.mm20.launcher2.data.store.installer.WorkProfileInstallResult.Failed ->
                                                        Toast.makeText(context, context.getString(I18nR.string.work_install_failed, result.reason), Toast.LENGTH_LONG).show()
                                                }
                                            } finally {
                                                isInstalling = false
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp),
                                ) {
                                    Text(
                                        if (workProfiles.size == 1) stringResource(I18nR.string.work_install_action)
                                        else stringResource(I18nR.string.work_install_profile, profile.userHandle.hashCode()),
                                    )
                                }
                            }
                        }
                    }
                }

                null -> Unit
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        ) {
            if (uris.size > 1 && queueIndex + 1 < uris.size) {
                OutlinedButton(
                    onClick = { queueIndex++ },
                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                ) {
                    Text(stringResource(I18nR.string.store_installer_skip_next))
                }
            }
            OutlinedButton(
                onClick = onClose,
                modifier = Modifier.sizeIn(minHeight = 48.dp),
            ) {
                Text(stringResource(I18nR.string.hc_cancel))
            }
        }
    }
}

@Composable
private fun OptionSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
