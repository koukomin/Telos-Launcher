using System.Diagnostics;
using System.Reflection;
using System.Text.RegularExpressions;
using Telos.AndroidVm;

internal static class HostToolProbeTests
{
    internal static async Task ProcessFixtures(string work)
    {
        var normal = await RunFixture("normal");
        Check(normal.Succeeded && normal.Stdout.Contains("virtio-vga-gl") &&
              normal.Stderr.Length == 120_000, "both pipes drained and exit checked");
        Check(QemuHelpPolicy.DeviceListed(normal, "virtio-vga-gl"), "exact device in valid stdout");
        var nonzero = await RunFixture("nonzero");
        Check(nonzero.ExitCode == 7 && !nonzero.Succeeded &&
              !QemuHelpPolicy.DeviceListed(nonzero, "virtio-vga-gl"), "nonzero result does not advertise a device");
        var huge = await RunFixture("huge");
        Check(huge.Truncated && !huge.Succeeded && huge.Stdout.Length == HostToolProbe.MaxCaptureChars,
              "oversized output cannot prove a capability");

        string marker = Path.Combine(work, "host-probe-child.pid");
        var timer = Stopwatch.StartNew();
        var timeout = await RunFixture("hang", marker);
        Check(timeout.TimedOut && !timeout.Succeeded && timer.Elapsed < TimeSpan.FromSeconds(8), "bounded timeout");
        Check(File.Exists(marker), "synthetic hanging child reached fixture");
        int pid = int.Parse(File.ReadAllText(marker));
        bool survived;
        try { using var child = Process.GetProcessById(pid); survived = !child.HasExited; }
        catch (ArgumentException) { survived = false; }
        Check(!survived, "timed-out owned synthetic child was terminated");

        var absent = await HostToolProbe.RunAsync(Path.Combine(work, "does-not-exist"), [], TimeSpan.FromSeconds(1));
        Check(!absent.Succeeded, "failed spawn is not successful capability");
    }

    private static Task<HostToolProbeResult> RunFixture(string mode, string? marker = null)
    {
        string exe = Environment.ProcessPath ?? throw new Exception("Test process path unavailable");
        var arguments = new List<string>();
        // dotnet DLL launches use the actual assembly; native apphost launches
        // accept fixture arguments directly. No shell or real QEMU is involved.
        if (Path.GetFileNameWithoutExtension(exe).Equals("dotnet", StringComparison.OrdinalIgnoreCase))
            arguments.Add(Assembly.GetExecutingAssembly().Location);
        arguments.Add("--host-probe-fixture");
        arguments.Add(mode);
        if (marker != null) arguments.Add(marker);
        return HostToolProbe.RunAsync(exe, arguments, TimeSpan.FromSeconds(mode == "hang" ? 2 : 5));
    }

    internal static async Task RunFixtureMain(string[] args)
    {
        switch (args[1])
        {
            case "normal":
                Console.Error.Write(new string('e', 120_000));
                Console.WriteLine("name \"virtio-vga-gl\", bus PCI");
                break;
            case "nonzero":
                Console.WriteLine("name \"virtio-vga-gl\", bus PCI");
                Environment.ExitCode = 7;
                break;
            case "huge":
                Console.Write(new string('x', 2 * HostToolProbe.MaxCaptureChars));
                break;
            case "hang":
                File.WriteAllText(args[2], Environment.ProcessId.ToString());
                await Task.Delay(Timeout.InfiniteTimeSpan);
                break;
            default:
                Environment.ExitCode = 2;
                break;
        }
    }

    internal static Task HelpAndGraphics()
    {
        HostToolProbeResult Good(string stdout, string stderr = "") => new(0, stdout, stderr, false, false);
        Check(QemuHelpPolicy.DeviceListed(Good("", "name \"virtio-gpu-gl-pci\", bus PCI"), "virtio-gpu-gl-pci"),
            "QEMU device listing on either pipe");
        Check(!QemuHelpPolicy.DeviceListed(Good("name \"virtio-gpu-gl-pci-other\", bus PCI"), "virtio-gpu-gl-pci"),
            "reject suffix substring");
        Check(!QemuHelpPolicy.DeviceListed(Good("name \"other\", desc \"virtio-gpu-gl-pci\""), "virtio-gpu-gl-pci"),
            "reject description substring");
        Check(!QemuHelpPolicy.DeviceListed(Good("qemu: 'virtio-gpu-gl-pci' is not a valid device model name"), "virtio-gpu-gl-pci"),
            "reject diagnostic even if QEMU exits zero");
        Check(!QemuHelpPolicy.DeviceListed(Good("name \"virtio-gpu-gl-pci\", no-user"), "virtio-gpu-gl-pci"),
            "not a user-creatable device");
        var props = Good("virtio-gpu-gl-pci options:\n venus=<bool>\n blob=<bool>\n hostmem=<size>");
        foreach (var prop in new[] {"venus", "blob", "hostmem"})
            Check(QemuHelpPolicy.DeviceHasProperty(props, "virtio-gpu-gl-pci", prop), "exact option " + prop);
        Check(!QemuHelpPolicy.DeviceHasProperty(props, "virtio-vga-gl", "venus"), "wrong model header");
        Check(!QemuHelpPolicy.DeviceHasProperty(Good("virtio-gpu-gl-pci options:\n feature=<str> - supports venus"), "virtio-gpu-gl-pci", "venus"),
            "description is not an option");
        foreach (bool arm in new[] { false, true })
        foreach (string request in new[] {"auto", "virtio-2d", "virgl", "venus"})
        {
            var selected = EmbeddedGraphicsPolicy.Select(arm, true, request);
            Check(selected.Args == (arm ? "-device virtio-gpu-pci " : "-vga virtio ") &&
                  selected.DeviceMode == "virtio-2d", "headless exact 2D args");
            Check(selected.Deferred3d == (request is "virgl" or "venus" ? request : null),
                "3D request retained explicitly, not represented as active");
        }
        Check(EmbeddedGraphicsPolicy.Select(false, false, "venus") == new EmbeddedGraphicsSelection("-vga std ", "std", null),
              "disabled x86 GPU selects standard VGA");
        Check(EmbeddedGraphicsPolicy.Select(true, false, "virgl") == new EmbeddedGraphicsSelection("-device virtio-gpu-pci ", "virtio-2d", null),
              "ARM required virtual display is correctly described");
        return Task.CompletedTask;
    }

    internal static Task LocalizationCoverage()
    {
        var languages = Localization.SupportedLanguages.Where(x => x.Code != "auto").Select(x => x.Code).ToHashSet();
        Check(languages.SetEquals(VmGraphicsText.Catalog.Keys), "all supported desktop languages");
        var ids = Enum.GetValues<VmGraphicsTextId>();
        string[] english = VmGraphicsText.Catalog["en"];
        var previous = Localization.CurrentCode;
        try
        {
            foreach (var language in languages)
            {
                Localization.Apply(language);
                var rows = VmGraphicsText.Catalog[language];
                Check(rows.Length == ids.Length, language + ": every message");
                foreach (var id in ids)
                {
                    int i = (int)id;
                    Check(!string.IsNullOrWhiteSpace(rows[i]) && (language == "en" || rows[i] != english[i]), language + ": translated " + id);
                    string[] Placeholders(string value) => Regex.Matches(value, @"\{(\d+)\}").Select(m => m.Groups[1].Value).Order().ToArray();
                    Check(Placeholders(rows[i]).SequenceEqual(Placeholders(english[i])), language + ": format " + id);
                    Check(!string.IsNullOrWhiteSpace(VmGraphicsText.T(id, "arg0", "arg1")), language + ": formatted " + id);
                }
            }
        }
        finally { Localization.Apply(previous); }
        return Task.CompletedTask;
    }

    private static void Check(bool value, string message)
    {
        if (!value) throw new Exception(message);
    }
}
