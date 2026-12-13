/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import java.util.Locale;

public enum UiScriptSourceKind {
    JAVASCRIPT("js"),
    TYPESCRIPT("ts"),
    JSX("jsx"),
    TSX("tsx");

    private final String extension;

    UiScriptSourceKind(String extension) {
        this.extension = extension;
    }

    public static UiScriptSourceKind fromPath(String path) {
        if (path == null) return JAVASCRIPT;
        String normalized = path.toLowerCase(Locale.ROOT);
        if (normalized.endsWith(".tsx")) return TSX;
        if (normalized.endsWith(".jsx")) return JSX;
        return normalized.endsWith(".ts") ? TYPESCRIPT : JAVASCRIPT;
    }

    static boolean executable(String path) {
        return path.endsWith(".js") || path.endsWith(".mjs") || path.endsWith(".jsx")
                || path.endsWith(".tsx") || (path.endsWith(".ts") && !path.endsWith(".d.ts"));
    }

    boolean requiresTransform() { return this != JAVASCRIPT; }

    public String extension() {
        return extension;
    }
}
