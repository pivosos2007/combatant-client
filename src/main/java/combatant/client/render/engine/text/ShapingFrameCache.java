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
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.LongFunction;

final class ShapingFrameCache {
    private static volatile Thread frameOwner;
    private static Thread storageOwner;
    private static Generation current;
    private static Generation previous;
    private static long hits, misses, promotions, retiredBytes;
    private static int retiredGenerations;
    private static volatile TextCommandStatsSnapshot.ShapingMemory published = new TextCommandStatsSnapshot.ShapingMemory(0, 0, 0, 0, 0, 0, 0, 0, 0);

    private ShapingFrameCache() { }

    static void beginFrame() {
        if (frameOwner != null) throw new IllegalStateException("Shaping frame already open");
        if (storageOwner != null && storageOwner != Thread.currentThread())
            throw new IllegalStateException("Shaping storage owner required");
        storageOwner = Thread.currentThread();
        Generation recycle = previous;
        previous = current;
        // The completed frame's actual requested native bytes determine the next cache reservation.
        long budget = NativePageArena.roundedCapacity(Math.max(1, previous == null ? 0 : previous.nextBudgetDemand()));
        current = recycle == null ? new Generation(budget) : recycle.recycle(budget);
        hits = misses = promotions = 0;
        frameOwner = Thread.currentThread();
    }

    static void endFrame() {
        if (frameOwner == null) return;
        if (frameOwner != Thread.currentThread()) throw new IllegalStateException("Shaping frame owner required");
        published = liveSnapshot();
        frameOwner = null;
    }

    static void release() {
        if (storageOwner != null && storageOwner != Thread.currentThread())
            throw new IllegalStateException("Shaping storage owner required");
        endFrame();
        if (current != null) current.retire();
        if (previous != null) previous.retire();
        current = previous = null;
        hits = misses = promotions = 0;
        published = liveSnapshot();
        if (retiredGenerations == 0) storageOwner = null;
    }

    static OpenTypeShaper.ShapedRun shape(OpenTypeShaper face, String text) {
        if (frameOwner != Thread.currentThread()) {
            Arena scope = Arena.ofConfined();
            try {
                return new OpenTypeShaper.ShapedRun(face.layout(text, bytes -> scope.allocate(bytes, 8)), scope::close);
            } catch (RuntimeException | Error failure) {
                scope.close();
                throw failure;
            }
        }
        var layouts = current.layouts.computeIfAbsent(face, ignored -> new HashMap<>());
        var layout = layouts.get(text);
        if (layout != null) {
            hits++;
        } else {
            Map<String, OpenTypeShaper.Layout> old = previous == null ? null : previous.layouts.get(face);
            OpenTypeShaper.Layout prior = old == null ? null : old.get(text);
            if (prior != null) {
                hits++;
                MemorySegment destination = current.admit(prior.data().byteSize());
                if (destination == null) return previous.borrow(prior);
                layout = prior.copyTo(destination);
                promotions++;
            } else {
                misses++;
                try (LayoutAllocation allocation = new LayoutAllocation(current)) {
                    layout = face.layout(text, allocation);
                    if (allocation.spill != null) return allocation.borrowSpill(layout);
                }
            }
            layouts.put(text, layout);
        }
        return current.borrow(layout);
    }

    static int glyphId(OpenTypeShaper face, int codePoint, IntSupplier resolve) {
        if (frameOwner != Thread.currentThread()) return resolve.getAsInt();
        Int2IntOpenHashMap map = current.glyphIds.computeIfAbsent(face, ignored -> {
            Int2IntOpenHashMap ids = new Int2IntOpenHashMap();
            ids.defaultReturnValue(Integer.MIN_VALUE);
            return ids;
        });
        int found = map.get(codePoint);
        if (found != Integer.MIN_VALUE) return found;
        Int2IntOpenHashMap old = previous == null ? null : previous.glyphIds.get(face);
        found = old == null ? Integer.MIN_VALUE : old.get(codePoint);
        if (found == Integer.MIN_VALUE) found = resolve.getAsInt();
        map.put(codePoint, found);
        return found;
    }

    static TextCommandStatsSnapshot.ShapingMemory snapshot() {
        return frameOwner == Thread.currentThread() ? liveSnapshot() : published;
    }

    private static TextCommandStatsSnapshot.ShapingMemory liveSnapshot() {
        return new TextCommandStatsSnapshot.ShapingMemory(current == null ? 0 : current.arena.usedBytes(),
                current == null ? 0 : current.arena.reservedBytes(),
                previous == null ? 0 : previous.arena.reservedBytes(), retiredBytes,
                current == null ? 0 : current.budget, current == null ? 0 : current.spillBytes,
                hits, misses, promotions);
    }

    private static final class LayoutAllocation implements LongFunction<MemorySegment>, AutoCloseable {
        private final Generation generation;
        private Arena spill;

        LayoutAllocation(Generation generation) { this.generation = generation; }

        @Override public MemorySegment apply(long bytes) {
            MemorySegment data = generation.admit(bytes);
            if (data != null) return data;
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
            if (spill != null) spill.close();
        }
    }

    private static final class Generation {
        final NativePageArena arena = new NativePageArena();
        final Map<OpenTypeShaper, Map<String, OpenTypeShaper.Layout>> layouts = new IdentityHashMap<>();
        final Map<OpenTypeShaper, Int2IntOpenHashMap> glyphIds = new IdentityHashMap<>();
        private int readers;
        private boolean retired;
        private long budget, observedBytes, spillBytes, spillPageDemand;

        Generation(long budget) { this.budget = budget; }

        MemorySegment admit(long bytes) {
            observedBytes = Math.addExact(observedBytes, bytes);
            MemorySegment data = arena.tryAllocate(bytes, budget);
            if (data == null) {
                spillBytes = Math.addExact(spillBytes, bytes);
                spillPageDemand = Math.addExact(spillPageDemand, NativePageArena.roundedCapacity(bytes));
            }
            return data;
        }

        long nextBudgetDemand() {
            return Math.max(observedBytes, Math.addExact(arena.usedPageBytes(), spillPageDemand));
        }

        OpenTypeShaper.ShapedRun borrow(OpenTypeShaper.Layout layout) {
            var run = new OpenTypeShaper.ShapedRun(layout, this::releaseReader);
            readers++;
            return run;
        }

        private void releaseReader() {
            if (--readers == 0 && retired) {
                retiredBytes -= arena.reservedBytes();
                retiredGenerations--;
                arena.close();
                if (frameOwner == null) published = liveSnapshot();
                if (current == null && previous == null && retiredGenerations == 0) storageOwner = null;
            }
        }

        Generation recycle(long retainBytes) {
            layouts.clear();
            glyphIds.clear();
            if (readers != 0) {
                retire();
                return new Generation(retainBytes);
            }
            arena.reset(retainBytes);
            budget = retainBytes;
            observedBytes = spillBytes = spillPageDemand = 0;
            return this;
        }

        void retire() {
            layouts.clear();
            glyphIds.clear();
            retired = true;
            if (readers == 0) arena.close();
            else {
                retiredGenerations++;
                retiredBytes += arena.reservedBytes();
            }
        }
    }
}
