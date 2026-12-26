/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.network;

import combatant.client.events.EventBus;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.error.FailureIsolation;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BlinkManagerPacketGatingTest {
    private EventBus bus;
    private BlinkManager manager;
    private AtomicBoolean externalConsumerActive;
    private boolean fakeLagWasEnabled;
    private boolean backtrackWasEnabled;

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("BlinkManagerPacketGatingTest setup");
        FailureIsolation.clearSession();
        fakeLagWasEnabled = FakeLagController.INSTANCE.isEnabled();
        backtrackWasEnabled = BacktrackController.INSTANCE.isEnabled();
        FakeLagController.INSTANCE.setEnabled(false);
        BacktrackController.INSTANCE.setEnabled(false);
        externalConsumerActive = new AtomicBoolean(false);
        bus = new EventBus();
        manager = new BlinkManager(snapshot -> { }, externalConsumerActive::get);
        bus.register(manager);
        manager.registerPacketHandlers(bus);
    }

    @AfterEach
    void tearDown() {
        manager.getPacketQueue().clear();
        bus.clear();
        FakeLagController.INSTANCE.setEnabled(fakeLagWasEnabled);
        BacktrackController.INSTANCE.setEnabled(backtrackWasEnabled);
        FailureIsolation.clearSession();
        ClientRuntime.markActive("BlinkManagerPacketGatingTest cleanup");
    }

    private void assertBlinkPreHandlers(boolean expected) {
        assertEquals(expected, bus.hasListeners(PacketEvent.Send.class), "Send");
        assertEquals(expected, bus.hasListeners(PacketEvent.Receive.class), "Receive");
    }

    private void assertNoPacketEventListeners() {
        assertFalse(bus.hasListeners(PacketEvent.Send.class));
        assertFalse(bus.hasListeners(PacketEvent.Receive.class));
        assertFalse(bus.hasListeners(PacketEvent.SendPost.class));
        assertFalse(bus.hasListeners(PacketEvent.ReceivePost.class));
    }

    @Test
    void inactiveLagSubsystemExposesNoPacketEventListeners() {
        assertFalse(manager.isPacketInterceptionActive());
        assertNoPacketEventListeners();
        assertTrue(bus.hasListeners(GameTickEvent.class), "Core tick poll must stay registered");
        assertTrue(bus.hasListeners(WorldChangeEvent.class), "Core world-change cleanup must stay registered");
    }

    @Test
    void fakeLagAndBacktrackActivateBlinkPacketHandlers() {
        FakeLagController.INSTANCE.setEnabled(true);
        try {
            assertTrue(manager.isPacketInterceptionActive());
            assertBlinkPreHandlers(true);
            assertFalse(bus.hasListeners(PacketEvent.SendPost.class));
            assertFalse(bus.hasListeners(PacketEvent.ReceivePost.class));
        } finally {
            FakeLagController.INSTANCE.setEnabled(false);
        }
        assertBlinkPreHandlers(false);

        BacktrackController.INSTANCE.setEnabled(true);
        try {
            assertTrue(manager.isPacketInterceptionActive());
            assertBlinkPreHandlers(true);
            assertFalse(bus.hasListeners(PacketEvent.SendPost.class));
            assertFalse(bus.hasListeners(PacketEvent.ReceivePost.class));
        } finally {
            BacktrackController.INSTANCE.setEnabled(false);
        }
        assertBlinkPreHandlers(false);
    }

    @Test
    void queuedTrafficKeepsBlinkPacketHandlersActiveUntilDrained() {
        PacketSnapshot snapshot = new PacketSnapshot(
                new ServerboundKeepAlivePacket(1L), TransferOrigin.OUTGOING, 0L);
        manager.enqueueForTest(snapshot);
        try {
            assertTrue(manager.isPacketInterceptionActive());
            assertBlinkPreHandlers(true);
        } finally {
            manager.getPacketQueue().remove(snapshot);
        }
        assertFalse(manager.isPacketInterceptionActive());
        assertBlinkPreHandlers(false);
    }

    @Test
    void externalBlinkConsumerModuleGateActivatesOnlyRequiredHandlers() {
        externalConsumerActive.set(true);
        try {
            assertTrue(manager.isPacketInterceptionActive());
            assertBlinkPreHandlers(true);
            assertFalse(bus.hasListeners(PacketEvent.SendPost.class));
            assertFalse(bus.hasListeners(PacketEvent.ReceivePost.class));
        } finally {
            externalConsumerActive.set(false);
        }
        assertNoPacketEventListeners();
    }

    @Test
    void postHandlersActivateOnlyForPostConsumersWhenTheirGateIsOpen() {
        Object velocityLikeConsumer = new Object() {
            @EventHandler(priority = -20003)
            void onSend(PacketEvent.Send event) {
            }

            @EventHandler(priority = -20003)
            void onReceive(PacketEvent.Receive event) {
            }

            @EventHandler(priority = -20003)
            void onSendPost(PacketEvent.SendPost event) {
            }

            @EventHandler(priority = -20003)
            void onReceivePost(PacketEvent.ReceivePost event) {
            }
        };
        bus.register(velocityLikeConsumer, velocityLikeConsumer, externalConsumerActive::get,
                null, FailureBoundary.ISOLATE);

        assertNoPacketEventListeners();

        externalConsumerActive.set(true);
        try {
            assertTrue(bus.hasListeners(PacketEvent.Send.class));
            assertTrue(bus.hasListeners(PacketEvent.Receive.class));
            assertTrue(bus.hasListeners(PacketEvent.SendPost.class));
            assertTrue(bus.hasListeners(PacketEvent.ReceivePost.class));
        } finally {
            externalConsumerActive.set(false);
        }
        assertNoPacketEventListeners();
    }
}
