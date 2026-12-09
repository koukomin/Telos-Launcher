package rikka.shizuku.server;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class ServerIdentity {
    private static final String ASSET = "assets/telos-shizuku-server.sha256";
    private static final int LENGTH = 64;

    private ServerIdentity() {}

    static String read(String apk) throws IOException {
        if (apk == null) return null;
        try (ZipFile zip = new ZipFile(apk)) {
            ZipEntry entry = zip.getEntry(ASSET);
            if (entry == null || entry.getSize() != LENGTH) return null;
            try (InputStream input = zip.getInputStream(entry)) {
                byte[] bytes = new byte[LENGTH];
                int offset = 0;
                while (offset < bytes.length) {
                    int count = input.read(bytes, offset, bytes.length - offset);
                    if (count < 0) return null;
                    offset += count;
                }
                String value = new String(bytes, StandardCharsets.US_ASCII);
                return value.matches("[0-9a-f]{64}") ? value : null;
            }
        }
    }

    static boolean shouldReload(String running, String installed) {
        return running != null && installed != null && !running.equals(installed);
    }
}
