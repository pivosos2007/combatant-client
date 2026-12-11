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

    synchronized void reserve(long bytes) {
        if (bytes < 0) throw new IllegalArgumentException("Negative UI allocation size");
        long charged = reserved + pending;
        if (bytes > limit - charged) {
            throw noteDenied(bytes);
        }
        pending += bytes;
        peakCharged = Math.max(peakCharged, charged + bytes);
    }

    synchronized int reserveUpTo(int maximum) {
        if (maximum < 0) throw new IllegalArgumentException("Negative UI reservation size");
        int grant = (int) Math.min(maximum, limit - reserved - pending);
        pending += grant;
        peakCharged = Math.max(peakCharged, reserved + pending);
        return grant;
    }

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

    synchronized void allocated(long bytes) {
        pending -= bytes;
        reserved += bytes;
        peakConfirmed = Math.max(peakConfirmed, reserved);
    }

    synchronized void cancel(long bytes) {
        pending -= bytes;
        if (bytes != 0) releaseEpoch++;
    }

    synchronized void released(long bytes) {
        reserved -= bytes;
        if (bytes != 0) releaseEpoch++;
    }

    /** Owner retries are poll-driven. A later release may shorten the delay, but
     * even repeated releases cannot cause a render/denial loop every frame.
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
