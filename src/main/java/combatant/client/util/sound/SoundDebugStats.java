/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Process-lifetime diagnostic accounting for resources managed by the custom sound system.
 * Creation and upload totals are cumulative; live counts track resources still accounted for
 * by that system, including pooled sources. Clearing a context's caches reduces live counts
 * without resetting totals. These values are not queries of native OpenAL state.
 *
 * <p>Each counter is atomic, but reading several getters does not give a consistent snapshot.
 * The caller must report matching creation and clearing counts; subtraction is not saturated.</p>
 */
public enum SoundDebugStats {
    ;
    private static final AtomicInteger BUFFERS_CREATED = new AtomicInteger();
    private static final AtomicInteger BUFFERS_ALIVE = new AtomicInteger();
    private static final AtomicInteger SOURCES_CREATED = new AtomicInteger();
    private static final AtomicInteger SOURCES_ALIVE = new AtomicInteger();
    private static final AtomicLong BUFFER_BYTES = new AtomicLong();

    /** Records a created and uploaded buffer, counting positive PCM byte sizes. */
    static void onBufferCreated(int bytes) {
        BUFFERS_CREATED.incrementAndGet();
        BUFFERS_ALIVE.incrementAndGet();
        if (bytes > 0) BUFFER_BYTES.addAndGet(bytes);
    }

    /** Removes a positive count of buffers from live accounting, including context invalidation. */
    static void onBuffersCleared(int count) {
        if (count > 0) BUFFERS_ALIVE.addAndGet(-count);
    }

    /** Records a newly allocated source, not a playback or pool checkout. */
    static void onSourceCreated() {
        SOURCES_CREATED.incrementAndGet();
        SOURCES_ALIVE.incrementAndGet();
    }

    /** Removes a positive count of sources from live accounting. */
    static void onSourcesCleared(int count) {
        if (count > 0) SOURCES_ALIVE.addAndGet(-count);
    }

    /** Returns the cumulative number of recorded buffer creations. */
    public static int getBuffersCreated() { return BUFFERS_CREATED.get(); }
    /** Returns the number of buffers still accounted for. */
    public static int getBuffersAlive() { return BUFFERS_ALIVE.get(); }
    /** Returns the cumulative number of recorded source allocations. */
    public static int getSourcesCreated() { return SOURCES_CREATED.get(); }
    /** Returns the number of sources still accounted for, including pooled sources. */
    public static int getSourcesAlive() { return SOURCES_ALIVE.get(); }
    /** Returns the cumulative number of recorded buffer uploads (one per recorded creation). */
    public static int getBufferUploads() { return BUFFERS_CREATED.get(); }
    /** Returns the cumulative positive PCM byte count uploaded, not current memory usage. */
    public static long getBufferBytes() { return BUFFER_BYTES.get(); }
}
