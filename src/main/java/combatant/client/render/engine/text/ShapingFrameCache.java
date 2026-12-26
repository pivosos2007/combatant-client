/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.text;

import combatant.client.render.engine.memory.NativePageArena;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.LongFunction;

final class ShapingFrameCache {
    private static volatile Thread frameOwner;
    private static Storage storage;
    private static volatile TextCommandStatsSnapshot.ShapingMemory published = emptySnapshot();

    private ShapingFrameCache() { }

    static void beginFrame() {
        if (frameOwner != null) throw new IllegalStateException("Shaping frame already open");
        if (storage == null) storage = new Storage();
        storage.requireOwner();
        storage.beginFrame();
        frameOwner = Thread.currentThread();
    }

    static void endFrame() {
        if (frameOwner == null) return;
        if (frameOwner != Thread.currentThread()) throw new IllegalStateException("Shaping frame owner required");
        published = storage.snapshot();
        frameOwner = null;
    }

    static void release() {
        if (storage == null) return;
        storage.requireOwner();
        endFrame();
        storage.release();
    }

    static OpenTypeShaper.ShapedRun shape(OpenTypeShaper face, String text) {
        if (frameOwner != Thread.currentThread() || !TextCacheScope.sharedCachesAllowed()) {
            var session = TextCacheScope.privateShaping();
            if (session != null && session.isOwner()) return session.acquire(face, text).borrow();
            Arena scope = Arena.ofConfined();
            try {
                return new OpenTypeShaper.ShapedRun(face.layout(text, bytes -> scope.allocate(bytes, 8)), scope::close);
            } catch (RuntimeException | Error failure) {
                scope.close();
                throw failure;
            }
        }
        return storage.shape(face, text);
    }

    static int cachedGlyphId(OpenTypeShaper face, int codePoint) {
        if (frameOwner != Thread.currentThread() || !TextCacheScope.sharedCachesAllowed()) {
            return Integer.MIN_VALUE;
        }
        var map = storage.currentGlyphIds.get(face);
        if (map != null) {
            int found = map.get(codePoint);
            if (found != Integer.MIN_VALUE) return found;
        }
        var old = storage.previousGlyphIds.get(face);
        if (old != null) {
            int found = old.get(codePoint);
            if (found != Integer.MIN_VALUE) {
                currentGlyphMap(face).put(codePoint, found);
                return found;
            }
        }
        return Integer.MIN_VALUE;
    }

    static void putGlyphId(OpenTypeShaper face, int codePoint, int glyphId) {
        if (frameOwner != Thread.currentThread() || !TextCacheScope.sharedCachesAllowed()) return;
        currentGlyphMap(face).put(codePoint, glyphId);
    }

    private static Int2IntOpenHashMap currentGlyphMap(OpenTypeShaper face) {
        var map = storage.currentGlyphIds.get(face);
        if (map == null) {
            map = storage.glyphMapPool.pollFirst();
            if (map == null) {
                map = new Int2IntOpenHashMap();
                map.defaultReturnValue(Integer.MIN_VALUE);
            }
            storage.currentGlyphIds.put(face, map);
        }
        return map;
    }

    static int glyphId(OpenTypeShaper face, int codePoint, IntSupplier resolve) {
        if (frameOwner != Thread.currentThread() || !TextCacheScope.sharedCachesAllowed()) return resolve.getAsInt();
        int cached = cachedGlyphId(face, codePoint);
        if (cached != Integer.MIN_VALUE) return cached;
        int resolved = resolve.getAsInt();
        currentGlyphMap(face).put(codePoint, resolved);
        return resolved;
    }

    static TextCommandStatsSnapshot.ShapingMemory snapshot() {
        return frameOwner == Thread.currentThread() ? storage.snapshot() : published;
    }

    private static TextCommandStatsSnapshot.ShapingMemory emptySnapshot() {
        return new TextCommandStatsSnapshot.ShapingMemory(0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    private static final class Storage {
        private static final int GLYPH_MAP_POOL_LIMIT = 16;
        final ArrayDeque<Int2IntOpenHashMap> glyphMapPool = new ArrayDeque<>(GLYPH_MAP_POOL_LIMIT);
        final Thread owner = Thread.currentThread();
        final NativePageArena arena = new NativePageArena();
        final Map<OpenTypeShaper, Map<String, Entry>> layouts = new IdentityHashMap<>();
        Map<OpenTypeShaper, Int2IntOpenHashMap> currentGlyphIds = new IdentityHashMap<>();
        Map<OpenTypeShaper, Int2IntOpenHashMap> previousGlyphIds = new IdentityHashMap<>();
        Entry oldest, newest;
        long frame, budget, hits, misses, promotions, retiredBytes, spillBytes;
        long previousRetainedBytes, requestedBytes;
        boolean released;

        void requireOwner() {
            if (Thread.currentThread() != owner) throw new IllegalStateException("Shaping storage owner required");
        }

        void beginFrame() {
            released = false;
            frame++;
            while (oldest != null && oldest.lastFrame < frame - 1) evict(oldest);
            previousRetainedBytes = arena.usedBytes() - retiredBytes;
            // Retain the completed working set and reserve room for newly requested layouts.
            budget = NativePageArena.roundedCapacity(Math.max(1,
                    Math.addExact(previousRetainedBytes, requestedBytes)));
            arena.trim(budget);
            var recycle = previousGlyphIds;
            previousGlyphIds = currentGlyphIds;
            currentGlyphIds = recycle;
            for (var ids : currentGlyphIds.values()) {
                if (glyphMapPool.size() == GLYPH_MAP_POOL_LIMIT) break;
                ids.clear();
                glyphMapPool.addLast(ids);
            }
            currentGlyphIds.clear();
            requestedBytes = hits = misses = promotions = spillBytes = 0;
        }

        OpenTypeShaper.ShapedRun shape(OpenTypeShaper face, String text) {
            var byText = layouts.get(face);
            Entry entry = byText == null ? null : byText.get(text);
            if (entry != null) {
                hits++;
                if (entry.lastFrame != frame) {
                    promotions++;
                    previousRetainedBytes -= entry.bytes();
                    requestedBytes += entry.bytes();
                    unlink(entry);
                    append(entry);
                }
                return entry.borrow();
            }
            misses++;
            try (LayoutAllocation allocation = new LayoutAllocation(this)) {
                var layout = face.layout(text, allocation);
                if (layout.count() == 0) return new OpenTypeShaper.ShapedRun(layout, () -> { });
                if (allocation.spill != null) return allocation.borrowSpill(layout);
                entry = new Entry(this, face, layout, allocation.block);
                layouts.computeIfAbsent(face, ignored -> new HashMap<>()).put(text, entry);
                append(entry);
                allocation.block = null;
                return entry.borrow();
            }
        }

        private void append(Entry entry) {
            entry.lastFrame = frame;
            entry.older = newest;
            if (newest != null) newest.newer = entry;
            else oldest = entry;
            newest = entry;
        }

        private void unlink(Entry entry) {
            if (entry.older != null) entry.older.newer = entry.newer;
            else oldest = entry.newer;
            if (entry.newer != null) entry.newer.older = entry.older;
            else newest = entry.older;
            entry.older = entry.newer = null;
        }

        private void evict(Entry entry) {
            unlink(entry);
            var byText = layouts.get(entry.face);
            byText.remove(entry.layout.text());
            if (byText.isEmpty()) layouts.remove(entry.face);
            entry.evict();
        }

        TextCommandStatsSnapshot.ShapingMemory snapshot() {
            return new TextCommandStatsSnapshot.ShapingMemory(arena.usedBytes(), arena.reservedBytes(),
                    previousRetainedBytes, retiredBytes, budget, spillBytes, hits, misses, promotions);
        }

        void release() {
            released = true;
            while (oldest != null) evict(oldest);
            currentGlyphIds.clear();
            previousGlyphIds.clear();
            glyphMapPool.clear();
            previousRetainedBytes = requestedBytes = hits = misses = promotions = spillBytes = budget = 0;
            trimReleased();
        }

        void trimReleased() {
            if (!released) return;
            arena.trim(0);
            published = snapshot();
            if (arena.usedBytes() == 0) {
                arena.close();
                if (storage == this) storage = null;
            }
        }
    }

    private static final class Entry implements Runnable {
        final Storage storage;
        final OpenTypeShaper face;
        final OpenTypeShaper.Layout layout;
        final NativePageArena.Allocation allocation;
        Entry older, newer;
        long lastFrame;
        private int readers;
        private boolean cached = true;

        Entry(Storage storage, OpenTypeShaper face, OpenTypeShaper.Layout layout, NativePageArena.Allocation allocation) {
            this.storage = storage;
            this.face = face;
            this.layout = layout;
            this.allocation = allocation;
        }

        long bytes() { return allocation.allocatedBytes(); }

        OpenTypeShaper.ShapedRun borrow() {
            var run = new OpenTypeShaper.ShapedRun(layout, this);
            readers++;
            return run;
        }

        void evict() {
            cached = false;
            if (readers == 0) allocation.close();
            else storage.retiredBytes += bytes();
        }

        @Override public void run() {
            if (--readers == 0 && !cached) {
                storage.retiredBytes -= bytes();
                allocation.close();
                if (storage.released) storage.trimReleased();
                else if (frameOwner == null) published = storage.snapshot();
            }
        }
    }

    private static final class LayoutAllocation implements LongFunction<MemorySegment>, AutoCloseable {
        private final Storage storage;
        private NativePageArena.Allocation block;
        private Arena spill;

        LayoutAllocation(Storage storage) { this.storage = storage; }

        @Override public MemorySegment apply(long bytes) {
            storage.requestedBytes = Math.addExact(storage.requestedBytes, bytes);
            block = storage.arena.tryAllocate(bytes, storage.budget);
            if (block != null) return block.segment();
            storage.spillBytes = Math.addExact(storage.spillBytes, bytes);
            spill = Arena.ofConfined();
            return spill.allocate(bytes, 8);
        }

        OpenTypeShaper.ShapedRun borrowSpill(OpenTypeShaper.Layout layout) {
            Arena owner = spill;
            var run = new OpenTypeShaper.ShapedRun(layout, owner::close);
            spill = null;
            return run;
        }

        @Override public void close() {
            if (block != null) block.close();
            if (spill != null) spill.close();
        }
    }
}
