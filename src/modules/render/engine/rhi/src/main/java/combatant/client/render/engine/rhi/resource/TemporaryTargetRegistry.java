/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Package-private registry for pooled temporary targets with identity-based double-release and
 * borrowed-close guards. The registry tracks queue ownership independently of any payload ledger:
 * callers must update accounting transitions around successful poll, release and close calls.
 */
final class TemporaryTargetRegistry<T> {
    private static final Logger LOGGER = LoggerFactory.getLogger("Combatant/Rhi");
    private final Map<String, Queue<T>> temporary = new HashMap<>();
    private final Map<T, String> borrowedKeys = new IdentityHashMap<>();
    private final Set<T> pooled = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<T> destroyedWhileBorrowed = Collections.newSetFromMap(new IdentityHashMap<>());
    private int generation;

    /**
     * Removes one queued target from the bucket for the exact supplied key and marks it borrowed
     * under that key. The key is not normalized or matched against a descriptor shape here.
     *
     * @param key compatibility bucket key
     * @return the removed target, or null when the bucket is missing or empty
     */
    @Nullable T poll(String key) {
        Queue<T> queue = temporary.get(key);
        if (queue == null) return null;
        T target = queue.poll();
        if (target != null) {
            pooled.remove(target);
            borrowedKeys.put(target, key);
        }
        return target;
    }

    /**
     * Registers a newly allocated or externally detached target as borrowed under the supplied key,
     * clearing any previous destroyed-while-borrowed marker for that identity.
     *
     * @param target borrowed identity; null is ignored
     * @param key compatibility bucket key restored by a successful release
     */
    void recordBorrowed(@Nullable T target, String key) {
        if (target == null) return;
        destroyedWhileBorrowed.remove(target);
        pooled.remove(target);
        borrowedKeys.put(target, key);
    }

    /**
     * Returns a borrowed target to its compatibility bucket, rejects a repeated return of an
     * already queued or destroyed-while-borrowed identity, and otherwise accepts the target even
     * when it was never borrowed from this registry by queuing it under {@code fallbackKey}.
     * Ownership is therefore not enforced by this method; it performs no ledger transitions.
     *
     * @param target target to return; null returns false
     * @param fallbackKey bucket used for an identity without a recorded borrow
     * @return true when the target was newly queued by this call
     */
    boolean release(@Nullable T target, String fallbackKey) {
        if (target == null) return false;
        if (destroyedWhileBorrowed.remove(target)) return false;
        if (pooled.contains(target)) return false;
        String key = borrowedKeys.remove(target);
        if (key == null) {
            key = fallbackKey;
        }
        pooled.add(target);
        temporary.computeIfAbsent(key, ignored -> new ArrayDeque<>()).add(target);
        return true;
    }

    /**
     * Returns a borrowed target to its recorded compatibility bucket without adopting unknown
     * identities. Performs no ledger transitions.
     *
     * @param target target to return; null or non-borrowed identities return false
     * @return true when the borrowed target was newly queued by this call
     */
    boolean release(@Nullable T target) {
        if (target == null) return false;
        if (destroyedWhileBorrowed.remove(target)) return false;
        if (pooled.contains(target)) return false;
        String key = borrowedKeys.remove(target);
        if (key == null) return false;
        pooled.add(target);
        temporary.computeIfAbsent(key, ignored -> new ArrayDeque<>()).add(target);
        return true;
    }

    /** @return whether the exact identity is currently recorded as borrowed */
    boolean isBorrowed(@Nullable T target) {
        return target != null && borrowedKeys.containsKey(target);
    }

    /**
     * Restores a borrowed target to its recorded compatibility bucket after a failed borrow
     * preparation, keeping the identity available for a later poll without ledger transitions.
     *
     * @param target borrowed identity; null or non-borrowed identities are ignored
     */
    void restoreBorrowed(@Nullable T target) {
        if (target == null) return;
        String key = borrowedKeys.remove(target);
        if (key == null || pooled.contains(target)) return;
        pooled.add(target);
        temporary.computeIfAbsent(key, ignored -> new ArrayDeque<>()).add(target);
    }

    /**
     * Detaches a borrowed identity that is being retired without requeueing. Later returns are
     * rejected as already destroyed while borrowed.
     *
     * @param target borrowed identity; null is ignored
     */
    void discardBorrowed(@Nullable T target) {
        if (target == null) return;
        borrowedKeys.remove(target);
        pooled.remove(target);
        destroyedWhileBorrowed.add(target);
    }

    /** @return number of completed temporary-cache resets */
    int generation() {
        return generation;
    }

    /**
     * Immediately invokes {@code releaser} for every queued and borrowed target, isolating
     * {@link RuntimeException} per target and clearing all registry state even if a releaser
     * throws. Borrowed targets are marked destroyed-while-borrowed before release so a later
     * return is ignored instead of requeuing a destroyed identity. Does not update payload
     * accounting, close resources itself or defer borrowed work until return.
     *
     * @param releaser destruction or retirement callback; null disables target callbacks
     */
    void closeAll(Consumer<T> releaser) {
        try {
            for (Queue<T> queue : temporary.values()) {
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
                    destroyedWhileBorrowed.add(borrowed);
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
        for (Queue<T> queue : temporary.values()) {
            total += queue.size();
        }
        return total;
    }

    /** @return number of targets currently recorded as borrowed or destroyed while borrowed */
    int borrowedCount() {
        return borrowedKeys.size();
    }

    /** Invokes one releaser call and logs runtime failures without stopping close-all traversal. */
    private static <T> void destroyQuietly(Consumer<T> releaser, T target) {
        if (releaser == null) return;
        try {
            releaser.accept(target);
        } catch (RuntimeException t) {
            LOGGER.warn("[CombatantRHI] failed to destroy temporary render target: {}: {}",
                    t.getClass().getSimpleName(), t.getMessage());
        }
    }
}
