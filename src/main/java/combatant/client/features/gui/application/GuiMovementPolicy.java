/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.domain.GuiInputSnapshot;
import combatant.client.features.gui.domain.GuiSurface;
import java.util.Objects;
import java.util.function.Predicate;

/** Pure movement-input decision for GUI surfaces and their selected section. */
public final class GuiMovementPolicy {
    public enum Movement {
        NOT_GUI, ALLOWED, BLOCKED
    }

    public Movement evaluate(GuiInputSnapshot snapshot, Predicate<String> sectionEnabled) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(sectionEnabled, "sectionEnabled");
        if (snapshot.surface() == GuiSurface.OTHER) return Movement.NOT_GUI;
        if (snapshot.surface() == GuiSurface.PICKER || snapshot.surface() == GuiSurface.EDITOR) {
            return Movement.BLOCKED;
        }
        if (isInputCaptured(snapshot)) return Movement.BLOCKED;
        String section = sectionKey(snapshot.activeSectionId());
        if (section == null) return Movement.BLOCKED;
        return sectionEnabled.test(section) ? Movement.ALLOWED : Movement.BLOCKED;
    }

    public boolean isInputCaptured(GuiInputSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot");
        if (snapshot.surface() == GuiSurface.OTHER) return false;
        return snapshot.keybindsBlocked()
                || snapshot.sectionBlocksMovement()
                || snapshot.relationsMovementBlocked();
    }

    /** Maps stable ClickGui section ids to InventoryMove's persisted group member ids. */
    public String sectionKey(String activeSectionId) {
        if (activeSectionId == null) return null;
        return switch (activeSectionId) {
            case "combatant:modules" -> "Modules";
            case "combatant:settings" -> "Settings";
            case "combatant:map" -> "Map";
            case "combatant:schematics" -> "Schematics";
            default -> null;
        };
    }
}
