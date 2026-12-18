/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

/** Shared byte admission for owner-affine codec storage. FFM charges represent allocated
 * segments; V8 charges conservatively include unreclaimed and attempted backing allocations.
 * Admission never accesses a native allocation or another lane.
 */
final class UiScriptMemoryAdmission {
    static final long DEFAULT_LIMIT_BYTES = 64L * 1024 * 1024;
    static final UiScriptMemoryAdmission SHARED = new UiScriptMemoryAdmission(DEFAULT_LIMIT_BYTES);
    static final UiScriptMemoryAdmission V8_SHARED = new UiScriptMemoryAdmission(128L * 1024 * 1024);

    private final long limit;
    private long reserved, pending, peakCharged, peakConfirmed, denials;
    private volatile long pressureEpoch;
    private volatile long releaseEpoch;

    UiScriptMemoryAdmission(long limit) {
        if (limit <= 0) throw new IllegalArgumentException("UI memory limit must be positive");
        this.limit = limit;
    }

    /**
     * Charges pending bytes before allocation, or rejects without changing the pending balance.
     * Each successful reservation must be paired with allocation, cancellation or grant settlement.
     * The ledger tracks aggregate bytes, not individual allocation identities.
     *
     * @param bytes nonnegative requested capacity in bytes
     * @throws IllegalArgumentException for negative size
     * @throws Denied if the requested bytes exceed remaining capacity
     */
    synchronized void reserve(long bytes) {
        if (bytes < 0) throw new IllegalArgumentException("Negative UI allocation size");
        long charged = reserved + pending;
        if (bytes > limit - charged) {
            throw noteDenied(bytes);
        }
        pending += bytes;
        peakCharged = Math.max(peakCharged, charged + bytes);
    }

    /** Reserves up to the available capacity, possibly zero, without recording a denial. */
    synchronized int reserveUpTo(int maximum) {
        if (maximum < 0) throw new IllegalArgumentException("Negative UI reservation size");
        int grant = (int) Math.min(maximum, limit - reserved - pending);
        pending += grant;
        peakCharged = Math.max(peakCharged, reserved + pending);
        return grant;
    }

    /**
     * Consumes a pending grant, charging only the claimed portion and returning the remainder to
     * available capacity. The caller must settle its own grant exactly once; aggregate checks cannot
     * establish reservation identity. This path does not advance the release epoch.
     */
    synchronized void settle(int grant, long claimed) {
        if (grant < 0 || claimed < 0 || claimed > grant || grant > pending) {
            throw new IllegalArgumentException("Invalid UI backing reservation settlement");
        }
        pending -= grant;
        reserved += claimed;
        peakConfirmed = Math.max(peakConfirmed, reserved);
    }

    synchronized Denied noteDenied(long requested) {
        denials++;
        pressureEpoch++;
        return new Denied(requested, reserved + pending, limit);
    }

    /** Transfers a previously reserved byte count to the confirmed balance; no per-allocation check. */
    synchronized void allocated(long bytes) {
        pending -= bytes;
        reserved += bytes;
        peakConfirmed = Math.max(peakConfirmed, reserved);
    }

    /** Returns an unused pending reservation; caller must supply the matching, unconsumed byte count. */
    synchronized void cancel(long bytes) {
        pending -= bytes;
        if (bytes != 0) releaseEpoch++;
    }

    /** Returns a previously confirmed charge after the owning storage has released it. */
    synchronized void released(long bytes) {
        reserved -= bytes;
        if (bytes != 0) releaseEpoch++;
    }

    /**
     * Poll-driven retry gate, using timestamps from the same nanosecond clock. Consecutive denials
     * double the delay from 250 ms up to 8 s. A release observed since denial reduces it to 250 ms,
     * not to zero. This function neither waits nor retries an allocation.
     *
     * @return true while the delay from the denial has not elapsed
     */
    static boolean retryDeferred(long now, long deniedAt, int denials, boolean releasedSince) {
        long delay = 250_000_000L << Math.min(5, Math.max(0, denials - 1));
        if (releasedSince) delay = 250_000_000L;
        return now - deniedAt < delay;
    }

    long pressureEpoch() { return pressureEpoch; }
    long releaseEpoch() { return releaseEpoch; }

    synchronized Snapshot snapshot() {
        return new Snapshot(limit, reserved, pending, peakCharged, peakConfirmed, denials,
                pressureEpoch, releaseEpoch);
    }

    /** Pending bytes are charged before native allocation; confirmed bytes are updated
     * after allocation returns or a V8 allocation claim settles. At a quiescent boundary pending is zero. The charged
     * peak includes reservations that may never become physical allocations.
     */
    record Snapshot(long limitBytes, long reservedBytes, long pendingBytes, long peakChargedBytes,
                    long peakConfirmedBytes, long denials, long pressureEpoch, long releaseEpoch) {
        long chargedBytes() { return reservedBytes + pendingBytes; }
    }

    static final class Denied extends RuntimeException {
        Denied(long requested, long charged, long limit) {
            super("UI native memory admission denied: requested=" + requested + ", charged=" + charged + ", limit=" + limit);
        }
    }
}
