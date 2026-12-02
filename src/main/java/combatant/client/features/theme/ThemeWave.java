/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.theme;

import java.util.ArrayList;
import java.util.List;

// TODO: Preserve existing visual effects; reuse shared animation math where equivalent and expose only presentation hooks needed by component styles.
final class ThemeWave<T> {
    static final long DURATION_MS = 1150L;
    static final int MAX_IMPULSES = 6;
    private static final double FEATHER = 0.16;

    record Impulse(float x, float y, float radius, float aspect) {}

    @FunctionalInterface
    interface Mixer<T> {
        T mix(T from, T to, float amount);
    }

    private final T base;
    private final Layer<T> layer;

    private record Layer<T>(ThemeWave<T> source, T target, long start, float x, float y, float aspect) {}

    ThemeWave(T base) {
        this(base, null);
    }

    private ThemeWave(T base, Layer<T> layer) {
        this.base = base;
        this.layer = layer;
    }

    ThemeWave<T> retarget(T target, long now, float x, float y, float aspect) {
        ThemeWave<T> source = prune(now);
        if (source.layer != null && source.layer.start() == now) source = source.layer.source();
        return new ThemeWave<>(source.base, new Layer<>(source, target, now,
                clampCoordinate(x), clampCoordinate(y), Float.isFinite(aspect) && aspect > 0 ? aspect : 1f));
    }

    T target() {
        return layer == null ? base : layer.target();
    }

    boolean settled(long now) {
        return layer == null || now - layer.start() >= DURATION_MS;
    }

    ThemeWave<T> prune(long now) {
        if (layer == null) return this;
        if (settled(now)) return new ThemeWave<>(target());
        ThemeWave<T> source = layer.source().prune(now);
        if (source == layer.source()) return this;
        return new ThemeWave<>(source.base, new Layer<>(source, layer.target(), layer.start(), layer.x(), layer.y(), layer.aspect()));
    }

    // Older waves keep advancing underneath the new wave, so its zero-coverage state is continuous.
    T sample(long now, float x, float y, Mixer<T> mixer) {
        if (settled(now)) return target();
        float amount = coverage(now, x, y);
        if (amount >= 1f) return layer.target();
        T from = layer.source().sample(now, x, y, mixer);
        return amount <= 0f ? from : mixer.mix(from, layer.target(), amount);
    }

    private float coverage(long now, float x, float y) {
        double t = Math.clamp((now - layer.start()) / (double) DURATION_MS, 0.0, 1.0);
        if (!Float.isFinite(x) || !Float.isFinite(y)) {
            return (float) (t * t * (3.0 - 2.0 * t));
        }
        double distance = Math.hypot((clampCoordinate(x) - layer.x()) * layer.aspect(),
                clampCoordinate(y) - layer.y());
        double radius = radius(layer, now);
        double edge = Math.clamp((radius - distance) / FEATHER, 0.0, 1.0);
        return (float) (edge * edge * (3.0 - 2.0 * edge));
    }

    private static double radius(Layer<?> layer, long now) {
        double t = Math.clamp((now - layer.start()) / (double) DURATION_MS, 0.0, 1.0);
        double maxDistance = Math.hypot(Math.max(layer.x(), 1.0 - layer.x()) * layer.aspect(),
                Math.max(layer.y(), 1.0 - layer.y()));
        return (0.5 - 0.5 * Math.cos(Math.PI * t)) * (maxDistance + FEATHER);
    }

    /** Newest first; radii and distances use screen-height units and top-left origins. */
    List<Impulse> impulses(long now) {
        if (settled(now)) return List.of();
        List<Impulse> result = new ArrayList<>(MAX_IMPULSES);
        for (ThemeWave<T> cursor = this; !cursor.settled(now) && result.size() < MAX_IMPULSES;
             cursor = cursor.layer.source()) {
            Layer<T> active = cursor.layer;
            float radius = (float) radius(active, now);
            if (radius > 0f) result.add(new Impulse(active.x(), active.y(), radius, active.aspect()));
        }
        return result;
    }

    private static float clampCoordinate(float coordinate) {
        return Float.isFinite(coordinate) ? Math.clamp(coordinate, 0f, 1f) : 0.5f;
    }
}
