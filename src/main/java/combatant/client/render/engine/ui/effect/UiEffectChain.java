/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.effect;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Resolved immutable response sequence, evaluated in authoring order on one surface. */
public final class UiEffectChain {
    public record Step(UiCoverageProgram field, UiSurfaceResponse response) {
        public Step {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(response, "response");
        }
    }

    public static final UiEffectChain NONE = new UiEffectChain(List.of());
    private final List<Step> steps;

    private UiEffectChain(List<Step> steps) { this.steps = List.copyOf(steps); }

    public static UiEffectChain of(Step... steps) { return of(List.of(steps)); }

    public static UiEffectChain of(List<Step> steps) {
        var active = new ArrayList<Step>(steps.size());
        for (Step step : steps) {
            Objects.requireNonNull(step, "step");
            if (!step.response().identity()) active.add(step);
        }
        return active.isEmpty() ? NONE : new UiEffectChain(active);
    }

    public List<Step> steps() { return steps; }
    public boolean active() { return this != NONE; }

    public UiEffectChain then(UiEffectChain next) {
        Objects.requireNonNull(next, "next");
        if (!active()) return next;
        if (!next.active()) return this;
        var joined = new ArrayList<Step>(Math.addExact(steps.size(), next.steps.size()));
        joined.addAll(steps);
        joined.addAll(next.steps);
        return new UiEffectChain(joined);
    }

    /** Reference evaluation for straight display RGB + independent alpha. Not a vertex-color path. */
    public record Color(float r, float g, float b, float a) {}

    public Color sample(Color source, float x, float y) {
        if (!active()) return source;
        float r = source.r(), g = source.g(), b = source.b(), a = source.a();
        for (Step step : steps) {
            float w = step.field().sample(x, y);
            switch (step.response()) {
                case UiSurfaceResponse.ColorMix mix -> {
                    float t = w * mix.strength();
                    r += (((mix.rgb() >>> 16) & 255) / 255f - r) * t;
                    g += (((mix.rgb() >>> 8) & 255) / 255f - g) * t;
                    b += ((mix.rgb() & 255) / 255f - b) * t;
                }
                case UiSurfaceResponse.Opacity opacity -> a *= 1f + (opacity.multiplier() - 1f) * w;
            }
        }
        return new Color(r, g, b, a);
    }
}
