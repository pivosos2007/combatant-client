/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain;

import java.util.Locale;
import java.util.Objects;

/** Stable owner identity for GUI-addressable models. */
public record GuiOwner(Kind kind, String id) {

    public enum Kind { MAIN, MODULE, HUD, ADDON, PROFILE, THEME }

    public GuiOwner {
        Objects.requireNonNull(kind, "kind");
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Owner id must not be blank");
        id = id.trim();
        if (id.indexOf('/') >= 0) throw new IllegalArgumentException("Owner id must not contain '/': " + id);
    }

    public static GuiOwner main() { return new GuiOwner(Kind.MAIN, "main"); }

    public static GuiOwner module(String moduleId) { return new GuiOwner(Kind.MODULE, moduleId); }

    public static GuiOwner hud(String elementId) { return new GuiOwner(Kind.HUD, elementId); }

    public String canonical() { return kind.name().toLowerCase(Locale.ROOT) + ":" + id; }

    public static GuiOwner parse(String canonical) {
        if (canonical == null) throw new IllegalArgumentException("Owner reference must not be null");
        int split = canonical.indexOf(':');
        if (split <= 0 || split == canonical.length() - 1) {
            throw new IllegalArgumentException("Invalid owner reference: " + canonical);
        }
        String kindToken = canonical.substring(0, split).toUpperCase(Locale.ROOT);
        Kind parsed;
        try {
            parsed = Kind.valueOf(kindToken);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Unknown owner kind: " + kindToken, invalid);
        }
        return new GuiOwner(parsed, canonical.substring(split + 1));
    }
}
