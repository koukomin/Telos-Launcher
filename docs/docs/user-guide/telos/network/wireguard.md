# WireGuard

WireGuard runs inside the Telos Network engine. You do not need a second VPN app, and no kernel module: Telos Network *is* the VPN
and sends the apps you choose into a tunnel.

## Tunnels

- **Add tunnel** offers: **Create new** (by hand: name, private key with a **Generate** button, addresses, DNS servers, MTU, and one or more peers with public key, optional preshared key, endpoint, allowed IPs and keepalive), **Import .conf file**, **Import from QR code image** and **Paste config text**. Imports read the wg-quick format; lines Telos does not need (such as `PostUp` or `Table`) are ignored. Texts above 256 KB are refused.
- Per tunnel: switch it **on**, **Only on mobile data** (on other networks the apps go out directly) and **Block the apps while the tunnel is down** (lockdown, for a switched-on tunnel that is not up; with the tunnel switched off the apps go out directly).
- The screen shows the status (off, connecting, connected, not responding, error), received and sent bytes and the last handshake.
- **Share config** gives the `.conf` text back; it contains the private key. Private and preshared keys are stored encrypted with a key from the Android Keystore.
- A tunnel needs Telos Network to be on. The switch is remembered and applied when it starts.

## Which app uses which tunnel

| Choice | Meaning |
| --- | --- |
| System default | The app uses the tunnel set as system default (chosen on the WireGuard screen); with no default it goes out directly |
| Direct | The app never uses WireGuard, even when a default is set |
| A tunnel | The app always uses this tunnel |

The screen *Per-app assignment* (hub entry *WireGuard per app*) lists your apps with their choice; you can select several apps and assign them at once, and show system apps. Removing a tunnel sends its apps back to *System default*.

## Limits

The tunnel is used only after the firewall allowed a connection. DNS questions of the apps are not sent through the tunnel; they go out directly to the DNS server you chose.


## Torrents through a WireGuard config

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:555204cdeec6b5fa4e63108d1f4fb1c53b8796933e5e9000ea04422ca18073c4 -->

In Settings > Downloads > Network > Proxy, **Torrents through Telos Network WireGuard** lets Telos Transfer and Telos Video send torrent traffic through one of your configs. Telos opens a local HTTP proxy bridged to that config; it exists only while Telos Network is on and the config is connected, otherwise torrents wait and nothing connects directly. It carries TCP only (no DHT or uTP), and other apps on the device could use the local proxy while it runs.

<!-- /coderabbit-ai-generated:v1 -->

A VPN does not make you anonymous: the provider of the tunnel sees your traffic. Only use configurations from providers you trust.

## Two-hop tunnels

The tunnel editor can choose an entry tunnel for an exit tunnel. Traffic is routed through the entry first, then exits through the edited tunnel. The entry must be another single-hop WireGuard configuration with both `0.0.0.0/0` and `::/0` routes. Keep both configurations enabled. Self-links, loops and chains longer than two configurations are rejected.

Telos calls the pinned native engine’s TestHop/Hop API and checks its resulting router before publishing the route. A missing, disabled or unverified entry blocks the configured exit route instead of selecting its direct single-hop path. This Telos-specific link is stored with encrypted-key tunnel settings; standard wg-quick exports do not include it. Compilation and graph-policy unit tests passed. Live native two-server interoperability has not been verified.
