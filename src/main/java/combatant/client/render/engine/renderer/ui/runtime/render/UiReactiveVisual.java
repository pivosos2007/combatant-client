/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.animation.UiEasing;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiMotionSlot;
import combatant.client.render.engine.renderer.ui.runtime.core.UiPropBits;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiColor;
import combatant.client.render.engine.renderer.ui.runtime.style.UiThemeRegistry;

import java.util.Map;

/**
 * Resolves retained visual state declared by JS components.
 *
 * <p>JS describes semantic targets and color expressions while runtime state
 * supplies hover/press/focus and owns interpolation. This keeps cached script
 * trees visually live without leaking component/domain classes into Java.</p>
 */
// TODO: Resolve visual reactions from common component state and semantic style tokens; retain dynamic prop updates without requiring feature-specific animation maps.
public final class UiReactiveVisual {
    private UiReactiveVisual() {
    }

    public static UiNode stateSource(UiNode node) {
        if (node == null) return null;
        UiProps props = node.props();
        if ((props.features() & UiPropBits.STATE_SOURCE) == 0L) return node;
        String source = props.string("stateSource", "self");
        if (source.length() == 6 && "parent".equalsIgnoreCase(source) && node.parent() != null) return node.parent();
        return node;
    }

    public static float signal(UiNode node, String name) {
        return signal(node, name, System.nanoTime());
    }

    /** Resolved target of a native interaction/custom state signal, before easing. */
    public static float target(UiNode node, String name) {
        if (node == null || name == null || name.isBlank()) return 0.0f;
        UiNode source = stateSource(node);
        return source == null ? 0.0f : targetFromSource(source, name);
    }

    private static float targetFromSource(UiNode source, String name) {
        return switch (name) {
            case "hover", "hovered" -> source.state().hovered() ? 1.0f : 0.0f;
            case "press", "pressed" -> source.state().active() ? 1.0f : 0.0f;
            case "focus", "focused" -> source.state().focused() ? 1.0f : 0.0f;
            case "focusVisible", "focus-visible" -> source.state().focusVisible() ? 1.0f : 0.0f;
            default -> stateValue(source.props().get("stateValues"), name);
        };
    }

    /** Interpolated value of a retained interaction/custom state signal at the given time. */
    public static float signal(UiNode node, String name, long nowNanos) {
        if (node == null || name == null || name.isBlank()) return 0.0f;
        UiNode source = stateSource(node);
        if (source == null) return 0.0f;
        UiMotionSlot slot = UiMotionSlot.forReactiveName(name);
        return signalFrom(source, source.props(), name, slot, slot == null ? reactiveMotionKey(name) : null, nowNanos);
    }

    /**
     * Retained node scalar composed from optional `{propName}Reactive` descriptors:
     * { base: number, terms: { signal: coefficient } }, clamped to 0..1. Absent
     * descriptors read the authored float prop.
     */
    public static float number(UiNode node, String propName, float fallback) {
        if (node == null || propName == null || propName.isBlank()) return clamp01(fallback);
        UiProps props = node.props();
        String reactiveName = "emphasized".equals(propName) ? "emphasizedReactive" : propName + "Reactive";
        if ("emphasized".equals(propName) && (props.features() & UiPropBits.EMPHASIZED_REACTIVE) == 0L) {
            return clamp01(props.number(propName, fallback));
        }
        Object reactive = props.get(reactiveName);
        if (!(reactive instanceof Map<?, ?> map)) {
            return clamp01(props.number(propName, fallback));
        }
        float value = number(map.get("base"), fallback);
        Object termsRaw = map.get("terms");
        if (termsRaw instanceof Map<?, ?> terms) {
            for (Map.Entry<?, ?> entry : terms.entrySet()) {
                String signal = String.valueOf(entry.getKey());
                value += number(entry.getValue(), 0.0f) * signal(node, signal);
            }
        }
        return clamp01(value);
    }

    /**
     * Retained node opacity composed from optional `opacityReactive` scalar terms:
     * { base: number, terms: { signal: coefficient } }. Absent descriptors render at 1.
     */
    private static final int REACTIVE_CACHE_MASK = 4095;
    private static final Object[] OPACITY_CACHE_SOURCES = new Object[REACTIVE_CACHE_MASK + 1];
    private static final OpacityPlan[] OPACITY_CACHE_PLANS = new OpacityPlan[REACTIVE_CACHE_MASK + 1];
    private static final Object[] STATE_CACHE_SOURCES = new Object[REACTIVE_CACHE_MASK + 1];
    private static final String[] STATE_CACHE_NAMES = new String[REACTIVE_CACHE_MASK + 1];
    private static final float[] STATE_CACHE_VALUES = new float[REACTIVE_CACHE_MASK + 1];
    private static final ReactiveTerm[] NO_TERMS = new ReactiveTerm[0];
    private record ReactiveTerm(String signal, float coefficient, UiMotionSlot slot, String motionKey) { }
    private record OpacityPlan(float base, ReactiveTerm[] terms) { }

    private static ReactiveTerm reactiveTerm(String signal, float coefficient) {
        UiMotionSlot slot = UiMotionSlot.forReactiveName(signal);
        return new ReactiveTerm(signal, coefficient, slot, slot == null ? reactiveMotionKey(signal) : null);
    }

    private static final int KEY_CACHE_MASK = 63;
    private static final String[] KEY_CACHE_NAMES = new String[KEY_CACHE_MASK + 1];
    private static final String[] KEY_CACHE_VALUES = new String[KEY_CACHE_MASK + 1];

    private static String reactiveMotionKey(String name) {
        int slot = name.hashCode() & KEY_CACHE_MASK;
        String cachedName = KEY_CACHE_NAMES[slot];
        if (cachedName == name || cachedName != null && cachedName.equals(name)) return KEY_CACHE_VALUES[slot];
        String key = "reactive:" + name;
        KEY_CACHE_NAMES[slot] = name;
        KEY_CACHE_VALUES[slot] = key;
        return key;
    }

    private static OpacityPlan opacityPlan(Object raw) {
        int slot = System.identityHashCode(raw) & REACTIVE_CACHE_MASK;
        if (OPACITY_CACHE_SOURCES[slot] == raw) return OPACITY_CACHE_PLANS[slot];
        Map<?, ?> map = (Map<?, ?>) raw;
        float base = number(map.get("base"), 0.0f);
        Object termsRaw = map.get("terms");
        ReactiveTerm[] terms = NO_TERMS;
        if (termsRaw instanceof Map<?, ?> termMap && !termMap.isEmpty()) {
            var collected = new java.util.ArrayList<ReactiveTerm>(termMap.size());
            for (Map.Entry<?, ?> entry : termMap.entrySet()) {
                collected.add(reactiveTerm(String.valueOf(entry.getKey()), number(entry.getValue(), 0.0f)));
            }
            terms = collected.toArray(ReactiveTerm[]::new);
        }
        OpacityPlan plan = new OpacityPlan(base, terms);
        OPACITY_CACHE_SOURCES[slot] = raw;
        OPACITY_CACHE_PLANS[slot] = plan;
        return plan;
    }

    private static float signalFrom(UiNode source, UiProps props, String name, UiMotionSlot slot,
                                    String motionKey, long nowNanos) {
        float target = targetFromSource(source, name);
        Object rawMotions = (props.features() & UiPropBits.STATE_MOTIONS) != 0L ? props.get("stateMotions") : null;
        Motion motion = motion(rawMotions, name);
        long duration = source.environment(UiEnvironment.REDUCED_MOTION) ? 0L : motion.durationMs();
        if (slot != null) return source.state().motion(slot, target, duration, motion.easing().curve(), nowNanos);
        return source.state().motion(motionKey != null ? motionKey : reactiveMotionKey(name),
                target, duration, motion.easing(), nowNanos);
    }

    private static float signalFrom(UiNode source, UiProps props, ReactiveTerm term, long nowNanos) {
        return signalFrom(source, props, term.signal(), term.slot(), term.motionKey(), nowNanos);
    }

    public static float opacity(UiNode node) {
        if (node == null) return 1.0f;
        UiProps props = node.props();
        if ((props.features() & UiPropBits.OPACITY_REACTIVE) == 0L) return 1.0f;
        Object raw = props.get("opacityReactive");
        if (!(raw instanceof Map<?, ?>)) return 1.0f;
        OpacityPlan plan = opacityPlan(raw);
        ReactiveTerm[] terms = plan.terms();
        float value = plan.base();
        if (terms.length != 0) {
            UiNode source = stateSource(node);
            UiProps sourceProps = source.props();
            long nowNanos = System.nanoTime();
            for (int i = 0; i < terms.length; i++) {
                ReactiveTerm term = terms[i];
                value += term.coefficient() * signalFrom(source, sourceProps, term, nowNanos);
            }
        }
        return clamp01(value);
    }

    public static int color(UiNode node, String propName, int fallback) {
        if (node == null || propName == null || propName.isBlank()) return fallback;
        UiProps props = node.props();
        long reactiveBit;
        String reactiveName;
        switch (propName) {
            case "fill" -> { reactiveBit = UiPropBits.FILL_REACTIVE; reactiveName = "fillReactive"; }
            case "stroke" -> { reactiveBit = UiPropBits.STROKE_REACTIVE; reactiveName = "strokeReactive"; }
            case "color" -> { reactiveBit = UiPropBits.COLOR_REACTIVE; reactiveName = "colorReactive"; }
            case "tint" -> { reactiveBit = UiPropBits.TINT_REACTIVE; reactiveName = "tintReactive"; }
            case "textGlowColor" -> { reactiveBit = UiPropBits.GLOW_COLOR_REACTIVE; reactiveName = "textGlowColorReactive"; }
            case "rippleColor" -> { reactiveBit = UiPropBits.RIPPLE_COLOR_REACTIVE; reactiveName = "rippleColorReactive"; }
            case "shadowColor" -> { reactiveBit = UiPropBits.SHADOW_COLOR_REACTIVE; reactiveName = "shadowColorReactive"; }
            default -> { reactiveBit = 0L; reactiveName = null; }
        }
        if (reactiveBit != 0L && (props.features() & reactiveBit) == 0L) {
            return rawColor(props.get(propName), fallback);
        }
        Object reactive = props.get(reactiveName != null ? reactiveName : propName + "Reactive");
        if (!(reactive instanceof Map<?, ?> map)) {
            return rawColor(props.get(propName), fallback);
        }
        return colorFromReactive(node, props, propName, reactiveName, map, fallback);
    }

    /** Color resolution when the caller already read the plain property value. */
    public static int colorValue(UiNode node, String propName, Object rawValue, int fallback) {
        if (node == null || propName == null || propName.isBlank()) return fallback;
        UiProps props = node.props();
        long reactiveBit;
        String reactiveName;
        switch (propName) {
            case "fill" -> { reactiveBit = UiPropBits.FILL_REACTIVE; reactiveName = "fillReactive"; }
            case "stroke" -> { reactiveBit = UiPropBits.STROKE_REACTIVE; reactiveName = "strokeReactive"; }
            case "color" -> { reactiveBit = UiPropBits.COLOR_REACTIVE; reactiveName = "colorReactive"; }
            case "tint" -> { reactiveBit = UiPropBits.TINT_REACTIVE; reactiveName = "tintReactive"; }
            case "textGlowColor" -> { reactiveBit = UiPropBits.GLOW_COLOR_REACTIVE; reactiveName = "textGlowColorReactive"; }
            case "rippleColor" -> { reactiveBit = UiPropBits.RIPPLE_COLOR_REACTIVE; reactiveName = "rippleColorReactive"; }
            case "shadowColor" -> { reactiveBit = UiPropBits.SHADOW_COLOR_REACTIVE; reactiveName = "shadowColorReactive"; }
            default -> { reactiveBit = 0L; reactiveName = null; }
        }
        if (reactiveBit != 0L && (props.features() & reactiveBit) == 0L) {
            return rawColor(rawValue, fallback);
        }
        Object reactive = props.get(reactiveName != null ? reactiveName : propName + "Reactive");
        if (!(reactive instanceof Map<?, ?> map)) {
            return rawColor(rawValue, fallback);
        }
        return colorFromReactive(node, props, propName, reactiveName, map, fallback);
    }

    private record ColorPlan(Object baseRaw, boolean hasMix, Object mixRaw, float mixBase,
                             ReactiveTerm[] mixTerms, boolean hasAlpha, boolean hasAlphaBase,
                             Object alphaBaseRaw, ReactiveTerm[] alphaTerms) { }
    private static final int COLOR_PLAN_MASK = 4095;
    private static final Object[] COLOR_PLAN_SOURCES = new Object[COLOR_PLAN_MASK + 1];
    private static final String[] COLOR_PLAN_NAMES = new String[COLOR_PLAN_MASK + 1];
    private static final ColorPlan[] COLOR_PLAN_VALUES = new ColorPlan[COLOR_PLAN_MASK + 1];
    private static final ReactiveTerm[] NO_COLOR_TERMS = new ReactiveTerm[0];

    private static ReactiveTerm[] colorTerms(Object raw) {
        if (!(raw instanceof Map<?, ?> terms) || terms.isEmpty()) return NO_COLOR_TERMS;
        var collected = new java.util.ArrayList<ReactiveTerm>(terms.size());
        for (Map.Entry<?, ?> entry : terms.entrySet()) {
            collected.add(reactiveTerm(String.valueOf(entry.getKey()), number(entry.getValue(), 0.0f)));
        }
        return collected.toArray(ReactiveTerm[]::new);
    }

    private static ColorPlan colorPlan(Map<?, ?> map, String propName) {
        int slot = (System.identityHashCode(map) ^ propName.hashCode()) & COLOR_PLAN_MASK;
        if (COLOR_PLAN_SOURCES[slot] == map && propName.equals(COLOR_PLAN_NAMES[slot])) {
            return COLOR_PLAN_VALUES[slot];
        }
        Object mixRaw = map.get("mix");
        Object alphaTermsRaw = map.get("alphaTerms");
        ColorPlan plan = new ColorPlan(
                map.get("base"),
                mixRaw != null, mixRaw, number(map.get("mixBase"), 0.0f), colorTerms(map.get("mixTerms")),
                map.containsKey("alphaBase") || alphaTermsRaw instanceof Map<?, ?>,
                map.containsKey("alphaBase"), map.get("alphaBase"), colorTerms(alphaTermsRaw));
        COLOR_PLAN_SOURCES[slot] = map;
        COLOR_PLAN_NAMES[slot] = propName;
        COLOR_PLAN_VALUES[slot] = plan;
        return plan;
    }

    private static int colorFromReactive(UiNode node, UiProps props, String propName, String reactiveName,
                                         Map<?, ?> map, int fallback) {
        ColorPlan plan = colorPlan(map, propName);
        int propertyColor = rawColor(props.get(propName), fallback);
        int base = plan.baseRaw == null ? propertyColor : rawColor(plan.baseRaw, propertyColor);
        int mixed = base;
        UiNode source = null;
        UiProps sourceProps = null;
        long nowNanos = 0L;
        if (plan.hasMix) {
            ReactiveTerm[] terms = plan.mixTerms;
            if (terms.length != 0) {
                source = stateSource(node);
                sourceProps = source.props();
                nowNanos = System.nanoTime();
            }
            int mix = rawColor(plan.mixRaw, base);
            float amount = plan.mixBase;
            for (int i = 0; i < terms.length; i++) {
                ReactiveTerm term = terms[i];
                amount += term.coefficient() * signalFrom(source, sourceProps, term, nowNanos);
            }
            mixed = mixRgbPreserveAlpha(base, mix, clamp01(amount));
        }
        if (plan.hasAlpha) {
            float alpha = plan.alphaBaseRaw == null ? ((mixed >>> 24) & 0xFF) / 255.0f
                    : number(plan.alphaBaseRaw, ((mixed >>> 24) & 0xFF) / 255.0f);
            ReactiveTerm[] terms = plan.alphaTerms;
            if (terms.length != 0 && source == null) {
                source = stateSource(node);
                sourceProps = source.props();
                nowNanos = System.nanoTime();
            }
            for (int i = 0; i < terms.length; i++) {
                ReactiveTerm term = terms[i];
                alpha += term.coefficient() * signalFrom(source, sourceProps, term, nowNanos);
            }
            mixed = UiColor.withAlpha(mixed, clamp01(alpha));
        }
        return mixed;
    }

    public static int rawColor(Object value, int fallback) {
        if (value instanceof Number n) return n.intValue();
        if (value instanceof String s) {
            if (!s.isEmpty() && s.charAt(0) == '#') return UiColor.parse(s, fallback);
            int themed = UiThemeRegistry.current().color(s, Integer.MIN_VALUE);
            return themed != Integer.MIN_VALUE ? themed : UiColor.parse(s, fallback);
        }
        return fallback;
    }

    private static float stateValue(Object raw, String name) {
        if (!(raw instanceof Map<?, ?> map)) return 0.0f;
        int slot = (System.identityHashCode(map) ^ name.hashCode()) & REACTIVE_CACHE_MASK;
        if (STATE_CACHE_SOURCES[slot] == raw && name.equals(STATE_CACHE_NAMES[slot])) {
            return STATE_CACHE_VALUES[slot];
        }
        Object value = map.get(name);
        float resolved = value instanceof Boolean b ? (b ? 1.0f : 0.0f) : clamp01(number(value, 0.0f));
        STATE_CACHE_SOURCES[slot] = raw;
        STATE_CACHE_NAMES[slot] = name;
        STATE_CACHE_VALUES[slot] = resolved;
        return resolved;
    }

    private static final Motion HOVER_MOTION = new Motion(300L, UiEasing.EASE_OUT_CUBIC);
    private static final Motion DEFAULT_MOTION = new Motion(160L, UiEasing.EASE_OUT_CUBIC);
    private static final int MOTION_CACHE_MASK = 4095;
    private static final Object[] MOTION_CACHE_SOURCES = new Object[MOTION_CACHE_MASK + 1];
    private static final String[] MOTION_CACHE_NAMES = new String[MOTION_CACHE_MASK + 1];
    private static final Motion[] MOTION_CACHE_VALUES = new Motion[MOTION_CACHE_MASK + 1];

    private static Motion motion(Object raw, String name) {
        boolean hover = "hover".equals(name) || "hovered".equals(name);
        long duration = hover ? 300L : 160L;
        UiEasing easing = UiEasing.EASE_OUT_CUBIC;
        if (!(raw instanceof Map<?, ?> map)) return hover ? HOVER_MOTION : DEFAULT_MOTION;
        int slot = (System.identityHashCode(map) ^ name.hashCode()) & MOTION_CACHE_MASK;
        if (MOTION_CACHE_SOURCES[slot] == map && name.equals(MOTION_CACHE_NAMES[slot])) {
            return MOTION_CACHE_VALUES[slot];
        }
        Motion resolvedMotion;
        Object value = map.get(name);
        if (value instanceof Number n) {
            long resolved = Math.max(0L, n.longValue());
            resolvedMotion = resolved == duration ? (hover ? HOVER_MOTION : DEFAULT_MOTION)
                    : new Motion(resolved, easing);
        } else if (value instanceof Map<?, ?> spec) {
            duration = Math.max(0L, Math.round(number(spec.get("durationMs"), number(spec.get("duration"), duration))));
            Object easingRaw = spec.get("easing");
            if (easingRaw != null) easing = UiEasing.parse(String.valueOf(easingRaw));
            if (duration == 300L && easing == UiEasing.EASE_OUT_CUBIC) resolvedMotion = HOVER_MOTION;
            else if (duration == 160L && easing == UiEasing.EASE_OUT_CUBIC) resolvedMotion = DEFAULT_MOTION;
            else resolvedMotion = new Motion(duration, easing);
        } else {
            resolvedMotion = hover ? HOVER_MOTION : DEFAULT_MOTION;
        }
        MOTION_CACHE_SOURCES[slot] = map;
        MOTION_CACHE_NAMES[slot] = name;
        MOTION_CACHE_VALUES[slot] = resolvedMotion;
        return resolvedMotion;
    }

    private static int mixRgbPreserveAlpha(int base, int target, float amount) {
        int a = (base >>> 24) & 0xFF;
        int br = (base >>> 16) & 0xFF;
        int bg = (base >>> 8) & 0xFF;
        int bb = base & 0xFF;
        int tr = (target >>> 16) & 0xFF;
        int tg = (target >>> 8) & 0xFF;
        int tb = target & 0xFF;
        int r = Math.round(br + (tr - br) * amount);
        int g = Math.round(bg + (tg - bg) * amount);
        int b = Math.round(bb + (tb - bb) * amount);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static float number(Object value, float fallback) {
        if (value instanceof Number n) return n.floatValue();
        if (value instanceof String s) {
            try {
                return Float.parseFloat(s);
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private record Motion(long durationMs, UiEasing easing) {
    }
}
