/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player.offhand;

import java.util.Objects;
import java.util.UUID;

/**
 * Local request lifecycle for moving a tracked stack into the offhand. The bound
 * player, level and UUID identify the only context in which queued predicates,
 * callbacks and tick arithmetic are valid. Confirmation means the client observed
 * the expected offhand stack after the local click; it is not server acknowledgement.
 */
final class OffhandSwapState {
    enum Step { IDLE, WAIT, CONFIRMED, LOST, TIMED_OUT, CANCELLED }

    private final int confirmTicks;
    private final int timeoutTicks;
    private boolean pending;
    private boolean issued;
    private int generation;
    private int requestTick = -1;
    private int issuedTick = -1;
    private UUID playerUuid;
    private Object playerIdentity;
    private Object levelIdentity;

    OffhandSwapState(int confirmTicks, int timeoutTicks) {
        if (confirmTicks < 0 || timeoutTicks <= 0) {
            throw new IllegalArgumentException("confirmTicks=" + confirmTicks + " timeoutTicks=" + timeoutTicks);
        }
        this.confirmTicks = confirmTicks;
        this.timeoutTicks = timeoutTicks;
    }

    boolean pending() {
        return pending;
    }

    boolean awaitingClick() {
        return pending && !issued;
    }

    int generation() {
        return generation;
    }

    int begin(Object player, Object level, UUID uuid, int tick) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(uuid, "uuid");
        if (pending) throw new IllegalStateException("Offhand swap already pending");
        pending = true;
        issued = false;
        requestTick = tick;
        issuedTick = -1;
        playerUuid = uuid;
        playerIdentity = player;
        levelIdentity = level;
        return generation;
    }

    boolean matchesContext(Object player, Object level, UUID uuid) {
        return pending && playerIdentity == player && levelIdentity == level
                && playerUuid != null && playerUuid.equals(uuid);
    }

    boolean owns(int token, Object player, Object level, UUID uuid) {
        return pending && token == generation && matchesContext(player, level, uuid);
    }

    boolean markIssued(int token, int tick) {
        if (!pending || issued || token != generation || tick < requestTick) return false;
        issued = true;
        issuedTick = tick;
        return true;
    }

    /**
     * Advances one local observation without mutating this state. Callers must
     * reset after any terminal step. Tick comparisons use long arithmetic and
     * reject rewinds, so a replaced context cannot inherit an old deadline.
     */
    Step update(boolean contextMatches, int tick, boolean queued, boolean itemMatches) {
        if (!pending) return Step.IDLE;
        if (!contextMatches) return Step.CANCELLED;
        if (issued) {
            if (tick < issuedTick) return Step.CANCELLED;
            if ((long) tick >= (long) issuedTick + confirmTicks && itemMatches) return Step.CONFIRMED;
            if ((long) tick > (long) issuedTick + timeoutTicks) return Step.TIMED_OUT;
            return Step.WAIT;
        }
        if (tick < requestTick) return Step.CANCELLED;
        if (!queued || (long) tick > (long) requestTick + timeoutTicks) return Step.LOST;
        return Step.WAIT;
    }

    void reset() {
        pending = false;
        issued = false;
        requestTick = -1;
        issuedTick = -1;
        playerUuid = null;
        playerIdentity = null;
        levelIdentity = null;
        generation++;
    }
}
