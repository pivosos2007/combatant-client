/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.architecture;

import combatant.client.features.gui.application.GuiMovementPolicy;
import combatant.client.features.gui.domain.GuiInputSnapshot;
import combatant.client.features.gui.domain.GuiSurface;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GuiMovementPolicyTest {
    private final GuiMovementPolicy policy = new GuiMovementPolicy();

    @Test
    void nonGuiScreensFallThroughToNormalScreenPolicy() {
        GuiInputSnapshot other = new GuiInputSnapshot(GuiSurface.OTHER, "combatant:modules", true, true, true);
        assertEquals(GuiMovementPolicy.Movement.NOT_GUI, policy.evaluate(other, key -> true));
        assertFalse(policy.isInputCaptured(other));
    }

    @Test
    void clickGuiSectionsRespectConfiguredMemberAndUnknownSectionsStayLocked() {
        Set<String> enabled = new HashSet<>(Set.of("Modules", "Settings", "Schematics"));
        GuiInputSnapshot modules = snapshot(GuiSurface.MAIN, "combatant:modules");
        GuiInputSnapshot settings = snapshot(GuiSurface.MAIN, "combatant:settings");
        GuiInputSnapshot map = snapshot(GuiSurface.MAIN, "combatant:map");
        GuiInputSnapshot schematics = snapshot(GuiSurface.MAIN, "combatant:schematics");
        GuiInputSnapshot addon = snapshot(GuiSurface.MAIN, "addon:custom");

        assertEquals(GuiMovementPolicy.Movement.ALLOWED, policy.evaluate(modules, enabled::contains));
        assertEquals(GuiMovementPolicy.Movement.ALLOWED, policy.evaluate(settings, enabled::contains));
        assertEquals(GuiMovementPolicy.Movement.BLOCKED, policy.evaluate(map, enabled::contains));
        assertEquals(GuiMovementPolicy.Movement.ALLOWED, policy.evaluate(schematics, enabled::contains));
        assertEquals(GuiMovementPolicy.Movement.BLOCKED, policy.evaluate(addon, key -> true));
        assertEquals("Modules", policy.sectionKey("combatant:modules"));
        assertEquals("Map", policy.sectionKey("combatant:map"));
        assertEquals(null, policy.sectionKey("addon:custom"));
    }

    @Test
    void capturedInputAndModalSurfacesBlockMovementBeforeSectionOptIn() {
        for (GuiInputSnapshot captured : new GuiInputSnapshot[]{
                new GuiInputSnapshot(GuiSurface.MAIN, "combatant:modules", true, false, false),
                new GuiInputSnapshot(GuiSurface.MAIN, "combatant:modules", false, true, false),
                new GuiInputSnapshot(GuiSurface.MAIN, "combatant:modules", false, false, true)}) {
            assertTrue(policy.isInputCaptured(captured));
            assertEquals(GuiMovementPolicy.Movement.BLOCKED, policy.evaluate(captured, key -> true));
        }
        assertEquals(GuiMovementPolicy.Movement.BLOCKED,
                policy.evaluate(new GuiInputSnapshot(GuiSurface.PICKER, "combatant:modules",
                        false, false, false), key -> true));
        assertEquals(GuiMovementPolicy.Movement.BLOCKED,
                policy.evaluate(new GuiInputSnapshot(GuiSurface.EDITOR, "combatant:modules",
                        false, false, false), key -> true));
    }

    private static GuiInputSnapshot snapshot(GuiSurface surface, String section) {
        return new GuiInputSnapshot(surface, section, false, false, false);
    }
}
