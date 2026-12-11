/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Lane-confined ledger for private UI ArrayBuffers. Claims remain charged until the isolate
 * closes: closing a handle does not establish that V8 reclaimed its backing store.
 * The control view is borrowed only during a synchronous guarded invocation.
 */
final class UiScriptV8BackingMemory {
    // Little-endian u32: grant, four allocation categories, denied size, confirmed bytes,
    // result capacity, active instance slot/index/subtree capacities, completed sample flag.
    static final int CONTROL_BYTES = 48;
    static final int MAX_GRANT = 36 * 1024 * 1024;
    private final UiScriptMemoryAdmission admission;
    private long charged, inputAllocated, controlAllocated, uncertainHostBytes;
    private long resultClaims, slotClaims, indexClaims, subtreeClaims, encoderConfirmed, uncertainGrantBytes;
    private int inputCapacity, resultCapacity, instanceSlots, instanceIndexes, instanceSubtrees;
    private int grant;
    private boolean inFlight, poisoned, closed;

    UiScriptV8BackingMemory() { this(UiScriptMemoryAdmission.V8_SHARED); }
    UiScriptV8BackingMemory(UiScriptMemoryAdmission admission) { this.admission = admission; }

    void reserveHost(int bytes) {
        if (closed || poisoned || inFlight) throw new IllegalStateException("UI V8 backing unavailable");
        admission.reserve(bytes);
    }

    void hostAllocated(int bytes, boolean input, boolean confirmed) {
        admission.allocated(bytes);
        charged += bytes;
        if (!confirmed) {
            uncertainHostBytes += bytes;
            poisoned = true;
        } else if (input) inputAllocated += bytes;
        else controlAllocated += bytes;
    }

    void inputCapacity(int capacity) { inputCapacity = capacity; }

    boolean poisoned() { return poisoned; }

    void begin(ByteBuffer control) {
        if (closed || poisoned || inFlight || control == null || !control.isDirect()
                || control.isReadOnly() || control.limit() != CONTROL_BYTES) {
            throw new IllegalStateException("Invalid UI backing control buffer");
        }
        control.order(ByteOrder.LITTLE_ENDIAN);
        int next = admission.reserveUpTo(MAX_GRANT);
        try {
            for (int i = 0; i < CONTROL_BYTES; i += Long.BYTES) control.putLong(i, 0L);
            control.putInt(0, next);
        } catch (RuntimeException | Error failure) {
            admission.settle(next, 0);
            poisoned = true;
            throw failure;
        }
        grant = next;
        inFlight = true;
    }

    void finish(ByteBuffer control) {
        if (!inFlight) return;
        inFlight = false;
        int reserved = grant;
        grant = 0;
        long result, slots, indexes, subtrees, confirmed, denied, claimed;
        int sample, rc, sc, ic, tc;
        try {
            result = u32(control, 4); slots = u32(control, 8);
            indexes = u32(control, 12); subtrees = u32(control, 16);
            denied = u32(control, 20); confirmed = u32(control, 24);
            claimed = result + slots + indexes + subtrees;
            rc = control.getInt(28); sc = control.getInt(32);
            ic = control.getInt(36); tc = control.getInt(40); sample = control.getInt(44);
            if (control.getInt(0) != reserved || claimed > reserved || confirmed > claimed
                    || denied != 0 && denied <= reserved - claimed
                    || sample < 0 || sample > 1 || rc < 0 || sc < 0 || ic < 0 || tc < 0) {
                throw new IllegalStateException("Invalid UI backing allocation report");
            }
        } catch (RuntimeException | Error failure) {
            // No trustworthy settlement: keep the complete grant charged until isolate close.
            admission.settle(reserved, reserved);
            charged += reserved;
            uncertainGrantBytes += reserved;
            poisoned = true;
            throw failure;
        }
        admission.settle(reserved, claimed);
        charged += claimed;
        resultClaims += result; slotClaims += slots; indexClaims += indexes; subtreeClaims += subtrees;
        encoderConfirmed += confirmed;
        if (sample == 1) {
            resultCapacity = rc; instanceSlots = sc; instanceIndexes = ic; instanceSubtrees = tc;
        }
        if (denied != 0) throw admission.noteDenied(denied);
    }

    void verifyResultCapacity(int capacity) {
        if (capacity != resultCapacity) {
            poisoned = true;
            throw new IllegalStateException("UI backing result capacity mismatch");
        }
    }

    private static long u32(ByteBuffer control, int offset) {
        return Integer.toUnsignedLong(control.getInt(offset));
    }

    /** The caller must have confirmed destruction of the native isolate. */
    void isolateClosed() {
        if (closed) return;
        if (inFlight) admission.settle(grant, 0);
        inFlight = false; grant = 0;
        admission.released(charged);
        charged = 0;
        inputCapacity = resultCapacity = instanceSlots = instanceIndexes = instanceSubtrees = 0;
        closed = true;
    }

    Snapshot snapshot() {
        return new Snapshot(charged, grant, inputAllocated, controlAllocated, uncertainHostBytes,
                resultClaims, slotClaims, indexClaims, subtreeClaims, encoderConfirmed, uncertainGrantBytes,
                inputCapacity, resultCapacity, instanceSlots, instanceIndexes, instanceSubtrees);
    }

    /** Claims are cumulative attempted capacities, not process RSS. Instance capacities describe
     * the last encoder invocation, not the sum of all live prepared generations.
     */
    record Snapshot(long chargedBytes, int pendingGrantBytes, long inputAllocatedBytes,
                    long controlAllocatedBytes, long uncertainHostBytes, long resultClaimBytes,
                    long slotClaimBytes, long indexClaimBytes, long subtreeClaimBytes,
                    long encoderConfirmedBytes, long uncertainGrantBytes, int inputCapacityBytes,
                    int resultCapacityBytes, int lastInstanceSlotBytes, int lastInstanceIndexBytes,
                    int lastInstanceSubtreeBytes) { }
}
