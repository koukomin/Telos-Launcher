package de.mm20.launcher2.network

import de.mm20.launcher2.backup.FullSnapshotComponent
import de.mm20.launcher2.network.api.AppDirectory
import de.mm20.launcher2.network.api.BlocklistController
import de.mm20.launcher2.network.api.DnsController
import de.mm20.launcher2.network.api.FirewallController
import de.mm20.launcher2.network.api.LogController
import de.mm20.launcher2.network.api.NetworkSettings
import de.mm20.launcher2.network.api.WireguardController
import de.mm20.launcher2.network.api.WireguardLocalProxy
import de.mm20.launcher2.network.impl.DefaultAppDirectory
import de.mm20.launcher2.network.impl.DefaultBlocklistController
import de.mm20.launcher2.network.impl.DefaultDnsController
import de.mm20.launcher2.network.impl.DefaultFirewallController
import de.mm20.launcher2.network.impl.DefaultLogController
import de.mm20.launcher2.network.impl.DefaultNetworkSettings
import de.mm20.launcher2.network.impl.DefaultWireguardController
import de.mm20.launcher2.network.impl.DefaultWireguardLocalProxy
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * Telos Network. Every part is registered under its interface from the `api` package, so another
 * implementation only has to replace the matching line here.
 */
val networkModule = module {
    factory<FullSnapshotComponent>(named<NetworkSnapshotComponent>()) {
        NetworkSnapshotComponent(
            get(),
            get(),
            get(),
            get(),
            get(),
        )
    }
    single { de.mm20.launcher2.network.nextdns.NextDnsRepository(androidContext()) }
    single { de.mm20.launcher2.network.privatedns.PrivateDnsController() }
    single { de.mm20.launcher2.network.tor.TorController(androidContext(), get()) }
    single { de.mm20.launcher2.network.tailscale.TailscaleController(androidContext()) }
    single { DefaultNetworkSettings(androidContext()) } bind NetworkSettings::class
    single<AppDirectory> { DefaultAppDirectory(androidContext()) }
    single<LogController> { DefaultLogController(androidContext(), get(), get()) }
    single { DefaultBlocklistController(androidContext()) } bind BlocklistController::class
    single { DefaultFirewallController(androidContext(), get(), get()) } bind FirewallController::class
    single { DefaultDnsController(androidContext()) } bind DnsController::class
    single<de.mm20.launcher2.network.api.ProxyController> { de.mm20.launcher2.network.impl.DefaultProxyController(androidContext()) }
    single<WireguardController> { DefaultWireguardController(androidContext()) }
    single<WireguardLocalProxy> { DefaultWireguardLocalProxy(get()) }
    single {
        NetworkEngine(
            context = androidContext(),
            settings = get(),
            components = listOf(get<DnsController>(), get<WireguardController>(), get<BlocklistController>(), get<WireguardLocalProxy>(), get<de.mm20.launcher2.network.tor.TorController>(), get<de.mm20.launcher2.network.api.ProxyController>()),
        )
    }
    single { de.mm20.launcher2.network.vpn.ExternalVpnMonitor(androidContext(), get()) }
}
