using Telos.AndroidVm;

internal static class GuestNetworkPolicyTests
{
    private static void Assert(bool condition, string message)
    {
        if (!condition) throw new Exception(message);
    }

    internal static Task Modes()
    {
        Assert(GuestNetworkPolicy.Resolve("unlimited", false) == GuestNetworkMode.Internet, "Normal NAT");
        Assert(GuestNetworkPolicy.Resolve("4g", false) == GuestNetworkMode.Internet, "Legacy 4G is not shaped");
        Assert(GuestNetworkPolicy.Resolve("3g", false) == GuestNetworkMode.Internet, "Legacy 3G is not shaped");
        Assert(GuestNetworkPolicy.Resolve("unlimited", true) == GuestNetworkMode.Isolated, "Legacy isolation");
        Assert(GuestNetworkPolicy.Resolve("restricted", false) == GuestNetworkMode.Isolated, "Explicit isolation");
        Assert(GuestNetworkPolicy.Resolve("offline", true) == GuestNetworkMode.Offline, "Offline takes priority");
        Assert(GuestNetworkPolicy.Resolve("unknown", false) == GuestNetworkMode.Isolated, "Invalid profile must not open egress");
        Assert(GuestNetworkPolicy.BuildQemuArgs(GuestNetworkMode.Internet, 5557) ==
               "-netdev user,id=net0,restrict=off,hostfwd=tcp:127.0.0.1:5557-:5555 -device virtio-net-pci,netdev=net0 ", "Online args");
        Assert(GuestNetworkPolicy.BuildQemuArgs(GuestNetworkMode.Isolated, 5557) ==
               "-netdev user,id=net0,restrict=on,hostfwd=tcp:127.0.0.1:5557-:5555 -device virtio-net-pci,netdev=net0 ", "Restricted args");
        Assert(GuestNetworkPolicy.BuildQemuArgs(GuestNetworkMode.Offline, 0) == "-nic none ", "Offline must override default NIC");
        Assert(!GuestNetworkPolicy.AllowsAdb(GuestNetworkMode.Offline), "No offline ADB setup");
        Assert(GuestNetworkPolicy.AllowsAdb(GuestNetworkMode.Isolated), "Loopback control channel stays available");
        Assert(!GuestNetworkPolicy.AllowsPhysicalUsb(GuestNetworkMode.Isolated) &&
               !GuestNetworkPolicy.AllowsPhysicalUsb(GuestNetworkMode.Offline) &&
               !GuestNetworkPolicy.AllowsPhysicalUsb(null), "USB cannot bypass isolated policy");
        Assert(GuestNetworkPolicy.AllowsPhysicalUsb(GuestNetworkMode.Internet), "Online USB unchanged");
        Assert(!GuestNetworkPolicy.AllowsWarmBoot(GuestNetworkMode.Isolated) &&
               !GuestNetworkPolicy.AllowsWarmBoot(GuestNetworkMode.Offline), "No old automatic online snapshot");
        return Task.CompletedTask;
    }

    internal static Task ActiveVsPending()
    {
        var captured = GuestNetworkPolicy.Resolve("unlimited", false);
        var requested = GuestNetworkPolicy.Resolve("offline", false);
        Assert(captured == GuestNetworkMode.Internet, "Policy captured at launch");
        var pending = GuestNetworkPolicy.Status(requested, captured);
        Assert(pending.Contains("Active: Internet") && pending.Contains("Requested: Offline") &&
               pending.Contains("Stop and start") && pending.Contains("running guest is unchanged"),
               "Do not claim isolation already active");
        Assert(GuestNetworkPolicy.Status(requested, null).Contains("Saved for next VM start"), "Stopped state");
        Assert(GuestNetworkPolicy.Status(requested, requested).StartsWith("Active: Offline"), "Only actual mode active");
        return Task.CompletedTask;
    }
}
