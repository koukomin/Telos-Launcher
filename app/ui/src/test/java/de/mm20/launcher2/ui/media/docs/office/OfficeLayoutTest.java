package de.mm20.launcher2.ui.media.docs.office;

import dev.ronova.docforge.core.DocException;
import dev.ronova.docforge.odf.OdtEngine;
import dev.ronova.docforge.ooxml.DocxEngine;
import dev.ronova.docforge.zip.ZipPackage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class OfficeLayoutTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private static final String WORD = """
            <w:document xmlns:w="%s">
              <w:body>
                <w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Ελληνικά &amp; العربية</w:t></w:r></w:p>
                <w:tbl><w:tr><w:tc><w:p><w:r><w:t>&lt;example&gt;</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
              </w:body>
            </w:document>
            """.formatted("http:" + "//schemas.openxmlformats.org/wordprocessingml/2006/main");
    private static final String ODT = """
            <office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
               xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">
              <office:body><office:text><text:p>עברית · हिन्दी · 日本語</text:p>
              <text:list><text:list-item><text:p>First item</text:p></text:list-item></text:list>
              </office:text></office:body>
            </office:document-content>
            """;

    @Test public void docxRendersFormattingTablesAndEscapesTheDocumentText() throws Exception {
        try (var file = packageWith(Map.of("word/document.xml", WORD))) {
            String html = DocxEngine.renderHtml(file);
            assertTrue(html.contains("font-weight:bold"));
            assertTrue(html.contains("<table"));
            assertTrue(html.contains("Ελληνικά &amp; العربية"));
            assertTrue(html.contains("&lt;example&gt;"));
            assertFalse(html.contains("<example>"));
            assertFalse(html.contains("<script"));
        }
    }

    @Test public void odtRendersListsAndPreservesUnicode() throws Exception {
        try (var file = packageWith(Map.of("content.xml", ODT))) {
            String html = OdtEngine.renderHtml(file);
            assertTrue(html.contains("<li>"));
            assertTrue(html.contains("First item"));
            assertTrue(html.contains("עברית · हिन्दी · 日本語"));
        }
    }

    @Test public void xmlTypesAndOversizedPartsAreRejected() throws Exception {
        try (var file = packageWith(Map.of("word/document.xml", "<!DOCTYPE document>" + WORD))) {
            assertThrows(DocException.class, () -> DocxEngine.renderHtml(file));
        }
        try (var file = packageWith(Map.of("content.xml", "x".repeat(1536 * 1024 + 1)))) {
            assertThrows(DocException.class, () -> OdtEngine.renderHtml(file));
        }
    }

    private ZipPackage packageWith(Map<String, String> parts) throws IOException {
        File file = temp.newFile();
        try (var zip = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            for (var entry : parts.entrySet()) {
                String name = entry.getKey();
                zip.putNextEntry(new ZipEntry(name));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return new ZipPackage(file, (mime, bytes) -> false);
    }
}
