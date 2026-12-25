/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.config.values.ActionBind;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MovementStaleStateTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void entityControlWorldChangeAndDisableResetSessionBuffers() throws Exception {
        EntityControl control = new EntityControl();
        try {
            setDouble(control, "boatEntitySpeedBuffer", 3.0);
            setDouble(control, "boatHorizontalBuffer", 2.0);
            setDouble(control, "boatVerticalBuffer", 1.0);
            setDouble(control, "boatHoverBuffer", 1.5);
            setDouble(control, "previousBoatVertical", 0.4);
            setInt(control, "boatCorrectionTicks", 12);
            setInt(control, "trackedBoatMovements", 7);
            setDouble(control, "mountSpeedBuffer", 2.0);
            setInt(control, "mountCorrectionTicks", 8);
            setInt(control, "trackedMountTick", 20);
            setBoolean(control, "previousJumpDown", true);
            setBoolean(control, "pendingWaterJump", true);
            setInt(control, "waterJumpCooldown", 4);
            setInt(control, "horseChargeTicks", 5);
            setBoolean(control, "horseJumpHeld", true);
            setInt(control, "horseReleaseTick", 3);
            setInt(control, "horseChargeLastTick", 9);

            invokeWorldChange(control);

            assertEquals(0.0, doubleField(control, "boatEntitySpeedBuffer"), 1e-9);
            assertEquals(0.0, doubleField(control, "boatHorizontalBuffer"), 1e-9);
            assertEquals(0.0, doubleField(control, "boatVerticalBuffer"), 1e-9);
            assertEquals(0.0, doubleField(control, "boatHoverBuffer"), 1e-9);
            assertTrue(Double.isNaN(doubleField(control, "previousBoatVertical")));
            assertEquals(0, intField(control, "boatCorrectionTicks"));
            assertEquals(0, intField(control, "trackedBoatMovements"));
            assertEquals(Integer.MIN_VALUE, intField(control, "trackedBoatTick"));
            assertEquals(Integer.MIN_VALUE, intField(control, "lastFlightObservedBoatTick"));
            assertEquals(0.0, doubleField(control, "mountSpeedBuffer"), 1e-9);
            assertEquals(0, intField(control, "mountCorrectionTicks"));
            assertEquals(Integer.MIN_VALUE, intField(control, "trackedMountTick"));
            assertFalse(booleanField(control, "previousJumpDown"));
            assertFalse(booleanField(control, "pendingWaterJump"));
            assertEquals(0, intField(control, "waterJumpCooldown"));
            assertEquals(0, intField(control, "horseChargeTicks"));
            assertFalse(booleanField(control, "horseJumpHeld"));
            assertEquals(Integer.MIN_VALUE, intField(control, "horseChargeLastTick"));
            assertEquals(Integer.MIN_VALUE, intField(control, "horseReleaseTick"));
        } finally {
            detachBinds(control);
        }
    }

    @Test
    void elytraHelperWorldChangeClearsSwapMemoryAndQueuedFlightState() throws Exception {
        ElytraHelper helper = new ElytraHelper();
        try {
            setBoolean(helper, "swapLock", true);
            setBoolean(helper, "pendingFirework", true);
            setBoolean(helper, "queuedFireworkUse", true);
            setBoolean(helper, "queuedJump", true);
            setBoolean(helper, "pendingAutoTakeoff", true);
            setInt(helper, "glideDelayTicks", 3);
            setInt(helper, "autoTakeoffStartedTick", 50);
            Field previousChest = ElytraHelper.class.getDeclaredField("previousChest");
            previousChest.setAccessible(true);
            previousChest.set(helper, new ItemStack(Items.ELYTRA));

            invokeWorldChange(helper);

            assertFalse(booleanField(helper, "swapLock"));
            assertTrue(((ItemStack) previousChest.get(helper)).isEmpty(),
                    "chestplate memory from the previous world must not survive world change");
            assertFalse(booleanField(helper, "pendingFirework"));
            assertFalse(booleanField(helper, "queuedFireworkUse"));
            assertFalse(booleanField(helper, "queuedJump"));
            assertFalse(booleanField(helper, "pendingAutoTakeoff"));
            assertEquals(0, intField(helper, "glideDelayTicks"));
            assertEquals(Integer.MIN_VALUE, intField(helper, "autoTakeoffStartedTick"));
        } finally {
            detachBinds(helper);
        }
    }

    private static void invokeWorldChange(Object module) throws Exception {
        Method onWorldChange = module.getClass().getDeclaredMethod(
                "onWorldChange", WorldChangeEvent.class);
        onWorldChange.setAccessible(true);
        onWorldChange.invoke(module, new WorldChangeEvent(WorldChangeEvent.Reason.LEVEL_CHANGE, null));
    }

    private static void detachBinds(Module module) {
        if (module == null) return;
        if (module.toggleBind() != null) {
            module.toggleBind().detach();
        }
        for (ActionBind bind : module.getActionBinds()) {
            bind.detach();
        }
    }

    private static void setInt(Object target, String name, int value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setInt(target, value);
    }

    private static void setDouble(Object target, String name, double value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setDouble(target, value);
    }

    private static void setBoolean(Object target, String name, boolean value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setBoolean(target, value);
    }

    private static int intField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(target);
    }

    private static double doubleField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getDouble(target);
    }

    private static boolean booleanField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getBoolean(target);
    }
}
