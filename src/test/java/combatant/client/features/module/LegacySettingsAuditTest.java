/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.features.module.modules.combat.AutoAnchor;
import combatant.client.features.module.modules.combat.AutoBed;
import combatant.client.features.module.modules.combat.AutoCrystal;
import combatant.client.features.module.modules.movement.WindJump;
import combatant.client.render.helpers.TickDelta;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LegacySettingsAuditTest {

    @Test
    void obsoleteModuleSettingsStayRemoved() {
        assertNoField(AutoAnchor.class, "pauseEating");
        assertNoField(AutoCrystal.class, "confirmTime");
        assertNoField(WindJump.class, "windThrowMode");
        assertTrue(Arrays.stream(AutoBed.class.getDeclaredFields()).anyMatch(field -> field.getName().equals("pauseEating")),
                "AutoBed still owns the shared pause-eating choice");
    }

    @Test
    void removedDeprecatedHelpersAreNotRestored() {
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("combatant.client.features.module.modules.movement.Phase"));
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("combatant.client.mixininterface.IMsaaDevice"));
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("combatant.client.features.gui.clickgui.material.PrismaticGlassTransition"));
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("combatant.client.features.gui.legacy.clickgui.material.PrismaticGlassTransition"));
        assertFalse(Arrays.stream(TickDelta.class.getDeclaredMethods())
                        .map(Method::getName)
                        .anyMatch("get"::equals),
                "TickDelta.get() was replaced by tickProgress(boolean)");
    }

    private static void assertNoField(Class<?> type, String name) {
        assertThrows(NoSuchFieldException.class, () -> {
            Field ignored = type.getDeclaredField(name);
        }, type.getSimpleName() + "." + name);
    }
}
