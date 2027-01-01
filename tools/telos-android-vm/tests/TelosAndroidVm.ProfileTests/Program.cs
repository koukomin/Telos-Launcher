using System.IO.Compression;
using System.Text.Json;
using Telos.AndroidVm;

static void Check(bool value) { if (!value) throw new Exception("Profile test failed."); }
static void Reject(Action action)
{
    try { action(); } catch (Exception ex) when (ex is IOException or InvalidOperationException or InvalidDataException or JsonException or KeyNotFoundException) { return; }
    throw new Exception("Expected profile import rejection.");
}
string root = AppContext.BaseDirectory;
string flag = Path.Combine(root, "portable.flag");
string config = Path.Combine(root, "config.json");
string instances = Path.Combine(root, "instances");
string keymaps = Path.Combine(root, "keymaps.json");
string shared = Path.Combine(root, "fixture-shared");
if (File.Exists(flag) || File.Exists(config) || Directory.Exists(instances) || File.Exists(keymaps) || Directory.Exists(shared))
    throw new Exception("Refusing to overwrite existing files in the test output folder.");
File.WriteAllText(flag, "synthetic portable fixture");
string work = Path.Combine(Path.GetTempPath(), "telos-profile-test-" + Guid.NewGuid().ToString("N"));
Directory.CreateDirectory(work);
try
{
    await ImagePolicyTests.RunAsync(work);
    var cfg = new VmConfig { InstallMode = "portable", ActiveInstanceName = "default", AdbPort = 5557,
        VncPort = 5907, MonitorPort = 4447, SharedFolderPath = shared, VaultEncrypted = true, DiskSizeGb = 64 };
    Check(!cfg.EnableClipboardSync && !cfg.EnableNotificationForwarding && !cfg.AutoBidirectionalClipboard &&
        !cfg.EnableSharedBridge && !cfg.UseFastSharedFolder && cfg.SharingConsentVersion == 0);
    File.WriteAllText(config, """
        {"InstallMode":"portable","SetupCompleted":true,"EnableClipboardSync":true,
         "EnableNotificationForwarding":true,"AutoBidirectionalClipboard":true,"UseFastSharedFolder":true,
         "CustomAndroidImagePath":"/fixture/legacy.img"}
        """);
    var legacy = ConfigStore.Load();
    Check(legacy.EnableClipboardSync && legacy.EnableNotificationForwarding && legacy.AutoBidirectionalClipboard &&
        legacy.UseFastSharedFolder && !legacy.EnableSharedBridge && legacy.SharingConsentVersion == 0 &&
        legacy.ClipboardSendConsent == null && legacy.NotificationForwardingConsent == null);
    Check(legacy.CustomAndroidImagePath == "/fixture/legacy.img" && !legacy.CustomAndroidImageConsent &&
        legacy.CustomAndroidImageSha256 == null && !VmImagePolicy.HasCustomReceipt(legacy));
    Check(VmInstanceManager.BuildFastSharedArgs(legacy) == "");
    ConfigStore.BeginSharingConsentReview(legacy);
    legacy.ClipboardSendConsent = true;
    legacy.NotificationForwardingConsent = false;
    ConfigStore.Save(legacy);
    var reviewed = ConfigStore.Load();
    Check(reviewed.SharingConsentVersion == 1 && reviewed.ClipboardSendConsent == true &&
        reviewed.NotificationForwardingConsent == false && reviewed.ClipboardReceiveConsent == null &&
        reviewed.FastSharedFolderConsent == null && reviewed.EnableNotificationForwarding);
    reviewed.SharedFolderPath = Path.Combine(work, "test-share");
    reviewed.UseFastSharedFolder = true; reviewed.FastSharedFolderConsent = true;
    if (PlatformInfo.IsLinux || PlatformInfo.IsMacOS)
    {
        string mountArgs = VmInstanceManager.BuildFastSharedArgs(reviewed);
        Check(mountArgs.Contains(Path.Combine(reviewed.SharedFolderPath, "FastShare")));
        Check(Directory.Exists(Path.Combine(reviewed.SharedFolderPath, "FastShare")));
    }
    reviewed.IncognitoMode = true;
    Check(VmInstanceManager.BuildFastSharedArgs(reviewed) == "");
    Console.WriteLine("PASS new/missing defaults off, legacy choices retained pending review, explicit consent true/false persisted and 9p scoped/Incognito blocked");

    string localImage = Path.Combine(work, "local-profile.img");
    File.WriteAllBytes(localImage, [1, 2, 3, 4]);
    await VmImagePolicy.SelectCustomAsync(cfg, localImage, null, true);
    ConfigStore.Save(cfg);
    Directory.CreateDirectory(instances);
    File.WriteAllText(Path.Combine(instances, "fixture.qcow2"), "fake disk: no VM is launched");
    cfg.EnableSharedBridge = true; cfg.SharedBridgeConsent = true; cfg.SharingConsentVersion = 1;
    ConfigStore.Save(cfg);
    var clone = ConfigStore.Load("fixture");
    Check(clone.ActiveInstanceName == "fixture" && !clone.VaultEncrypted &&
        !clone.EnableSharedBridge && clone.SharedBridgeConsent == null && clone.SharingConsentVersion == 0);
    Check(clone.CustomAndroidImagePath == localImage && !clone.CustomAndroidImageConsent);
    clone.Language = "el";
    ConfigStore.Save(clone);
    Check(ConfigStore.Load().ActiveInstanceName == "default" && ConfigStore.Load().VaultEncrypted);
    Check(ConfigStore.Load("fixture").Language == "el");
    Reject(() => ConfigStore.Load("missing"));
    Console.WriteLine("PASS isolated primary/clone profiles and rejection of missing instance");

    const string manifest = "{\"format\":\"telos-tvm\",\"version\":1}";
    string archive = Path.Combine(work, "test.tvm");
    void Build(params (string Name, string Value)[] entries)
    {
        if (File.Exists(archive)) File.Delete(archive);
        using var zip = ZipFile.Open(archive, ZipArchiveMode.Create);
        foreach (var (name, value) in entries)
        {
            using var writer = new StreamWriter(zip.CreateEntry(name).Open());
            writer.Write(value);
        }
    }
    File.WriteAllText(keymaps, "[]");
    string original = File.ReadAllText(config);
    Build(("manifest.json", manifest), ("../config.json", "{}"));
    Reject(() => NamedSnapshotManager.ImportPortableTvm(cfg, archive));
    Check(File.ReadAllText(config) == original);
    Build(("manifest.json", manifest), ("config.json", "{}"), ("CONFIG.JSON", "{}"));
    Reject(() => NamedSnapshotManager.ImportPortableTvm(cfg, archive));
    Check(File.ReadAllText(config) == original);
    Build(("manifest.json", manifest), ("keymaps.json", new string('x', 4 * 1024 * 1024 + 1)));
    Reject(() => NamedSnapshotManager.ImportPortableTvm(cfg, archive));
    Check(File.ReadAllText(keymaps) == "[]");
    Build(("manifest.json", manifest), ("config.json", "{}"), ("keymaps.json", "not-json"));
    Reject(() => NamedSnapshotManager.ImportPortableTvm(cfg, archive));
    Check(File.ReadAllText(config) == original);
    var transfer = new VmConfig { ActiveInstanceName = "different", InstallMode = "installed",
        VaultEncrypted = false, DiskSizeGb = 128, AdbPort = 6666, SharedFolderPath = "/arbitrary", Language = "el",
        SharingConsentVersion = 1, EnableClipboardSync = true, ClipboardSendConsent = true,
        EnableSharedBridge = false, SharedBridgeConsent = false, AutoBidirectionalClipboard = true,
        ClipboardReceiveConsent = true, EnableNotificationForwarding = true, NotificationForwardingConsent = true,
        CustomAndroidImagePath = "/arbitrary/imported.img", CustomAndroidImageConsent = true,
        CustomAndroidImageSha256 = new string('a',64), CustomAndroidExpectedSha256 = new string('a',64) };
    Build(("manifest.json", manifest), ("config.json", JsonSerializer.Serialize(transfer)), ("keymaps.json", "[{}]"));
    NamedSnapshotManager.ImportPortableTvm(cfg, archive);
    var after = ConfigStore.Load();
    Check(after.VaultEncrypted && after.DiskSizeGb == 64 && after.AdbPort == 5557 &&
        after.ActiveInstanceName == "default" && after.SharedFolderPath == shared && after.Language == "el");
    Check(after.EnableSharedBridge && after.SharedBridgeConsent == true &&
        !after.EnableClipboardSync && after.ClipboardSendConsent == null &&
        !after.AutoBidirectionalClipboard && !after.EnableNotificationForwarding);
    Check(after.CustomAndroidImagePath == localImage && after.CustomAndroidImageConsent &&
        after.CustomAndroidImageSha256 == cfg.CustomAndroidImageSha256 && after.CustomAndroidExpectedSha256 == null);
    Check(File.ReadAllText(keymaps) == "[{}]");
    string exported = Path.Combine(work, "exported.tvm");
    NamedSnapshotManager.ExportPortableTvm(after, exported);
    using (var z = ZipFile.OpenRead(exported))
    using (var input = z.GetEntry("config.json")!.Open())
    {
        var exportedConfig = JsonSerializer.Deserialize<VmConfig>(input)!;
        Check(exportedConfig.EnableSharedBridge && exportedConfig.SharedBridgeConsent == null &&
            exportedConfig.SharingConsentVersion == 0);
        Check(exportedConfig.CustomAndroidImagePath == null && !exportedConfig.CustomAndroidImageConsent &&
            exportedConfig.CustomAndroidImageSha256 == null && exportedConfig.CustomAndroidExpectedSha256 == null);
    }
    Console.WriteLine("PASS profile archive path/duplicate/size/invalid JSON rejection and local vault state preservation; export carries no consent");
}
finally
{
    // Only the synthetic paths created above, never the application's actual user data.
    File.Delete(flag); File.Delete(config); File.Delete(keymaps);
    if (Directory.Exists(instances)) Directory.Delete(instances, true);
    string lease = Path.Combine(root, ".telos-vault.lock");
    if (File.Exists(lease)) File.Delete(lease);
    string images = Path.Combine(root, "images");
    if (Directory.Exists(images) && !Directory.EnumerateFileSystemEntries(images).Any()) Directory.Delete(images);
    if (Directory.Exists(shared) && !Directory.EnumerateFileSystemEntries(shared).Any()) Directory.Delete(shared);
    Directory.Delete(work, true);
}
