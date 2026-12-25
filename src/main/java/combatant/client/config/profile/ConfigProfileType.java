/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import java.util.Locale;

/**
 * Profile category identified by an explicit binary format ID and storage directory name.
 * Neither representation is derived from the enum ordinal.
 */
public enum ConfigProfileType {
    MODULES((byte) 0, "modules"),
    HUD((byte) 1, "hud"),
    THEMES((byte) 2, "themes");

    private final byte wireId;
    private final String folderName;

    ConfigProfileType(byte wireId, String folderName) {
        this.wireId = wireId;
        this.folderName = folderName;
    }

    /**
     * Resolves the unsigned type ID read from a binary profile header.
     *
     * @param id the unsigned byte value, not an enum ordinal
     * @return the category with the matching wire ID
     * @throws IllegalArgumentException if no category has the supplied ID
     */
    public static ConfigProfileType fromWireId(int id) {
        for (ConfigProfileType type : values()) {
            if ((type.wireId & 0xFF) == id) return type;
        }
        throw new IllegalArgumentException("Unknown profile type id: " + id);
    }

    /**
     * Resolves an enum or directory name after trimming and locale-independent lowercasing.
     * Unlike binary decoding, an unrecognized name is not an error.
     *
     * @param name the category name, possibly {@code null}
     * @return the matching category, or {@link #MODULES} for absent or unknown names
     */
    public static ConfigProfileType fromName(String name) {
        if (name == null) return MODULES;
        String normalized = name.trim().toLowerCase(Locale.ROOT);
        for (ConfigProfileType type : values()) {
            if (type.name().toLowerCase(Locale.ROOT).equals(normalized) || type.folderName.equals(normalized)) {
                return type;
            }
        }
        return MODULES;
    }

    /**
     * Returns the explicit category byte stored in a binary profile header.
     * @return the wire ID, independent of enum declaration order
     */
    public byte wireId() {
        return wireId;
    }

    /**
     * Returns the relative directory name used to group stored profiles by category.
     * @return the directory name, not a resolved path
     */
    public String folderName() {
        return folderName;
    }
}
