# Desktop, Overlays & Web Apps

Telos provides floating launcher, overlays, web apps, and context profile integration.

## Floating launcher

The floating launcher provides a quick-access sidebar and overlay tools across any application.

## Context profiles

Context profiles allow customizing launcher gestures, widgets, and freeze profiles dynamically based on device state.

## Web apps

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:21fb8146a32cdc7d33777bdfe83ae86f598669496d69b8d0caf76135ed0e31b7 -->

Web apps allow running progressive web applications directly inside Telos with custom CSS, isolated storage, and quick shortcuts.

In **Settings → Web app shortcuts → Browsing**, enable **Telos theme** to style the embedded
browser controls and standard website form controls with the current launcher colors. It is off by
default. Site-specific styles may override it; your custom CSS takes precedence. External Custom
Tabs browsers are unaffected. Tap the web app name in the toolbar to choose another shortcut.

Switching a shortcut to protected reading closes any previously embedded view of it. The viewer also discards cached views when a shortcut is removed or is no longer available for switching. Protected reading requires the selected Tor or WireGuard connection and displays HTTPS pages as text. Redirects stay on the same HTTPS host and port. If a site has moved, edit the shortcut to use its new HTTPS address directly.

Notifications sent by a loaded web app stay separate from those of other shortcuts. A site can replace its own notification by reusing its tag; notifications without a tag are shown separately. Turning notifications off for a shortcut also stops new notifications from its already open page. Open web apps can also post via an existing service worker registration. Supported WebViews receive the notification bridge before scripts run on the shortcut’s own origin. For a public HTTPS shortcut, enable notifications in its settings, then choose **Check for updates · Background** in the open web app menu. Telos checks roughly hourly on unmetered networks when the battery is sufficient; Android can defer a check. The first successful check records a baseline. If the server confirms the page is unchanged, Telos skips downloading its body. A later change to the response body shows an update notification. Only small HTML and plain text pages are checked, without cookies, scripts or redirects. Hidden, locked and protected reader shortcuts are skipped. Turn the option off to stop checks. If the address changes, turn the option off and on again to watch the new address.

<!-- /coderabbit-ai-generated:v1 -->

## Dynamic Island

Dynamic Island is an opt-in pill drawn over other apps (`SYSTEM_ALERT_WINDOW`). It is off until you enable it in **Settings → Dynamic Island** (also from **Telos System** → Your Android hub). A tap expands the pill. Media shows play/pause and skip. Flashlight can be turned off from the expanded pill.

It shows one live item at a time, highest score first:

| Source | Score | Needs |
| --- | --- | --- |
| Active call | 100 | Phone state |
| Timer | 80 | Notification access for clock-app timers |
| Notification | 70 | Notification access |
| Flashlight | 65 | Torch on |
| Playing media | 50 | Media session (Telos Music, Radio, TV and others) |
| Next alarm (within 1 hour) | 45 | System next-alarm clock |
| Calendar (next 6 hours) | 40 | Calendar permission |
| Paused media | 35 | Media session with a title |
| Charging | 20 | Charging |
| Silent / vibrate | 15 | Ringer mode |
| VPN | 10 | Active VPN, including Telos Network |

Each source has its own switch. Overlay, phone, notification access and calendar are requested only for those sources. Screen Recorder does not yet appear on the island.

## Desktop mode

Android desktop and Dex-style windowing controls for external displays and desktop environments.
