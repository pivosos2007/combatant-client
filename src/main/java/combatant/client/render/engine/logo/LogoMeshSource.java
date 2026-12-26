/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.logo;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.DataInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.TreeMap;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

final class LogoMeshSource {
    static final int MAGIC = 0x43424D32;
    private static final String SVG = "http://www.w3.org/2000/svg";

    private LogoMeshSource() {}

    static void verifyHeader(DataInputStream mesh, byte[] source) throws IOException {
        if (mesh.readInt() != MAGIC) throw new IOException("Unsupported CB mesh format; regenerate cb.mesh");
        if (!Arrays.equals(mesh.readNBytes(32), fingerprint(source))) {
            throw new IOException("Stale CB mesh geometry; regenerate cb.mesh");
        }
    }

    /**
     * CBM2 hashes SVG elements and attributes, excluding descriptive metadata and XML formatting.
     * The token stream must match tools/logo/generate_logo.py.
     */
    static byte[] fingerprint(byte[] source) throws IOException {
        try {
            var factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);
            var root = factory.newDocumentBuilder().parse(new ByteArrayInputStream(source)).getDocumentElement();
            if (!SVG.equals(root.getNamespaceURI()) || !"svg".equals(root.getLocalName())) {
                throw new IOException("Invalid CB SVG root");
            }
            var digest = MessageDigest.getInstance("SHA-256");
            append(digest, root);
            return digest.digest();
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("Invalid CB SVG", e);
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private static void append(MessageDigest digest, Element element) {
        if (SVG.equals(element.getNamespaceURI()) && switch (element.getLocalName()) {
            case "title", "desc", "metadata" -> true;
            default -> false;
        }) return;
        token(digest, "E");
        token(digest, name(element));
        var attributes = new TreeMap<String, String>();
        var raw = element.getAttributes();
        for (int i = 0; i < raw.getLength(); i++) {
            Node attribute = raw.item(i);
            if (XMLConstants.XMLNS_ATTRIBUTE_NS_URI.equals(attribute.getNamespaceURI())) continue;
            String value = attribute.getNodeValue();
            if ("d".equals(attribute.getLocalName()) || "viewBox".equals(attribute.getLocalName())) {
                value = value.trim().replaceAll("[ \\t\\r\\n]+", " ");
            }
            attributes.put(name(attribute), value);
        }
        attributes.forEach((key, value) -> {
            token(digest, "A");
            token(digest, key);
            token(digest, value);
        });
        token(digest, ";");
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element nested) append(digest, nested);
            else if (child.getNodeType() == Node.TEXT_NODE || child.getNodeType() == Node.CDATA_SECTION_NODE) {
                String value = child.getNodeValue();
                if (!value.isBlank()) {
                    token(digest, "T");
                    token(digest, value);
                }
            }
        }
        token(digest, "/");
    }

    private static String name(Node node) {
        String namespace = node.getNamespaceURI();
        return namespace == null ? node.getNodeName() : "{" + namespace + "}" + node.getLocalName();
    }

    private static void token(MessageDigest digest, String value) {
        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
    }
}
