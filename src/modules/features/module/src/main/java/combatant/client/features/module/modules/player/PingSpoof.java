/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import combatant.client.config.SettingId;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.network.BlinkManager;

import java.util.Iterator;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Raises the ping the server measures by holding keep-alive replies before sending them.
 *
 * <p>Held replies go out through {@link BlinkManager#sendSilently}, which skips packet events,
 * so they are not caught and delayed a second time. Delay stays well under the vanilla
 * 15-second keep-alive timeout by construction (max 1200 ms: 1000 ms delay plus 200 ms jitter).</p>
 */
@ModuleInfo(
        id = "pingspoof",
        displayName = "PingSpoof",
        category = ModuleCategory.PLAYER, subcategory = ModuleSubcategory.EXPLOIT,
        description = "module.pingspoof.description")
public final class PingSpoof extends Module {

    @SettingId private final NumberValue<Integer> delayMs = new NumberValue<Integer>("delay", 200, 0, 1000);
    @SettingId private final NumberValue<Integer> jitterMs = new NumberValue<Integer>("jitter", 0, 0, 200);
    // Pong answers anticheat transaction pings; delaying them makes you look laggy to the
    // anticheat too, which is sometimes the point and sometimes a ban. Off by default.
    @SettingId private final BooleanValue delayPongs = new BooleanValue("delay_pongs", false);

    private final QueueController queue = new QueueController();
    private final Minecraft mc = Minecraft.getInstance();

    @Override
    public void onDisable() {
        // Release everything so the server does not time us out after toggling off.
        queue.flushAll(this::release);
    }

    @EventHandler
    private void onPacketSend(PacketEvent.Send event) {
        if (event.isCancelled() || !event.isOriginal()) return;
        Packet<?> packet = event.getPacket();
        int jitter = jitterMs.get();
        long wait = delayMs.get() + (jitter > 0 ? ThreadLocalRandom.current().nextInt(jitter + 1) : 0);
        boolean delayed = queue.onOutgoingPacket(
                packet,
                System.currentTimeMillis(),
                wait,
                delayPongs.get(),
                currentConnection(),
                this::release
        );
        if (delayed) {
            event.cancel();
        }
    }

    // Tick granularity (50 ms) is fine: the target ping is a rough number anyway.
    @EventHandler
    private void onGameTick(GameTickEvent event) {
        queue.tick(System.currentTimeMillis(), delayPongs.get(), this::release);
    }

    private void release(Held packet) {
        // A keep-alive answered on a different connection carries a foreign id, and vanilla
        // servers kick for that. Replies from a closed session are simply dropped.
        Connection connection = currentConnection();
        if (connection != null && connection == packet.connection()) {
            BlinkManager.INSTANCE.sendSilently(packet.packet());
        }
    }

    private Connection currentConnection() {
        ClientPacketListener listener = mc.getConnection();
        return listener != null ? listener.getConnection() : null;
    }

    public record Held(Packet<?> packet, long sendAtMs, Connection connection) {
    }

    /**
     * Deterministic FIFO queue controller enforcing monotonic release timestamps
     * and immediate FIFO pong draining when pong delaying is disabled.
     */
    public static final class QueueController {
        private final ConcurrentLinkedQueue<Held> held = new ConcurrentLinkedQueue<>();
        private long lastQueuedSendAtMs;

        public static long computeMonotonicSendAt(long nowMs, long waitMs, long previousSendAtMs) {
            return Math.max(previousSendAtMs, nowMs + Math.max(0L, waitMs));
        }

        public boolean onOutgoingPacket(Packet<?> packet,
                                        long nowMs,
                                        long waitMs,
                                        boolean delayPongs,
                                        Connection connection,
                                        Consumer<Held> releaser) {
            if (packet instanceof ServerboundPongPacket && !delayPongs) {
                flushHeldPongs(releaser);
                if (held.isEmpty()) {
                    lastQueuedSendAtMs = 0L;
                }
                return false;
            }
            boolean delay = packet instanceof ServerboundKeepAlivePacket
                    || (delayPongs && packet instanceof ServerboundPongPacket);
            if (!delay) {
                return false;
            }
            long sendAt = computeMonotonicSendAt(nowMs, waitMs, lastQueuedSendAtMs);
            lastQueuedSendAtMs = sendAt;
            held.add(new Held(packet, sendAt, connection));
            return true;
        }

        public void tick(long nowMs, boolean delayPongs, Consumer<Held> releaser) {
            if (!delayPongs) {
                flushHeldPongs(releaser);
            }
            Held next;
            while ((next = held.peek()) != null && next.sendAtMs() <= nowMs) {
                held.poll();
                releaser.accept(next);
            }
            if (held.isEmpty()) {
                lastQueuedSendAtMs = 0L;
            }
        }

        public void flushHeldPongs(Consumer<Held> releaser) {
            Iterator<Held> iterator = held.iterator();
            while (iterator.hasNext()) {
                Held entry = iterator.next();
                if (entry.packet() instanceof ServerboundPongPacket) {
                    iterator.remove();
                    releaser.accept(entry);
                }
            }
        }

        public void flushAll(Consumer<Held> releaser) {
            Held next;
            while ((next = held.poll()) != null) {
                releaser.accept(next);
            }
            lastQueuedSendAtMs = 0L;
        }

        public int size() {
            return held.size();
        }
    }
}
