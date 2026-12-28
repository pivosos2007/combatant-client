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
    private static final long DEFAULT_DURATION_MS = 160L;
    private static final long HOVER_DURATION_MS = 300L;
    private static final UiEasing DEFAULT_EASING = UiEasing.EASE_OUT_CUBIC;
    private static final int MOTION_KEY_SLOTS = 64;
    private static final MotionKey[] MOTION_KEYS = new MotionKey[MOTION_KEY_SLOTS];

    private UiReactiveVisual() {
    }

    public static UiNode stateSource(UiNode node) {
        if (node == null) return null;
        String source = node.props().string("stateSource", "self");
        if ("parent".equalsIgnoreCase(source) && node.parent() != null) return node.parent();
        return node;
    }

    public static float signal(UiNode node, String name) {
        return signal(node, name, System.nanoTime());
    }

    /** Resolved target of a native interaction/custom state signal, before easing. */
    public static float target(UiNode node, String name) {
        if (node == null || name == null || name.isBlank()) return 0.0f;
        UiNode source = stateSource(node);
        if (source == null) return 0.0f;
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
        UiProps props = source.props();
        float target = target(node, name);
        Object motionSpec = motionSpec(props.get("stateMotions"), name);
        boolean hoverSignal = "hover".equals(name) || "hovered".equals(name);
        long fallbackDuration = hoverSignal ? HOVER_DURATION_MS : DEFAULT_DURATION_MS;
        long durationMs = motionDurationMs(motionSpec, fallbackDuration);
        UiEasing easing = motionEasing(motionSpec, DEFAULT_EASING);
        // The source owns the shared signal and its inherited motion policy.
        long duration = source.environment(UiEnvironment.REDUCED_MOTION) ? 0L : durationMs;
        UiMotionSlot slot = UiMotionSlot.forReactiveName(name);
        if (slot != null) return source.state().motion(slot, target, duration, easing.curve(), nowNanos);
        return source.state().motion(reactiveMotionName(name), target, duration, easing, nowNanos);
    }

    /**
     * Retained node scalar composed from optional `{propName}Reactive` descriptors:
     * { base: number, terms: { signal: coefficient } }, clamped to 0..1. Absent
     * descriptors read the authored float prop.
     */
    public static float number(UiNode node, String propName, float fallback) {
        if (node == null || propName == null || propName.isBlank()) return clamp01(fallback);
        Object reactive = node.props().get(propName + "Reactive");
        if (!(reactive instanceof Map<?, ?> map)) {
            return clamp01(node.props().number(propName, fallback));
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
    public static float opacity(UiNode node) {
        if (node == null) return 1.0f;
        Object raw = node.props().get("opacityReactive");
        if (!(raw instanceof Map<?, ?> map)) return 1.0f;
        float value = number(map.get("base"), 0.0f);
        Object termsRaw = map.get("terms");
        if (termsRaw instanceof Map<?, ?> terms) {
            for (Map.Entry<?, ?> entry : terms.entrySet()) {
                String signal = String.valueOf(entry.getKey());
                value += number(entry.getValue(), 0.0f) * signal(node, signal);
            }
        }
        return clamp01(value);
    }

    public static int color(UiNode node, String propName, int fallback) {
        if (node == null || propName == null || propName.isBlank()) return fallback;
        UiProps props = node.props();
        Object rawProp = props.get(propName);
        Object reactive = props.get(reactiveKey(propName));
        if (!(reactive instanceof Map<?, ?> map)) {
            return rawColor(rawProp, fallback);
        }

        int base = rawColor(map.get("base"), rawColor(rawProp, fallback));
        int mixed = base;
        Object mixRaw = map.get("mix");
        if (mixRaw != null) {
            float amount = number(map.get("mixBase"), 0.0f);
            Object termsRaw = map.get("mixTerms");
            if (termsRaw instanceof Map<?, ?> terms && !terms.isEmpty()) {
                for (Map.Entry<?, ?> entry : terms.entrySet()) {
                    Object key = entry.getKey();
                    String signal = key instanceof String s ? s : String.valueOf(key);
                    amount += number(entry.getValue(), 0.0f) * signal(node, signal);
                }
            }
            float clampedAmount = clamp01(amount);
            if (clampedAmount > 0.0f) {
                int mix = rawColor(mixRaw, base);
                mixed = mixRgbPreserveAlpha(base, mix, clampedAmount);
            }
        }

        boolean hasAlpha = map.containsKey("alphaBase") || map.get("alphaTerms") instanceof Map<?, ?>;
        if (hasAlpha) {
            float alpha = number(map.get("alphaBase"), ((mixed >>> 24) & 0xFF) / 255.0f);
            Object alphaTermsRaw = map.get("alphaTerms");
            if (alphaTermsRaw instanceof Map<?, ?> terms && !terms.isEmpty()) {
                for (Map.Entry<?, ?> entry : terms.entrySet()) {
                    Object key = entry.getKey();
                    String signal = key instanceof String s ? s : String.valueOf(key);
                    alpha += number(entry.getValue(), 0.0f) * signal(node, signal);
                }
            }
            mixed = UiColor.withAlpha(mixed, clamp01(alpha));
        }
        return mixed;
    }

    public static int rawColor(Object value, int fallback) {
        if (value instanceof Number n) return n.intValue();
        if (value instanceof String s) {
            int themed = UiThemeRegistry.current().color(s, Integer.MIN_VALUE);
            return themed != Integer.MIN_VALUE ? themed : UiColor.parse(s, fallback);
        }
        return fallback;
    }

    private static float stateValue(Object raw, String name) {
        if (!(raw instanceof Map<?, ?> map)) return 0.0f;
        Object value = map.get(name);
        if (value instanceof Boolean b) return b ? 1.0f : 0.0f;
        return clamp01(number(value, 0.0f));
    }

    private static Object motionSpec(Object raw, String name) {
        return raw instanceof Map<?, ?> map ? map.get(name) : null;
    }

    private static long motionDurationMs(Object value, long fallbackDuration) {
        if (value instanceof Number n) {
            return Math.max(0L, n.longValue());
        }
        if (value instanceof Map<?, ?> spec) {
            return Math.max(0L, Math.round(number(spec.get("durationMs"),
                    number(spec.get("duration"), fallbackDuration))));
        }
        return fallbackDuration;
    }

    private static UiEasing motionEasing(Object value, UiEasing fallbackEasing) {
        if (value instanceof Map<?, ?> spec) {
            Object easingRaw = spec.get("easing");
            if (easingRaw != null) {
                return UiEasing.parse(easingRaw instanceof String s ? s : String.valueOf(easingRaw));
            }
        }
        return fallbackEasing;
    }

    private static String reactiveKey(String propName) {
        return switch (propName) {
            case "color" -> "colorReactive";
            case "tint" -> "tintReactive";
            case "fill" -> "fillReactive";
            case "stroke" -> "strokeReactive";
            case "rippleColor" -> "rippleColorReactive";
            case "shadowColor" -> "shadowColorReactive";
            case "textGlowColor" -> "textGlowColorReactive";
            case "backgroundColor" -> "backgroundColorReactive";
            case "borderColor" -> "borderColorReactive";
            case "textColor" -> "textColorReactive";
            case "iconColor" -> "iconColorReactive";
            case "gradientStartColor" -> "gradientStartColorReactive";
            case "gradientEndColor" -> "gradientEndColorReactive";
            default -> propName + "Reactive";
        };
    }

    private static String reactiveMotionName(String name) {
        return switch (name) {
            case "selected" -> "reactive:selected";
            case "checked" -> "reactive:checked";
            case "active" -> "reactive:active";
            case "disabled" -> "reactive:disabled";
            case "expanded" -> "reactive:expanded";
            case "open" -> "reactive:open";
            default -> cachedReactiveMotionName(name);
        };
    }

    private static String cachedReactiveMotionName(String name) {
        int hash = name.hashCode();
        int slot = (hash ^ (hash >>> 16)) & (MOTION_KEY_SLOTS - 1);
        MotionKey cached = MOTION_KEYS[slot];
        if (cached != null && (cached.name == name || cached.name.equals(name))) return cached.reactive;
        String reactive = "reactive:" + name;
        MOTION_KEYS[slot] = new MotionKey(name, reactive);
        return reactive;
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

    private record MotionKey(String name, String reactive) {
    }
}
