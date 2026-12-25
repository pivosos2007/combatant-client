/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.util.logging.DebugLog;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * Package-private registry for pooled temporary targets with identity-based borrow ownership and
 * double-release guards. The registry tracks queue ownership independently of any payload ledger:
 * callers must update accounting transitions around successful poll, release and close calls.
 * Only identities recorded as borrowed may be returned; imported or foreign targets remain the
 * responsibility of their owner.
 */
final class TemporaryTargetRegistry<T> {
    private final Map<String, ArrayDeque<T>> temporary = new HashMap<>();
    private final Map<T, String> borrowedKeys = new IdentityHashMap<>();
    private final Set<T> pooled = Collections.newSetFromMap(new IdentityHashMap<>());
    private long generation;

    /**
     * Removes one queued target from the bucket for the exact supplied key and marks it borrowed
     * under that key. The key is not normalized or matched against a descriptor shape here.
     *
     * @param key compatibility bucket key
     * @return the removed target, or null when the bucket is missing or empty
     */
    @Nullable T poll(String key) {
        ArrayDeque<T> queue = temporary.get(key);
        if (queue == null) return null;
        T target = queue.poll();
        if (target != null) {
            pooled.remove(target);
            borrowedKeys.put(target, key);
        }
        return target;
    }

    /**
     * Registers a newly allocated target as borrowed under the supplied key. Imported targets
     * must not already be owned by this registry.
     *
     * @param target borrowed identity; null is ignored
     * @param key compatibility bucket key restored by a successful release
     * @throws IllegalStateException if the identity is already borrowed or queued
     */
    void recordBorrowed(@Nullable T target, String key) {
        if (target == null) return;
        if (borrowedKeys.containsKey(target) || pooled.contains(target)) {
            throw new IllegalStateException("Temporary target is already owned by the registry");
        }
        borrowedKeys.put(target, key);
    }

    /** Returns whether the exact identity is currently borrowed from this registry. */
    boolean isBorrowed(@Nullable T target) {
        return target != null && borrowedKeys.containsKey(target);
    }

    /**
     * Returns a borrowed target to its original compatibility bucket. Only currently borrowed
     * identities are accepted; foreign, repeated and post-reset returns have no effect.
     *
     * @param target target to return; null returns false
     * @return true when the target was newly queued by this call
     */
    boolean release(@Nullable T target) {
        if (target == null) return false;
        String key = borrowedKeys.remove(target);
        if (key == null) return false;
        pooled.add(target);
        temporary.computeIfAbsent(key, ignored -> new ArrayDeque<>()).add(target);
        return true;
    }

    /**
     * Compatibility overload for callers that supplied a diagnostic fallback key. Ownership is
     * checked solely against recorded borrows; the fallback key is ignored.
     */
    boolean release(@Nullable T target, String ignoredFallbackKey) {
        return release(target);
    }

    /**
     * Restores a borrowed target to the head of its original queue after a caller failed before
     * activating its ledger state.
     *
     * @param target target whose borrow must be rolled back; null or unknown returns false
     * @return true when a recorded borrow was restored
     */
    boolean restoreBorrowed(@Nullable T target) {
        if (target == null) return false;
        String key = borrowedKeys.remove(target);
        if (key == null) return false;
        pooled.add(target);
        temporary.computeIfAbsent(key, ignored -> new ArrayDeque<>()).addFirst(target);
        return true;
    }

    /**
     * Forgets a recorded borrow without queueing it, used when the target is being retired by the
     * owning pool through its normal retirement path.
     *
     * @param target borrowed identity; null or unknown returns false
     * @return true when a recorded borrow was removed
     */
    boolean discardBorrowed(@Nullable T target) {
        if (target == null) return false;
        return borrowedKeys.remove(target) != null;
    }

    /**
     * Immediately invokes {@code releaser} for every queued and borrowed target, isolating
     * {@link RuntimeException} per target and clearing all registry state even if a releaser
     * throws. Advances the registry generation so any return from a previous lease is rejected;
     * late returns find no recorded borrow instead of requeuing a retired identity. Does not
     * update payload accounting, close resources itself or defer borrowed work until return.
     *
     * @param releaser destruction or retirement callback; null disables target callbacks
     */
    void closeAll(Consumer<T> releaser) {
        try {
            for (ArrayDeque<T> queue : temporary.values()) {
                while (!queue.isEmpty()) {
                    T target = queue.poll();
                    if (target == null) continue;
                    pooled.remove(target);
                    destroyQuietly(releaser, target);
                }
            }
            if (!borrowedKeys.isEmpty()) {
                for (T borrowed : new ArrayList<>(borrowedKeys.keySet())) {
                    if (borrowed == null) continue;
                    destroyQuietly(releaser, borrowed);
                }
            }
        } finally {
            temporary.clear();
            pooled.clear();
            borrowedKeys.clear();
            generation++;
        }
    }

    /** @return number of targets currently queued across all compatibility buckets */
    int queuedCount() {
        int total = 0;
        for (ArrayDeque<T> queue : temporary.values()) {
            total += queue.size();
        }
        return total;
    }

    /** @return number of targets currently recorded as borrowed */
    int borrowedCount() {
        return borrowedKeys.size();
    }

    /** @return reset generation, incremented after each close-all operation */
    long generation() {
        return generation;
    }

    /** Invokes one releaser call and logs runtime failures without stopping close-all traversal. */
    private static <T> void destroyQuietly(Consumer<T> releaser, T target) {
        if (releaser == null) return;
        try {
            releaser.accept(target);
        } catch (RuntimeException t) {
            DebugLog.warnOnChange(
                    "combatant.rhi.temptarget.close.failed",
                    t.getClass().getSimpleName() + "|" + t.getMessage(),
                    "[CombatantRHI] failed to destroy temporary render target: {}: {}",
                    t.getClass().getSimpleName(),
                    t.getMessage()
            );
        }
    }
}
