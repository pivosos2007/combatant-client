/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import java.util.Locale;

public enum TextRole {
    DISPLAY("Montserrat", 700),
    HEADING("Inter", 700),
    BODY("Onest", 400),
    ACTION("Onest", 500),
    LABEL("Onest", 500),
    IDENTITY("Inter", 500),
    NUMERIC("Onest", 500),
    TECHNICAL("ProFont", 400);

    private final FontInfo font;

    TextRole(String family, int weight) {
        font = new FontInfo(family, weight);
    }

    public FontInfo defaultFont() {
        return font;
    }

    public static TextRole parse(String value) {
        if (value == null) return null;
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
