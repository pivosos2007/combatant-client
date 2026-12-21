/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.clock;

import java.util.Objects;

/**
 * One host-fed presentation boundary. The RENDER snapshot contains only measured
 * monotonic time; visual step policies are separate and must not drive retained playback.
 * Publication and reset belong to the render owner, while the borrowed view cannot write.
 */
public final class FrameAnimationClock {
    /** Distinct visual phase sources; none changes the RENDER clock's actual elapsed time. */
    public enum VisualSource { WALL, MONOTONIC, FRAME }

    private static final double NANOS_PER_SECOND = 1_000_000_000.0;
    private static final float DEFAULT_VISUAL_DELTA = 1f / 60f;
    private static final float MAX_VISUAL_DELTA = 0.25f;
    private static final long FPS_SMOOTHING_TAU = 150_000_000L;
    private static final long MIN_FRAME_GAP = 250_000_000L;
    private static final long INITIAL_FRAME_GAP = 5_000_000_000L;
    private static final double FRAME_GAP_MULTIPLIER = 4.0;

    private final View view = new View();
    private Thread writer;
    private boolean published;
    private long wallMillis, sourceNanos, rawDeltaNanos;
    private ClockSnapshot snapshot = new ClockSnapshot(0L, 0L);
    private float wallDelta = DEFAULT_VISUAL_DELTA, monotonicDelta = DEFAULT_VISUAL_DELTA;
    // These two metric reads are also used by non-render observers.
    private volatile float frameDelta = DEFAULT_VISUAL_DELTA;
    private volatile int fps;
    private double smoothedFrameNanos, frameTimelineMillis;

    public View view() { return view; }

    /** Publishes one presentation; the first boundary has zero actual elapsed time. */
    public void publish(long nowMillis, long nowNanos) {
        requireWriter();
        if (published) {
            long elapsed = nowNanos - sourceNanos;
            wallDelta = sanitizeVisualDelta((nowMillis - wallMillis) / 1_000f);
            if (elapsed < 0L || elapsed > ClockSnapshot.MAX_ABS_NANOS
                    || snapshot.timeNanos() > ClockSnapshot.MAX_ABS_NANOS - elapsed) {
                // An invalid source interval cannot be represented as elapsed playback time.
                snapshot = snapshot.discontinuity(0L);
                rawDeltaNanos = 0L;
                monotonicDelta = DEFAULT_VISUAL_DELTA;
                resetFps();
            } else {
                snapshot = snapshot.advanceTo(snapshot.timeNanos() + elapsed);
                rawDeltaNanos = elapsed;
                monotonicDelta = sanitizeVisualDelta((float) (elapsed / NANOS_PER_SECOND));
                updateFps(elapsed);
            }
        } else {
            published = true;
        }
        wallMillis = nowMillis;
        sourceNanos = nowNanos;
        // Preserve the established visual phase convention: one step per present.
        frameTimelineMillis += Math.max(0f, frameDelta) * 1_000.0;
    }

    /** Invalidates existing elapsed-time anchors and clears all visual metrics. */
    public void reset() {
        requireWriter();
        snapshot = snapshot.discontinuity(0L);
        published = false;
        wallMillis = sourceNanos = rawDeltaNanos = 0L;
        wallDelta = monotonicDelta = DEFAULT_VISUAL_DELTA;
        frameTimelineMillis = 0.0;
        resetFps();
    }

    private void requireWriter() {
        Thread current = Thread.currentThread();
        if (writer == null) writer = current;
        else if (writer != current) throw new IllegalStateException("Presentation clock owner thread required");
    }

    private void resetFps() {
        smoothedFrameNanos = 0.0;
        frameDelta = DEFAULT_VISUAL_DELTA;
        fps = 0;
    }

    private void updateFps(long elapsed) {
        if (elapsed == 0L) return;
        long gap = smoothedFrameNanos > 0.0
                ? Math.max(MIN_FRAME_GAP, (long) (smoothedFrameNanos * FRAME_GAP_MULTIPLIER))
                : INITIAL_FRAME_GAP;
        if (elapsed >= gap) {
            smoothedFrameNanos = 0.0;
            frameDelta = DEFAULT_VISUAL_DELTA;
            return;
        }
        frameDelta = (float) (elapsed / NANOS_PER_SECOND);
        if (smoothedFrameNanos == 0.0) smoothedFrameNanos = elapsed;
        else {
            double alpha = 1.0 - Math.exp(-elapsed / (double) FPS_SMOOTHING_TAU);
            smoothedFrameNanos += (elapsed - smoothedFrameNanos) * alpha;
        }
        fps = (int) Math.round(NANOS_PER_SECOND / smoothedFrameNanos);
    }

    private static float sanitizeVisualDelta(float seconds) {
        return !Float.isFinite(seconds) || seconds < 0f || seconds > MAX_VISUAL_DELTA
                ? DEFAULT_VISUAL_DELTA : seconds;
    }

    /** Read-only clock capability. Except FPS metrics, reads are render-owner-affine. */
    public final class View implements AnimationClock {
        private View() { }
        @Override public Domain domain() { return Domain.RENDER; }
        @Override public ClockSnapshot snapshot() { return snapshot; }
        public boolean hasFrame() { return published; }
        public long actualDeltaNanos() { return rawDeltaNanos; }
        public int fps() { return fps; }
        public float frameDeltaSeconds() { return frameDelta; }

        /** Compatibility step policy for direct visual sampling, not an actual clock interval. */
        public float visualDeltaSeconds(VisualSource source) {
            return switch (Objects.requireNonNull(source)) {
                case WALL -> wallDelta;
                case MONOTONIC -> monotonicDelta;
                case FRAME -> frameDelta;
            };
        }

        /** Cached phase in milliseconds; before the first publication the phase is zero. */
        public double visualTimelineMillis(VisualSource source) {
            return switch (Objects.requireNonNull(source)) {
                case WALL -> wallMillis;
                case MONOTONIC -> sourceNanos / 1_000_000.0;
                case FRAME -> frameTimelineMillis;
            };
        }

        public float phase(float speed, VisualSource source) {
            return (float) ((visualTimelineMillis(source) % 1_000_000.0) * speed);
        }

        public boolean blink(long intervalMs, VisualSource source) {
            return intervalMs <= 0L || ((long) (visualTimelineMillis(source) / intervalMs)) % 2L == 0L;
        }
    }
}
