// SPDX-License-Identifier: GPL-3.0-only
// Adapted from DocForge (RonovaDev), revision 3be336c5d95edf71e4cb39b6309a182c4f684f07.
package dev.ronova.docforge.xml;

import dev.ronova.docforge.core.DocException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/** Вспомогательные функции для DOM: разбор, сериализация, обход потомков. */
public final class Xml {
    private Xml() {
    }

    /** XML names use the URI assigned by the format; this does not fetch the namespace. */
    public static String namespace(String authority, String path) {
        try {
            return new java.net.URI("http", authority, path, null).toString();
        } catch (java.net.URISyntaxException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public static Document parse(byte[] bytes) {
        try {
            var charset = StandardCharsets.UTF_8;
            if (bytes.length >= 2) {
                int first = bytes[0] & 0xff, second = bytes[1] & 0xff;
                if (first == 0xfe && second == 0xff || first == 0xff && second == 0xfe) {
                    charset = StandardCharsets.UTF_16;
                } else if (first == 0 && second == '<') {
                    charset = StandardCharsets.UTF_16BE;
                } else if (first == '<' && second == 0) {
                    charset = StandardCharsets.UTF_16LE;
                }
            }
            String text = charset.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
            if (text.startsWith("\ufeff")) text = text.substring(1);
            // Both parsers receive the same characters, so a declaration cannot switch encodings.
            if (text.contains("<!DOCTYPE")) throw new DocException("Document types are not allowed");
            var reader = SAXParserFactory.newInstance().newSAXParser().getXMLReader();
            reader.setEntityResolver((publicId, systemId) -> { throw new SAXException("External entity"); });
            var limits = new DefaultHandler() {
                private int depth;
                private int elements;

                @Override
                public void startElement(String uri, String localName, String qName, Attributes attributes)
                        throws SAXException {
                    if (Thread.currentThread().isInterrupted() || ++depth > 64 || ++elements > 40_000) {
                        throw new SAXException("Document too complex");
                    }
                }

                @Override
                public void endElement(String uri, String localName, String qName) {
                    depth--;
                }
            };
            reader.setContentHandler(limits);
            reader.setErrorHandler(limits);
            reader.parse(new InputSource(new StringReader(text)));
            var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setExpandEntityReferences(false);
            var builder = factory.newDocumentBuilder();
            builder.setEntityResolver((publicId, systemId) -> { throw new SAXException("External entity"); });
            return builder.parse(new InputSource(new StringReader(text)));
        } catch (Exception e) {
            throw new DocException("Cannot preview document XML", e);
        }
    }

    public static boolean is(Node n, String ns, String local) {
        return n instanceof Element && ns.equals(n.getNamespaceURI()) && local.equals(n.getLocalName());
    }

    /** Все потомки с данным именем в порядке документа. */
    public static List<Element> descendants(Node root, String ns, String local) {
        List<Element> out = new ArrayList<>();
        NodeList list = root instanceof Document
                ? ((Document) root).getElementsByTagNameNS(ns, local)
                : ((Element) root).getElementsByTagNameNS(ns, local);
        for (int i = 0; i < list.getLength(); i++) {
            out.add((Element) list.item(i));
        }
        return out;
    }

    /** Прямые дочерние элементы. */
    public static List<Element> children(Node parent) {
        List<Element> out = new ArrayList<>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element) {
                out.add((Element) n);
            }
        }
        return out;
    }

    public static List<Element> children(Node parent, String ns, String local) {
        List<Element> out = new ArrayList<>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (is(n, ns, local)) {
                out.add((Element) n);
            }
        }
        return out;
    }

    public static Element child(Node parent, String ns, String local) {
        if (parent == null) {
            return null;
        }
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (is(n, ns, local)) {
                return (Element) n;
            }
        }
        return null;
    }

    /** Значение атрибута без пространства имён или null, если его нет. */
    public static String attr(Element e, String name) {
        return e != null && e.hasAttribute(name) ? e.getAttribute(name) : null;
    }

    /** Значение атрибута с пространством имён или null. */
    public static String attrNs(Element e, String ns, String local) {
        return e != null && e.hasAttributeNS(ns, local) ? e.getAttributeNS(ns, local) : null;
    }

    public static Document newDocument() {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            return factory.newDocumentBuilder().newDocument();
        } catch (Exception e) {
            throw new DocException("XML недоступен: " + e.getMessage(), e);
        }
    }
}
