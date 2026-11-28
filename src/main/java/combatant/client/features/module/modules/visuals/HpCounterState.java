/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

final class HpCounterState {
    static final long LIFETIME_NS = 900_000_000L;
    static final int MAX_NUMBERS = 128;
    private static final float MIN_DELTA = 0.05f;
    private static final double GOLDEN_ANGLE = Math.PI * (3.0 - Math.sqrt(5.0));

    private final Map<Integer, Sample> samples = new HashMap<>();
    private final ArrayDeque<FloatingNumber> numbers = new ArrayDeque<>();
    private long tick;
    private int sequence;

    void beginTick() {
        tick++;
    }

    /** Deltas require consecutive observations of the same entity instance and health source. */
    float observe(int id, Object identity, float health, Object source, boolean dead) {
        if (!Float.isFinite(health) || health < 0.0f) {
            samples.remove(id);
            return 0.0f;
        }
        Sample previous = samples.put(id, new Sample(identity, health, source, dead, tick));
        if (previous == null || previous.identity != identity || previous.source != source
                || previous.tick != tick - 1 || previous.dead) return 0.0f;
        float delta = health - previous.health;
        if (Math.abs(delta) < MIN_DELTA || (dead && delta > 0.0f)) return 0.0f;
        return delta;
    }

    void endTick() {
        samples.values().removeIf(sample -> sample.tick != tick);
    }

    /** Entity health excludes absorption; a tab score has no reliable absorption decomposition. */
    static float observedHealth(float total, float absorption, boolean fromTab) {
        if (!Float.isFinite(total) || total < 0.0f) return Float.NaN;
        if (fromTab) return total;
        if (!Float.isFinite(absorption) || absorption < 0.0f || absorption > total) return Float.NaN;
        return total - absorption;
    }

    void spawn(double x, double y, double z, float delta, long now) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Float.isFinite(delta) || Math.abs(delta) < MIN_DELTA) return;
        int slot = sequence++ & 15;
        double angle = slot * GOLDEN_ANGLE;
        double radius = 0.24 + 0.10 * (slot % 3);
        if (numbers.size() >= MAX_NUMBERS) numbers.removeFirst();
        numbers.addLast(new FloatingNumber(x + radius * Math.cos(angle),
                y + ((slot % 5) - 2) * 0.075, z + radius * Math.sin(angle),
                format(delta), delta > 0.0f, now));
    }

    void prune(long now) {
        while (!numbers.isEmpty() && now - numbers.getFirst().createdAt >= LIFETIME_NS) {
            numbers.removeFirst();
        }
    }

    Iterable<FloatingNumber> numbers() {
        return numbers;
    }

    boolean isEmpty() {
        return numbers.isEmpty();
    }

    void clear() {
        samples.clear();
        numbers.clear();
        tick = 0;
        sequence = 0;
    }

    static String format(float delta) {
        long tenths = Math.round(Math.abs((double) delta) * 10.0);
        String amount = tenths % 10 == 0 ? Long.toString(tenths / 10)
                : (tenths / 10) + "." + (tenths % 10);
        return (delta > 0.0f ? "+" : "-") + amount;
    }

    static double progress(long elapsed) {
        return clamp01(elapsed / (double) LIFETIME_NS);
    }

    static double opacity(double progress) {
        return smoothstep(progress / 0.14) * smoothstep((1.0 - progress) / 0.35);
    }

    static double rise(double progress) {
        return 0.65 * clamp01(progress);
    }

    private static double smoothstep(double value) {
        double t = clamp01(value);
        return t * t * (3.0 - 2.0 * t);
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private record Sample(Object identity, float health, Object source, boolean dead, long tick) {}

    record FloatingNumber(double x, double y, double z, String text, boolean heal, long createdAt) {}
}
