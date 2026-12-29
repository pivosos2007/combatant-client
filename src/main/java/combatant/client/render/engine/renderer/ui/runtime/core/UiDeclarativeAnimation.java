/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.track.PlaybackTiming;
import combatant.client.runtime.animation.track.ScalarKeyframe;
import combatant.client.runtime.animation.track.ScalarKeyframeClip;
import combatant.client.runtime.animation.track.ScalarSpring;
import combatant.client.runtime.animation.track.ScalarTween;
import combatant.client.runtime.animation.driver.SpringDriver;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Shared declarative animation host for every UI kit. Consumes the serializable
 * {@code animation} node prop authored by {@code ui/api/animate.js}. All sampling uses the
 * native easing/keyframe/spring drivers; this owner publishes changed float props before
 * layout and paint without allowing component or kit-specific clocks.
 */
final class UiDeclarativeAnimation {
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private final IdentityHashMap<UiNode, Entry> entries = new IdentityHashMap<>();

    void clear() {
        entries.clear();
    }

    void sync(UiNode root) {
        if (root == null) {
            entries.clear();
            return;
        }
        for (Entry entry : entries.values()) entry.seen = false;
        visit(root);
        entries.entrySet().removeIf(item -> !item.getValue().seen);
    }

    private void visit(UiNode node) {
        if (node == null) return;
        UiProps props = node.props();
        Object raw = (props.features() & UiPropBits.ANIMATION) != 0L ? props.get("animation") : null;
        Entry existing = entries.isEmpty() ? null : entries.get(node);
        if (raw instanceof Map<?, ?> map && !map.isEmpty()) {
            if (existing != null && Objects.equals(existing.descriptor, raw)) {
                existing.seen = true;
            } else {
                Entry entry = parse(node, raw);
                if (entry != null) {
                    entries.put(node, entry);
                    entry.seen = true;
                } else if (existing != null) {
                    entries.remove(node);
                }
            }
        } else if (existing != null) {
            entries.remove(node);
        }
        for (int i = 0; i < node.children().size(); i++) visit(node.children().get(i));
    }

    int advance(UiNode root, long nowNanos) {
        if (root == null || entries.isEmpty()) return 0;
        int applied = 0;
        for (Entry entry : entries.values()) {
            if (!entry.seen) continue;
            applied += advanceEntry(entry, nowNanos);
        }
        return applied;
    }

    private int advanceEntry(Entry entry, long nowNanos) {
        if (entry.startNanos == Long.MIN_VALUE) entry.startNanos = nowNanos;
        long elapsed = Math.max(0L, nowNanos - entry.startNanos);
        boolean reduced = entry.node.environment(UiEnvironment.REDUCED_MOTION);
        int applied = 0;
        for (Track track : entry.loops) {
            float value = track.sample(elapsed, reduced, true);
            if (Float.isFinite(value)) {
                if (entry.node.patchFloatProp(track.property(), value)) applied++;
            }
        }
        for (Track track : entry.mount) {
            float value = track.sample(elapsed, reduced, false);
            if (Float.isFinite(value)) {
                if (entry.node.patchFloatProp(track.property(), value)) applied++;
            }
        }
        return applied;
    }

    private Entry parse(UiNode node, Object raw) {
        if (!(raw instanceof Map<?, ?> map)) return null;
        List<Track> mount = parseTracks(node, map.get("mount"), "mount");
        List<Track> loops = parseTracks(node, map.get("loop"), "loop");
        if (mount.isEmpty() && loops.isEmpty()) return null;
        return new Entry(node, raw, List.copyOf(mount), List.copyOf(loops));
    }

    private List<Track> parseTracks(UiNode node, Object raw, String kind) {
        if (!(raw instanceof Iterable<?> iterable)) return List.of();
        List<Track> tracks = new ArrayList<>();
        for (Object item : iterable) {
            if (!(item instanceof Map<?, ?> map)) continue;
            Track track = parseTrack(node, map, kind);
            if (track != null) tracks.add(track);
        }
        return tracks;
    }

    private Track parseTrack(UiNode node, Map<?, ?> map, String listKind) {
        try {
            Object propRaw = map.get("property");
            if (!(propRaw instanceof String property) || property.isBlank()) return null;
            switch (property) {
                case "runtimeOpacity", "paintTranslateX", "paintTranslateY", "paintScale", "phase" -> { }
                default -> { return null; }
            }
            Object kindRaw = map.get("kind");
            if (!(kindRaw instanceof String kind)) return null;
            return switch (kind) {
                case "tween" -> parseTween(map, property, listKind.equals("loop"));
                case "keyframes" -> parseKeyframes(map, property);
                case "spring" -> parseSpring(map, property);
                default -> null;
            };
        } catch (RuntimeException failure) {
            if (UiRuntimeValidation.enabled()) throw failure;
            return null;
        }
    }

    private Track parseTween(Map<?, ?> map, String property, boolean mustLoop) {
        float from = finite(map.get("from"), property + ".from");
        float to = finite(map.get("to"), property + ".to");
        long duration = nanos(map.get("durationMs"), true);
        long delay = nanos(map.get("delayMs"), false);
        Object iterationsRaw = map.get("iterations");
        long iterations;
        if (iterationsRaw instanceof String s && "infinite".equalsIgnoreCase(s)) iterations = PlaybackTiming.INFINITE;
        else if (iterationsRaw instanceof Number n) iterations = n.longValue();
        else iterations = 1L;
        if (mustLoop) iterations = PlaybackTiming.INFINITE;
        if (iterations == 0L || iterations < -1L) throw new IllegalArgumentException("Invalid animation iterations");
        PlaybackTiming.Direction direction = direction(map.get("direction"));
        PlaybackTiming.Fill fill = fill(map.get("fill"));
        PlaybackTiming timing = new PlaybackTiming(delay, duration, iterations, direction, fill);
        EasingCurve easing = easing(map.get("easing"));
        ScalarTween tween = new ScalarTween(from, to, timing, easing);
        return new TimedTrack(property, tween);
    }

    private Track parseKeyframes(Map<?, ?> map, String property) {
        Object keysRaw = map.get("keys");
        if (!(keysRaw instanceof List<?> keys) || keys.size() < 2) return null;
        int count = keys.size();
        long[] times = new long[count];
        float[] values = new float[count];
        ScalarKeyframeClip.Mode[] modes = new ScalarKeyframeClip.Mode[count - 1];
        EasingCurve[] curves = new EasingCurve[count - 1];
        for (int i = 0; i < count; i++) {
            if (!(keys.get(i) instanceof Map<?, ?> key)) return null;
            long atNanos = nanos(key.get("atMs"), false);
            if (i == 0 && atNanos != 0L) return null;
            if (i > 0 && atNanos <= times[i - 1]) return null;
            times[i] = atNanos;
            values[i] = finite(key.get("value"), property + "[" + i + "]");
            if (i < count - 1) {
                modes[i] = ScalarKeyframeClip.Mode.LINEAR;
                curves[i] = easing(key.get("easing"));
            }
        }
        if (times[count - 1] <= 0L) return null;
        long delay = nanos(map.get("delayMs"), false);
        Object iterationsRaw = map.get("iterations");
        long iterations;
        if (iterationsRaw instanceof String s && "infinite".equalsIgnoreCase(s)) iterations = PlaybackTiming.INFINITE;
        else if (iterationsRaw instanceof Number n) iterations = n.longValue();
        else iterations = 1L;
        if (iterations == 0L || iterations < -1L) return null;
        PlaybackTiming timing = new PlaybackTiming(delay, times[count - 1], iterations,
                direction(map.get("direction")), fill(map.get("fill")));
        ScalarKeyframeClip clip = new ScalarKeyframeClip(times, values, modes, curves, null, null);
        return new TimedTrack(property, new ScalarKeyframe(clip, timing));
    }

    private Track parseSpring(Map<?, ?> map, String property) {
        float from = finite(map.get("from"), property + ".from");
        float to = finite(map.get("to"), property + ".to");
        double stiffness = positive(map.get("stiffness"), 100.0);
        double damping = positive(map.get("damping"), 10.0);
        double mass = positive(map.get("mass"), 1.0);
        double omega = Math.sqrt(stiffness / mass);
        double ratio = damping / (2.0 * Math.sqrt(stiffness * mass));
        SpringDriver driver = new SpringDriver(omega, ratio);
        ScalarSpring spring = new ScalarSpring(driver, from, to, 0.0);
        long delay = nanos(map.get("delayMs"), false);
        double restDelta = positive(map.get("restDelta"), 0.001);
        double restSpeed = positive(map.get("restSpeed"), 0.001);
        return new SpringTrack(property, spring, delay, restDelta, restSpeed, from, to);
    }

    private static EasingCurve easing(Object raw) {
        if (raw == null) return Easing.OUT_CUBIC;
        if (raw instanceof String value) {
            String normalized = value.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
            try {
                return Easing.valueOf(normalized);
            } catch (IllegalArgumentException ignored) {
                return Easing.OUT_CUBIC;
            }
        }
        if (raw instanceof Map<?, ?> map && "bezier".equals(map.get("kind"))) {
            return new EasingCurve.CubicBezier(
                    finite(map.get("x1"), "easing.x1"), finite(map.get("y1"), "easing.y1"),
                    finite(map.get("x2"), "easing.x2"), finite(map.get("y2"), "easing.y2"));
        }
        return Easing.OUT_CUBIC;
    }

    private static PlaybackTiming.Direction direction(Object raw) {
        if (!(raw instanceof String s)) return PlaybackTiming.Direction.NORMAL;
        return switch (s.trim().toLowerCase(Locale.ROOT)) {
            case "reverse" -> PlaybackTiming.Direction.REVERSE;
            case "alternate" -> PlaybackTiming.Direction.ALTERNATE;
            case "alternate-reverse" -> PlaybackTiming.Direction.ALTERNATE_REVERSE;
            default -> PlaybackTiming.Direction.NORMAL;
        };
    }

    private static PlaybackTiming.Fill fill(Object raw) {
        if (!(raw instanceof String s)) return PlaybackTiming.Fill.BOTH;
        return switch (s.trim().toLowerCase(Locale.ROOT)) {
            case "none" -> PlaybackTiming.Fill.NONE;
            case "backwards" -> PlaybackTiming.Fill.BACKWARDS;
            case "forwards" -> PlaybackTiming.Fill.FORWARDS;
            default -> PlaybackTiming.Fill.BOTH;
        };
    }

    private static long nanos(Object raw, boolean positive) {
        double ms = raw instanceof Number n ? n.doubleValue() : 0.0;
        if (!Double.isFinite(ms) || ms < 0 || (positive && ms <= 0)) {
            throw new IllegalArgumentException("Invalid animation milliseconds");
        }
        return Math.round(ms * NANOS_PER_MILLI);
    }

    private static float finite(Object raw, String label) {
        double value = raw instanceof Number n ? n.doubleValue() : Double.NaN;
        if (!Double.isFinite(value) || !Float.isFinite((float) value)) {
            throw new IllegalArgumentException("Invalid animation number: " + label);
        }
        return (float) value;
    }

    private static double positive(Object raw, double fallback) {
        double value = raw instanceof Number n ? n.doubleValue() : fallback;
        if (!Double.isFinite(value) || value <= 0.0) {
            throw new IllegalArgumentException("Invalid positive animation parameter");
        }
        return value;
    }

    private interface Track {
        String property();
        float sample(long elapsedNanos, boolean reducedMotion, boolean loop);
    }

    private abstract static class BaseTrack implements Track {
        final String property;
        BaseTrack(String property) { this.property = property; }
        @Override public String property() { return property; }
    }

    private static final class TimedTrack extends BaseTrack {
        private final ScalarTween tween;
        private final ScalarKeyframe keyframe;

        TimedTrack(String property, ScalarTween tween) {
            super(property);
            this.tween = tween;
            this.keyframe = null;
        }

        TimedTrack(String property, ScalarKeyframe keyframe) {
            super(property);
            this.tween = null;
            this.keyframe = keyframe;
        }

        @Override public float sample(long elapsedNanos, boolean reducedMotion, boolean loop) {
            if (tween != null) {
                if (reducedMotion) return loop ? tween.from() : tween.terminalValue();
                return tween.sample(elapsedNanos);
            }
            if (reducedMotion) {
                return loop ? keyframe.clip().firstValue() : keyframe.terminalValue();
            }
            return keyframe.sample(elapsedNanos);
        }
    }

    private static final class SpringTrack extends BaseTrack {
        private final ScalarSpring spring;
        private final long delayNanos;
        private final double restDelta, restSpeed;
        private final float from, to;
        private final double[] scratch = new double[2];

        SpringTrack(String property, ScalarSpring spring, long delayNanos,
                    double restDelta, double restSpeed, float from, float to) {
            super(property);
            this.spring = spring;
            this.delayNanos = delayNanos;
            this.restDelta = restDelta;
            this.restSpeed = restSpeed;
            this.from = from;
            this.to = to;
        }

        @Override public float sample(long elapsedNanos, boolean reducedMotion, boolean loop) {
            if (reducedMotion) return loop ? from : to;
            if (elapsedNanos < delayNanos) return from;
            long active = elapsedNanos - delayNanos;
            if (spring.canSettle(active, restDelta, restSpeed)) return to;
            spring.sample(active, scratch, 0);
            float value = (float) scratch[0];
            return Float.isFinite(value) ? value : to;
        }
    }

    private static final class Entry {
        final UiNode node;
        final Object descriptor;
        final List<Track> mount;
        final List<Track> loops;
        long startNanos = Long.MIN_VALUE;
        boolean seen = true;

        Entry(UiNode node, Object descriptor, List<Track> mount, List<Track> loops) {
            this.node = node;
            this.descriptor = descriptor;
            this.mount = mount;
            this.loops = loops;
        }
    }
}
