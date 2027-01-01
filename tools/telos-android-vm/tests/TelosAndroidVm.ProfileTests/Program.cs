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
    var cfg = new VmConfig { InstallMode = "portable", ActiveInstanceName = "default", AdbPort = 5557,
        VncPort = 5907, MonitorPort = 4447, SharedFolderPath = shared, VaultEncrypted = true, DiskSizeGb = 64 };
    ConfigStore.Save(cfg);
    Directory.CreateDirectory(instances);
    File.WriteAllText(Path.Combine(instances, "fixture.qcow2"), "fake disk: no VM is launched");
    var clone = ConfigStore.Load("fixture");
    Check(clone.ActiveInstanceName == "fixture" && !clone.VaultEncrypted);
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
        VaultEncrypted = false, DiskSizeGb = 128, AdbPort = 6666, SharedFolderPath = "/arbitrary", Language = "el" };
    Build(("manifest.json", manifest), ("config.json", JsonSerializer.Serialize(transfer)), ("keymaps.json", "[{}]"));
    NamedSnapshotManager.ImportPortableTvm(cfg, archive);
    var after = ConfigStore.Load();
    Check(after.VaultEncrypted && after.DiskSizeGb == 64 && after.AdbPort == 5557 &&
        after.ActiveInstanceName == "default" && after.SharedFolderPath == shared && after.Language == "el");
    Check(File.ReadAllText(keymaps) == "[{}]");
    Console.WriteLine("PASS profile archive path/duplicate/size/invalid JSON rejection and local vault state preservation");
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
