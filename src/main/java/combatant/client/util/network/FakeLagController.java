/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on LiquidBounce
 * (https://github.com/CCBlueX/LiquidBounce).
 * Copyright (c) 2015-2026 CCBlueX.
 *
 * LiquidBounce portions are licensed under GPLv3-or-later.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.util.network;

import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.EnumValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.BlinkPacketEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.util.item.FoodUtil;
import combatant.client.util.target.TargetingUtil;

import java.util.EnumSet;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Decides when outgoing packets are queued by {@link BlinkManager} according to
 * the configured delay and safety policy. Disabling the controller releases
 * outstanding outgoing packets.
 */
public final class FakeLagController {
    public static final FakeLagController INSTANCE = new FakeLagController();

    /**
     * Maximum outgoing movement delay (in ms) allowed on multiplayer GrimAC servers
     * so burst flushes stay within GrimAC TimerA drift (120 ms) and TimerBalanceCheck (100 ms).
     */
    public static final int GRIM_MAX_DELAY_MS = 100;
    /**
     * Maximum queued outgoing movement packets on multiplayer so at most 2 move packets
     * (1 queued + 1 current tick) are ever sent in a single tick.
     */
    public static final int GRIM_MAX_QUEUED_MOVES = 1;

    private volatile boolean enabled;
    private Config config = Config.defaults();
    private long nextDelayMs = randomDelay(config);
    private volatile long recoilUntilMs;
    private boolean awaitingCorrectionResponse;
    private Integer pendingTeleportId;

    FakeLagController() {
    }

    static boolean shouldPassOnSafetyPacket(Packet<?> packet, Integer localPlayerId) {
        if (packet == null) {
            return false;
        }
        if (BlinkManager.isCorrection(packet)
                || packet instanceof ClientboundRespawnPacket
                || packet instanceof ClientboundLoginPacket
                || packet instanceof ServerboundResourcePackPacket) {
            return true;
        }
        if (packet instanceof ClientboundSetEntityMotionPacket motion) {
            return localPlayerId != null && motion.id() == localPlayerId;
        }
        if (packet instanceof ClientboundAddEntityMotionPacket motion) {
            return localPlayerId != null && motion.id() == localPlayerId
                    && motion.impulse() != null && motion.impulse().lengthSqr() > 0.0;
        }
        return packet instanceof ClientboundSetHealthPacket;
    }

    private static boolean isConsumable(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && (FoodUtil.isFood(stack) || stack.get(DataComponents.CONSUMABLE) != null);
    }

    private static LivingEntity findEnemy(Minecraft mc, double minRange, double maxRange) {
        if (mc == null || mc.level == null || mc.player == null
                || !Double.isFinite(minRange) || !Double.isFinite(maxRange)) {
            return null;
        }
        double safeMin = Math.max(0.0, Math.min(minRange, maxRange));
        double safeMax = Math.max(safeMin, Math.max(minRange, maxRange));
        if (!Double.isFinite(safeMax)) {
            return null;
        }
        AABB box = mc.player.getBoundingBox().inflate(safeMax);
        double minRangeSq = safeMin * safeMin;
        double maxRangeSq = safeMax * safeMax;
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity entity : mc.level.getEntities(mc.player, box, e -> e instanceof LivingEntity)) {
            LivingEntity living = (LivingEntity) entity;
            if (!TargetingUtil.isHostileCombatCandidate(living)) {
                continue;
            }
            double dist = TargetingUtil.distanceToEntityBoxSq(mc.player.getEyePosition(), living);
            if (dist >= minRangeSq && dist <= maxRangeSq && dist < bestDist) {
                best = living;
                bestDist = dist;
            }
        }
        return best;
    }

    static long randomDelay(Config config) {
        int min = Math.max(0, Math.min(config.minDelayMs(), config.maxDelayMs()));
        int max = Math.max(min, Math.max(config.minDelayMs(), config.maxDelayMs()));
        return ThreadLocalRandom.current().nextLong(min, (long) max + 1L);
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Activates or deactivates the outgoing-packet delay.
     * Disabling immediately flushes the shared outgoing queue.
     */
    public void setEnabled(boolean enabled) {
        if (this.enabled == enabled) return;
        this.enabled = enabled;
        resetDelay();
        if (!enabled) BlinkManager.INSTANCE.flush(TransferOrigin.OUTGOING);
    }

    public Config getConfig() {
        return config;
    }

    public void configure(Config config) {
        this.config = config != null ? config : Config.defaults();
        this.nextDelayMs = randomDelay(this.config);
    }

    @EventHandler
    public void onWorldChange(WorldChangeEvent event) {
        if (enabled) resetDelay();
    }

    private void resetDelay() {
        nextDelayMs = randomDelay(config);
        recoilUntilMs = 0L;
        awaitingCorrectionResponse = false;
        pendingTeleportId = null;
    }

    long recoilUntilMsForTest() {
        return recoilUntilMs;
    }

    boolean handleIncomingSafetyPacket(Packet<?> packet, Integer localPlayerId, BlinkManager blinkManager, long nowMs) {
        if (packet instanceof ClientboundRespawnPacket || packet instanceof ClientboundLoginPacket) {
            resetDelay();
            blinkManager.discardOutgoing();
            return true;
        }
        if (shouldPassOnSafetyPacket(packet, localPlayerId)) {
            recoilUntilMs = extendRecoil(recoilUntilMs, nowMs, config.recoilTimeMs());
            if (BlinkManager.isCorrection(packet)) {
                // A rotation correction is acknowledged with an ordinary movement packet,
                // even when the configured recoil time is zero.
                if (packet instanceof ClientboundPlayerPositionPacket position) {
                    pendingTeleportId = position.id();
                } else {
                    awaitingCorrectionResponse = true;
                }
                blinkManager.discardOutgoing();
            } else if (packet instanceof ClientboundSetHealthPacket health && health.getHealth() <= 0.0f) {
                pendingTeleportId = null;
                awaitingCorrectionResponse = false;
                blinkManager.discardOutgoing();
            } else {
                blinkManager.flush(TransferOrigin.OUTGOING);
            }
            return true;
        }
        return false;
    }

    static boolean isOrderingSensitiveOutgoingPacket(Packet<?> packet) {
        return BlinkManager.isOrderingSensitiveOutgoingPacket(packet);
    }

    /** Delaying a tick-end packet on its own only creates an empty tick burst; pair it with held movement. */
    static boolean shouldDelayTickEnd(boolean privateWorld, boolean hasQueuedOutgoingMovement) {
        return privateWorld || hasQueuedOutgoingMovement;
    }

    static long extendRecoil(long currentRecoilUntilMs, long nowMs, int recoilTimeMs) {
        return Math.max(currentRecoilUntilMs, nowMs + Math.max(0L, recoilTimeMs));
    }

    private boolean shouldArmRecoil(Packet<?> packet) {
        return packet instanceof ServerboundResourcePackPacket
                || isOrderingSensitiveOutgoingPacket(packet)
                || (!config.flushOn().isEmpty() && config.flushOn().stream().anyMatch(flushOn -> flushOn.test(packet)));
    }

    long effectiveDelayMs(boolean privateWorld) {
        long delay = Math.max(0L, nextDelayMs);
        return privateWorld ? delay : Math.min(delay, GRIM_MAX_DELAY_MS);
    }

    private static void flushIfQueued(BlinkPacketEvent event) {
        if (BlinkManager.INSTANCE.hasQueuedOutgoing()) {
            event.setAction(BlinkManager.Action.FLUSH);
        }
    }

    @EventHandler
    public void onBlinkPacket(BlinkPacketEvent event) {
        if (event == null || !enabled) {
            return;
        }

        long now = System.currentTimeMillis();
        Packet<?> packet = event.getPacket();
        if (event.getOrigin() == TransferOrigin.INCOMING) {
            Minecraft mcIn = Minecraft.getInstance();
            LocalPlayer playerIn = mcIn != null ? mcIn.player : null;
            handleIncomingSafetyPacket(packet, playerIn != null ? playerIn.getId() : null, BlinkManager.INSTANCE, now);
            return;
        }
        if (event.getOrigin() != TransferOrigin.OUTGOING) {
            return;
        }

        if (packet instanceof ServerboundAcceptTeleportationPacket ack) {
            // 26.3 includes the corrected position in the acknowledgement itself.
            if (pendingTeleportId != null && pendingTeleportId == ack.id()) pendingTeleportId = null;
            event.setAction(BlinkManager.Action.PASS);
            return;
        }

        if (packet != null && BlinkManager.shouldAlwaysPass(packet)
                && !isOrderingSensitiveOutgoingPacket(packet)
                && !(packet instanceof ServerboundResourcePackPacket)) {
            event.setAction(BlinkManager.Action.PASS);
            return;
        }

        if (pendingTeleportId != null || awaitingCorrectionResponse) {
            if (packet instanceof ServerboundMovePlayerPacket
                    || packet instanceof ServerboundMoveVehiclePacket) {
                awaitingCorrectionResponse = false;
                event.setAction(BlinkManager.Action.PASS);
                return;
            }
            flushIfQueued(event);
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc != null ? mc.player : null;
        if (player == null || mc.level == null || player.isDeadOrDying() || player.isInWater()
                || player.isPassenger() || ClientScreen.current() != null || now < recoilUntilMs) {
            if (packet != null && shouldArmRecoil(packet)) {
                recoilUntilMs = extendRecoil(recoilUntilMs, now, config.recoilTimeMs());
            }
            flushIfQueued(event);
            return;
        }

        var server = mc.getSingleplayerServer();
        boolean privateWorld = server != null && !server.isPublished()
                && player.connection != null && player.connection.getConnection().isMemoryConnection();
        if (packet instanceof ServerboundClientTickEndPacket
                && !shouldDelayTickEnd(privateWorld, BlinkManager.INSTANCE.hasQueuedOutgoingMovement())) {
            return;
        }
        if (!config.canDelay(packet, privateWorld)) {
            if (!(config.strictMultiplayer() && !privateWorld) && packet != null && shouldArmRecoil(packet)) {
                recoilUntilMs = extendRecoil(recoilUntilMs, now, config.recoilTimeMs());
            }
            flushIfQueued(event);
            return;
        }

        long delayMs = effectiveDelayMs(privateWorld);
        if (delayMs == 0L || BlinkManager.INSTANCE.isAboveTime(delayMs, TransferOrigin.OUTGOING)) {
            nextDelayMs = randomDelay(config);
            flushIfQueued(event);
            return;
        }
        if (!privateWorld) {
            int queuedMoves = BlinkManager.INSTANCE.queuedOutgoingMoveCount();
            if ((packet instanceof ServerboundMovePlayerPacket && queuedMoves >= GRIM_MAX_QUEUED_MOVES)
                    || (packet == null && queuedMoves > GRIM_MAX_QUEUED_MOVES)) {
                nextDelayMs = randomDelay(config);
                flushIfQueued(event);
                return;
            }
        }
        if (player.isUsingItem() && isConsumable(player.getUseItem())) {
            flushIfQueued(event);
            return;
        }

        if (config.mode() == Mode.CONSTANT) {
            event.setAction(BlinkManager.Action.QUEUE);
            return;
        }

        if (packet == null && !BlinkManager.INSTANCE.hasQueuedOutgoing()) {
            // Per-tick poll with no queued outgoing packets: flushing is a no-op, so skip enemy scanning.
            return;
        }

        LivingEntity enemy = findEnemy(mc, config.minRange(), config.maxRange());
        if (enemy == null) {
            flushIfQueued(event);
            return;
        }

        Vec3 serverPosition = player.position();
        for (PacketSnapshot snapshot : BlinkManager.INSTANCE.getPacketQueue()) {
            if (snapshot.origin() == TransferOrigin.OUTGOING
                    && snapshot.packet() instanceof ServerboundMovePlayerPacket move && move.hasPosition()) {
                serverPosition = new Vec3(move.getX(serverPosition.x), move.getY(serverPosition.y), move.getZ(serverPosition.z));
                break;
            }
        }
        AABB serverBox = player.getDimensions(player.getPose()).makeBoundingBox(serverPosition);

        double serverDistance = enemy.position().distanceTo(serverPosition);
        double clientDistance = enemy.position().distanceTo(player.position());
        if (serverDistance < clientDistance || enemy.getBoundingBox().intersects(serverBox)) {
            flushIfQueued(event);
            return;
        }

        event.setAction(BlinkManager.Action.QUEUE);
    }

    public enum Mode implements EnumValue.IdProvider {
        CONSTANT("constant"),
        DYNAMIC("dynamic");

        private final String id;

        Mode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    public enum FlushOn {
        ENTITY_INTERACT,
        BLOCK_INTERACT,
        ACTION;

        boolean test(Packet<?> packet) {
            return switch (this) {
                case ENTITY_INTERACT -> packet instanceof ServerboundAttackPacket
                        || packet instanceof ServerboundInteractPacket
                        || packet instanceof ServerboundPunchPacket;
                case BLOCK_INTERACT -> packet instanceof ServerboundUseItemOnPacket
                        || packet instanceof ServerboundSignUpdatePacket;
                case ACTION -> packet instanceof ServerboundPlayerActionPacket;
            };
        }
    }

    public record Config(
            double minRange,
            double maxRange,
            int minDelayMs,
            int maxDelayMs,
            int recoilTimeMs,
            Mode mode,
            EnumSet<FlushOn> flushOn,
            boolean strictMultiplayer
    ) {
        public Config {
            if (mode == null) mode = Mode.DYNAMIC;
            flushOn = flushOn == null ? EnumSet.noneOf(FlushOn.class) : EnumSet.copyOf(flushOn);
        }

        boolean canDelay(Packet<?> packet, boolean privateWorld) {
            if (strictMultiplayer && !privateWorld) return false;
            // A null packet is the queue's per-tick poll, not a network update.
            return packet == null || packet instanceof ServerboundMovePlayerPacket
                    || packet instanceof ServerboundClientTickEndPacket;
        }

        public static Config defaults() {
            return new Config(2.0, 5.0, 50, 100, 250, Mode.DYNAMIC, EnumSet.noneOf(FlushOn.class), false);
        }
    }
}
