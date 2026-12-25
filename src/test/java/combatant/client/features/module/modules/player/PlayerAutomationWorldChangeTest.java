/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import combatant.client.events.EventBus;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

final class PlayerAutomationWorldChangeTest {
    private final EventBus bus = new EventBus();

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("PlayerAutomationWorldChangeTest");
    }

    @AfterEach
    void tearDown() {
        bus.clear();
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void fishingForgetsCastTimersAndWarningsWithoutAnInterveningTick() throws Exception {
        AutoFish fish = new AutoFish();
        try {
            bus.register(fish);
            for (var reason : WorldChangeEvent.Reason.values()) {
                field(fish, "recastTicks").setInt(fish, 4);
                field(fish, "initialCastTicks").setInt(fish, 2);
                field(fish, "warnedNoRod").setBoolean(fish, true);
                bus.post(new WorldChangeEvent(reason, null));
                assertEquals(0, field(fish, "recastTicks").getInt(fish));
                assertEquals(0, field(fish, "initialCastTicks").getInt(fish));
                assertFalse(field(fish, "warnedNoRod").getBoolean(fish));
            }
        } finally {
            fish.toggleBind().detach();
        }
    }

    @Test
    void mendingDropsPendingThrowAndReleasesItsRotation() throws Exception {
        checkThrowReset(new AutoMend());
    }

    @Test
    void potionsDropManualRequestAndReleaseTheirRotation() throws Exception {
        checkThrowReset(new AutoPotion());
    }

    private void checkThrowReset(Module module) throws Exception {
        try {
            module.setEnabled(true);
            bus.register(module);
            for (var reason : WorldChangeEvent.Reason.values()) {
                field(module, "pendingRotation").setBoolean(module, true);
                field(module, "cooldown").setInt(module, 7);
                if (module instanceof AutoPotion) field(module, "manualRequestTicks").setInt(module, 12);
                var target = new RotationTarget(Rotation.ZERO, null, List.of(), 1, 4.0F,
                        false, MovementCorrection.OFF, null);
                RotationManager.INSTANCE.setRotationTarget(target, Integer.MAX_VALUE, module);
                assertSame(target, RotationManager.INSTANCE.getActiveRotationTarget());

                bus.post(new WorldChangeEvent(reason, null));

                assertNotSame(target, RotationManager.INSTANCE.getActiveRotationTarget());
                assertFalse(field(module, "pendingRotation").getBoolean(module));
                assertEquals(0, field(module, "cooldown").getInt(module));
                if (module instanceof AutoPotion) assertEquals(0, field(module, "manualRequestTicks").getInt(module));
            }
        } finally {
            RotationManager.INSTANCE.release(module, false);
            module.setEnabled(false);
            module.toggleBind().detach();
        }
    }

    private static Field field(Module module, String name) throws NoSuchFieldException {
        Field field = module.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
