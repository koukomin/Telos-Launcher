using System.IO;
using Avalonia;

namespace Telos.AndroidVm;

internal static class Program
{
    [STAThread]
    public static void Main(string[] args)
    {
        AppDomain.CurrentDomain.UnhandledException += (_, e) => LogCrash(e.ExceptionObject as Exception);
        try
        {
            BuildAvaloniaApp().StartWithClassicDesktopLifetime(args);
        }
        catch (Exception ex)
        {
            LogCrash(ex);
            throw;
        }
    }

    private static void LogCrash(Exception? ex)
    {
        if (ex == null) return;
        try
        {
            var logPath = Path.Combine(Path.GetTempPath(), "telos-android-vm-crash.log");
            File.AppendAllText(logPath, $"[{DateTime.UtcNow:O}] {ex}{Environment.NewLine}{Environment.NewLine}");
        }
        catch { }
    }

    public static AppBuilder BuildAvaloniaApp() =>
        AppBuilder.Configure<App>()
            .UsePlatformDetect()
            .WithInterFont()
            .LogToTrace();
}
