/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

/** Lane-confined accounting of requested FFM allocation bytes, including concurrent old/new
 * allocations during growth. Excludes allocator overhead, V8 backing stores and Java heap.
 * Counters are lifetime totals for one Templates object, including rejected transactions.
 */
final class UiScriptNativeMemory {
    enum Kind { GRAPH_TABLES, GRAPH_KEYS, VALUE_HEADERS, VALUE_INDEX, VALUE_PAGES, SUBTREE_PAGES }

    private final UiScriptMemoryAdmission admission;

    UiScriptNativeMemory() { this(UiScriptMemoryAdmission.SHARED); }

    UiScriptNativeMemory(UiScriptMemoryAdmission admission) {
        this.admission = java.util.Objects.requireNonNull(admission);
    }

    long pressureEpoch() { return admission.pressureEpoch(); }

    private final long[] byKind = new long[Kind.values().length];
    private long reserved, peakReserved, shared, peakShared, pagePrefix;
    private long allocations, releases, growthCopied, compactionCopied;

    /** Creates an empty confined arena charged to this accounting category as segments are allocated. */
    Allocation open(Kind kind) { return new Allocation(kind); }

    /**
     * Owns all segments allocated through this arena on its creating lane. Consumers borrow segment
     * views and must stop using them before closure; sharing accounting does not extend their lifetime.
     */
    final class Allocation implements AutoCloseable {
        private final Kind kind;
        private final Arena arena;
        private long bytes, segments;
        private boolean closed;

        private Allocation(Kind kind) {
            this.kind = kind;
            arena = Arena.ofConfined();
        }

        /**
         * Reserves requested bytes before native allocation, cancelling the reservation if allocation
         * throws. A returned segment remains owned by this arena; a subsequent caller failure must
         * close the owner rather than cancelling an already confirmed charge.
         *
         * @param size requested segment size in bytes
         * @param alignment byte alignment passed to the FFM arena
         * @return borrowed segment valid while the arena is live, on its owner thread
         */
        MemorySegment allocate(long size, long alignment) {
            if (closed) throw new IllegalStateException("UI native allocation is closed");
            admission.reserve(size);
            MemorySegment segment;
            try {
                segment = arena.allocate(size, alignment);
            } catch (RuntimeException | Error failure) {
                admission.cancel(size);
                throw failure;
            }
            // Arena.allocate returns exactly the requested byte size. A later view or
            // allocation failure is handled by the enclosing arena's close path.
            admission.allocated(size);
            long actual = segment.byteSize();
            bytes += actual;
            segments++;
            allocations++;
            byKind[kind.ordinal()] += actual;
            reserved += actual;
            peakReserved = Math.max(peakReserved, reserved);
            return segment;
        }

        /**
         * Closes the arena before releasing its charge. A failed arena close does not update the
         * ledger; a successful close is idempotent and invalidates every segment it owns.
         */
        @Override public void close() {
            if (closed) return;
            arena.close();
            closed = true;
            reserved -= bytes;
            byKind[kind.ordinal()] -= bytes;
            releases += segments;
            admission.released(bytes);
        }
    }

    /**
     * Records the transition of one physical page into shared use, not each bank reference.
     * This is a subset of reserved storage and does not reserve additional bytes.
     */
    void share(long bytes) {
        shared += bytes;
        peakShared = Math.max(peakShared, shared);
    }
    /** Removes the corresponding shared-page accounting entry, without freeing the page. */
    void unshare(long bytes) { shared -= bytes; }
    void writePagePrefix(long bytes) { pagePrefix += bytes; }
    void releasePagePrefix(long bytes) { pagePrefix -= bytes; }
    void growthCopied(long bytes) { growthCopied += bytes; }
    void compactionCopied(long bytes) { compactionCopied += bytes; }

    Snapshot snapshot() {
        return new Snapshot(reserved, peakReserved, shared, peakShared, pagePrefix,
                byKind[Kind.GRAPH_TABLES.ordinal()], byKind[Kind.GRAPH_KEYS.ordinal()],
                byKind[Kind.VALUE_HEADERS.ordinal()], byKind[Kind.VALUE_INDEX.ordinal()],
                byKind[Kind.VALUE_PAGES.ordinal()], byKind[Kind.SUBTREE_PAGES.ordinal()],
                allocations, releases, growthCopied, compactionCopied);
    }

    /** pagePrefixBytes includes dead ranges in live pages. It is not logical live payload.
     * sharedReservedBytes is a subset of reservedBytes, not an additional allocation.
     * Allocation/release counts refer to native segments rather than arenas.
     */
    record Snapshot(long reservedBytes, long peakReservedBytes, long sharedReservedBytes,
                    long peakSharedReservedBytes, long pagePrefixBytes, long graphTableBytes,
                    long graphKeyBytes, long valueHeaderBytes, long valueIndexBytes,
                    long valuePageBytes, long subtreePageBytes, long allocations, long releases,
                    long growthCopiedBytes, long compactionCopiedBytes) {
        long pageReservedBytes() { return valuePageBytes + subtreePageBytes; }
        long pageTailBytes() { return pageReservedBytes() - pagePrefixBytes; }
        long metadataReservedBytes() { return graphTableBytes + graphKeyBytes + valueHeaderBytes + valueIndexBytes; }
    }
}
