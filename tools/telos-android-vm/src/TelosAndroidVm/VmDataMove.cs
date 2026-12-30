using System.IO;

namespace Telos.AndroidVm;

internal static class VmDataMove
{
    internal static void Run(VmConfig config, string destination)
    {
        var source = Path.GetFullPath(ConfigStore.ResolveDataRoot(config));
        if (Directory.Exists(destination) || File.Exists(destination) || Inside(source, destination))
            throw new IOException("Choose a different folder outside the current VM data directory.");
        var shared = config.SharedFolderPath;
        var roots = new List<string> { Path.Combine(source, "images"), Path.Combine(source, "updates") };
        if (Inside(source, shared) && !roots.Any(root => Inside(root, shared) || root == shared))
            roots.Add(shared);
        var copied = new List<string>();
        string Rebase(string path) => Path.Combine(destination, Path.GetRelativePath(source, path));
        void Copy(string path)
        {
            var attributes = File.GetAttributes(path);
            if (attributes.HasFlag(FileAttributes.ReparsePoint))
                throw new IOException($"Move the linked file separately: {path}");
            if (attributes.HasFlag(FileAttributes.Directory))
            {
                Directory.CreateDirectory(Rebase(path));
                foreach (var child in Directory.EnumerateFileSystemEntries(path)) Copy(child);
            }
            else
            {
                File.Copy(path, Rebase(path));
                copied.Add(path);
            }
        }
        Directory.CreateDirectory(destination);
        foreach (var root in roots.Distinct().Where(Directory.Exists))
        {
            Directory.CreateDirectory(Path.GetDirectoryName(Rebase(root))!);
            Copy(root);
        }
        var previousRoot = config.DataDirectory;
        var custom = config.CustomAndroidImagePath;
        var previous = config.PreviousAndroidImage;
        try
        {
            config.DataDirectory = destination;
            if (Inside(source, shared)) config.SharedFolderPath = Rebase(shared);
            if (custom != null && copied.Contains(custom)) config.CustomAndroidImagePath = Rebase(custom);
            if (previous != null && copied.Contains(previous)) config.PreviousAndroidImage = Rebase(previous);
            ConfigStore.Save(config);
        }
        catch
        {
            config.DataDirectory = previousRoot;
            config.SharedFolderPath = shared;
            config.CustomAndroidImagePath = custom;
            config.PreviousAndroidImage = previous;
            throw;
        }
        foreach (var file in copied) File.Delete(file);
        var icon = Path.Combine(ConfigStore.AppBaseDir, PlatformInfo.IsWindows ? "telos.ico" : "telos.png");
        if (PlatformInfo.IsWindows && File.Exists(icon))
        {
            var ini = Path.Combine(destination, "desktop.ini");
            File.WriteAllText(ini, $"[.ShellClassInfo]\r\nIconResource={icon},0\r\n", System.Text.Encoding.Unicode);
            File.SetAttributes(ini, FileAttributes.System | FileAttributes.Hidden);
            File.SetAttributes(destination, File.GetAttributes(destination) | FileAttributes.ReadOnly);
        }
        else if (PlatformInfo.IsMacOS && File.Exists(icon))
        {
            var info = new System.Diagnostics.ProcessStartInfo("/usr/bin/osascript") { UseShellExecute = false };
            foreach (var argument in new[] { "-l", "JavaScript", "-e",
                "ObjC.import('AppKit'); function run(a) { return $.NSWorkspace.sharedWorkspace.setIconForFileOptions($.NSImage.alloc.initWithContentsOfFile(a[0]), a[1], 0); }",
                icon, destination })
                info.ArgumentList.Add(argument);
            using var process = System.Diagnostics.Process.Start(info);
            process?.WaitForExit();
        }
        else if (PlatformInfo.IsLinux && File.Exists(icon))
            File.WriteAllText(Path.Combine(destination, ".directory"), $"[Desktop Entry]\nIcon={icon}\n");
    }

    private static bool Inside(string root, string path)
    {
        var relative = Path.GetRelativePath(root, path);
        return !Path.IsPathRooted(relative) && relative != "." && relative != ".."
            && !relative.StartsWith(".." + Path.DirectorySeparatorChar);
    }
}
