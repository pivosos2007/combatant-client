/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import java.util.ArrayList;

/**
 * Tracks dynamic-mesh arenas with outstanding mapped writes or staged BufferSubData uploads.
 *
 * <p>Blaze3D's {@code MappedView.close()} flushes the <em>whole</em> buffer (the arenas are 32 MiB / 8 MiB)
 * and unmaps it. Closing a view after every mesh therefore cost two full-buffer flushes plus map/unmap
 * calls per uploaded mesh. Arenas keep one view open per buffer while meshes are being recorded and
 * this class closes them once, right before the first draw that could read the data.</p>
 *
 * <p>Tracking is identity-based and synchronized on a small pending list; <code>pending</code> is a
 * volatile fast-path flag so idle draws avoid locking. {@link #flushPending()} detaches and untracks
 * the entire snapshot before invoking any callback, so a callback failure cannot strand later
 * targets' tracking flags. Each target's mapping close and staged upload are attempted independently
 * and all failures are aggregated with suppressed exceptions; failed targets are not re-tracked and a
 * subsequent write to the owning arena is required to schedule another flush.</p>
 */
public final class DynamicMeshWrites {
    private static final ArrayList<PendingMeshFlushTarget> PENDING = new ArrayList<>(4);
    private static volatile boolean pending;

    private DynamicMeshWrites() {
    }

    /**
     * Adds a target to the pending snapshot unless its tracking flag is already set. The target and
     * its buffers remain owned by the backend; this method only records the flush obligation.
     */
    static void track(PendingMeshFlushTarget target) {
        if (target == null) return;
        synchronized (PENDING) {
            if (target.isTrackedForFlush()) return;
            target.setTrackedForFlush(true);
            PENDING.add(target);
            pending = true;
        }
    }

    /** Removes every pending occurrence of the target and clears its tracking flag; null is ignored. */
    static void untrack(PendingMeshFlushTarget target) {
        if (target == null) return;
        synchronized (PENDING) {
            for (int i = PENDING.size() - 1; i >= 0; i--) {
                if (PENDING.get(i) == target) {
                    PENDING.remove(i);
                }
            }
            target.setTrackedForFlush(false);
            pending = !PENDING.isEmpty();
        }
    }

    /**
     * Flushes and unmaps every arena buffer that received writes since the last call. Cheap when idle.
     * Mapping close and staged upload run for every snapshot target even when an earlier callback
     * throws; the first failure is rethrown after the traversal with later failures suppressed.
     * No GPU completion wait is performed and failures are not retried automatically.
     */
    public static void flushPending() {
        if (!pending) return;
        final ArrayList<PendingMeshFlushTarget> snapshot;
        synchronized (PENDING) {
            if (PENDING.isEmpty()) {
                pending = false;
                return;
            }
            snapshot = new ArrayList<>(PENDING);
            for (int i = 0, size = snapshot.size(); i < size; i++) {
                snapshot.get(i).setTrackedForFlush(false);
            }
            PENDING.clear();
            pending = false;
        }

        Throwable firstFailure = null;
        for (int i = 0, size = snapshot.size(); i < size; i++) {
            PendingMeshFlushTarget target = snapshot.get(i);
            try {
                target.closeMappings();
            } catch (Throwable t) {
                if (firstFailure == null) {
                    firstFailure = t;
                } else {
                    firstFailure.addSuppressed(t);
                }
            }
            try {
                target.flushStagedUploads();
            } catch (Throwable t) {
                if (firstFailure == null) {
                    firstFailure = t;
                } else {
                    firstFailure.addSuppressed(t);
                }
            }
        }
        if (firstFailure != null) {
            if (firstFailure instanceof RuntimeException runtime) throw runtime;
            if (firstFailure instanceof Error error) throw error;
            throw new RuntimeException(firstFailure);
        }
    }
}
