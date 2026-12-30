using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;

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
        bool hasRender = PlatformInfo.IsLinux && Directory.Exists("/dev/dri") &&
                         Directory.GetFiles("/dev/dri", "renderD*").Length > 0;
        bool hasUdmabuf = PlatformInfo.IsLinux && File.Exists("/dev/udmabuf");
        bool supportsGl = false;
        bool supportsVenus = false;

        try
        {
            var help = RunCapture(qemuPath, new[] { "-device", "virtio-vga-gl,help" });
            if (!string.IsNullOrWhiteSpace(help) && help.Contains("virtio-vga-gl", StringComparison.OrdinalIgnoreCase))
            {
                supportsGl = true;
                supportsVenus = help.Contains("venus", StringComparison.OrdinalIgnoreCase);
            }
            if (!supportsGl && PlatformInfo.IsArm64)
            {
                var armHelp = RunCapture(qemuPath, new[] { "-device", "virtio-gpu-gl-pci,help" });
                if (!string.IsNullOrWhiteSpace(armHelp) && armHelp.Contains("virtio-gpu-gl-pci", StringComparison.OrdinalIgnoreCase))
                {
                    supportsGl = true;
                    supportsVenus = armHelp.Contains("venus", StringComparison.OrdinalIgnoreCase);
                }
            }
        }
        catch { }

        string rec = "virtio-2d";
        string summary;
        if (PlatformInfo.IsLinux && hasRender && supportsVenus && hasUdmabuf)
        {
            rec = "venus";
            summary = "Linux GPU render node + /dev/udmabuf + Venus Vulkan ready (best 3D gaming).";
        }
        else if (PlatformInfo.IsLinux && hasRender && supportsGl)
        {
            rec = "virgl";
            summary = "Linux VirGL OpenGL 3D acceleration ready (note: headless VNC uses 2D; SDL/EGL window recommended for GL).";
        }
        else if (PlatformInfo.IsWindows)
        {
            rec = "virtio-2d";
            summary = "Windows: VirtIO 2D default active. For hardware 3D games, pair with ANGLE/GL-capable QEMU build.";
        }
        else if (PlatformInfo.IsMacOS)
        {
            rec = "virtio-2d";
            summary = "macOS: VirtIO 2D default active with HVF CPU acceleration (Metal/ANGLE requires external GL QEMU build).";
        }
        else
        {
            summary = "Using reliable VirtIO 2D fallback (VirGL/Venus requires Mesa + virglrenderer + /dev/dri/renderD*).";
        }

        return new GpuProbeResult(hasRender, hasUdmabuf, supportsGl, supportsVenus, rec, summary);
    }

    public static (string VgaArgs, string EffectiveMode) BuildGraphicsArgs(VmConfig cfg, string qemuPath)
    {
        if (!cfg.EnableGpuAcceleration)
            return (PlatformInfo.IsArm64 ? "-device virtio-gpu-pci " : "-vga std ", "std");

        var mode = (cfg.GpuBackend ?? "auto").Trim().ToLowerInvariant();
        if (mode == "virtio-2d")
            return (PlatformInfo.IsArm64 ? "-device virtio-gpu-pci " : "-vga virtio ", "virtio-2d");

        // Embedded VNC mode cannot bind direct EGL gl=on without a native GL context in headless mode;
        // use GL flags only when the user explicitly opts into virgl/venus (e.g. external GL window/headless EGL).
        var probe = ProbeGraphics(qemuPath);
        var chosen = mode == "auto" ? "virtio-2d" : mode;

        if (chosen == "venus" && probe.QemuSupportsVenus && probe.HasUdmabuf && probe.HasRenderNode)
        {
            var dev = PlatformInfo.IsArm64
                ? "-device virtio-gpu-gl-pci,blob=on,hostmem=2G,venus=on "
                : "-device virtio-vga-gl,blob=on,hostmem=2G,venus=on ";
            return (dev, "venus");
        }
        if (chosen == "virgl" && probe.QemuSupportsGl && probe.HasRenderNode)
        {
            var dev = PlatformInfo.IsArm64
                ? "-device virtio-gpu-gl-pci "
                : "-device virtio-vga-gl ";
            return (dev, "virgl");
        }
        return (PlatformInfo.IsArm64 ? "-device virtio-gpu-pci " : "-vga virtio ", "virtio-2d");
    }

    public static bool QemuSupportsDevice(string qemuPath, string deviceName)
    {
        var outp = RunCapture(qemuPath, new[] { "-device", "help" });
        return !string.IsNullOrEmpty(outp) && outp.Contains(deviceName, StringComparison.OrdinalIgnoreCase);
    }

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

        var micFlags = cfg.EnableMicPassthrough ? ",in.frequency=48000,in.channels=1" : "";
        var audioDevObj = backend == "none"
            ? "-audiodev none,id=snd0 "
            : $"-audiodev {backend},id=snd0,out.frequency=48000{micFlags} ";

        if (QemuSupportsDevice(qemuPath, "virtio-sound-pci"))
            return audioDevObj + "-device virtio-sound-pci,audiodev=snd0 ";

        if (PlatformInfo.IsArm64)
            return string.Empty;

        return audioDevObj + "-device ich9-intel-hda -device hda-duplex,audiodev=snd0 ";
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
            var txt = RunCapture("id", new[] { "-u" }).Trim();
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

    private static string RunCapture(string exe, IReadOnlyList<string> args)
    {
        try
        {
            var psi = new ProcessStartInfo
            {
                FileName = exe,
                CreateNoWindow = true,
                UseShellExecute = false,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            foreach (var a in args) psi.ArgumentList.Add(a);
            using var p = Process.Start(psi);
            if (p == null) return string.Empty;
            var txt = p.StandardOutput.ReadToEnd();
            p.WaitForExit(5000);
            return txt;
        }
        catch { return string.Empty; }
    }
}
