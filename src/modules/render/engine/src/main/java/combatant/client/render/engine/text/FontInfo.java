/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on, adapted from, or implemented
 * with reference to Meteor Client
 * (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 *
 * Licensed under the GNU General Public License v3.0.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.render.engine.text;

import java.util.Locale;
import java.util.Objects;

/** Width uses the OpenType OS/2 width classes (1–9, normal = 5). A null family inherits the default. */
public record FontInfo(String family, int weight, Style style, int width) {
    public static final int NORMAL_WEIGHT = 400;
    public static final int NORMAL_WIDTH = 5;

    public FontInfo {
        if (weight < 1 || weight > 1000) throw new IllegalArgumentException("Font weight: " + weight);
        if (width < 1 || width > 9) throw new IllegalArgumentException("Font width: " + width);
        Objects.requireNonNull(style, "style");
    }

    public FontInfo(String family, int weight, Style style) {
        this(family, weight, style, NORMAL_WIDTH);
    }

    public FontInfo(String family, int weight) {
        this(family, weight, Style.NORMAL);
    }

    public FontInfo(String family) {
        this(family, NORMAL_WEIGHT);
    }

    public enum Style {
        NORMAL, ITALIC, OBLIQUE
    }

    public static int parseWeight(String value) {
        if (value == null) return -1;
        String token = value.trim().toLowerCase(Locale.ROOT);
        return switch (token) {
            case "thin" -> 100;
            case "extralight", "ultralight" -> 200;
            case "light" -> 300;
            case "normal", "regular" -> 400;
            case "medium" -> 500;
            case "semibold", "demibold" -> 600;
            case "bold" -> 700;
            case "extrabold", "ultrabold" -> 800;
            case "black", "heavy" -> 900;
            default -> {
                try {
                    int number = Integer.parseInt(token);
                    yield number >= 1 && number <= 1000 ? number : -1;
                } catch (NumberFormatException ignored) {
                    yield -1;
                }
            }
        };
    }
}
