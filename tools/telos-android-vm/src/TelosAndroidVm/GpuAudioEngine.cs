using System.IO;
using System.Runtime.InteropServices;

using GpuText = Telos.AndroidVm.VmGraphicsText;
using GpuId = Telos.AndroidVm.VmGraphicsTextId;

namespace Telos.AndroidVm;

public sealed record GpuProbeResult(bool HasRenderNode, bool HasUdmabuf, bool QemuSupportsGl, bool QemuSupportsVenus, string RecommendedMode, string Summary);

/// <summary>
/// Probes and builds safe cross-platform QEMU graphics (VirGL / Venus Vulkan / VirtIO 2D),
/// audio (VirtIO-Sound + PipeWire/WASAPI/CoreAudio + Mic), and virtual camera bridge flags.
/// </summary>
public static class GpuAudioEngine
{
    public static GpuProbeResult ProbeGraphics(string qemuPath)
    {
        // Presence is intentionally not called access, acceleration or driver readiness.
        bool hasRender = HasRenderNode();
        bool hasUdmabuf = PlatformInfo.IsLinux && File.Exists("/dev/udmabuf");
        string device = PlatformInfo.IsArm64 ? "virtio-gpu-gl-pci" : "virtio-vga-gl";
        var listing = HostToolProbe.Run(qemuPath, ["-device", "help"], TimeSpan.FromSeconds(5));
        bool supportsGl = QemuHelpPolicy.DeviceListed(listing, device);
        bool supportsVenus = false;
        if (supportsGl)
        {
            // Venus needs the Venus, blob and hostmem properties on this exact
            // device; the existence of these flags does not validate drivers.
            var props = HostToolProbe.Run(qemuPath, ["-device", device + ",help"], TimeSpan.FromSeconds(5));
            supportsVenus = QemuHelpPolicy.DeviceHasProperty(props, device, "venus") &&
                QemuHelpPolicy.DeviceHasProperty(props, device, "blob") &&
                QemuHelpPolicy.DeviceHasProperty(props, device, "hostmem");
        }
        string summary = !listing.Succeeded
            ? GpuText.T(GpuId.ProbeUnknown)
            : supportsVenus ? GpuText.T(GpuId.ProbeVenus, device)
            : supportsGl ? GpuText.T(GpuId.ProbeGl, device)
            : GpuText.T(GpuId.ProbeNoGl, device);
        if (PlatformInfo.IsLinux)
            summary += " " + GpuText.T(GpuId.Nodes,
                GpuText.T(hasRender ? GpuId.Detected : GpuId.NotDetected),
                GpuText.T(hasUdmabuf ? GpuId.Detected : GpuId.NotDetected));
        return new GpuProbeResult(hasRender, hasUdmabuf, supportsGl, supportsVenus, "virtio-2d", summary);
    }

    [DllImport("winmm.dll")]
    private static extern uint waveOutGetNumDevs();

    [DllImport("winmm.dll")]
    private static extern uint waveInGetNumDevs();

    private static bool HasWindowsAudioOutput()
    {
        if (!PlatformInfo.IsWindows) return true;
        try { return waveOutGetNumDevs() > 0; }
        catch { return false; }
    }

    private static bool HasWindowsAudioInput()
    {
        if (!PlatformInfo.IsWindows) return true;
        try { return waveInGetNumDevs() > 0; }
        catch { return false; }
    }

    private static bool HasRenderNode()
    {
        if (!PlatformInfo.IsLinux) return false;
        try { return Directory.Exists("/dev/dri") && Directory.EnumerateFiles("/dev/dri", "renderD*").Any(); }
        catch { return false; }
    }

    internal static EmbeddedGraphicsSelection BuildGraphicsArgs(VmConfig cfg) =>
        EmbeddedGraphicsPolicy.Select(PlatformInfo.IsArm64, cfg.EnableGpuAcceleration, cfg.GpuBackend);

    public static bool QemuSupportsDevice(string qemuPath, string deviceName) =>
        QemuHelpPolicy.DeviceListed(HostToolProbe.Run(qemuPath, ["-device", "help"], TimeSpan.FromSeconds(5)), deviceName);

    public static string BuildAudioArgs(VmConfig cfg, string qemuPath)
    {
        if (!cfg.EnableAudio) return string.Empty;

        var backend = (cfg.AudioBackend ?? "auto").Trim().ToLowerInvariant();
        if (backend == "auto")
        {
            if (PlatformInfo.IsLinux) backend = DetectLinuxAudioBackend();
            else if (PlatformInfo.IsWindows) backend = "dsound";
            else if (PlatformInfo.IsMacOS) backend = "coreaudio";
            else backend = "none";
        }
        if (backend is not ("pipewire" or "pa" or "alsa" or "dsound" or "coreaudio" or "sdl" or "none"))
            backend = "none";

        // On Windows, QEMU's DirectSound backend crashes on startup if no capture/recording
        // device is available (or blocked by privacy settings) whenever a duplex/capture codec
        // is attached. Probe endpoints safely and use playback-only hda-output when mic is off.
        if (PlatformInfo.IsWindows && backend == "dsound" && !HasWindowsAudioOutput())
            backend = "none";

        var useCapture = cfg.EnableMicPassthrough && (!PlatformInfo.IsWindows || HasWindowsAudioInput());
        var micFlags = useCapture ? ",in.frequency=48000,in.channels=1" : "";
        var audioDevObj = backend == "none"
            ? "-audiodev none,id=snd0 "
            : $"-audiodev {backend},id=snd0,out.frequency=48000{micFlags} ";

        if (PlatformInfo.IsWindows && backend == "dsound" && !useCapture && !PlatformInfo.IsArm64)
            return audioDevObj + "-device ich9-intel-hda -device hda-output,audiodev=snd0 ";

        if (backend == "none")
        {
            if (PlatformInfo.IsArm64) return string.Empty;
            return audioDevObj + "-device ich9-intel-hda -device hda-output,audiodev=snd0 ";
        }

        if (QemuSupportsDevice(qemuPath, "virtio-sound-pci"))
            return audioDevObj + "-device virtio-sound-pci,audiodev=snd0 ";
        if (PlatformInfo.IsArm64)
            return string.Empty;
        return audioDevObj + (useCapture
            ? "-device ich9-intel-hda -device hda-duplex,audiodev=snd0 "
            : "-device ich9-intel-hda -device hda-output,audiodev=snd0 ");
    }

    private static string DetectLinuxAudioBackend()
    {
        var runtimeDir = Environment.GetEnvironmentVariable("XDG_RUNTIME_DIR") ?? $"/run/user/{GetLinuxUid()}";
        if (File.Exists(Path.Combine(runtimeDir, "pipewire-0"))) return "pipewire";
        if (Directory.Exists(Path.Combine(runtimeDir, "pulse"))) return "pa";
        return "alsa";
    }

    private static string GetLinuxUid()
    {
        try
        {
            var result = HostToolProbe.Run("id", ["-u"], TimeSpan.FromSeconds(3));
            var txt = result.Succeeded ? result.Stdout.Trim() : "";
            return string.IsNullOrWhiteSpace(txt) ? "1000" : txt;
        }
        catch { return "1000"; }
    }

    public static string CheckVirtualCameraBridge()
    {
        if (PlatformInfo.IsLinux)
        {
            var videoNodes = Directory.Exists("/dev") ? Directory.GetFiles("/dev", "video*") : Array.Empty<string>();
            var hasLoopback = File.Exists("/sys/module/v4l2loopback/refcnt");
            return videoNodes.Length > 0
                ? $"Linux: {videoNodes.Length} host video node(s) ({string.Join(", ", videoNodes.Take(4))}), v4l2loopback={(hasLoopback ? "loaded" : "not loaded")}."
                : "Linux: no /dev/video* host webcam detected.";
        }
        if (PlatformInfo.IsWindows)
            return "Windows: use external USB webcam with WinUSB/UsbDk passthrough, or OBS Virtual Camera for host bridge workflows.";
        if (PlatformInfo.IsMacOS)
            return "macOS: external USB webcam works best with usb-host (built-in FaceTime cameras are restricted by SIP/privacy).";
        return "Host camera bridge check not available on this OS.";
    }

}
