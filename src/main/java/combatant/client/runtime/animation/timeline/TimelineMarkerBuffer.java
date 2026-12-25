/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.timeline;

import java.util.Objects;

/** Caller-owned reusable, thread-confined batch of marker occurrences. */
public final class TimelineMarkerBuffer {
    private final int[] ids;
    private final int[] indices;
    private final long[] iterations;
    private final long[] elapsed;
    private int size;

    public TimelineMarkerBuffer(int capacity) {
        if (capacity < 0) throw new IllegalArgumentException("Negative marker capacity");
        ids = new int[capacity];
        indices = new int[capacity];
        iterations = new long[capacity];
        elapsed = new long[capacity];
    }

    public int capacity() { return ids.length; }
    public int size() { return size; }
    public int id(int index) { return ids[Objects.checkIndex(index, size)]; }
    /** Index in the program's marker table, distinct even when IDs are reused. */
    public int markerIndex(int index) { return indices[Objects.checkIndex(index, size)]; }
    public long iteration(int index) { return iterations[Objects.checkIndex(index, size)]; }
    public long elapsedNanos(int index) { return elapsed[Objects.checkIndex(index, size)]; }
    public void clear() { size = 0; }

    /** Appends a complete batch or rejects without changing this buffer. */
    public void appendFrom(TimelineMarkerBuffer source) {
        Objects.requireNonNull(source);
        if (source == this || source.size > capacity() - size) {
            throw new IllegalArgumentException("Marker batch exceeds remaining capacity or aliases destination");
        }
        copy(source, size);
        size += source.size;
    }

    /** Replaces the destination batch and clears this buffer only on success. */
    public int drainTo(TimelineMarkerBuffer destination) {
        Objects.requireNonNull(destination);
        if (destination == this || size > destination.capacity()) {
            throw new IllegalArgumentException("Marker drain exceeds capacity or aliases source");
        }
        int count = size;
        destination.copy(this, 0);
        destination.size = count;
        size = 0;
        return count;
    }

    private void copy(TimelineMarkerBuffer source, int offset) {
        System.arraycopy(source.ids, 0, ids, offset, source.size);
        System.arraycopy(source.indices, 0, indices, offset, source.size);
        System.arraycopy(source.iterations, 0, iterations, offset, source.size);
        System.arraycopy(source.elapsed, 0, elapsed, offset, source.size);
    }

    void write(int index, int id, int markerIndex, long iteration, long elapsedNanos) {
        ids[index] = id;
        indices[index] = markerIndex;
        iterations[index] = iteration;
        elapsed[index] = elapsedNanos;
    }

    void publish(int count) { size = count; }
}
