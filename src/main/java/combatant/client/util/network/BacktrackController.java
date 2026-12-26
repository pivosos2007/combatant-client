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

import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.EnumValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.AttackEntityEvent;
import combatant.client.events.impl.BlinkPacketEvent;
import combatant.client.events.impl.EventTargetChanged;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.movement.Velocity;
import combatant.client.util.target.TargetManager;
import combatant.client.util.target.TargetingUtil;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Delays incoming movement updates for a selected target through {@link BlinkManager}.
 * Releases pending updates when the configured delay expires or a safety condition
 * invalidates the target; target position tracking is independent of packet replay.
 */
public final class BacktrackController {
    public static final BacktrackController INSTANCE = new BacktrackController();
    private final VecDeltaCodec delayedPosition = new VecDeltaCodec();
    private volatile boolean enabled;
    private Config config = Config.defaults();
    private Entity target;
    private int currentDelayMs = randomBetween(config.minDelayMs(), config.maxDelayMs());
    private int currentChance = ThreadLocalRandom.current().nextInt(0, 100);
    private long nextAllowedBacktrackMs;
    private long trackingBufferUntilMs;
    private long lastAttackMs;
    private boolean shouldPause;
    private boolean holdingIncoming;

    private BacktrackController() {
    }

    private static boolean shouldAlwaysPass(Packet<?> packet) {
        return packet instanceof ServerboundChatPacket
                || packet instanceof ServerboundChatCommandPacket
                || packet instanceof ClientboundPingPacket
                || packet instanceof ClientboundKeepAlivePacket
                || packet instanceof ClientboundSystemChatPacket
                || isPlayerHurtSound(packet);
    }

    private static boolean isPlayerHurtSound(Packet<?> packet) {
        return packet instanceof ClientboundSoundPacket sound && sound.getSound().value() == SoundEvents.PLAYER_HURT
                || packet instanceof ClientboundSoundEntityPacket entitySound
                && entitySound.getSound().value() == SoundEvents.PLAYER_HURT;
    }

    private static boolean shouldClearOnSafetyPacket(Packet<?> packet) {
        return packet instanceof ClientboundPlayerPositionPacket
                || packet instanceof ClientboundDisconnectPacket
                || packet instanceof ClientboundSetHealthPacket health && health.getHealth() <= 0.0f;
    }

    private static boolean isTargetEntityPacket(ClientboundMoveEntityPacket packet, Entity target, Minecraft mc) {
        if (packet == null || target == null || mc == null || mc.level == null) {
            return false;
        }
        Entity packetEntity = packet.getEntity(mc.level);
        return packetEntity != null && packetEntity.getId() == target.getId();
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
        AABB searchBox = mc.player.getBoundingBox().inflate(safeMax);
        double minRangeSq = safeMin * safeMin;
        double maxRangeSq = safeMax * safeMax;

        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity entity : mc.level.getEntities(mc.player, searchBox, e -> e instanceof LivingEntity)) {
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

    private static double boxedDistanceSq(Entity entity, Vec3 position) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || entity == null || position == null) {
            return Double.MAX_VALUE;
        }
        Vec3 entityPos = entity.position();
        if (entityPos == null
                || !Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)
                || !Double.isFinite(entityPos.x) || !Double.isFinite(entityPos.y) || !Double.isFinite(entityPos.z)) {
            return Double.MAX_VALUE;
        }

        AABB movedBox = entity.getBoundingBox().move(position.subtract(entityPos));
        return TargetingUtil.distanceToBoxSq(mc.player.getEyePosition(), movedBox);
    }

    static int randomBetween(int a, int b) {
        long min = Math.max(0L, Math.min((long) a, (long) b));
        long max = Math.max(min, Math.max((long) a, (long) b));
        return (int) Math.min(Integer.MAX_VALUE, ThreadLocalRandom.current().nextLong(min, max + 1L));
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Changes the delay policy. Disabling flushes queued incoming packets and clears
     * tracked target state.
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        clear(!enabled);
    }

    public Config getConfig() {
        return config;
    }

    public void configure(Config config) {
        this.config = config != null ? config : Config.defaults();
        this.currentDelayMs = randomBetween(this.config.minDelayMs(), this.config.maxDelayMs());
    }

    public boolean isLagging() {
        return enabled && hasQueuedIncoming();
    }

    /** True while this controller has queued incoming packets in the shared BlinkManager queue. */
    public boolean isHoldingIncoming() {
        return enabled && holdingIncoming && hasQueuedIncoming();
    }

    private static boolean isVelocityHoldingIncoming() {
        Velocity velocity = Modules.get(Velocity.class);
        return velocity != null && velocity.isHoldingIncoming();
    }

    /**
     * Returns the last tracked packet position, or {@link Vec3#ZERO} when unavailable.
     * This is not the target entity's currently rendered position.
     */
    public Vec3 getTrackedPosition() {
        return delayedPosition.getBase();
    }

    public Entity getTarget() {
        return target;
    }

    public void setTarget(Entity target) {
        processTarget(target);
    }

    public boolean shouldRenderTrackedBody() {
        Entity currentTarget = target;
        if (!enabled
                || !(currentTarget instanceof LivingEntity living)
                || !living.isAlive()
                || delayedPosition.getBase().equals(Vec3.ZERO)) {
            return false;
        }

        return config.targetMode() == TargetMode.RANGE
                || hasQueuedIncoming()
                || System.currentTimeMillis() - lastAttackMs <= config.lastAttackTimeToWorkMs();
    }

    @EventHandler
    public void onAttack(AttackEntityEvent event) {
        if (!enabled || config.targetMode() != TargetMode.ATTACK || event == null) {
            return;
        }

        lastAttackMs = System.currentTimeMillis();
        currentChance = ThreadLocalRandom.current().nextInt(0, 100);
        processTarget(event.getTarget());
    }

    @EventHandler
    public void onTargetChanged(EventTargetChanged event) {
        if (!enabled) {
            return;
        }
        if (config.targetMode() != TargetMode.ATTACK) {
            return;
        }
        if (event.currentSource == TargetManager.Source.ATTACK && event.current != null) {
            lastAttackMs = System.currentTimeMillis();
            currentChance = ThreadLocalRandom.current().nextInt(0, 100);
            processTarget(event.current);
        }
    }

    @EventHandler(priority = Integer.MAX_VALUE)
    public void onWorldChange(WorldChangeEvent event) {
        holdingIncoming = false;
        target = null;
        delayedPosition.setBase(Vec3.ZERO);
        shouldPause = false;
        trackingBufferUntilMs = 0L;
        lastAttackMs = 0L;
        nextAllowedBacktrackMs = 0L;
    }

    @EventHandler
    public void onTick(GameTickEvent event) {
        if (!enabled) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            clear(true);
            return;
        }

        if (config.targetMode() == TargetMode.RANGE) {
            LivingEntity enemy = findEnemy(mc, config.minRange(), config.maxRange());
            if (enemy != null) {
                processTarget(enemy);
            } else if (target != null || hasQueuedIncoming()) {
                clear(true);
            }
        } else if (target != null) {
            if (!(target instanceof LivingEntity living)
                    || target.isRemoved()
                    || !living.isAlive()
                    || living.level() != mc.level
                    || !TargetingUtil.isHostileCombatCandidate(living)) {
                clear(true);
            }
        }

        boolean hadQueuedIncoming = hasQueuedIncoming();
        boolean shouldCancel = shouldCancelPackets();
        if (shouldCancel) {
            long now = System.currentTimeMillis();
            BlinkManager.INSTANCE.flush(snapshot ->
                    snapshot.origin() == TransferOrigin.INCOMING
                            && snapshot.timestamp() <= now - currentDelayMs
            );
        } else if (hadQueuedIncoming && holdingIncoming && !isVelocityHoldingIncoming()) {
            BlinkManager.INSTANCE.flush(TransferOrigin.INCOMING);
        }

        if (!hasQueuedIncoming()) {
            holdingIncoming = false;
            currentDelayMs = randomBetween(config.minDelayMs(), config.maxDelayMs());
            if (target instanceof LivingEntity living) {
                delayedPosition.setBase(living.getPositionCodec().getBase());
                shouldPause = living.hurtTime >= config.pauseHurtTime();
            }
        }
    }

    @EventHandler
    public void onBlinkPacket(BlinkPacketEvent event) {
        if (!enabled || event == null || event.getOrigin() != TransferOrigin.INCOMING) {
            return;
        }

        Packet<?> packet = event.getPacket();
        boolean shouldCancel = shouldCancelPackets();
        boolean hasQueuedIncoming = hasQueuedIncoming();

        if (packet == null) {
            if (shouldCancel || hasQueuedIncoming) {
                event.setAction(BlinkManager.Action.PASS);
            }
            return;
        }

        if (!hasQueuedIncoming && !shouldCancel) {
            return;
        }

        if (shouldAlwaysPass(packet)) {
            event.setAction(BlinkManager.Action.PASS);
            return;
        }

        if (shouldClearOnSafetyPacket(packet)) {
            clear(true);
            event.setAction(BlinkManager.Action.PASS);
            return;
        }

        Entity currentTarget = target;
        if (currentTarget == null) {
            return;
        }

        Vec3 nextTargetPos = peekPacketTargetPosition(packet, currentTarget);
        if (nextTargetPos == null) {
            event.setAction(BlinkManager.Action.PASS);
            return;
        }

        // Advance the delta base on every consumed peek, including FLUSH: the
        // packet moves the entity to nextTargetPos either way, and the next
        // relative delta must decode from there.
        delayedPosition.setBase(nextTargetPos);

        if (boxedDistanceSq(currentTarget, nextTargetPos) < boxedDistanceSq(currentTarget, currentTarget.position())) {
            event.setAction(BlinkManager.Action.FLUSH);
            return;
        }

        holdingIncoming = true;
        event.setAction(BlinkManager.Action.QUEUE);
    }

    public void clear(boolean handlePackets) {
        clear(handlePackets, false, true);
    }

    private void clear(boolean handlePackets, boolean clearOnly, boolean resetNextBacktrackDelay) {
        if (holdingIncoming && !isVelocityHoldingIncoming()) {
            if (handlePackets && !clearOnly) {
                BlinkManager.INSTANCE.flush(TransferOrigin.INCOMING);
            } else if (clearOnly) {
                BlinkManager.INSTANCE.flush(snapshot ->
                        snapshot.origin() == TransferOrigin.INCOMING
                                && (snapshot.packet() instanceof ClientboundPingPacket
                                || snapshot.packet() instanceof ClientboundKeepAlivePacket)
                );
                BlinkManager.INSTANCE.getPacketQueue().removeIf(snapshot -> snapshot.origin() == TransferOrigin.INCOMING);
            }
        }

        if (target != null && resetNextBacktrackDelay) {
            nextAllowedBacktrackMs = System.currentTimeMillis()
                    + randomBetween(config.minNextBacktrackDelayMs(), config.maxNextBacktrackDelayMs());
        }

        holdingIncoming = false;
        target = null;
        delayedPosition.setBase(Vec3.ZERO);
        shouldPause = false;
    }

    private void processTarget(Entity enemy) {
        if (!(enemy instanceof LivingEntity living)) {
            return;
        }

        if (!shouldBacktrack(living)) {
            if (enemy == target) {
                shouldPause = living.hurtTime >= config.pauseHurtTime();
            }
            return;
        }

        if (enemy != target) {
            clear(true, false, false);
            delayedPosition.setBase(enemy.getPositionCodec().getBase());
        }

        target = enemy;
        shouldPause = living.hurtTime >= config.pauseHurtTime();
    }

    private boolean shouldCancelPackets() {
        return target instanceof LivingEntity living && living.isAlive() && shouldBacktrack(living);
    }

    private boolean shouldBacktrack(LivingEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || !TargetingUtil.isHostileCombatCandidate(entity)) {
            return false;
        }
        double minRange = config.minRange();
        double maxRange = config.maxRange();
        if (!Double.isFinite(minRange) || !Double.isFinite(maxRange)) {
            return false;
        }
        double safeMin = Math.max(0.0, Math.min(minRange, maxRange));
        double safeMax = Math.max(safeMin, Math.max(minRange, maxRange));
        if (!Double.isFinite(safeMax)) {
            return false;
        }

        long now = System.currentTimeMillis();
        double distSq = boxedDistanceSq(entity, entity.position());
        boolean inRange = Double.isFinite(distSq)
                && distSq >= safeMin * safeMin
                && distSq <= safeMax * safeMax;
        if (inRange) {
            trackingBufferUntilMs = now + config.trackingBufferMs();
        }

        boolean attackWindow = config.targetMode() != TargetMode.ATTACK
                || now - lastAttackMs <= config.lastAttackTimeToWorkMs();

        boolean paused = config.pauseOnHurtTime() && entity.hurtTime >= config.pauseHurtTime();
        return (inRange || now < trackingBufferUntilMs)
                && mc.player.tickCount > 10
                && currentChance < config.chancePercent()
                && now >= nextAllowedBacktrackMs
                && !paused
                && attackWindow;
    }

    private boolean shouldPause() {
        return config.pauseOnHurtTime() && shouldPause;
    }

    private boolean hasQueuedIncoming() {
        for (PacketSnapshot snapshot : BlinkManager.INSTANCE.getPacketQueue()) {
            if (snapshot.origin() == TransferOrigin.INCOMING) {
                return true;
            }
        }
        return false;
    }

    private Vec3 peekPacketTargetPosition(Packet<?> packet, Entity target) {
        Minecraft mc = Minecraft.getInstance();
        if (target == null || mc == null || mc.level == null) {
            return null;
        }

        if (packet instanceof ClientboundMoveEntityPacket entityPacket && isTargetEntityPacket(entityPacket, target, mc) && entityPacket.hasPosition()) {
            return entityPacket.getPositionDelta().decode(delayedPosition).endPosition();
        }
        if (packet instanceof ClientboundTeleportEntityPacket positionPacket && positionPacket.id() == target.getId()) {
            PositionMoveRotation current = new PositionMoveRotation(
                    delayedPosition.getBase(),
                    target.getDeltaMovement(),
                    target.getYRot(),
                    target.getXRot()
            );
            return PositionMoveRotation.calculateAbsolute(current, positionPacket.change(), positionPacket.relatives()).position();
        }
        if (packet instanceof ClientboundEntityPositionSyncPacket syncPacket && syncPacket.id() == target.getId()) {
            return syncPacket.position().endPosition();
        }
        return null;
    }

    public enum TargetMode implements EnumValue.IdProvider {
        ATTACK("attack"),
        RANGE("range");

        private final String id;

        TargetMode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    public record Config(
            double minRange,
            double maxRange,
            int minDelayMs,
            int maxDelayMs,
            int minNextBacktrackDelayMs,
            int maxNextBacktrackDelayMs,
            int trackingBufferMs,
            int chancePercent,
            boolean pauseOnHurtTime,
            int pauseHurtTime,
            int lastAttackTimeToWorkMs,
            TargetMode targetMode
    ) {
        public Config {
            if (targetMode == null) {
                targetMode = TargetMode.ATTACK;
            }
        }

        public static Config defaults() {
            return new Config(0.0, 3.0, 100, 150, 0, 10, 500, 100, false, 3, 1000, TargetMode.ATTACK);
        }
    }
}
