/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import net.minecraft.resources.Identifier;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Normalized resource identifier for a UI script module, with a default Combatant namespace.
 */
public record UiScriptModuleId(String namespace, String path) {
    public UiScriptModuleId {
        namespace = normalizeNamespace(namespace);
        path = normalizePath(path);
        if (!Identifier.isValidNamespace(namespace) || !Identifier.isValidPath(path)
                || path.startsWith("/") || path.endsWith("/")) {
            throw new IllegalArgumentException("Invalid UI module identifier: " + namespace + ":" + path);
        }
        for (String part : path.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                throw new IllegalArgumentException("Invalid UI module path: " + path);
            }
        }
    }

    public static UiScriptModuleId of(String raw) {
        if (raw == null || raw.isBlank()) {
            return new UiScriptModuleId("combatant", "main");
        }
        int colon = raw.indexOf(':');
        if (colon < 0) {
            return new UiScriptModuleId("combatant", raw);
        }
        return new UiScriptModuleId(raw.substring(0, colon), raw.substring(colon + 1));
    }

    private static String normalizeNamespace(String raw) {
        if (raw == null || raw.isBlank()) return "combatant";
        return raw.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizePath(String raw) {
        if (raw == null || raw.isBlank()) return "main";
        return raw.trim().replace('\\', '/');
    }

    static UiScriptModuleId resolveImport(UiScriptModuleId owner, String specifier) {
        if (specifier == null || specifier.isBlank()) throw new IllegalArgumentException("Empty module import");
        String spec = specifier.replace('\\', '/');
        if (!spec.startsWith("./") && !spec.startsWith("../")) {
            if (spec.startsWith(":") || spec.endsWith(":")) throw new IllegalArgumentException("Invalid UI import: " + specifier);
            return of(spec);
        }
        int slash = owner.path.lastIndexOf('/');
        String relative = (slash < 0 ? "" : owner.path.substring(0, slash + 1)) + spec;
        ArrayDeque<String> parts = new ArrayDeque<>();
        for (String part : relative.split("/", -1)) {
            if (part.equals(".")) continue;
            if (part.equals("..")) {
                if (parts.isEmpty()) throw new IllegalArgumentException("UI import escapes namespace: " + specifier);
                parts.removeLast();
            } else {
                if (part.isEmpty()) throw new IllegalArgumentException("Invalid UI import: " + specifier);
                parts.addLast(part);
            }
        }
        if (parts.isEmpty()) throw new IllegalArgumentException("Invalid UI import: " + specifier);
        return new UiScriptModuleId(owner.namespace, String.join("/", parts));
    }

    public String resourcePath() {
        return "assets/" + namespace + "/ui/" + path;
    }

    public String resourceManagerPath() {
        return "ui/" + path;
    }

    public boolean hasExtension() {
        int slash = path.lastIndexOf('/');
        int dot = path.lastIndexOf('.');
        return dot > slash;
    }

    public UiScriptModuleId withExtension(String extension) {
        if (hasExtension()) return this;
        String suffix = extension != null && extension.startsWith(".") ? extension : "." + extension;
        return new UiScriptModuleId(namespace, path + suffix);
    }

    @Override
    public String toString() {
        return namespace + ":" + path;
    }
}
