using Avalonia;
using Avalonia.Controls.ApplicationLifetimes;
using Avalonia.Markup.Xaml;

namespace Telos.AndroidVm;

public partial class App : Application
{
    public override void Initialize()
    {
        AvaloniaXamlLoader.Load(this);
    }

    public override void OnFrameworkInitializationCompleted()
    {
        if (ApplicationLifetime is IClassicDesktopStyleApplicationLifetime desktop)
        {
            string? startupPackage = null;
            bool? startupWindowed = null;
            var args = desktop.Args ?? Array.Empty<string>();
            for (int i = 0; i < args.Length; i++)
            {
                if (string.Equals(args[i], "--launch-app", StringComparison.OrdinalIgnoreCase) && i + 1 < args.Length)
                {
                    var candidate = args[i + 1].Trim();
                    if (HostAppIntegration.IsValidPackageName(candidate))
                        startupPackage = candidate;
                    i++;
                }
                else if (string.Equals(args[i], "--windowed", StringComparison.OrdinalIgnoreCase))
                {
                    startupWindowed = true;
                }
                else if (string.Equals(args[i], "--fullscreen-app", StringComparison.OrdinalIgnoreCase))
                {
                    startupWindowed = false;
                }
            }
            desktop.MainWindow = new MainWindow(startupPackage, startupWindowed);
        }
        base.OnFrameworkInitializationCompleted();
    }
}
