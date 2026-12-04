package de.mm20.launcher2.network

import de.mm20.launcher2.backup.FullSnapshotComponent
import de.mm20.launcher2.backup.FullSnapshotGroup
import de.mm20.launcher2.network.api.AppDirectory
import de.mm20.launcher2.network.api.NetworkSettingsValues
import de.mm20.launcher2.network.api.RuleScope
import de.mm20.launcher2.network.impl.BlocklistState
import de.mm20.launcher2.network.impl.DefaultBlocklistController
import de.mm20.launcher2.network.impl.DefaultDnsController
import de.mm20.launcher2.network.impl.DefaultFirewallController
import de.mm20.launcher2.network.impl.DefaultNetworkSettings
import de.mm20.launcher2.network.impl.DnsState
import de.mm20.launcher2.network.impl.FirewallState
import de.mm20.launcher2.network.util.IpUtil
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
internal data class NetworkSnapshot(
    val network: NetworkSettingsValues,
    val firewall: FirewallState,
    val dns: DnsState,
    val blocklists: BlocklistState,
    val packagesByAppId: Map<Int, Set<String>>,
)

internal class NetworkSnapshotComponent(
    private val network: DefaultNetworkSettings,
    private val firewall: DefaultFirewallController,
    private val dns: DefaultDnsController,
    private val blocklists: DefaultBlocklistController,
    private val apps: AppDirectory,
) : FullSnapshotComponent {
    override val id = "network"
    override val group = FullSnapshotGroup.Network
    private val json = de.mm20.launcher2.serialization.Json.Lenient

    override suspend fun backup(toDir: File) {
        apps.refresh()
        val settings = network.current
        val firewallRules = firewall.snapshot()
        val blocklistRules = blocklists.snapshot()
        val scopedIds = (
            firewallRules.ipRules.map { it.scope } +
                firewallRules.domainRules.map { it.scope } +
                blocklistRules.bypass.map { it.scope }
            ).filterIsInstance<RuleScope.App>().map { it.appId }
        val referencedIds = settings.torAppIds + firewallRules.allowedNewApps +
            firewallRules.appRules.map { it.appId } + scopedIds
        val state = NetworkSnapshot(
            settings.copy(
                engineWanted = false, pauseUntilMs = 0, intentBootCount = -1, torWasActive = false,
                wifiDnsBaseline = null, wifiDnsLastApplied = null,
            ),
            firewallRules,
            dns.snapshot(),
            blocklistRules,
            apps.apps.value.filter { it.appId in referencedIds }.associate { it.appId to it.packages.toSet() },
        )
        File(toDir, FILE).writeText(json.encodeToString(NetworkSnapshot.serializer(), state))
    }

    override suspend fun validate(fromDir: File) {
        read(fromDir)
    }

    override suspend fun restore(fromDir: File) {
        val state = read(fromDir)
        apps.refresh()
        val destination = apps.apps.value.associateBy { it.packages.toSet() }
        val mappedIds = state.packagesByAppId.mapNotNull { (old, packages) ->
            destination[packages]?.appId?.takeIf { it != apps.ownAppId }?.let { old to it }
        }.toMap()
        fun scope(old: RuleScope): RuleScope? = when (old) {
            RuleScope.System -> old
            is RuleScope.App -> mappedIds[old.appId]?.let { RuleScope.App(it) }
        }

        network.restoreSnapshot(state.network.copy(torAppIds = state.network.torAppIds.mapNotNull(mappedIds::get).toSet()))
        firewall.restoreSnapshot(state.firewall.copy(
            appRules = state.firewall.appRules.mapNotNull { rule ->
                mappedIds[rule.appId]?.let { rule.copy(appId = it) }
            },
            ipRules = state.firewall.ipRules.mapNotNull { rule -> scope(rule.scope)?.let { rule.copy(scope = it) } },
            domainRules = state.firewall.domainRules.mapNotNull { rule -> scope(rule.scope)?.let { rule.copy(scope = it) } },
            allowedNewApps = state.firewall.allowedNewApps.mapNotNull(mappedIds::get).toSet(),
        ))
        dns.restoreSnapshot(state.dns)
        blocklists.restoreSnapshot(state.blocklists.copy(
            bypass = state.blocklists.bypass.mapNotNull { rule -> scope(rule.scope)?.let { rule.copy(scope = it) } },
        ))
    }

    private fun read(dir: File): NetworkSnapshot =
        json.decodeFromString(NetworkSnapshot.serializer(), File(dir, FILE).readText()).also { state ->
            dns.validateSnapshot(state.dns)
            require(state.network.mtu in 0..9000)
            require(state.network.logMaxEntries in 100..100_000 && state.network.logRetentionDays in 0..365)
            require(state.firewall.appRules.distinctBy { it.appId }.size == state.firewall.appRules.size)
            require(state.firewall.domainRules.all { validDomain(it.domain) })
            require(state.blocklists.bypass.all { validDomain(it.domain) })
            require(state.firewall.nextId > 0 && state.blocklists.nextId > 0)
            require(state.firewall.ipRules.all { IpUtil.parseCidr(it.address) != null && it.port in 0..65535 })
            val firewallIds = state.firewall.ipRules.map { it.id } + state.firewall.domainRules.map { it.id }
            require(firewallIds.all { it in 1 until state.firewall.nextId })
            require(firewallIds.size == firewallIds.toSet().size)
            val bypassIds = state.blocklists.bypass.map { it.id }
            require(bypassIds.all { it in 1 until state.blocklists.nextId })
            require(bypassIds.size == bypassIds.toSet().size)
            require(state.packagesByAppId.values.none { it.isEmpty() })
            require(state.packagesByAppId.values.flatten().let { it.size == it.toSet().size })
        }

    private fun validDomain(domain: String): Boolean {
        val body = domain.removePrefix("*.")
        return domain == IpUtil.normalizeDomain(domain) && body.isNotEmpty() &&
            body.none { it.isWhitespace() || it == '/' || it == '*' }
    }

    private companion object {
        const val FILE = "network.json"
    }
}
