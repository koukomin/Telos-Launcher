package rikka.shizuku.server;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ServerIdentityTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test public void launcherOnlyChangesKeepTheRunningServer() throws IOException {
        String id = fingerprint('a');
        assertFalse(ServerIdentity.shouldReload(readApk(id, "launcher v1"), readApk(id, "launcher v2")));
    }

    @Test public void changedServerIdentityReloadsEvenWithTheSameClientApi() throws IOException {
        assertTrue(ServerIdentity.shouldReload(readApk(fingerprint('a'), "same API"),
                readApk(fingerprint('b'), "same API")));
    }

    @Test public void legacyAndMalformedAssetsNeverAuthorizeReplacement() throws IOException {
        String previous = readApk(fingerprint('a'), "");
        assertNull(readApk(null, ""));
        assertNull(readApk(fingerprint('x'), ""));
        assertNull(readApk(fingerprint('a') + "extra", ""));
        assertFalse(ServerIdentity.shouldReload(previous, readApk(null, "")));
        assertFalse(ServerIdentity.shouldReload(null, previous));
    }

    private static String fingerprint(char digit) {
        char[] chars = new char[64];
        Arrays.fill(chars, digit);
        return new String(chars);
    }

    private String readApk(String identity, String launcher) throws IOException {
        File file = folder.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            if (identity != null) write(zip, "assets/telos-shizuku-server.sha256", identity);
            write(zip, "launcher-fixture.txt", launcher);
        }
        return ServerIdentity.read(file.getAbsolutePath());
    }

    private static void write(ZipOutputStream zip, String name, String value) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(value.getBytes(StandardCharsets.US_ASCII));
        zip.closeEntry();
    }
}
