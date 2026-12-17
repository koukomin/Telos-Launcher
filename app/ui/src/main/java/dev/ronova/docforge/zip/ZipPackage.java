// SPDX-License-Identifier: GPL-3.0-only
// Relationship handling adapted from DocForge (RonovaDev), revision 3be336c5d95edf71e4cb39b6309a182c4f684f07.
package dev.ronova.docforge.zip;

import dev.ronova.docforge.core.DocException;
import dev.ronova.docforge.xml.Xml;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.function.BiPredicate;
import java.util.zip.ZipFile;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** Reads only the parts the preview uses. Never extracts to disk. */
public final class ZipPackage implements AutoCloseable {
    private static final int MAX_FILE = 20 * 1024 * 1024;
    private static final int MAX_XML = 1536 * 1024;
    private static final int MAX_IMAGE = 768 * 1024;
    private static final String REL_NS = Xml.namespace("schemas.openxmlformats.org", "/package/2006/relationships");

    private final ZipFile zip;
    private final BiPredicate<String, byte[]> imageAllowed;
    private int imageBudget = 2 * 1024 * 1024;
    private int picturesLeft = 24;

    public ZipPackage(File file, BiPredicate<String, byte[]> imageAllowed) throws IOException {
        if (file.length() > MAX_FILE) throw new IOException("Document too large for preview");
        zip = new ZipFile(file);
        if (zip.size() > 4096) {
            zip.close();
            throw new IOException("Too many document parts");
        }
        this.imageAllowed = imageAllowed;
    }

    private byte[] read(String name, int limit) throws IOException {
        var entry = zip.getEntry(name);
        if (entry == null || entry.isDirectory()) return null;
        if (entry.getSize() > limit) throw new IOException("Document part too large");
        try (InputStream stream = zip.getInputStream(entry)) {
            var output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int count; (count = stream.read(buffer)) != -1;) {
                if (Thread.currentThread().isInterrupted() || count > limit - output.size()) {
                    throw new IOException("Document part limit reached");
                }
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    public Document xml(String name) {
        try {
            byte[] data = read(name, MAX_XML);
            return data == null ? null : Xml.parse(data);
        } catch (IOException e) {
            throw new DocException("Cannot preview document part", e);
        }
    }

    public String imageUrl(String name) {
        if (name == null || picturesLeft <= 0 || imageBudget <= 0 || Thread.currentThread().isInterrupted()
                || !(name.startsWith("word/media/") || name.startsWith("Pictures/"))) return null;
        String lower = name.toLowerCase(Locale.ROOT);
        String mime = lower.endsWith(".png") ? "image/png"
                : lower.endsWith(".jpg") || lower.endsWith(".jpeg") ? "image/jpeg" : null;
        if (mime == null) return null;
        picturesLeft--;
        try {
            byte[] data = read(name, Math.min(MAX_IMAGE, imageBudget));
            if (data == null || !imageAllowed.test(mime, data)) return null;
            imageBudget -= data.length;
            return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(data);
        } catch (IOException e) {
            return null;
        }
    }

    public static final class Relationship {
        public final String id;
        public final String target;
        public final boolean external;

        Relationship(String id, String target, boolean external) {
            this.id = id;
            this.target = target;
            this.external = external;
        }
    }

    public List<Relationship> relationships(String partName) {
        String dir = partName.substring(0, partName.lastIndexOf('/'));
        String file = partName.substring(partName.lastIndexOf('/') + 1);
        Document doc = xml(dir + "/_rels/" + file + ".rels");
        List<Relationship> result = new ArrayList<>();
        if (doc == null) return result;
        for (Element e : Xml.descendants(doc, REL_NS, "Relationship")) {
            boolean external = "External".equalsIgnoreCase(e.getAttribute("TargetMode"));
            String target = e.getAttribute("Target");
            result.add(new Relationship(e.getAttribute("Id"), external ? "" : resolve(dir, target), external));
        }
        return result;
    }

    private static String resolve(String dir, String target) {
        String path = target.startsWith("/") ? target.substring(1) : dir + "/" + target;
        List<String> stack = new ArrayList<>();
        for (String part : path.split("/")) {
            if (part.isEmpty() || ".".equals(part)) continue;
            if ("..".equals(part)) {
                if (stack.isEmpty()) return "";
                stack.remove(stack.size() - 1);
            } else stack.add(part);
        }
        return String.join("/", stack);
    }

    @Override
    public void close() throws IOException {
        zip.close();
    }
}
