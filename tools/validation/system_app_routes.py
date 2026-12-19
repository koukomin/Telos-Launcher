#!/usr/bin/env python3
"""Catch missing destination handlers: Kotlin compilation cannot detect Nav3 registry gaps."""
from pathlib import Path

from nav3_routes import route_names

ROOT = Path(__file__).resolve().parents[2]
UI = ROOT / 'app/ui/src/main/java/de/mm20/launcher2/ui'
DESTINATIONS = (
    'SystemDashboardRoute', 'SystemAppDetailsRoute', 'NetworkPackageFirewallRoute',
    'NetworkFirewallRoute', 'NetworkWebAppsRoute',
    'NetworkScanRoute', 'NextDnsRoute', 'SavedWifiPasswordsRoute',
    'FreezeSettingsRoute', 'FreezeDashboardRoute', 'DeviceOwnerSetupRoute',
    'AppearanceSettingsRoute', 'FlashlightRoute', 'TelosKeyboardRoute',
    'DynamicIslandSettingsRoute',
)
for host in ('settings/SettingsActivity.kt', 'launcher/scaffold/components/TelosAppPageComponent.kt'):
    source = (UI / host).read_text()
    missing = set(DESTINATIONS) - route_names(source)
    assert not missing, f'{host}: missing System management destinations: {sorted(missing)}'
print('System app management destinations registered in standalone and embedded hosts.')
