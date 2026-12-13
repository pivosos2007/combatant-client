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
 * calls per uploaded mesh. Arenas now keep one view open per buffer while meshes are being recorded and
 * this class closes them once, right before the first draw that could read the data.</p>
 */
public final class DynamicMeshWrites {
    private static final ArrayList<PendingMeshFlushTarget> PENDING = new ArrayList<>(4);
    private static volatile boolean pending;

    private DynamicMeshWrites() {
    }

    static void track(PendingMeshFlushTarget target) {
        if (target == null) return;
        synchronized (PENDING) {
            if (target.isTrackedForFlush()) return;
            target.setTrackedForFlush(true);
            PENDING.add(target);
            pending = true;
        }
    }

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

    /** Flushes and unmaps every arena buffer that received writes since the last call. Cheap when idle. */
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
