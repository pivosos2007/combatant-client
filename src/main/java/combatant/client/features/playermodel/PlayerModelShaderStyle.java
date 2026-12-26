/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.playermodel;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Selectable fragment shading styles for imported PlayerModel surfaces.
 * Option strings are stable persisted config values; shader ids are written to
 * the RigPlayerLighting UBO and matched by entity/rig/player_style.glsl.
 */
public enum PlayerModelShaderStyle {
    VANILLA("Vanilla", 0),
    NEON_RIM("Neon Rim", 1),
    HOLOGRAM("Hologram", 2),
    FROST("Frost", 3),
    EMBER("Ember", 4),
    PRISM("Prism", 5);

    public static final String SETTING_ID = "shader_style";

    private final String option;
    private final int shaderId;

    PlayerModelShaderStyle(String option, int shaderId) {
        this.option = option;
        this.shaderId = shaderId;
    }

    public String option() { return option; }
    public int shaderId() { return shaderId; }

    public static List<String> options() {
        return Arrays.stream(values()).map(PlayerModelShaderStyle::option).toList();
    }

    /** Lenient parse for persisted values, stable shader ids and hand-edited configs. */
    public static PlayerModelShaderStyle fromOption(String raw) {
        if (raw == null) return VANILLA;
        String trimmed = raw.trim();
        for (PlayerModelShaderStyle style : values()) {
            if (style.option.equalsIgnoreCase(trimmed)) return style;
        }
        String key = trimmed.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
        return switch (key) {
            case "vanilla", "none", "default", "off", "" -> VANILLA;
            case "neon_rim", "neonrim", "neon", "rim" -> NEON_RIM;
            case "hologram", "holo", "scan", "hologram_scan" -> HOLOGRAM;
            case "frost", "ice", "frozen" -> FROST;
            case "ember", "inferno", "fire" -> EMBER;
            case "prism", "chromatic", "prismatic" -> PRISM;
            default -> VANILLA;
        };
    }

    public static PlayerModelShaderStyle fromShaderId(int shaderId) {
        for (PlayerModelShaderStyle style : values()) {
            if (style.shaderId == shaderId) return style;
        }
        return VANILLA;
    }
}
