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
import java.util.Queue;
import java.util.Set;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * Package-private registry for pooled temporary targets with double-release and borrowed-close guards.
 */
final class TemporaryTargetRegistry<T> {
    private final Map<String, Queue<T>> temporary = new HashMap<>();
    private final Map<T, String> borrowedKeys = new IdentityHashMap<>();
    private final Set<T> pooled = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<T> destroyedWhileBorrowed = Collections.newSetFromMap(new IdentityHashMap<>());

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

    void recordBorrowed(@Nullable T target, String key) {
        if (target == null) return;
        destroyedWhileBorrowed.remove(target);
        pooled.remove(target);
        borrowedKeys.put(target, key);
    }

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
        }
    }

    int queuedCount() {
        int total = 0;
        for (Queue<T> queue : temporary.values()) {
            total += queue.size();
        }
        return total;
    }

    int borrowedCount() {
        return borrowedKeys.size();
    }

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
