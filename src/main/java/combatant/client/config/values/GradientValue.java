/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.config.values;

import combatant.client.config.model.LoadResult;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * One authoritative linear gradient, independent of presentation and renderer backends.
 * Disabled gradients retain their complete editable specification. Stable stop IDs are
 * owner-domain identities, not array indices; equal-position stops preserve hard-edge order.
 */
public final class GradientValue extends ConfigValue<GradientValue.Spec> {
    public static final int MAX_STOPS = 256;
    public static final int MAX_ID_UNITS = 64;

    /** Immutable admission capabilities of a particular model, not script-supplied permissions. */
    public record Constraints(int maxStops, boolean supportsAlpha, boolean supportsRainbow) {
        public Constraints {
            if (maxStops < 2 || maxStops > MAX_STOPS) throw new IllegalArgumentException("Invalid gradient stop limit");
        }
    }

    public record Stop(String id, float position, ColorValue.Semantic color) {
        public Stop {
            if (id == null || id.isBlank() || id.length() > MAX_ID_UNITS || color == null
                    || !Float.isFinite(position) || position < 0f || position > 1f) {
                throw new IllegalArgumentException("Invalid gradient stop");
            }
            // Negative zero has no separate geometric meaning.
            if (position == 0f) position = 0f;
        }
    }

    /** Complete detached value. No sorting or clamping of invalid proposals is implicit. */
    public record Spec(boolean enabled, float angleDegrees, List<Stop> stops) {
        public Spec {
            if (!Float.isFinite(angleDegrees) || angleDegrees < 0f || angleDegrees > 360f
                    || stops == null || stops.size() < 2 || stops.size() > MAX_STOPS) {
                throw new IllegalArgumentException("Invalid gradient specification");
            }
            if (angleDegrees == 360f || angleDegrees == 0f) angleDegrees = 0f;
            var ids = new HashSet<String>();
            var detached = new ArrayList<Stop>(stops.size());
            float last = -1f;
            for (Object raw : stops) {
                if (!(raw instanceof Stop stop) || detached.size() == MAX_STOPS
                        || !ids.add(stop.id()) || stop.position() < last) {
                    throw new IllegalArgumentException("Invalid ordered gradient stops");
                }
                last = stop.position();
                detached.add(stop);
            }
            // The domain has explicit endpoints, including for a disabled gradient.
            if (detached.size() < 2 || detached.getFirst().position() != 0f || detached.getLast().position() != 1f) {
                throw new IllegalArgumentException("Gradient endpoints must span [0, 1]");
            }
            stops = List.copyOf(detached);
        }

        /** Stable endpoint identities for existing two-color static gradient domains. */
        public static Spec twoStop(boolean enabled, int startArgb, int endArgb, float angleDegrees) {
            return new Spec(enabled, angleDegrees, List.of(
                    new Stop("start", 0f, new ColorValue.Semantic(startArgb, false)),
                    new Stop("end", 1f, new ColorValue.Semantic(endArgb, false))));
        }
    }

    private final Constraints constraints;

    public GradientValue(String name, Spec initial, Constraints constraints) {
        super(name, requireValid(initial, constraints));
        this.constraints = constraints;
    }

    public Constraints constraints() { return constraints; }

    /** Pure whole-proposal admission, also used by the native transaction codec. */
    public Spec prepare(Spec proposal) {
        return permitted(proposal, constraints) ? proposal : null;
    }

    private static boolean permitted(Spec proposal, Constraints constraints) {
        if (proposal == null || proposal.stops().size() > constraints.maxStops()) return false;
        for (var stop : proposal.stops()) {
            var color = stop.color();
            if ((!constraints.supportsAlpha() && color.argb() >>> 24 != 255)
                    || (!constraints.supportsRainbow() && color.rainbow())) return false;
        }
        return true;
    }

    private static Spec requireValid(Spec proposal, Constraints constraints) {
        if (!permitted(proposal, Objects.requireNonNull(constraints))) {
            throw new IllegalArgumentException("Gradient violates model constraints");
        }
        return proposal;
    }

    @Override protected Spec normalizeValue(Spec candidate) {
        return requireValid(candidate, constraints);
    }

    /** Complete persisted domain shape, not a render-paint or callback packet. */
    @Override public Object toJson() {
        var snapshot = get();
        var stops = new ArrayList<Map<String, Object>>(snapshot.stops().size());
        for (var stop : snapshot.stops()) {
            stops.add(Map.of("id", stop.id(), "position", stop.position(),
                    "color", stop.color().literal(constraints.supportsAlpha())));
        }
        return Map.of("enabled", snapshot.enabled(), "angleDegrees", snapshot.angleDegrees(), "stops", List.copyOf(stops));
    }

    /** Invalid or incomplete persisted values leave the entire current snapshot untouched. */
    @Override public LoadResult fromJson(Object json) {
        if (!(json instanceof Map<?, ?> map) || !map.keySet().equals(Set.of("enabled", "angleDegrees", "stops"))
                || !(map.get("enabled") instanceof Boolean enabled)
                || !(map.get("stops") instanceof List<?> rows) || rows.size() < 2 || rows.size() > constraints.maxStops()) return LoadResult.ignored();
        Float angle = number(map.get("angleDegrees"), 360.0);
        if (angle == null) return LoadResult.ignored();
        var stops = new ArrayList<Stop>(rows.size());
        Spec next;
        try {
            for (Object raw : rows) {
                if (!(raw instanceof Map<?, ?> row) || !row.keySet().equals(Set.of("id", "position", "color"))
                        || !(row.get("id") instanceof String id) || !(row.get("color") instanceof String literal)) return LoadResult.ignored();
                Float position = number(row.get("position"), 1.0);
                var color = ColorValue.Semantic.parse(literal, constraints.supportsAlpha());
                if (position == null || color == null) return LoadResult.ignored();
                stops.add(new Stop(id, position, color));
            }
            next = prepare(new Spec(enabled, angle, stops));
        } catch (IllegalArgumentException invalid) {
            // The old snapshot remains authoritative on any malformed row or invalid order.
            return LoadResult.ignored();
        }
        return next != null ? applyLoaded(next) : LoadResult.ignored();
    }

    private static Float number(Object raw, double max) {
        if (!(raw instanceof Number n)) return null;
        double value = n.doubleValue();
        return Double.isFinite(value) && value >= 0.0 && value <= max ? (float) value : null;
    }
}
