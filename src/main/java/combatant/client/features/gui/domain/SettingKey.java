/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain;

import java.util.Objects;

/** Owner-scoped stable setting identity, independent from localized labels and persistence keys. */
public record SettingKey(GuiOwner owner, String localId) {

    public SettingKey {
        Objects.requireNonNull(owner, "owner");
        if (localId == null || localId.isBlank()) throw new IllegalArgumentException("Setting local id must not be blank");
        localId = localId.trim();
        if (localId.indexOf('/') >= 0) throw new IllegalArgumentException("Setting local id must not contain '/': " + localId);
    }

    public String canonical() { return owner.canonical() + "/" + localId; }

    public static SettingKey parse(String canonical) {
        if (canonical == null) throw new IllegalArgumentException("Setting key must not be null");
        int split = canonical.lastIndexOf('/');
        if (split <= 0 || split == canonical.length() - 1) {
            throw new IllegalArgumentException("Invalid setting key: " + canonical);
        }
        return new SettingKey(GuiOwner.parse(canonical.substring(0, split)), canonical.substring(split + 1));
    }
}
