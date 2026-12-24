/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import java.util.Objects;

/** Logical-pixel pan and exponential fling integration. No node, input or model ownership. */
public final class UiScrollKinetics {
    /** Speeds are logical pixels/second; friction is inverse seconds. */
    public record Physics(double friction, double maxSpeed, double stopSpeed,
                          long velocityWindowNanos, long maxTickNanos) {
        public static final Physics DEFAULT = new Physics(7, 4000, 8, 120_000_000L, 50_000_000L);

        public Physics {
            if (!Double.isFinite(friction) || friction < .01 || friction > 1000
                    || !Double.isFinite(maxSpeed) || maxSpeed <= 0 || maxSpeed > 1_000_000
                    || !Double.isFinite(stopSpeed) || stopSpeed <= 0 || stopSpeed > maxSpeed
                    || velocityWindowNanos < 4_000_000L || velocityWindowNanos > 1_000_000_000L
                    || maxTickNanos < 1_000_000L || maxTickNanos > 100_000_000L) {
                throw new IllegalArgumentException("Invalid scroll physics");
            }
        }
    }

    private static final long MIN_SAMPLE_NANOS = 4_000_000L;
    private static final long SUSPEND_NANOS = 250_000_000L;
    private final Physics physics;
    private double x, y, vx, vy;
    private double pointerX, pointerY, sampleX, sampleY;
    private long observedAt, sampleAt, movedAt;
    private boolean sampled, moved, flinging;

    public UiScrollKinetics(Physics physics, float x, float y, float pointerX, float pointerY, long now) {
        this.physics = Objects.requireNonNull(physics);
        if (!Float.isFinite(x) || !Float.isFinite(y) || x < 0 || y < 0
                || !Float.isFinite(pointerX) || !Float.isFinite(pointerY)) {
            throw new IllegalArgumentException("Invalid initial scroll coordinates");
        }
        sampleX = this.x = x; sampleY = this.y = y;
        this.pointerX = pointerX; this.pointerY = pointerY;
        observedAt = sampleAt = movedAt = now;
    }

    public float x() { return (float) x; }
    public float y() { return (float) y; }
    public boolean flinging() { return flinging; }

    private static boolean limits(float maxX, float maxY) {
        return Float.isFinite(maxX) && Float.isFinite(maxY) && maxX >= 0 && maxY >= 0;
    }

    private static double clamp(double value, double max) { return Math.max(0, Math.min(max, value)); }

    /** Rebase against an authoritative geometry correction, not a pointer sample. Shift the
     * velocity baseline by exactly the same displacement so layout cannot inject momentum.
     * Keep internal subpixel precision when the published float target did not change. */
    public boolean rebase(float targetX, float targetY, float maxX, float maxY) {
        if (!Float.isFinite(targetX) || !Float.isFinite(targetY) || targetX < 0 || targetY < 0
                || !limits(maxX, maxY)) return false;
        double nextX = clamp(Float.compare(targetX, (float) x) == 0 ? x : targetX, maxX);
        double nextY = clamp(Float.compare(targetY, (float) y) == 0 ? y : targetY, maxY);
        sampleX += nextX - x;
        sampleY += nextY - y;
        x = nextX; y = nextY;
        stopAtEdges(maxX, maxY);
        return true;
    }

    /** Incremental deltas intentionally discard overshoot at an edge, allowing immediate reversal. */
    public boolean pan(float nextX, float nextY, float maxX, float maxY, long now) {
        if (flinging || !Float.isFinite(nextX) || !Float.isFinite(nextY) || !limits(maxX, maxY)
                || now - observedAt < 0) return false;
        double oldX = x, oldY = y;
        x = clamp(x - ((double) nextX - pointerX), maxX);
        y = clamp(y - ((double) nextY - pointerY), maxY);
        pointerX = nextX; pointerY = nextY;
        observedAt = now;
        if (x != oldX || y != oldY) {
            moved = true;
            movedAt = now;
            long elapsed = now - sampleAt;
            if (elapsed > physics.velocityWindowNanos()) {
                vx = vy = 0;
                sampled = false;
            } else if (elapsed >= MIN_SAMPLE_NANOS) {
                double seconds = elapsed / 1e9;
                double nextVx = (x - sampleX) / seconds, nextVy = (y - sampleY) / seconds;
                double speed = Math.hypot(nextVx, nextVy);
                if (speed > physics.maxSpeed()) {
                    double factor = physics.maxSpeed() / speed;
                    nextVx *= factor; nextVy *= factor;
                }
                double blend = sampled ? -Math.expm1(-seconds / .04) : 1;
                vx += (nextVx - vx) * blend; vy += (nextVy - vy) * blend;
                sampled = true;
            }
            if (elapsed >= MIN_SAMPLE_NANOS) { sampleX = x; sampleY = y; sampleAt = now; }
        }
        // Do not retain momentum into an exhausted axis, including disabled axes.
        stopAtEdges(maxX, maxY);
        return true;
    }

    /** No new fling for a held/stationary release, a stale sample or reduced motion. */
    public boolean release(float maxX, float maxY, long now, boolean reducedMotion) {
        if (flinging || !limits(maxX, maxY) || now - observedAt < 0 || reducedMotion || !sampled || !moved
                || now - movedAt > physics.velocityWindowNanos() || now - sampleAt > physics.velocityWindowNanos()) {
            stop();
            return false;
        }
        x = clamp(x, maxX); y = clamp(y, maxY);
        stopAtEdges(maxX, maxY);
        if (Math.hypot(vx, vy) < physics.stopSpeed()) { stop(); return false; }
        observedAt = now;
        return flinging = true;
    }

    /** Advances at most the configured delta; a suspend never integrates its lost wall time.
     * True includes the last step, whose target must be published before dropping ownership. */
    public boolean step(float maxX, float maxY, long now) {
        long elapsed = now - observedAt;
        if (!flinging || !limits(maxX, maxY) || elapsed < 0 || elapsed > SUSPEND_NANOS) {
            stop();
            return false;
        }
        observedAt = now;
        x = clamp(x, maxX); y = clamp(y, maxY);
        stopAtEdges(maxX, maxY);
        double dt = Math.min(elapsed, physics.maxTickNanos()) / 1e9;
        double integral = -Math.expm1(-physics.friction() * dt) / physics.friction();
        double decay = Math.exp(-physics.friction() * dt);
        x = clamp(x + vx * integral, maxX); y = clamp(y + vy * integral, maxY);
        vx *= decay; vy *= decay;
        stopAtEdges(maxX, maxY);
        if (Math.hypot(vx, vy) < physics.stopSpeed()) stop();
        return true;
    }

    public void stop() { flinging = false; vx = vy = 0; sampled = false; }

    private void stopAtEdges(float maxX, float maxY) {
        if (maxX == 0 || x <= 0 && vx < 0 || x >= maxX && vx > 0) vx = 0;
        if (maxY == 0 || y <= 0 && vy < 0 || y >= maxY && vy > 0) vy = 0;
    }
}
