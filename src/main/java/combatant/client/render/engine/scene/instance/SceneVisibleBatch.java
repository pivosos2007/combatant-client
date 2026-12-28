/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.scene.instance;

import combatant.client.render.engine.scene.visibility.SceneVisibilityMode;
import combatant.client.render.engine.scene.visibility.SceneViewType;

import java.util.Arrays;

/**
 * Reusable bounded storage for compacted visible scene instances. The backing array grows on
 * demand up to a fixed maximum and retains its allocation between frames. If a scene cannot
 * fit within that maximum, {@link SceneInstanceRegistry#compactVisible} returns false before
 * traversing so the consumer can keep using the direct traversal fallback without losing draws.
 *
 * <p>Render-owner-thread affinity; not thread-safe. A batch becomes stale when the next
 * compaction prepares it for another frame, view, mode or spatial world epoch.</p>
 */
public final class SceneVisibleBatch {
    public static final int DEFAULT_INITIAL_CAPACITY = 512;
    public static final int DEFAULT_MAX_CAPACITY = 65_536;

    private SceneAssetInstance<?>[] entries;
    private final int maxCapacity;
    private int size;
    private boolean overflowed;
    private long frameId = Long.MIN_VALUE;
    private SceneViewType viewType;
    private SceneVisibilityMode mode;
    private long worldEpoch = -1L;

    public SceneVisibleBatch() {
        this(DEFAULT_INITIAL_CAPACITY, DEFAULT_MAX_CAPACITY);
    }

    public SceneVisibleBatch(int initialCapacity, int maxCapacity) {
        if (initialCapacity < 1) throw new IllegalArgumentException("initialCapacity must be positive");
        if (maxCapacity < initialCapacity) {
            throw new IllegalArgumentException("maxCapacity must cover initialCapacity");
        }
        this.entries = new SceneAssetInstance<?>[initialCapacity];
        this.maxCapacity = maxCapacity;
    }

    /** Prepares storage for one compaction. Returns false when the upper bound exceeds the hard cap. */
    boolean prepare(long frameId, SceneViewType viewType, SceneVisibilityMode mode, long worldEpoch, int upperBound) {
        clearEntries();
        this.frameId = frameId;
        this.viewType = viewType;
        this.mode = mode;
        this.worldEpoch = worldEpoch;
        this.overflowed = false;
        if (upperBound < 0 || upperBound > maxCapacity) {
            overflowed = true;
            return false;
        }
        return true;
    }

    /** Appends an instance; returns false instead of growing past the hard cap. */
    boolean add(SceneAssetInstance<?> instance) {
        if (instance == null || size >= maxCapacity) {
            overflowed = true;
            return false;
        }
        if (size == entries.length) {
            int grown = Math.min(maxCapacity, Math.max(size + 1, entries.length + (entries.length >>> 1)));
            entries = Arrays.copyOf(entries, grown);
        }
        entries[size++] = instance;
        return true;
    }

    /** Invalidates a partially written batch after an unexpected overflow. */
    void markOverflow() {
        clearEntries();
        overflowed = true;
    }

    /** Clears the visible count and metadata while retaining bounded backing storage. */
    public void clear() {
        clearEntries();
        overflowed = false;
        frameId = Long.MIN_VALUE;
        viewType = null;
        mode = null;
        worldEpoch = -1L;
    }

    private void clearEntries() {
        if (size > 0) {
            Arrays.fill(entries, 0, size, null);
            size = 0;
        }
    }

    public int size() { return size; }
    public boolean isEmpty() { return size == 0; }
    public boolean overflowed() { return overflowed; }
    public int capacity() { return entries.length; }
    public int maxCapacity() { return maxCapacity; }
    public long frameId() { return frameId; }
    public SceneViewType viewType() { return viewType; }
    public SceneVisibilityMode mode() { return mode; }
    public long worldEpoch() { return worldEpoch; }

    /** Returns the compacted instance at the supplied position, or throws when out of range. */
    public SceneAssetInstance<?> get(int index) {
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException("index " + index + " out of bounds for size " + size);
        }
        return entries[index];
    }
}
