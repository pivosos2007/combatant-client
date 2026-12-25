/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.inventory;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventorySwapTuningTest {
    private final InventorySwap swap = InventorySwap.INSTANCE;
    private final PacketWindow window = PacketWindow.INSTANCE;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void reset() {
        window.reset();
        window.noteTickStart();
        swap.resetForTest();
    }

    @Test
    void resetRestoresTunedDefaults() {
        assertEquals(InventorySwap.DEFAULT_LEGIT_WAIT_TICKS, swap.legitWaitTicks());
        assertEquals(InventorySwap.DEFAULT_STRICT_INVENTORY_WAIT_TICKS, swap.strictInventoryWaitTicks());
        assertEquals(InventorySwap.DEFAULT_STRICT_MOVEMENT_LOCK_TICKS, swap.strictMovementLockTicks());
        assertEquals(InventorySwap.DEFAULT_QUEUE_MIN_TICKS, swap.queuedMinTicks());
        assertEquals(InventorySwap.DEFAULT_QUEUE_MAX_TICKS, swap.queuedMaxTicks());
        assertEquals(InventorySwap.DEFAULT_QUEUE_CAPACITY, swap.maxQueuedActions());
        assertEquals(InventorySwap.DEFAULT_ACTION_TIMEOUT_TICKS, swap.actionTimeoutTicks());
        assertFalse(swap.isMultitask());
    }

    @Test
    void tickSettersClampToSafeBounds() {
        swap.setLegitWaitTicks(0);
        swap.setStrictInventoryWaitTicks(-5);
        swap.setStrictMovementLockTicks(99);
        assertEquals(1, swap.legitWaitTicks());
        assertEquals(1, swap.strictInventoryWaitTicks());
        assertEquals(10, swap.strictMovementLockTicks());
        swap.setLegitWaitTicks(99);
        swap.setStrictInventoryWaitTicks(99);
        swap.setStrictMovementLockTicks(0);
        assertEquals(10, swap.legitWaitTicks());
        assertEquals(10, swap.strictInventoryWaitTicks());
        assertEquals(1, swap.strictMovementLockTicks());

        swap.setMaxQueuedActions(-1);
        assertEquals(0, swap.maxQueuedActions());
        swap.setMaxQueuedActions(99);
        assertEquals(16, swap.maxQueuedActions());

        swap.setActionTimeoutTicks(1);
        assertEquals(10, swap.actionTimeoutTicks());
        swap.setActionTimeoutTicks(999);
        assertEquals(60, swap.actionTimeoutTicks());
    }

    @Test
    void policiesDefineStagedGating() {
        swap.setDefaultPolicy(InventorySwapPolicy.NONE);
        assertTrue(swap.allowsDirectCombatSwap());
        assertFalse(swap.combatHotbarOnly());
        assertEquals(0, swap.policyWaitTicks());

        swap.setDefaultPolicy(InventorySwapPolicy.VULCAN);
        assertFalse(swap.allowsDirectCombatSwap(), "VULCAN uses the stationary window gate");
        assertFalse(swap.combatHotbarOnly());
        assertEquals(0, swap.policyWaitTicks(), "VULCAN adds no inter-action delay");

        swap.setDefaultPolicy(InventorySwapPolicy.LEGIT);
        swap.setLegitWaitTicks(4);
        swap.setStrictInventoryWaitTicks(7);
        assertFalse(swap.allowsDirectCombatSwap());
        assertFalse(swap.combatHotbarOnly());
        assertEquals(4, swap.policyWaitTicks());

        swap.setDefaultPolicy(InventorySwapPolicy.GRIM_STRICT);
        assertFalse(swap.allowsDirectCombatSwap());
        assertTrue(swap.combatHotbarOnly());
        assertEquals(7, swap.policyWaitTicks());
    }

    @Test
    void movementLockHonorsStrictTicksAndMultitask() {
        swap.setDefaultPolicy(InventorySwapPolicy.NONE);
        swap.setStrictMovementLockTicks(4);
        swap.requestPolicyMovementLockForTest();
        assertEquals(0, swap.movementLockTicksForTest(), "NONE never pauses movement");

        swap.setDefaultPolicy(InventorySwapPolicy.VULCAN);
        swap.requestPolicyMovementLockForTest();
        assertEquals(4, swap.movementLockTicksForTest());

        swap.resetForTest();
        swap.setDefaultPolicy(InventorySwapPolicy.GRIM_STRICT);
        swap.setStrictMovementLockTicks(4);
        swap.setMultitask(true);
        assertTrue(swap.isMultitask());
        swap.requestPolicyMovementLockForTest();
        assertEquals(0, swap.movementLockTicksForTest(), "multitask keeps movement unlocked");
    }

    @Test
    void queuedDelayRangeIsClampedSortedAndSampled() {
        swap.setQueuedDelayRange(3, 3);
        assertEquals(3, swap.queuedMinTicks());
        assertEquals(3, swap.queuedMaxTicks());
        assertEquals(3, swap.randomQueuedDelay());

        swap.setQueuedDelayRange(5, 2);
        assertEquals(2, swap.queuedMinTicks());
        assertEquals(5, swap.queuedMaxTicks());

        swap.setQueuedDelayRange(-5, 99);
        assertEquals(InventorySwap.MIN_QUEUE_DELAY_TICKS, swap.queuedMinTicks());
        assertEquals(InventorySwap.MAX_QUEUE_DELAY_TICKS, swap.queuedMaxTicks());
        int sample = swap.randomQueuedDelay();
        assertTrue(sample >= InventorySwap.MIN_QUEUE_DELAY_TICKS && sample <= InventorySwap.MAX_QUEUE_DELAY_TICKS);
    }

    @Test
    void queueCapacityBoundsPendingActionsAndRejectsCleanly() {
        swap.setMaxQueuedActions(2);
        AtomicInteger cancelled = new AtomicInteger();
        Object ownerA = new Object();
        Object ownerB = new Object();
        Object ownerC = new Object();

        assertTrue(swap.enqueueForTest(ownerA, InventoryActionKind.INVENTORY_CLICK, 0,
                () -> true, () -> { }, cancelled::incrementAndGet));
        assertTrue(swap.enqueueForTest(ownerB, InventoryActionKind.INVENTORY_CLICK, 0,
                () -> true, () -> { }, cancelled::incrementAndGet));
        assertFalse(swap.enqueueForTest(ownerC, InventoryActionKind.INVENTORY_CLICK, 0,
                () -> true, () -> { }, cancelled::incrementAndGet));
        assertEquals(2, swap.queuedActionCount());
        assertEquals(0, cancelled.get(), "a rejected enqueue must not run its cancel callback");

        swap.setMaxQueuedActions(0);
        assertFalse(swap.enqueueForTest(ownerC, InventoryActionKind.INVENTORY_CLICK, 0,
                () -> true, () -> { }, cancelled::incrementAndGet));
        assertEquals(2, swap.queuedActionCount(), "disabling the queue must not discard already queued work");
    }

    @Test
    void staleQueuedActionsExpireAfterActionTimeout() {
        swap.setActionTimeoutTicks(10);
        AtomicInteger cancelled = new AtomicInteger();
        AtomicInteger ran = new AtomicInteger();
        assertTrue(swap.enqueueForTest(new Object(), InventoryActionKind.INVENTORY_CLICK, 0,
                () -> true, ran::incrementAndGet, cancelled::incrementAndGet));

        for (int i = 0; i < 10; i++) {
            swap.ageAndExpireQueueForTest();
        }
        assertEquals(1, swap.queuedActionCount());
        assertEquals(0, cancelled.get());

        swap.ageAndExpireQueueForTest();
        assertEquals(0, swap.queuedActionCount());
        assertEquals(1, cancelled.get());
        assertEquals(0, ran.get());
    }
}
