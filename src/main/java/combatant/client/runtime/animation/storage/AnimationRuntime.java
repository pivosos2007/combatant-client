/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.storage;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.animation.clock.AnimationClock;
import combatant.client.runtime.animation.clock.BoundaryAnimationClock;
import combatant.client.runtime.animation.clock.ClockSnapshot;

import java.util.Objects;

/**
 * Owner-scoped registry of independent scalar stores and clock domains.
 * The host explicitly publishes boundaries; the registry never reads system time,
 * creates a worker or dispatches callbacks. Stores are borrowed until domain/owner close.
 * All operations are confined to the owner thread.
 */
public final class AnimationRuntime implements AutoCloseable {
    public static final long REGISTRY_BYTES = 1024L;
    private static final int DOMAIN_COUNT = AnimationClock.Domain.values().length;

    private record Entry(ScalarAnimationStore store, AnimationClock clock, BoundaryAnimationClock managed) { }

    private final OwnerScope owner;
    private final Thread thread = Thread.currentThread();
    private final AnimationMemoryBudget budget;
    private final AnimationMemoryBudget.Reservation reservation;
    private final Entry[] entries = new Entry[DOMAIN_COUNT];
    private boolean closed;

    private AnimationRuntime(OwnerScope owner, AnimationMemoryBudget budget,
                             AnimationMemoryBudget.Reservation reservation) {
        this.owner = owner;
        this.budget = budget;
        this.reservation = reservation;
    }

    public static AnimationRuntime open(OwnerScope owner) {
        return open(owner, AnimationMemoryBudget.shared());
    }

    public static AnimationRuntime open(OwnerScope owner, AnimationMemoryBudget budget) {
        Objects.requireNonNull(owner).requireOpen();
        var reservation = Objects.requireNonNull(budget).reserve(REGISTRY_BYTES);
        try {
            return owner.own(new AnimationRuntime(owner, budget, reservation));
        } catch (RuntimeException | Error failure) {
            reservation.close();
            throw failure;
        }
    }

    /** Creates a registry-driven render, game or real-time clock with a local origin of zero. */
    public ScalarAnimationStore openBoundary(AnimationClock.Domain domain, long sourceNanos, int capacity) {
        requireVacant(domain);
        var clock = new BoundaryAnimationClock(domain, sourceNanos);
        return install(domain, clock, clock, capacity);
    }

    /** Registers an externally published clock, including manual and derived clocks. */
    public ScalarAnimationStore register(AnimationClock clock, int capacity) {
        requireOpen();
        var domain = Objects.requireNonNull(Objects.requireNonNull(clock).domain());
        requireVacant(domain);
        return install(domain, clock, null, capacity);
    }

    private ScalarAnimationStore install(AnimationClock.Domain domain, AnimationClock clock,
                                         BoundaryAnimationClock managed, int capacity) {
        var store = ScalarAnimationStore.allocate(owner, clock, capacity, budget);
        try {
            entries[domain.ordinal()] = new Entry(store, clock, managed);
            return store;
        } catch (RuntimeException | Error failure) {
            store.close();
            throw failure;
        }
    }

    /** Returns the existing borrowed store, or null; never allocates one. */
    public ScalarAnimationStore store(AnimationClock.Domain domain) {
        requireOpen();
        var entry = entries[Objects.requireNonNull(domain).ordinal()];
        return entry == null || entry.store().isClosed() ? null : entry.store();
    }

    public ClockSnapshot snapshot(AnimationClock.Domain domain) {
        return requireEntry(domain).clock().snapshot();
    }

    /** Publishes one timestamp to a registry-driven clock and advances its store once. */
    public int advanceBoundary(AnimationClock.Domain domain, long sourceNanos) {
        var entry = requireEntry(domain);
        requireManaged(entry).update(sourceNanos);
        return entry.store().advance();
    }

    /** The caller updates its external clock before invoking this operation. */
    public int advancePublished(AnimationClock.Domain domain) {
        var entry = requireExternal(domain);
        return entry.store().advance();
    }

    /** Explicitly adopts an external discontinuity while preserving elapsed playback. */
    public void reanchorPublished(AnimationClock.Domain domain) {
        requireExternal(domain).store().reanchor();
    }

    /**
     * Starts a fresh epoch only when no tracks are scheduled. Retained terminal
     * outputs remain readable. Close the domain to revoke all its handles instead.
     */
    public void resetBoundary(AnimationClock.Domain domain, long sourceNanos, long timeNanos) {
        var entry = requireEntry(domain);
        var clock = requireManaged(entry);
        if (!owner.isActive() || entry.store().scheduledCount() != 0)
            throw new IllegalStateException("Boundary reset requires an active owner and no scheduled tracks");
        clock.reset(sourceNanos, timeNanos);
        entry.store().advance();
    }

    /** Releases one domain without retaining closed stores in the owner's resource stack. */
    public boolean closeDomain(AnimationClock.Domain domain) {
        requireOpen();
        int index = Objects.requireNonNull(domain).ordinal();
        var entry = entries[index];
        if (entry == null) return false;
        entry.store().close();
        entries[index] = null;
        return true;
    }

    private void requireVacant(AnimationClock.Domain domain) {
        requireOpen();
        if (entries[Objects.requireNonNull(domain).ordinal()] != null)
            throw new IllegalStateException("Animation domain already registered");
    }

    private Entry requireEntry(AnimationClock.Domain domain) {
        requireOpen();
        var entry = entries[Objects.requireNonNull(domain).ordinal()];
        if (entry == null || entry.store().isClosed())
            throw new IllegalStateException("Animation domain not open");
        return entry;
    }

    private Entry requireExternal(AnimationClock.Domain domain) {
        var entry = requireEntry(domain);
        if (entry.managed() != null) throw new IllegalStateException("Expected externally published clock");
        return entry;
    }

    private static BoundaryAnimationClock requireManaged(Entry entry) {
        if (entry.managed() == null) throw new IllegalStateException("Expected registry-driven clock");
        return entry.managed();
    }

    private void requireThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("Animation runtime owner thread required");
    }

    private void requireOpen() {
        requireThread();
        owner.requireOpen();
        if (closed) throw new IllegalStateException("Animation runtime closed");
    }

    @Override public void close() {
        requireThread();
        if (closed) return;
        closed = true;
        try {
            for (int i = entries.length - 1; i >= 0; i--) {
                var entry = entries[i];
                entries[i] = null;
                if (entry != null) entry.store().close();
            }
        } finally {
            reservation.close();
        }
    }
}
