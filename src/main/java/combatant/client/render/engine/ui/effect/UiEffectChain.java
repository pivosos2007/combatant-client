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

        /** Creates a response with unit spatial coverage; the source's own alpha still applies.
         * @param response non-null per-fragment operation
         */
        public Step(UiSurfaceResponse response) { this(UiCoverageProgram.FULL, response); }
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
                case UiSurfaceResponse.Mask mask -> a *= mask.inverted() ? 1f - w : w;
                case UiSurfaceResponse.Saturation saturation -> {
                    float factor = 1f + (saturation.factor() - 1f) * w;
                    if (factor != 1f) {
                        float gray = r * .2126f + g * .7152f + b * .0722f;
                        r = filterChannel(r, gray, factor);
                        g = filterChannel(g, gray, factor);
                        b = filterChannel(b, gray, factor);
                    }
                }
                case UiSurfaceResponse.Brightness brightness -> {
                    float factor = 1f + (brightness.factor() - 1f) * w;
                    if (factor != 1f) {
                        r = filterChannel(r, 0f, factor);
                        g = filterChannel(g, 0f, factor);
                        b = filterChannel(b, 0f, factor);
                    }
                }
                case UiSurfaceResponse.SourceInvert invert -> {
                    float t = w * invert.strength();
                    r = mix(r, 1f - r, t);
                    g = mix(g, 1f - g, t);
                    b = mix(b, 1f - b, t);
                }
                case UiSurfaceResponse.Duotone tone -> {
                    float t = w * tone.strength();
                    float gray = Math.clamp(r * .2126f + g * .7152f + b * .0722f, 0f, 1f);
                    r = mix(r, mix(channel(tone.shadowRgb(), 16), channel(tone.highlightRgb(), 16), gray), t);
                    g = mix(g, mix(channel(tone.shadowRgb(), 8), channel(tone.highlightRgb(), 8), gray), t);
                    b = mix(b, mix(channel(tone.shadowRgb(), 0), channel(tone.highlightRgb(), 0), gray), t);
                }
                case UiSurfaceResponse.Solarize solarize -> {
                    float t = w * solarize.strength();
                    r = solarizeChannel(r, solarize.threshold(), solarize.softness(), t);
                    g = solarizeChannel(g, solarize.threshold(), solarize.softness(), t);
                    b = solarizeChannel(b, solarize.threshold(), solarize.softness(), t);
                }
                case UiSurfaceResponse.Contrast contrast -> {
                    float factor = 1f + (contrast.factor() - 1f) * w;
                    if (factor != 1f) {
                        r = filterChannel(r, .5f, factor);
                        g = filterChannel(g, .5f, factor);
                        b = filterChannel(b, .5f, factor);
                    }
                }
            }
        }
        return new Color(r, g, b, a);
    }

    private static float channel(int rgb, int shift) { return ((rgb >>> shift) & 255) / 255f; }

    private static float mix(float from, float to, float t) { return from + (to - from) * t; }

    /** CPU counterpart of the GLSL solarization gate; zero softness has an inclusive threshold. */
    private static float solarizeChannel(float channel, float threshold, float softness, float strength) {
        float gate;
        float low = threshold - softness, high = threshold + softness;
        if (high <= low) {
            gate = channel >= threshold ? 1f : 0f;
        } else {
            float t = Math.clamp((channel - low) / (high - low), 0f, 1f);
            gate = t * t * (3f - 2f * t);
        }
        return mix(channel, 1f - channel, strength * gate);
    }

    private static float filterChannel(float channel, float pivot, float factor) {
        return Math.clamp(pivot + (channel - pivot) * factor, 0f, 1f);
    }
}
