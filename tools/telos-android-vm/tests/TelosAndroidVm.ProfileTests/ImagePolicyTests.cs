using System.Buffers.Binary;
using System.Security.Cryptography;
using Telos.AndroidVm;

internal static class ImagePolicyTests
{
    static void Check(bool ok) { if (!ok) throw new Exception("Image policy fixture failed."); }
    static async Task Reject(Func<Task> action, string? key = null)
    {
        try { await action(); }
        catch (VmImagePolicy.ImagePolicyException ex) when (key == null || ex.Key == key) { return; }
        catch (OperationCanceledException) when (key == null) { return; }
        throw new Exception("Expected image policy rejection.");
    }

    private static byte[] Qcow(uint version = 3)
    {
        var b = new byte[512];
        BinaryPrimitives.WriteUInt32BigEndian(b, 0x514649fb);
        BinaryPrimitives.WriteUInt32BigEndian(b.AsSpan(4), version);
        BinaryPrimitives.WriteUInt32BigEndian(b.AsSpan(20), 9);
        BinaryPrimitives.WriteUInt64BigEndian(b.AsSpan(24), 4096);
        if (version == 3) BinaryPrimitives.WriteUInt32BigEndian(b.AsSpan(100), 104);
        // Synthetic first-cluster header fixture, not a bootable disk.
        return b;
    }

    internal static async Task RunAsync(string work)
    {
        var dir = Path.Combine(work, "image-policy");
        Directory.CreateDirectory(dir);
        string raw = Path.Combine(dir, "raw.img"), iso = Path.Combine(dir, "local.iso");
        byte[] rawBytes = [11, 22, 33, 44];
        await File.WriteAllBytesAsync(raw, rawBytes);
        await File.WriteAllBytesAsync(iso, rawBytes);
        string digest = Convert.ToHexString(SHA256.HashData(rawBytes)).ToLowerInvariant();
        var cfg = new VmConfig { CustomAndroidImagePath = raw };
        Check(!VmImagePolicy.HasCustomReceipt(cfg));
        await Reject(() => VmImagePolicy.SelectCustomAsync(cfg, raw, null, false), "image_error_consent");
        await Reject(() => VmImagePolicy.SelectCustomAsync(cfg, raw, "bad", true), "image_error_expected");
        await Reject(() => VmImagePolicy.SelectCustomAsync(cfg, raw, new string('0', 64), true), "image_error_checksum");
        Check(!cfg.CustomAndroidImageConsent);
        await VmImagePolicy.SelectCustomAsync(cfg, raw, null, true);
        Check(VmImagePolicy.HasCustomReceipt(cfg) && cfg.CustomAndroidImageSha256 == digest && cfg.CustomAndroidExpectedSha256 == null);
        Check(await VmImagePolicy.VerifyForBootAsync(cfg, raw) == "raw");
        await Reject(() => VmImagePolicy.VerifyForBootAsync(cfg, iso), "image_error_consent");
        cfg.BootFromInstalledDiskOnly = true;
        await Reject(() => VmImagePolicy.VerifyForBootAsync(cfg, raw), "image_error_selection_changed");
        cfg.BootFromInstalledDiskOnly = false;
        await VmImagePolicy.SelectCustomAsync(cfg, iso, digest.ToUpperInvariant(), true);
        Check(cfg.CustomAndroidExpectedSha256 == digest && cfg.CustomAndroidImageSha256 == digest);
        using (var verified = await VmImagePolicy.OpenVerifiedForBootAsync(cfg, iso))
        {
            string args = VmImagePolicy.BuildReadOnlyDriveArguments(verified);
            Check(args.Contains("format=raw,media=cdrom,readonly=on") && args.Contains("-boot order=dc"));
            verified.ConfirmUnchanged();
        }
        // Even a same-length edit with a restored timestamp must fail the next digest check.
        DateTime modified = File.GetLastWriteTimeUtc(iso);
        await File.WriteAllBytesAsync(iso, [11, 22, 33, 45]);
        File.SetLastWriteTimeUtc(iso, modified);
        await Reject(() => VmImagePolicy.VerifyForBootAsync(cfg, iso), "image_error_checksum");
        cfg.CustomAndroidExpectedSha256 = new string('0', 64);
        VmImagePolicy.NormalizeCustom(cfg);
        Check(!cfg.CustomAndroidImageConsent && cfg.CustomAndroidImagePath == iso);
        var canceled = new VmConfig();
        await Reject(() => VmImagePolicy.SelectCustomAsync(canceled, raw, null, true, new CancellationToken(true)));
        Check(!canceled.CustomAndroidImageConsent && canceled.CustomAndroidImagePath == null);
        Console.WriteLine("PASS image source consent, matching SHA-256, replacement, disk-only guard and read-only raw drive");

        string qcow = Path.Combine(dir, "candidate.qcow2");
        foreach (uint version in new uint[] { 2, 3 })
        {
            await File.WriteAllBytesAsync(qcow, Qcow(version));
            var selected = new VmConfig();
            await VmImagePolicy.SelectCustomAsync(selected, qcow, null, true);
            using var verified = await VmImagePolicy.OpenVerifiedForBootAsync(selected, qcow);
            Check(verified.Format == "qcow2");
            Check(VmImagePolicy.BuildReadOnlyDriveArguments(verified).Contains("format=qcow2,if=virtio,readonly=on"));
        }
        foreach (int kind in Enumerable.Range(0, 10))
        {
            var broken = Qcow();
            switch (kind)
            {
                case 0: BinaryPrimitives.WriteUInt64BigEndian(broken.AsSpan(8), 128); break; // backing offset
                case 1: BinaryPrimitives.WriteUInt32BigEndian(broken.AsSpan(16), 12); break; // backing length
                case 2: BinaryPrimitives.WriteUInt32BigEndian(broken.AsSpan(32), 1); break; // encryption
                case 3: BinaryPrimitives.WriteUInt64BigEndian(broken.AsSpan(72), 4); break; // external data feature
                case 4: BinaryPrimitives.WriteUInt32BigEndian(broken.AsSpan(104), 0x44415441); break; // external path extension
                case 5: BinaryPrimitives.WriteUInt32BigEndian(broken.AsSpan(104), 0x0537be77); break; // encryption header pointer
                case 6: BinaryPrimitives.WriteUInt32BigEndian(broken.AsSpan(104), 0xe2792aca); break; // backing format extension
                case 7: BinaryPrimitives.WriteUInt32BigEndian(broken.AsSpan(100), 511); break; // bad extension boundary
                case 8: BinaryPrimitives.WriteUInt32BigEndian(broken.AsSpan(104), 0x6803f857); BinaryPrimitives.WriteUInt32BigEndian(broken.AsSpan(108), uint.MaxValue); break;
                case 9: BinaryPrimitives.WriteUInt64BigEndian(broken.AsSpan(24), (ulong)VmImagePolicy.MaxImageBytes + 1); break;
            }
            await File.WriteAllBytesAsync(qcow, broken);
            await Reject(() => VmImagePolicy.InspectAsync(qcow), "image_error_qcow");
        }
        await File.WriteAllBytesAsync(qcow, rawBytes);
        await Reject(() => VmImagePolicy.InspectAsync(qcow), "image_error_format");
        await File.WriteAllBytesAsync(iso, Qcow());
        await Reject(() => VmImagePolicy.InspectAsync(iso), "image_error_format");
        string empty = Path.Combine(dir, "empty.img");
        await File.WriteAllBytesAsync(empty, []);
        await Reject(() => VmImagePolicy.InspectAsync(empty), "image_error_file");
        await Reject(() => VmImagePolicy.InspectAsync(Path.Combine(dir, "missing.img")), "image_error_file");
        if (!OperatingSystem.IsWindows())
        {
            string symlink = Path.Combine(dir, "link.img");
            File.CreateSymbolicLink(symlink, raw);
            await Reject(() => VmImagePolicy.InspectAsync(symlink), "image_error_file");
        }
        Check(!VmImagePolicy.IsAllowedLength(0) && VmImagePolicy.IsAllowedLength(VmImagePolicy.MaxImageBytes) &&
            !VmImagePolicy.IsAllowedLength(VmImagePolicy.MaxImageBytes + 1));
        Console.WriteLine("PASS bounded raw/QCOW2 structural fixtures, external backing/data, encryption and invalid format rejection");

        Check(VmImagePolicy.IsArchivePin(VmImagePolicy.ArchiveId, VmImagePolicy.ArchiveUrl, VmImagePolicy.ArchiveSha256));
        Check(!VmImagePolicy.IsArchivePin("other", VmImagePolicy.ArchiveUrl, VmImagePolicy.ArchiveSha256));
        Check(!VmImagePolicy.IsArchivePin(VmImagePolicy.ArchiveId, "https://example.invalid/a.iso", VmImagePolicy.ArchiveSha256));
        Check(!VmImagePolicy.IsArchivePin(VmImagePolicy.ArchiveId, VmImagePolicy.ArchiveUrl, new string('0', 64)));
        Check(VmImagePolicy.IsArchiveChannel("x86_64", "stable", "foss") &&
            VmImagePolicy.IsArchiveChannel("x86_64", "stable", "microg") &&
            !VmImagePolicy.IsArchiveChannel("arm64", "stable", "foss") &&
            !VmImagePolicy.IsArchiveChannel("x86_64", "stable", "gapps") &&
            !VmImagePolicy.IsArchiveChannel("x86_64", "beta", "foss"));
        var archive = new VmConfig { AndroidVariant = "foss", AndroidChannel = "stable" };
        if (PlatformInfo.GuestArch == "x86_64")
            await Reject(() => VmImagePolicy.VerifyForBootAsync(archive, iso), "image_error_format");
        else
            await Reject(() => VmImagePolicy.VerifyForBootAsync(archive, iso), "image_error_archive");
        Console.WriteLine("PASS exact reviewed archive pin and architecture/channel constraints");

        string old = Localization.CurrentCode;
        var keys = new[] { "card_android_os","btn_pick_image","archive_image_notice","custom_image_digest","custom_image_trust","image_disk_only","custom_image_reselect",
            "custom_image_local","custom_image_expected","image_present_pending","image_missing","image_archive_available",
            "image_archive_cached","image_archive_downloading","image_archive_no_updates","image_check_on_start","image_checking_archive",
            "image_custom_saved","image_error_archive","image_error_changed","image_error_checksum","image_error_consent",
            "image_error_expected","image_error_file","image_error_format","image_error_preserve","image_error_primary",
            "image_error_qcow","image_error_selection_changed","image_operation_failed","image_rollback_none","image_rollback_success",
            "image_verifying" };
        try
        {
            foreach (string key in keys)
            {
                var values = new HashSet<string>();
                foreach (var language in Localization.SupportedLanguages.Where(x => x.Code != "auto"))
                {
                    Localization.Apply(language.Code);
                    Check(values.Add(Localization.T(key)) && Localization.T(key) != key);
                }
                Check(values.Count == 10);
            }
        }
        finally { Localization.Apply(old); }
        Console.WriteLine("PASS all 33 image policy labels and errors localized in all ten actual host languages");
    }
}
