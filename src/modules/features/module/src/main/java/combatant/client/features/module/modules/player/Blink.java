/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import combatant.client.config.SettingId;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.BlinkPacketEvent;
import combatant.client.events.impl.PacketEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.util.network.BlinkManager;
import combatant.client.util.network.TransferOrigin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

@ModuleInfo(
        id = "blink",
        displayName = "Blink",
        aliases = {"PacketChoke", "Desync"},
        category = ModuleCategory.PLAYER,
        subcategory = ModuleSubcategory.EXPLOIT,
        description = "module.blink.description")
public final class Blink extends Module implements WorldRenderContributions.Contributor {
    private final Minecraft mc = Minecraft.getInstance();

    @SettingId("packet_mode") private final EnumValue<PacketMode> packetMode = new EnumValue<>("blinkPacketMode", PacketMode.MOVEMENT_ONLY, PacketMode.values());
    @SettingId("limit") private final NumberValue<Integer> limit = new NumberValue<Integer>("blinkLimit", 160, 10, 1000);
    @SettingId("limit_action") private final EnumValue<LimitAction> limitAction = new EnumValue<>("blinkLimitAction", LimitAction.DISABLE, LimitAction.values());
    @SettingId("pulse") private final BooleanValue pulse = new BooleanValue("blinkPulse", false);
    @SettingId("pulse_delay_ms") private final NumberValue<Integer> pulseDelayMs = new NumberValue<Integer>("blinkPulseDelayMs", 500, 50, 5000).visibleWhen(pulse::get);
    @SettingId("cancel_on_disable") private final BooleanValue cancelOnDisable = new BooleanValue("blinkCancelOnDisable", false);
    @SettingId("render_ghost") private final BooleanValue renderGhost = new BooleanValue("blinkRenderGhost", true);
    @SettingId("render_trail") private final BooleanValue renderTrail = new BooleanValue("blinkRenderTrail", true);
    @SettingId("fill_color") private final RGBAColorValue fillColor = new RGBAColorValue("blinkFillColor", "#285A9C33");
    @SettingId("line_color") private final RGBAColorValue lineColor = new RGBAColorValue("blinkLineColor", "#55AAFFFF");

    private Vec3 startPos;
    private long lastPulseTime;
    private boolean correctionShutdown;
    private boolean draining;

    // Bounded per-tick release while draining a held queue. Releasing the whole
    // queue in one tick sends every held movement packet back to back, which no
    // vanilla client emits (one movement packet per tick). Two per tick empties
    // a pulse-sized queue in bounded ticks despite one new packet arriving per
    // tick; one per tick would never catch up while queueing continues.
    private static final int DRAIN_MOVES_PER_TICK = 2;

    @Override
    public void onEnable() {
        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null) {
            setEnabled(false);
            return;
        }
        FakeLag fakeLag = ModuleManager.get(FakeLag.class);
        if (fakeLag != null && fakeLag.isEnabled()) {
            fakeLag.setEnabled(false);
        }
        correctionShutdown = false;
        draining = false;
        startPos = player.position();
        lastPulseTime = System.currentTimeMillis();
    }

    @Override
    public void onDisable() {
        if (correctionShutdown) {
            BlinkManager.INSTANCE.getPacketQueue().removeIf(snapshot -> snapshot.origin() == TransferOrigin.OUTGOING);
        } else if (cancelOnDisable.get()) {
            if (mc.player != null && startPos != null) {
                mc.player.setPos(startPos);
            }
            BlinkManager.INSTANCE.getPacketQueue().removeIf(snapshot -> snapshot.origin() == TransferOrigin.OUTGOING);
        } else {
            BlinkManager.INSTANCE.flush(TransferOrigin.OUTGOING);
        }
        correctionShutdown = false;
        draining = false;
        startPos = null;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) return;
        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null) {
            setEnabled(false);
            return;
        }

        long queued = countOutgoing();
        if (!draining && queued >= limit.get()) {
            if (limitAction.get() == LimitAction.DISABLE) {
                setEnabled(false);
                return;
            }
            draining = true;
        }

        if (!draining && pulse.get()) {
            long now = System.currentTimeMillis();
            if (now - lastPulseTime >= pulseDelayMs.get()) {
                draining = true;
            }
        }

        if (draining) {
            // flushMovePackets replays snapshots of both origins, so it must not
            // run while another consumer (e.g. Backtrack) holds incoming packets
            // in the shared queue; fall back to an origin-filtered flush there.
            if (hasIncomingQueued()) {
                BlinkManager.INSTANCE.flush(TransferOrigin.OUTGOING);
            } else {
                BlinkManager.INSTANCE.flushMovePackets(DRAIN_MOVES_PER_TICK);
            }
            if (countOutgoing() == 0) {
                draining = false;
                startPos = player.position();
                lastPulseTime = System.currentTimeMillis();
            }
        }
    }

    private boolean hasIncomingQueued() {
        for (var snapshot : BlinkManager.INSTANCE.getPacketQueue()) {
            if (snapshot.origin() == TransferOrigin.INCOMING) {
                return true;
            }
        }
        return false;
    }

    private long countOutgoing() {
        long count = 0;
        for (var snapshot : BlinkManager.INSTANCE.getPacketQueue()) {
            if (snapshot.origin() == TransferOrigin.OUTGOING) {
                count++;
            }
        }
        return count;
    }

    @EventHandler(priority = 100)
    public void onBlinkPacket(BlinkPacketEvent event) {
        if (!isEnabled() || event.getOrigin() != TransferOrigin.OUTGOING) return;
        Packet<?> packet = event.getPacket();
        // BlinkManager flushes the queue whenever a packet or the per-tick poll (packet == null) comes back FLUSH.
        // The client sends a tick-end packet every tick, so in movement-only mode it has to be held with the
        // movement packets, and the poll has to answer QUEUE, or nothing is ever held back.
        if (!shouldQueueOutgoing(packetMode.get(), packet)) return;
        event.setAction(BlinkManager.Action.QUEUE);
    }

    static boolean shouldQueueOutgoing(PacketMode mode, Packet<?> packet) {
        if (packet == null) return true;
        if (isMovementTraffic(packet)) return true;
        if (mode == PacketMode.MOVEMENT_ONLY) return false;
        return !BlinkManager.isOrderingSensitiveOutgoingPacket(packet);
    }

    private static boolean isMovementTraffic(Packet<?> packet) {
        return packet instanceof ServerboundMovePlayerPacket || packet instanceof ServerboundClientTickEndPacket;
    }

    @EventHandler(priority = 100)
    public void onPacketReceive(PacketEvent.Receive event) {
        if (!isEnabled()) return;
        if (BlinkManager.isCorrection(event.getPacket())) {
            correctionShutdown = true;
            setEnabled(false);
        }
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || mc.player == null) return;
        Vec3 serverPos = startPos;
        // The queued packet positions are tick snapshots; only the live player
        // endpoint has a render-frame position. Never join the trail to getX/Y/Z.
        if (serverPos == null) return;

        if (renderGhost.get()) {
            AABB box = mc.player.getDimensions(mc.player.getPose()).makeBoundingBox(serverPos);
            renderer.filledBox(box, fillColor.getArgb(), Renderer3D.DepthMode.NONE);
            renderer.outlineBox(box, lineColor.getArgb(), 2.0f, Renderer3D.DepthMode.NONE);
        }

        if (renderTrail.get()) {
            var positions = BlinkManager.INSTANCE.getQueuedMovePositions();
            Vec3 playerPos = mc.player.getPosition(tickDelta);
            int argb = lineColor.getArgb();
            int a = argb >>> 24 & 0xFF;
            int r = argb >>> 16 & 0xFF;
            int g = argb >>> 8 & 0xFF;
            int b = argb & 0xFF;
            // If the last packet describes this tick's player position,
            // replace that vertex with the fractional render position. Drawing
            // it first would create a backtracking segment every frame.
            int lastIndex = positions.size();
            while (lastIndex > 0 && positions.get(lastIndex - 1).distanceToSqr(mc.player.position()) < 1.0e-6) {
                lastIndex--;
            }

            Vec3 prev = serverPos;
            for (int i = 0; i < lastIndex; i++) {
                Vec3 pos = positions.get(i);
                if (prev.distanceToSqr(pos) > 1.0e-8) {
                    renderer.line(prev.x, prev.y + 0.1, prev.z, pos.x, pos.y + 0.1, pos.z, r, g, b, a);
                }
                prev = pos;
            }
            if (prev.distanceToSqr(playerPos) > 1.0e-8) {
                renderer.line(prev.x, prev.y + 0.1, prev.z,
                        playerPos.x, playerPos.y + 0.1, playerPos.z, r, g, b, a);
            }
        }
    }

    public enum PacketMode implements EnumValue.IdProvider {
        MOVEMENT_ONLY("movement_only"),
        ALL_OUTGOING("all_outgoing");

        private final String id;

        PacketMode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    public enum LimitAction implements EnumValue.IdProvider {
        DISABLE("disable"),
        FLUSH("flush");

        private final String id;

        LimitAction(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }
}
