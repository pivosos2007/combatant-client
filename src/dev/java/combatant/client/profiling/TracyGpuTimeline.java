/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.profiling;

import com.mojang.jtracy.GpuApi;
import com.mojang.jtracy.GpuContext;
import com.mojang.jtracy.TracyClient;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.EnumMap;

final class TracyGpuTimeline implements AutoCloseable {
    private static final int MAX_CONTEXTS = 8;
    private static final int MAX_PAIRS = 8192;
    private static final EnumMap<GpuApi, ContextSlot> REUSABLE = new EnumMap<>(GpuApi.class);
    private static int contextsCreated;

    private static final class ContextSlot {
        final GpuContext context;
        final Thread owner;
        ContextSlot(GpuContext context, Thread owner) { this.context = context; this.owner = owner; }
    }

    private final GpuApi api;
    private final ContextSlot slot;
    private final BitSet outstanding = new BitSet(MAX_PAIRS);
    private final ArrayDeque<Zone> stack = new ArrayDeque<>();
    private boolean poisoned, closed;
    private long issued, submitted, dropped, errors;

    private TracyGpuTimeline(GpuApi api, ContextSlot slot) { this.api = api; this.slot = slot; }

    static synchronized TracyGpuTimeline acquire(boolean vulkan) {
        if (!TracyClient.isAvailable()) return null;
        GpuApi api = vulkan ? GpuApi.VULKAN : GpuApi.OPENGL;
        ContextSlot slot = REUSABLE.remove(api);
        if (slot != null && slot.owner == Thread.currentThread()) return new TracyGpuTimeline(api, slot);
        if (contextsCreated >= MAX_CONTEXTS) return null;
        // Timestamps submitted to this context have already been mapped to the CPU nanosecond domain.
        contextsCreated++;
        GpuContext context = TracyClient.createGpuContext(api, System.nanoTime(), 1.0f);
        return context == null ? null : new TracyGpuTimeline(api, new ContextSlot(context, Thread.currentThread()));
    }

    Zone begin(CaptureSink.NativeCallEvent call) {
        if (closed || poisoned || Thread.currentThread() != slot.owner) { dropped++; return null; }
        int pair = outstanding.nextClearBit(0);
        if (pair >= MAX_PAIRS) { dropped++; return null; }
        outstanding.set(pair);
        Zone zone = new Zone(pair);
        try {
            String name = call.pipelineName == null || call.pipelineName.isEmpty()
                    ? call.operation : call.operation + " | " + call.pipelineName;
            slot.context.beginZone(pair * 2, name, call.method, "", 0);
            stack.push(zone);
            issued++;
            return zone;
        } catch (RuntimeException | LinkageError failure) {
            poisoned = true; errors++; return null;
        }
    }

    void end(Zone zone) {
        if (zone == null || zone.ended || closed) return;
        if (Thread.currentThread() != slot.owner || stack.peek() != zone) { poisoned = true; errors++; return; }
        stack.pop();
        try {
            slot.context.endZone(zone.pair * 2 + 1);
            zone.ended = true;
        } catch (RuntimeException | LinkageError failure) { poisoned = true; errors++; }
    }

    boolean resolve(Zone zone, Long start, Long end) {
        if (zone == null || closed) return false;
        if (!zone.ended || !outstanding.get(zone.pair) || Thread.currentThread() != slot.owner
                || start == null || end == null || end < start) {
            poisoned = true; errors++; return false;
        }
        try {
            slot.context.submitQueryTimestamp(zone.pair * 2, start);
            slot.context.submitQueryTimestamp(zone.pair * 2 + 1, end);
            outstanding.clear(zone.pair);
            submitted++;
            return true;
        } catch (RuntimeException | LinkageError failure) { poisoned = true; errors++; return false; }
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        // JTracy exposes no context destruction in the observed API. Never reuse IDs of unresolved queries.
        if (!poisoned && outstanding.isEmpty() && stack.isEmpty() && Thread.currentThread() == slot.owner) {
            synchronized (TracyGpuTimeline.class) { REUSABLE.putIfAbsent(api, slot); }
        }
    }

    String statistics() {
        return "Tracy GPU issued=" + issued + ", submitted=" + submitted + ", outstanding=" + outstanding.cardinality()
                + ", dropped=" + dropped + ", errors=" + errors + ", contextReusable="
                + (!poisoned && outstanding.isEmpty() && stack.isEmpty());
    }

    static final class Zone {
        final int pair;
        boolean ended;
        Zone(int pair) { this.pair = pair; }
    }
}
