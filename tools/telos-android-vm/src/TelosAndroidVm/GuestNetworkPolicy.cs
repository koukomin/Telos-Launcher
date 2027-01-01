namespace Telos.AndroidVm;

internal enum GuestNetworkMode { Internet, Isolated, Offline }

/// <summary>
/// Host-side guest NIC policy, captured once for each QEMU process. The legacy
/// "VPN kill switch" preference requests isolation; it cannot detect or allow
/// VPN traffic selectively. QEMU user restrict=on blocks guest IP egress to
/// host/outside, but explicitly configured hostfwd remains available.
/// </summary>
internal static class GuestNetworkPolicy
{
    internal static GuestNetworkMode Resolve(string? profile, bool legacyIsolation)
    {
        if (profile == "offline") return GuestNetworkMode.Offline;
        if (profile == "restricted" || legacyIsolation) return GuestNetworkMode.Isolated;
        // The old 3G/4G options never implemented actual host bandwidth shaping.
        return profile is "unlimited" or "4g" or "3g"
            ? GuestNetworkMode.Internet
            : GuestNetworkMode.Isolated; // An invalid persisted mode must not open guest egress.
    }

    internal static string ProfileId(GuestNetworkMode mode) => mode switch
    {
        GuestNetworkMode.Internet => "unlimited",
        GuestNetworkMode.Isolated => "restricted",
        GuestNetworkMode.Offline => "offline",
        _ => throw new ArgumentOutOfRangeException(nameof(mode))
    };

    internal static bool AllowsAdb(GuestNetworkMode mode) =>
        mode is GuestNetworkMode.Internet or GuestNetworkMode.Isolated;

    // A physical USB Ethernet/Wi-Fi adapter could bypass the virtual NIC policy.
    internal static bool AllowsPhysicalUsb(GuestNetworkMode? mode) => mode == GuestNetworkMode.Internet;

    // Do not automatically load a prior online guest state when isolating or removing its NIC.
    internal static bool AllowsWarmBoot(GuestNetworkMode? mode) => mode == GuestNetworkMode.Internet;

    internal static string BuildQemuArgs(GuestNetworkMode mode, int adbPort)
    {
        // With no explicit networking flags QEMU may create a default user NIC.
        if (mode == GuestNetworkMode.Offline) return "-nic none ";
        if (!AllowsAdb(mode)) throw new ArgumentOutOfRangeException(nameof(mode));
        if (adbPort is < 1 or > 65535) throw new ArgumentOutOfRangeException(nameof(adbPort));
        var restrict = mode == GuestNetworkMode.Isolated ? "on" : "off";
        return $"-netdev user,id=net0,restrict={restrict},hostfwd=tcp:127.0.0.1:{adbPort}-:5555 " +
               "-device virtio-net-pci,netdev=net0 ";
    }

    internal static string Describe(GuestNetworkMode mode) => mode switch
    {
        GuestNetworkMode.Internet => "Internet (user NAT; no rate shaping)",
        GuestNetworkMode.Isolated => "Isolated (guest IP egress blocked; localhost ADB allowed)",
        GuestNetworkMode.Offline => "Offline (no virtual NIC or ADB forwarding)",
        _ => throw new ArgumentOutOfRangeException(nameof(mode))
    };

    internal static string Status(GuestNetworkMode requested, GuestNetworkMode? active)
    {
        if (active == null) return $"Saved for next VM start: {Describe(requested)}.";
        if (active == requested) return $"Active: {Describe(active.Value)}.";
        return $"Active: {Describe(active.Value)}. Requested: {Describe(requested)}. " +
               "Stop and start the VM to apply; the running guest is unchanged.";
    }
}
