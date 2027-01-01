using System.Diagnostics;
using System.Runtime.Versioning;
using System.Security.Cryptography;
using System.Text;

namespace Telos.AndroidVm;

/// <summary>
/// Cross-platform OS keychain wrapper for optional encrypted Vault password storage:
/// Windows DPAPI | macOS Keychain | Linux Secret Service (libsecret / secret-tool).
/// </summary>
public static class SecretStore
{
    private const string ServiceName = "com.dimitris.telos.androidvm";
    private const string AccountName = "vault-passphrase";

    public static string BackendName =>
        PlatformInfo.IsWindows ? "Windows DPAPI" :
        PlatformInfo.IsMacOS ? "macOS Keychain" :
        "Linux Secret Service";

    public static string? Save(string plain)
    {
        if (string.IsNullOrEmpty(plain))
        {
            Clear();
            return null;
        }

        if (PlatformInfo.IsWindows)
            return ProtectDpapi(plain);

        if (PlatformInfo.IsMacOS)
        {
            // NOTE: `-w <password>` is visible in the process list; moving it to
            // stdin needs on-device verification of `security -i` quoting.
            return RunWithInput("security", new[] { "add-generic-password", "-U", "-s", ServiceName, "-a", AccountName, "-w", plain }, null)
                ? "os-keychain" : null;
        }

        // Linux Secret Service (libsecret). Report failure instead of letting
        // the user believe the vault password was remembered.
        return RunWithInput("secret-tool", new[] { "store", "--label=Telos Android VM Vault", "service", ServiceName, "account", AccountName }, plain)
            ? "os-keychain" : null;
    }

    public static string? Load(string? storedToken)
    {
        if (string.IsNullOrWhiteSpace(storedToken)) return null;

        if (PlatformInfo.IsWindows)
            return UnprotectDpapi(storedToken);

        if (PlatformInfo.IsMacOS)
            return Capture("security", new[] { "find-generic-password", "-s", ServiceName, "-a", AccountName, "-w" });

        return Capture("secret-tool", new[] { "lookup", "service", ServiceName, "account", AccountName });
    }

    public static void Clear()
    {
        try
        {
            if (PlatformInfo.IsMacOS)
                RunWithInput("security", new[] { "delete-generic-password", "-s", ServiceName, "-a", AccountName }, null);
            else if (PlatformInfo.IsLinux)
                RunWithInput("secret-tool", new[] { "clear", "service", ServiceName, "account", AccountName }, null);
        }
        catch { }
    }

    [SupportedOSPlatform("windows")]
    private static string ProtectDpapi(string plain)
    {
        var bytes = Encoding.UTF8.GetBytes(plain);
        return Convert.ToBase64String(ProtectedData.Protect(bytes, null, DataProtectionScope.CurrentUser));
    }

    [SupportedOSPlatform("windows")]
    private static string? UnprotectDpapi(string base64)
    {
        try
        {
            var raw = ProtectedData.Unprotect(Convert.FromBase64String(base64), null, DataProtectionScope.CurrentUser);
            return Encoding.UTF8.GetString(raw);
        }
        catch
        {
            return null;
        }
    }

    private static string? Capture(string file, string[] args)
    {
        try
        {
            var psi = new ProcessStartInfo
            {
                FileName = file,
                CreateNoWindow = true,
                UseShellExecute = false,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            foreach (var a in args) psi.ArgumentList.Add(a);
            using var p = Process.Start(psi);
            if (p == null) return null;
            // Read asynchronously: a synchronous ReadToEnd before WaitForExit
            // makes the timeout unreachable when the keychain prompts/hangs.
            var stdout = p.StandardOutput.ReadToEndAsync();
            var stderr = p.StandardError.ReadToEndAsync();
            if (!p.WaitForExit(10_000))
            {
                try { p.Kill(entireProcessTree: true); } catch { }
                return null;
            }
            _ = stderr.Result;
            var text = stdout.Result.TrimEnd('\r', '\n');
            return p.ExitCode == 0 && !string.IsNullOrEmpty(text) ? text : null;
        }
        catch
        {
            return null;
        }
    }

    private static bool RunWithInput(string file, string[] args, string? stdinText)
    {
        try
        {
            var psi = new ProcessStartInfo
            {
                FileName = file,
                CreateNoWindow = true,
                UseShellExecute = false,
                RedirectStandardInput = stdinText != null,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            foreach (var a in args) psi.ArgumentList.Add(a);
            using var p = Process.Start(psi);
            if (p == null) return false;
            var stdout = p.StandardOutput.ReadToEndAsync();
            var stderr = p.StandardError.ReadToEndAsync();
            if (stdinText != null)
            {
                p.StandardInput.Write(stdinText);
                p.StandardInput.Close();
            }
            if (!p.WaitForExit(10_000))
            {
                try { p.Kill(entireProcessTree: true); } catch { }
                return false;
            }
            _ = stdout.Result; _ = stderr.Result;
            return p.ExitCode == 0;
        }
        catch { return false; }
    }
}
