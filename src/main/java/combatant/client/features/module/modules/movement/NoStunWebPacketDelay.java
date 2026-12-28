/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Packet-timing model for the WEB_DELAY cobweb bypass.
 *
 * <p>Vanilla breaks a cobweb only after the client accumulates a full break bar, while the
 * server accepts a finish once the elapsed ticks and held-tool damage reach 0.7 of that bar.
 * Grim removes the broken block from its prediction when it receives FINISHED_DIGGING, so a
 * finish sent earlier in the same tick as the movement packet makes the full-speed move valid
 * for both Grim and the server. START is issued early while approaching a web, and STOP is held
 * back until the contact tick or until the full break duration would pass without accumulating
 * Grim FastBreak balance. The budget arithmetic mirrors Grim's FastBreak and Start delay checks.
 */
final class NoStunWebPacketDelay {
    static final double SERVER_BREAK_PROGRESS = 0.7;
    static final long SERVER_TICK_MS = 50L;
    static final double FAST_BREAK_DECAY_THRESHOLD_MS = 25.0;
    static final double FAST_BREAK_JITTER_MS = 30.0;
    static final double FAST_BREAK_BALANCE_LIMIT_MS = 1000.0;
    static final double DEFAULT_FAST_BREAK_BUDGET_MS = 650.0;
    static final double RESTART_DELAY_MS = 300.0;
    static final double RESTART_DECAY_GAP_MS = 275.0;
    static final int CLEAR_TIMEOUT_TICKS = 40;
    static final int REJECTION_COOLDOWN_TICKS = 10;
    static final double MIN_WEB_BREAK_DAMAGE = 0.05;

    private record PendingClear(BlockPos pos, int stopSequence, int expiresTick) { }

    private BlockPos activeTarget;
    private Direction activeFace;
    private long activeStartMs;
    private double activeDamage;
    private int activeSlot = -1;
    private double breakBalanceMs;
    private double delayBalanceMs;
    private long lastFinishMs = Long.MIN_VALUE;
    private final Map<BlockPos, PendingClear> pendingClear = new LinkedHashMap<>();
    private final Map<BlockPos, Integer> rejectedUntilTick = new LinkedHashMap<>();

    boolean hasActiveBreak() {
        return activeTarget != null;
    }

    BlockPos activeTarget() {
        return activeTarget;
    }

    Direction activeFace() {
        return activeFace;
    }

    long activeStartMs() {
        return activeStartMs;
    }

    double activeDamage() {
        return activeDamage;
    }

    int activeSlot() {
        return activeSlot;
    }

    double breakBalanceMs() {
        return breakBalanceMs;
    }

    double delayBalanceMs() {
        return delayBalanceMs;
    }

    long lastFinishMs() {
        return lastFinishMs;
    }

    boolean hasSessionState() {
        return activeTarget != null || !pendingClear.isEmpty() || !rejectedUntilTick.isEmpty();
    }

    boolean isPendingClear(BlockPos pos) {
        return pos != null && pendingClear.containsKey(pos);
    }

    boolean isRejected(BlockPos pos, int tick) {
        if (pos == null) return false;
        Integer until = rejectedUntilTick.get(pos);
        return until != null && tick <= until;
    }

    static double predictedBreakMs(double damagePerTick) {
        if (!(damagePerTick > 0.0) || !Double.isFinite(damagePerTick)) return Double.POSITIVE_INFINITY;
        return Math.ceil(1.0 / damagePerTick) * SERVER_TICK_MS;
    }

    /**
     * Worst-case server progress after the given wall-clock elapsed time. One server tick is
     * dropped because the server compares its own tick counters across packet boundaries; its
     * finish check is {@code damage * (elapsedTicks + 1) >= 0.7}.
     */
    static double serverProgressAtFinish(double damagePerTick, long elapsedMs) {
        if (!(damagePerTick > 0.0) || !Double.isFinite(damagePerTick) || elapsedMs < 0) return 0.0;
        long worstCaseTicks = Math.max(1L, elapsedMs / SERVER_TICK_MS);
        return damagePerTick * worstCaseTicks;
    }

    static boolean serverAcceptsFinish(double damagePerTick, long elapsedMs) {
        return serverProgressAtFinish(damagePerTick, elapsedMs) >= SERVER_BREAK_PROGRESS - 1.0E-9;
    }

    static double fastBreakBalanceAfter(double currentBalanceMs, double damagePerTick, long elapsedMs) {
        if (!(damagePerTick > 0.0) || !Double.isFinite(damagePerTick) || elapsedMs < 0) {
            return Double.POSITIVE_INFINITY;
        }
        double missing = predictedBreakMs(damagePerTick) - elapsedMs + FAST_BREAK_JITTER_MS;
        double balance = clampBalance(currentBalanceMs);
        if (missing < FAST_BREAK_DECAY_THRESHOLD_MS) return balance * 0.9;
        return clampBalance(balance + missing);
    }

    static boolean fastBreakDecayReady(double damagePerTick, long elapsedMs) {
        if (!(damagePerTick > 0.0) || !Double.isFinite(damagePerTick) || elapsedMs < 0) return false;
        double missing = predictedBreakMs(damagePerTick) - elapsedMs + FAST_BREAK_JITTER_MS;
        return missing < FAST_BREAK_DECAY_THRESHOLD_MS;
    }

    static double delayBalanceAfterStart(double currentDelayBalanceMs, long lastFinishMs, long nowMs) {
        double balance = clampBalance(currentDelayBalanceMs);
        if (lastFinishMs == Long.MIN_VALUE) return balance * 0.9;
        long gap = Math.max(0L, nowMs - lastFinishMs);
        if (gap >= RESTART_DECAY_GAP_MS) return balance * 0.9;
        return clampBalance(balance + RESTART_DELAY_MS - gap);
    }

    static double clampBalance(double balanceMs) {
        return Math.clamp(balanceMs, -FAST_BREAK_BALANCE_LIMIT_MS, FAST_BREAK_BALANCE_LIMIT_MS);
    }

    static double clampBudget(double budgetMs) {
        if (!Double.isFinite(budgetMs)) return DEFAULT_FAST_BREAK_BUDGET_MS;
        return Math.clamp(budgetMs, 0.0, FAST_BREAK_BALANCE_LIMIT_MS);
    }

    boolean canStart(long nowMs, double budgetMs) {
        if (activeTarget != null) return false;
        return delayBalanceAfterStart(delayBalanceMs, lastFinishMs, nowMs) <= clampBudget(budgetMs);
    }

    boolean canFinish(double serverDamagePerTick, double grimDamagePerTick, long elapsedMs, double budgetMs) {
        if (!serverAcceptsFinish(serverDamagePerTick, elapsedMs)) return false;
        return fastBreakBalanceAfter(breakBalanceMs, grimDamagePerTick, elapsedMs) <= clampBudget(budgetMs);
    }

    /**
     * A contact tick may release STOP as soon as the server and Grim accept it. Otherwise STOP
     * waits for the full break duration (the point where Grim decays its FastBreak buffer), so
     * proactive breaks do not consume the early-finish allowance.
     */
    boolean shouldReleaseStop(boolean contact, double serverDamagePerTick, double grimDamagePerTick,
                              long elapsedMs, double budgetMs) {
        if (!serverAcceptsFinish(serverDamagePerTick, elapsedMs)) return false;
        if (fastBreakDecayReady(grimDamagePerTick, elapsedMs)) return true;
        if (!contact) return false;
        return canFinish(serverDamagePerTick, grimDamagePerTick, elapsedMs, budgetMs);
    }

    void noteStart(BlockPos target, Direction face, long nowMs, double damagePerTick, int slot) {
        if (target == null) return;
        delayBalanceMs = delayBalanceAfterStart(delayBalanceMs, lastFinishMs, nowMs);
        activeTarget = target.immutable();
        activeFace = face != null ? face : Direction.UP;
        activeStartMs = nowMs;
        activeDamage = Math.max(0.0, damagePerTick);
        activeSlot = slot;
    }

    boolean noteFinish(BlockPos pos, long nowMs, double currentDamage, int stopSequence, int tick) {
        if (activeTarget == null || !activeTarget.equals(pos)) return false;
        double grimDamage = Math.max(activeDamage, currentDamage);
        long elapsed = Math.max(0L, nowMs - activeStartMs);
        breakBalanceMs = fastBreakBalanceAfter(breakBalanceMs, grimDamage, elapsed);
        lastFinishMs = nowMs;
        pendingClear.put(activeTarget, new PendingClear(activeTarget, stopSequence, tick + CLEAR_TIMEOUT_TICKS));
        clearActive();
        return true;
    }

    void clearActive() {
        activeTarget = null;
        activeFace = null;
        activeStartMs = 0L;
        activeDamage = 0.0;
        activeSlot = -1;
    }

    void noteAbort() {
        clearActive();
    }

    List<BlockPos> acknowledge(int sequence, int tick, Predicate<BlockPos> stillWeb) {
        if (pendingClear.isEmpty()) return List.of();
        List<BlockPos> rejected = new ArrayList<>();
        Iterator<Map.Entry<BlockPos, PendingClear>> iterator = pendingClear.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<BlockPos, PendingClear> entry = iterator.next();
            if (entry.getValue().stopSequence() > sequence) continue;
            iterator.remove();
            if (stillWeb != null && stillWeb.test(entry.getKey())) {
                rejectedUntilTick.put(entry.getKey(), tick + REJECTION_COOLDOWN_TICKS);
                rejected.add(entry.getKey());
            }
        }
        return rejected;
    }

    boolean noteBlockUpdate(BlockPos pos, boolean stillWeb, int tick) {
        if (pos == null) return false;
        PendingClear pending = pendingClear.remove(pos);
        if (pending != null && stillWeb) {
            rejectedUntilTick.put(pos, tick + REJECTION_COOLDOWN_TICKS);
        }
        if (activeTarget != null && activeTarget.equals(pos)) {
            clearActive();
            return true;
        }
        return false;
    }

    void prune(int tick) {
        pendingClear.values().removeIf(entry -> tick > entry.expiresTick());
        rejectedUntilTick.values().removeIf(until -> tick > until);
    }

    /** Drops active/pending state after a correction without forgetting server-side FastBreak history. */
    void invalidateSession() {
        clearActive();
        pendingClear.clear();
        rejectedUntilTick.clear();
    }

    void reset() {
        clearActive();
        pendingClear.clear();
        rejectedUntilTick.clear();
        breakBalanceMs = 0.0;
        delayBalanceMs = 0.0;
        lastFinishMs = Long.MIN_VALUE;
    }

    static boolean invalidatesAim(Packet<?> packet, int playerId) {
        return packet instanceof ClientboundPlayerPositionPacket
                || packet instanceof ClientboundPlayerRotationPacket
                || packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == playerId
                || packet instanceof ClientboundAddEntityMotionPacket added && added.id() == playerId
                        && added.impulse() != null && added.impulse().lengthSqr() > 0.0;
    }
}
