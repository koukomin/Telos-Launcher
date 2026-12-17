#!/usr/bin/env python3
"""Check static Recents metadata and virtual-app navigation registrations."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

from nav3_routes import route_names

root = Path(__file__).resolve().parents[2]
android = '{http://schemas.android.com/apk/res/android}'
contract = (root / 'core/base/src/main/java/de/mm20/launcher2/applock/SettingsDeepLinkContract.kt').read_text()
body = contract.split('fun virtualAppTaskId(', 1)[1].split('/** Alias metadata', 1)[0]
identities = set(re.findall(r'"([a-z_]+)"', body)) - {'settings'}
# Route literals contain a slash, and the tab value "messages" is also its task identity.
manifest = ET.parse(root / 'app/ui/src/main/AndroidManifest.xml').getroot()
application = manifest.find('application')
assert application is not None
aliases = {item.get(android + 'name').removeprefix('.settings.TelosApp_'): item
           for item in application.findall('activity-alias')
           if item.get(android + 'name', '').startswith('.settings.TelosApp_')}
legacy_identities = {'aether'}
assert legacy_identities <= aliases.keys() and not (legacy_identities & identities)
active_aliases = {key: value for key, value in aliases.items() if key not in legacy_identities}
assert identities == active_aliases.keys(), (identities - active_aliases.keys(), active_aliases.keys() - identities)
legacy = aliases['aether']
assert legacy.get(android + 'targetActivity') == '.settings.TelosAppActivity'
assert legacy.get(android + 'exported') == 'false'
assert legacy.get(android + 'label') == '@string/settings'
assert legacy.get(android + 'icon') == '@drawable/ic_app_system_full'
# Index drawable names once instead of recursively searching for every alias.
drawable_names = {path.name for path in root.glob('*/**/src/main/res/drawable/*.xml')}
for identity, alias in active_aliases.items():
    assert alias.get(android + 'targetActivity') == '.settings.TelosAppActivity', identity
    assert alias.get(android + 'exported') == 'false', identity
    assert alias.get(android + 'label', '').startswith('@string/'), identity
    assert alias.get(android + 'label') not in {'@string/settings', '@string/app_name'}, identity
    icon = alias.get(android + 'icon', '').removeprefix('@drawable/')
    assert icon and f'{icon}.xml' in drawable_names, identity
print(f'Static Recents metadata verified for {len(active_aliases)} virtual-app task identities and one legacy alias.')

ui = root / 'app/ui/src/main/java/de/mm20/launcher2/ui'
embedded = (ui / 'launcher/scaffold/components/TelosAppPageComponent.kt').read_text()
embedded_roots = embedded.split('fun rootRoute(', 1)[1].split('fun canEmbed(', 1)[0]

roots = {route.rsplit('.', 1)[-1]
         for route in re.findall(r'"telos_[^"]+"\s*->\s*([\w.]+)', embedded_roots)}
assert roots, 'No embedded virtual-app roots found'
missing = roots - route_names(embedded)
assert not missing, f'Embedded virtual-app roots missing destinations: {sorted(missing)}'
standalone = (ui / 'settings/SettingsActivity.kt').read_text()
missing = {'BackupRoute', 'SyncRoute', 'TelosContactsRoute', 'GamesRoute'} - route_names(standalone)
assert not missing, f'Standalone virtual apps missing destinations: {sorted(missing)}'
print(f'Navigation checked for {len(roots)} embedded destinations and standalone Backup, Sync, Contacts and Games.')
