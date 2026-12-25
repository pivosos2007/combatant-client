/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.config.values.EnumValue;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.SprintControlEvent;
import combatant.client.util.player.inventory.PacketWindow;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.minecraft.SharedConstants;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class InventoryMoveSessionTest {
    private static final Input IDLE = new Input(false, false, false, false, false, false, false);
    private static final Input SNEAK_ONLY = new Input(false, false, false, false, false, true, false);
    private static final Input MOVE_ONLY = new Input(true, false, false, false, false, false, false);
    private static final Input MOVE_AND_SNEAK = new Input(true, false, false, false, false, true, false);

    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    @AfterEach
    void resetWindow() {
        PacketWindow.INSTANCE.resetForTest();
    }

    private static ServerboundContainerClickPacket click(int containerId) {
        return new ServerboundContainerClickPacket(containerId, 0, (short) 1, (byte) 0,
                ContainerInput.PICKUP, Int2ObjectMaps.emptyMap(), HashedStack.EMPTY);
    }

    @SuppressWarnings("unchecked")
    private static InventoryMove queued() throws ReflectiveOperationException {
        var module = new InventoryMove();
        var field = InventoryMove.class.getDeclaredField("heldPackets");
        field.setAccessible(true);
        var queue = (List<ServerboundContainerClickPacket>) field.get(module);
        queue.add(click(4));
        return module;
    }

    @SuppressWarnings("unchecked")
    private static void setMode(InventoryMove module, InventoryMove.Mode mode) throws ReflectiveOperationException {
        var field = InventoryMove.class.getDeclaredField("mode");
        field.setAccessible(true);
        ((EnumValue<InventoryMove.Mode>) field.get(module)).set(mode);
    }

    private static void observeInput(Input input) throws ReflectiveOperationException {
        var onPacketSend = PacketWindow.class.getDeclaredMethod("onPacketSend", PacketEvent.Send.class);
        onPacketSend.setAccessible(true);
        onPacketSend.invoke(PacketWindow.INSTANCE,
                new PacketEvent.Send(new ServerboundPlayerInputPacket(input)));
    }

    private static Map<InventoryMove.MovementKey, Boolean> pressedKeys() {
        Map<InventoryMove.MovementKey, Boolean> keys = new EnumMap<>(InventoryMove.MovementKey.class);
        for (var key : InventoryMove.MovementKey.values()) keys.put(key, true);
        return keys;
    }

    @Test void serverCloseEndsTheMatchingSessionWithoutReplayingClicks() throws Exception {
        var module = queued();
        var close = new PacketEvent.Receive(new ClientboundContainerClosePacket(4));
        module.onPacketReceive(close);
        assertFalse(close.isCancelled());
        assertFalse(module.hasHeldClicks());
    }

    @Test void reopeningEvenTheSameMenuIdInvalidatesOldClicks() throws Exception {
        var module = queued();
        module.onPacketReceive(new PacketEvent.Receive(
                new ClientboundOpenScreenPacket(4, MenuType.GENERIC_9x3, Component.empty())));
        assertFalse(module.hasHeldClicks());
    }

    @Test void sneakOnlyClickIsBufferedInsteadOfSent() throws Exception {
        var module = new InventoryMove();
        module.resetForTest();
        Map<InventoryMove.MovementKey, Boolean> keys = pressedKeys();
        module.setMovementKeySinkForTest((key, down) -> keys.put(key, down));

        assertTrue(InventoryMove.grimClickRisk(SNEAK_ONLY, false, false, false, false, false),
                "Sneak-only key input must be a Grim inventory-click risk");
        assertTrue(InventoryMove.grimClickRisk(MOVE_AND_SNEAK, false, false, false, false, false),
                "Sneaking while moving must also be a risk");
        assertTrue(InventoryMove.grimClickRisk(IDLE, false, false, false, true, false),
                "Held physical movement/sneak keys must block before the next input packet");
        assertTrue(InventoryMove.grimClickRisk(IDLE, false, false, false, false, true),
                "The last sneaking input packet held by the server must still block");
        assertTrue(InventoryMove.grimClickRisk(IDLE, false, false, true, false, false),
                "Using an item must block window clicks");
        assertTrue(InventoryMove.grimClickRisk(IDLE, true, false, false, false, false),
                "Sprinting must block window clicks");
        assertFalse(InventoryMove.grimClickRisk(IDLE, true, true, false, false, false),
                "Swimming on the ground keeps the Grim sprint exception");

        boolean risk = InventoryMove.grimClickRisk(SNEAK_ONLY, false, false, false, false, false);
        assertTrue(module.handleGrimClickForTest(click(4), risk, true, 4),
                "Sneak-only click must be buffered instead of escaping to the server");
        assertTrue(module.hasHeldClicks());
        assertEquals(1, module.heldPacketCountForTest());
        assertTrue(module.movementBlockedForTest());
    }

    @Test void pendingClickReleasesMovementAndSneakKeys() throws Exception {
        var module = new InventoryMove();
        module.resetForTest();
        Map<InventoryMove.MovementKey, Boolean> keys = pressedKeys();
        module.setMovementKeySinkForTest((key, down) -> keys.put(key, down));

        boolean risk = InventoryMove.grimClickRisk(MOVE_AND_SNEAK, false, false, false, true, true);
        assertTrue(module.handleGrimClickForTest(click(4), risk, true, 4));
        assertTrue(module.movementBlockedForTest());
        for (var key : InventoryMove.MovementKey.values()) {
            assertFalse(keys.get(key), key + " must be released while clicks await flush");
        }
    }

    @Test void pendingClicksKeepLateInputAndSprintIdleEvenAfterScreenCloses() {
        var module = new InventoryMove();
        module.setMovementKeySinkForTest((key, down) -> { });
        assertTrue(module.handleGrimClickForTest(click(4), true, true, 4));

        var input = new MovementInputEvent(new Input(true, true, true, true, true, true, true));
        var sprint = new SprintControlEvent(1, 0, true, SprintControlEvent.Source.INPUT);
        module.enforceIdleInput(input);
        module.enforceIdleSprint(sprint);
        assertEquals(IDLE, input.toPlayerInput());
        assertFalse(sprint.shouldSprint());
        assertFalse(AutoSneak.inventoryAllowsSneak(module));

        module.onPacketReceive(new PacketEvent.Receive(new ClientboundContainerClosePacket(4)));
        input = new MovementInputEvent(MOVE_AND_SNEAK);
        sprint.setSprint(true);
        module.enforceIdleInput(input);
        module.enforceIdleSprint(sprint);
        assertEquals(MOVE_AND_SNEAK, input.toPlayerInput());
        assertTrue(sprint.shouldSprint());
        assertTrue(AutoSneak.inventoryAllowsSneak(module));
    }

    @Test void clicksBeforeFirstTickAndDuringCloseAlwaysHaveAFlushPhase() throws Exception {
        var module = new InventoryMove();
        module.setMovementKeySinkForTest((key, down) -> { });
        var phase = InventoryMove.class.getDeclaredField("grimPhase");
        phase.setAccessible(true);
        assertTrue(module.handleGrimClickForTest(click(4), true, true, 4));
        assertEquals("ACTIVE", phase.get(module).toString());

        module.resetForTest();
        for (Object value : phase.getType().getEnumConstants()) {
            if (value.toString().equals("CLOSING")) phase.set(module, value);
        }
        assertTrue(module.handleGrimClickForTest(click(4), true, true, 4));
        assertEquals("FLUSHING", phase.get(module).toString());
    }

    @Test void clickFlushWaitsForNonSneakingStationaryInputPacket() throws Exception {
        var module = new InventoryMove();
        module.resetForTest();
        boolean risk = InventoryMove.grimClickRisk(SNEAK_ONLY, false, false, false, false, true);
        assertTrue(module.handleGrimClickForTest(click(4), risk, true, 4));

        observeInput(SNEAK_ONLY);
        assertFalse(PacketWindow.INSTANCE.serverInputStationary());
        assertFalse(module.pendingClicksReadyToFlush(true),
                "Flush must stay blocked while the server holds a sneaking input packet");

        observeInput(MOVE_ONLY);
        assertFalse(PacketWindow.INSTANCE.serverInputStationary());
        assertFalse(module.pendingClicksReadyToFlush(true),
                "Flush must stay blocked while the server holds a moving input packet");

        observeInput(IDLE);
        assertTrue(PacketWindow.INSTANCE.serverInputStationary());
        assertFalse(module.pendingClicksReadyToFlush(false),
                "Flush still requires the local player to be stationary");
        assertTrue(module.pendingClicksReadyToFlush(true));
        assertTrue(module.hasHeldClicks(), "Held clicks are only flushed by the guarded flush path");
    }

    @Test void normalNonSneakClickIsNotBufferedOrSuppressed() throws Exception {
        var module = new InventoryMove();
        module.resetForTest();
        Map<InventoryMove.MovementKey, Boolean> keys = pressedKeys();
        module.setMovementKeySinkForTest((key, down) -> keys.put(key, down));

        boolean risk = InventoryMove.grimClickRisk(IDLE, false, false, false, false, false);
        assertFalse(risk, "A stationary non-sneaking player is safe to click");
        assertFalse(module.shouldBufferClickPacketForTest(click(4), true, 4, risk));
        assertFalse(module.handleGrimClickForTest(click(4), risk, true, 4));
        assertFalse(module.hasHeldClicks());
        assertFalse(module.movementBlockedForTest());
        for (var key : InventoryMove.MovementKey.values()) {
            assertTrue(keys.get(key), key + " must not be touched by an ordinary click");
        }
        assertTrue(module.shouldArmCloseOnMoveForTest(true, true, true, 4, click(4), risk));
        assertFalse(module.shouldArmCloseOnMoveForTest(true, true, true, 4, click(4), true),
                "Risky clicks must not arm close-on-move before the flush completes");
    }

    @Test void rapidShiftClicksStayBufferedWithoutOverflowEscape() throws Exception {
        var module = new InventoryMove();
        module.resetForTest();
        Map<InventoryMove.MovementKey, Boolean> keys = pressedKeys();
        module.setMovementKeySinkForTest((key, down) -> keys.put(key, down));
        boolean risk = InventoryMove.grimClickRisk(SNEAK_ONLY, false, false, false, false, true);
        for (int i = 0; i < 40; i++) {
            assertTrue(module.handleGrimClickForTest(click(4), risk, true, 4),
                    "Repeat click " + i + " must stay buffered while sneaking");
        }
        assertEquals(40, module.heldPacketCountForTest());
        for (var key : InventoryMove.MovementKey.values()) {
            assertFalse(keys.get(key), key + " must remain released while a burst waits");
        }
    }

    @Test void normalModeNeverBuffersClicksOrReleasesKeys() throws Exception {
        var module = new InventoryMove();
        module.resetForTest();
        setMode(module, InventoryMove.Mode.NORMAL);
        Map<InventoryMove.MovementKey, Boolean> keys = pressedKeys();
        module.setMovementKeySinkForTest((key, down) -> keys.put(key, down));

        boolean risk = InventoryMove.grimClickRisk(SNEAK_ONLY, false, false, false, true, true);
        assertFalse(module.shouldBufferClickPacketForTest(click(4), true, 4, risk));
        assertFalse(module.handleGrimClickForTest(click(4), risk, true, 4));
        assertFalse(module.hasHeldClicks());
        assertFalse(module.movementBlockedForTest());
        for (var key : InventoryMove.MovementKey.values()) {
            assertTrue(keys.get(key), "NORMAL mode must leave key suppression untouched");
        }
    }
}
