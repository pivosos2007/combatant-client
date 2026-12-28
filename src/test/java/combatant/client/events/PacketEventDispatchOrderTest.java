/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.events;

import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.modules.movement.Velocity;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.util.network.BlinkManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that the relocated Velocity and BlinkManager packet handlers keep the
 * dispatch order they had while subscribed to the base {@link PacketEvent} type:
 * every concrete-type subscriber first, then Velocity, then BlinkManager.
 */
final class PacketEventDispatchOrderTest {
    private static final int VELOCITY_RELOCATED_PRIORITY = -20003;
    private static final int BLINK_RELOCATED_PRIORITY = -20004;

    private static final class ExactSendMinPriorityStub {
        private final List<String> order;

        ExactSendMinPriorityStub(List<String> order) {
            this.order = order;
        }

        @EventHandler(priority = -20002)
        void onSend(PacketEvent.Send event) {
            order.add("exact-send");
        }
    }

    private static final class ExactReceiveMinPriorityStub {
        private final List<String> order;

        ExactReceiveMinPriorityStub(List<String> order) {
            this.order = order;
        }

        @EventHandler(priority = -100)
        void onReceive(PacketEvent.Receive event) {
            order.add("exact-receive");
        }
    }

    private static final class ExactSendPostMinPriorityStub {
        private final List<String> order;

        ExactSendPostMinPriorityStub(List<String> order) {
            this.order = order;
        }

        @EventHandler
        void onSendPost(PacketEvent.SendPost event) {
            order.add("exact-sendpost");
        }
    }

    private static final class ExactReceivePostMinPriorityStub {
        private final List<String> order;

        ExactReceivePostMinPriorityStub(List<String> order) {
            this.order = order;
        }

        @EventHandler
        void onReceivePost(PacketEvent.ReceivePost event) {
            order.add("exact-receivepost");
        }
    }

    /** Models the former Velocity base EventHandler(priority = 2). */
    private static final class LegacyVelocityBaseStub {
        private final List<String> order;

        LegacyVelocityBaseStub(List<String> order) {
            this.order = order;
        }

        @EventHandler(priority = 2)
        void onPacket(PacketEvent event) {
            order.add("velocity");
        }
    }

    /**
     * Models the former BlinkManager base EventHandler(priority = -10000), which
     * returned without any state change for SendPost/ReceivePost.
     */
    private static final class LegacyBlinkManagerBaseStub {
        private final List<String> order;

        LegacyBlinkManagerBaseStub(List<String> order) {
            this.order = order;
        }

        @EventHandler(priority = -10000)
        void onPacket(PacketEvent event) {
            if (event instanceof PacketEvent.Send || event instanceof PacketEvent.Receive) {
                order.add("blink");
            }
        }
    }

    private static final class RelocatedVelocityStub {
        private final List<String> order;

        RelocatedVelocityStub(List<String> order) {
            this.order = order;
        }

        @EventHandler(priority = VELOCITY_RELOCATED_PRIORITY)
        void onSend(PacketEvent.Send event) {
            order.add("velocity");
        }

        @EventHandler(priority = VELOCITY_RELOCATED_PRIORITY)
        void onReceive(PacketEvent.Receive event) {
            order.add("velocity");
        }

        @EventHandler(priority = VELOCITY_RELOCATED_PRIORITY)
        void onSendPost(PacketEvent.SendPost event) {
            order.add("velocity");
        }

        @EventHandler(priority = VELOCITY_RELOCATED_PRIORITY)
        void onReceivePost(PacketEvent.ReceivePost event) {
            order.add("velocity");
        }
    }

    /** BlinkManager only ever acted on pre-events, so it has no post handlers. */
    private static final class RelocatedBlinkManagerStub {
        private final List<String> order;

        RelocatedBlinkManagerStub(List<String> order) {
            this.order = order;
        }

        @EventHandler(priority = BLINK_RELOCATED_PRIORITY)
        void onSend(PacketEvent.Send event) {
            order.add("blink");
        }

        @EventHandler(priority = BLINK_RELOCATED_PRIORITY)
        void onReceive(PacketEvent.Receive event) {
            order.add("blink");
        }
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("PacketEventDispatchOrderTest setup");
        FailureIsolation.clearSession();
    }

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
        ClientRuntime.markActive("PacketEventDispatchOrderTest cleanup");
    }

    @Test
    void relocatedExactHandlersPreserveLegacyConcreteBeforeBaseOrder() {
        List<String> legacyOrder = new ArrayList<>();
        EventBus legacyBus = new EventBus();
        legacyBus.register(new ExactSendMinPriorityStub(legacyOrder));
        legacyBus.register(new ExactReceiveMinPriorityStub(legacyOrder));
        legacyBus.register(new ExactSendPostMinPriorityStub(legacyOrder));
        legacyBus.register(new ExactReceivePostMinPriorityStub(legacyOrder));
        legacyBus.register(new LegacyVelocityBaseStub(legacyOrder));
        legacyBus.register(new LegacyBlinkManagerBaseStub(legacyOrder));

        List<String> relocatedOrder = new ArrayList<>();
        EventBus relocatedBus = new EventBus();
        relocatedBus.register(new ExactSendMinPriorityStub(relocatedOrder));
        relocatedBus.register(new ExactReceiveMinPriorityStub(relocatedOrder));
        relocatedBus.register(new ExactSendPostMinPriorityStub(relocatedOrder));
        relocatedBus.register(new ExactReceivePostMinPriorityStub(relocatedOrder));
        relocatedBus.register(new RelocatedVelocityStub(relocatedOrder));
        relocatedBus.register(new RelocatedBlinkManagerStub(relocatedOrder));

        legacyBus.post(new PacketEvent.Send(null));
        relocatedBus.post(new PacketEvent.Send(null));
        assertEquals(List.of("exact-send", "velocity", "blink"), relocatedOrder);
        assertEquals(legacyOrder, relocatedOrder);

        legacyOrder.clear();
        relocatedOrder.clear();
        legacyBus.post(new PacketEvent.Receive(null));
        relocatedBus.post(new PacketEvent.Receive(null));
        assertEquals(List.of("exact-receive", "velocity", "blink"), relocatedOrder);
        assertEquals(legacyOrder, relocatedOrder);

        legacyOrder.clear();
        relocatedOrder.clear();
        legacyBus.post(new PacketEvent.SendPost(null));
        relocatedBus.post(new PacketEvent.SendPost(null));
        assertEquals(List.of("exact-sendpost", "velocity"), relocatedOrder);
        assertEquals(legacyOrder, relocatedOrder);

        legacyOrder.clear();
        relocatedOrder.clear();
        legacyBus.post(new PacketEvent.ReceivePost(null));
        relocatedBus.post(new PacketEvent.ReceivePost(null));
        assertEquals(List.of("exact-receivepost", "velocity"), relocatedOrder);
        assertEquals(legacyOrder, relocatedOrder);
    }

    @Test
    void productionPacketHandlersUseExactTypesAtPreservedPriorities() throws Exception {
        Map<Class<?>, Integer> velocityHandlers = packetEventHandlers(Velocity.class);
        assertFalse(velocityHandlers.containsKey(PacketEvent.class),
                "Velocity must not subscribe to the base PacketEvent type");
        assertEquals(Map.of(
                PacketEvent.Send.class, VELOCITY_RELOCATED_PRIORITY,
                PacketEvent.Receive.class, VELOCITY_RELOCATED_PRIORITY,
                PacketEvent.SendPost.class, VELOCITY_RELOCATED_PRIORITY,
                PacketEvent.ReceivePost.class, VELOCITY_RELOCATED_PRIORITY), velocityHandlers);

        assertTrue(packetEventHandlers(BlinkManager.class).isEmpty(),
                "BlinkManager core registration must not subscribe to PacketEvent");

        BlinkManager manager = BlinkManager.createForTesting(snapshot -> { });
        Field listenerField = BlinkManager.class.getDeclaredField("packetListener");
        listenerField.setAccessible(true);
        Object packetListener = listenerField.get(manager);
        Map<Class<?>, Integer> blinkHandlers = packetEventHandlers(packetListener.getClass());
        assertFalse(blinkHandlers.containsKey(PacketEvent.class),
                "BlinkManager packet handlers must not subscribe to the base PacketEvent type");
        assertEquals(Map.of(
                PacketEvent.Send.class, BLINK_RELOCATED_PRIORITY,
                PacketEvent.Receive.class, BLINK_RELOCATED_PRIORITY), blinkHandlers);
    }

    private static Map<Class<?>, Integer> packetEventHandlers(Class<?> type) {
        Map<Class<?>, Integer> handlers = new LinkedHashMap<>();
        for (Method method : type.getDeclaredMethods()) {
            EventHandler handler = method.getAnnotation(EventHandler.class);
            if (handler == null || method.getParameterCount() != 1) {
                continue;
            }
            Class<?> parameter = method.getParameterTypes()[0];
            if (PacketEvent.class.isAssignableFrom(parameter)) {
                handlers.put(parameter, handler.priority());
            }
        }
        return handlers;
    }
}
