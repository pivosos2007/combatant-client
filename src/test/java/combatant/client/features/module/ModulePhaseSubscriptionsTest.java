/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.addon.ModuleExtensionManager;
import combatant.client.api.v0.module.CombatantModuleExtension;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.FailureIsolation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModulePhaseSubscriptionsTest {
    @ModuleInfo(id = "test_phase_idle_module", displayName = "Test Phase Idle", category = ModuleCategory.MISC)
    private static final class IdleModule extends Module { }

    @ModuleInfo(id = "test_phase_tick_module", displayName = "Test Phase Tick", category = ModuleCategory.MISC)
    private static final class TickModule extends Module {
        @Override public void onTick() { }
    }

    @ModuleInfo(id = "test_phase_frame_module", displayName = "Test Phase Frame", category = ModuleCategory.MISC)
    private static final class FrameModule extends Module {
        @Override public void onFrame(float tickDelta) { }
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("ModulePhaseSubscriptionsTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
        ClientRuntime.markActive("ModulePhaseSubscriptionsTest cleanup");
    }

    @Test
    void tickAndFrameSnapshotsContainOnlyCallbackOrExtensionSubscribers() throws Exception {
        TickModule tick = new TickModule();
        FrameModule frame = new FrameModule();
        IdleModule idle = new IdleModule();
        ModuleManager.register(tick);
        ModuleManager.register(frame);
        ModuleManager.register(idle);
        try {
            assertTrue(contains(snapshot("tickSubscribers"), tick));
            assertFalse(contains(snapshot("tickSubscribers"), frame));
            assertFalse(contains(snapshot("tickSubscribers"), idle));
            assertTrue(contains(snapshot("frameSubscribers"), frame));
            assertFalse(contains(snapshot("frameSubscribers"), tick));
            assertFalse(contains(snapshot("frameSubscribers"), idle));

            CombatantModuleExtension extension = new CombatantModuleExtension() {
                @Override public boolean beforeTick(Module module) { return true; }
            };
            assertTrue(ModuleExtensionManager.register("test_phase_subscription_addon", idle.name(), extension));
            assertTrue(contains(snapshot("tickSubscribers"), idle));
            assertTrue(contains(snapshot("frameSubscribers"), idle));

            assertTrue(ModuleExtensionManager.unregisterAddon("test_phase_subscription_addon") > 0);
            assertFalse(contains(snapshot("tickSubscribers"), idle));
            assertFalse(contains(snapshot("frameSubscribers"), idle));
        } finally {
            ModuleExtensionManager.unregisterAddon("test_phase_subscription_addon");
            tick.toggleBind().detach();
            frame.toggleBind().detach();
            idle.toggleBind().detach();
        }
    }

    private static boolean contains(Module[] modules, Module expected) {
        return List.of(modules).contains(expected);
    }

    private static Module[] snapshot(String fieldName) throws Exception {
        Field field = ModuleManager.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        return (Module[]) field.get(null);
    }
}
