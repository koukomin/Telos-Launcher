package de.mm20.launcher2.store.security

/**
 * Pre-install update diff: what actually changes between the installed app and the candidate
 * APK, computed locally from manifest data.
 * Pure logic, no Android types, so it is unit-testable and reusable by UI and notifications.
 */
data class UpdateDiff(
    val addedPermissions: List<String>,
    val removedPermissions: List<String>,
    val addedDangerousPermissions: List<String>,
    val signerChanged: Boolean,
    val versionCodeDelta: Long?,
    val sizeDeltaBytes: Long?,
    val permissionsComparable: Boolean = true,
    val signersComparable: Boolean = true,
) {
    val hasRiskyChange: Boolean get() = signerChanged || addedDangerousPermissions.isNotEmpty()

    companion object {
        val DANGEROUS = setOf(
            "android.permission.READ_CONTACTS", "android.permission.WRITE_CONTACTS",
            "android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.RECORD_AUDIO", "android.permission.CAMERA",
            "android.permission.READ_SMS", "android.permission.SEND_SMS", "android.permission.RECEIVE_SMS",
            "android.permission.READ_MEDIA_AUDIO", "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE", "android.permission.READ_CALL_LOG",
            "android.permission.POST_NOTIFICATIONS",
            "android.permission.READ_PHONE_STATE", "android.permission.CALL_PHONE",
            "android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO",
            "android.permission.BIND_DEVICE_ADMIN", "android.permission.SYSTEM_ALERT_WINDOW",
            "android.permission.BIND_ACCESSIBILITY_SERVICE", "android.permission.BIND_VPN_SERVICE",
            "android.permission.MANAGE_EXTERNAL_STORAGE", "android.permission.REQUEST_INSTALL_PACKAGES",
        )

        fun compute(
            installedPermissions: Collection<String>?,
            candidatePermissions: Collection<String>?,
            installedSigners: Collection<String>?,
            candidateSigners: Collection<String>?,
            installedVersionCode: Long?,
            candidateVersionCode: Long?,
            installedSizeBytes: Long?,
            candidateSizeBytes: Long?,
        ): UpdateDiff {
            val comparable = installedPermissions != null && candidatePermissions != null
            val added = if (comparable) (candidatePermissions.orEmpty().toSet() - installedPermissions.orEmpty().toSet()).sorted() else emptyList()
            val signersComparable = !installedSigners.isNullOrEmpty() && !candidateSigners.isNullOrEmpty()
            return UpdateDiff(
                addedPermissions = added,
                removedPermissions = if (comparable) (installedPermissions.orEmpty().toSet() - candidatePermissions.orEmpty().toSet()).sorted() else emptyList(),
                addedDangerousPermissions = added.filter { it in DANGEROUS },
                signerChanged = signersComparable && installedSigners.orEmpty().toSet() != candidateSigners.orEmpty().toSet(),
                permissionsComparable = comparable,
                signersComparable = signersComparable,
                versionCodeDelta = if (installedVersionCode != null && candidateVersionCode != null)
                    candidateVersionCode - installedVersionCode else null,
                sizeDeltaBytes = if (installedSizeBytes != null && candidateSizeBytes != null)
                    candidateSizeBytes - installedSizeBytes else null,
            )
        }
    }
}

/** Transparent trust breakdown: every factor visible, never a single opaque score. */
data class TrustFactor(val id: String, val positive: Boolean, val detail: String)

object TrustBreakdown {
    fun evaluate(
        sourceIsHttps: Boolean,
        hashVerified: Boolean?,
        signerContinuity: Boolean?,
        diff: UpdateDiff?,
        hasChangelog: Boolean,
        reproducible: Boolean?,
    ): List<TrustFactor> = buildList {
        add(TrustFactor("source-https", sourceIsHttps, if (sourceIsHttps) "HTTPS source" else "Cleartext source"))
        if (hashVerified != null) add(TrustFactor("hash", hashVerified, if (hashVerified) "SHA-256 matches source digest" else "SHA-256 mismatch"))
        if (signerContinuity != null) add(TrustFactor("signer", signerContinuity, if (signerContinuity) "Same signer as installed" else "Signer changed"))
        if (diff != null) add(
            TrustFactor(
                "permissions", diff.permissionsComparable && diff.addedDangerousPermissions.isEmpty(),
                when {
                    !diff.permissionsComparable -> "Permission comparison unavailable"
                    diff.addedDangerousPermissions.isEmpty() -> "No new listed permission flags"
                    else -> "New listed permission flags: ${diff.addedDangerousPermissions.joinToString()}"
                },
            ),
        )
        add(TrustFactor("changelog", hasChangelog, if (hasChangelog) "Changelog provided" else "No changelog"))
        if (reproducible != null) add(TrustFactor("reproducible", reproducible, if (reproducible) "Reproducible build" else "Not reproducible"))
    }
}
