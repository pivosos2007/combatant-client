/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.draw.UiBlurSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.material.UiGradientStops;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Explicit owner-side projection into the existing current-target native box blur route. */
public final class UiScriptBackdropBlur {
    private static final Set<String> FIELDS = Set.of("radius", "brightness", "opacity", "mask");
    private static final Set<String> MASK_FIELDS = Set.of("from", "to", "angle");

    private UiScriptBackdropBlur() { }

    /**
     * Opts a synchronous presentation root into native backdrop blur. The caller owns
     * the presentation lane and its lifetime; no asynchronous result is acknowledged here.
     * @param presentation synchronous detached script component
     * @return component producing a publication candidate on that lane
     */
    public static UiComponent<UiScriptRenderContext> bind(UiScriptComponent presentation) {
        Objects.requireNonNull(presentation, "script presentation");
        return context -> project(presentation.render(context));
    }

    /**
     * Resolves one detached root after the document owner has admitted current-target
     * backdrop capture and verified the candidate generation. Call before reconcile/ACK;
     * an invalid declaration throws before any mounted state is changed. No scene handle
     * or GPU work crosses the script boundary. An absent declaration leaves the root unchanged.
     * Any other surface declaration or native slot anywhere in the detached tree is
     * rejected; use the keyed surface tree route for nested surfaces.
     * Native style/geometry and recording admission remain authoritative (including glass conflicts).
     *
     * @param root detached script candidate
     * @return native candidate shell with independent filter and optional mask slots, or the unchanged root
     * @throws IllegalArgumentException for malformed data, incompatible roots or conflicting slots
     */
    public static UiNodeSpec project(UiNodeSpec root) {
        UiScriptSurfaceTree.requireRootOnly(root, Set.of("backdropBlur"));
        return projectNode(root);
    }

    /** Local lowering after the complete candidate has entered the appropriate owner route. */
    static UiNodeSpec projectNode(UiNodeSpec root) {
        if (!root.metadata().containsKey("backdropBlur")) return root;
        switch (root.type()) {
            case PANEL, ROW, COLUMN, STACK -> { }
            default -> throw new IllegalArgumentException("Unsupported backdrop blur root: " + root.type());
        }
        if (root.props().bool("materialRippleSurface", false) || root.inlineStyle().apply(root.style()).liquidGlass()) {
            throw new IllegalArgumentException("Conflicting backdrop blur route");
        }
        var fields = record(root.metadata().get("backdropBlur"), FIELDS);
        var spec = new UiBlurSpec(number(fields.get("radius"), 0, Float.POSITIVE_INFINITY),
                number(fields.get("brightness"), 0, Float.POSITIVE_INFINITY), number(fields.get("opacity"), 0, 1));
        UiGradientDescriptor.Binding mask = null;
        if (fields.get("mask") != null) {
            var m = record(fields.get("mask"), MASK_FIELDS);
            int from = Math.round(number(m.get("from"), 0, 1) * 255f) << 24;
            int to = Math.round(number(m.get("to"), 0, 1) * 255f) << 24;
            float angle = number(m.get("angle"), Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY);
            mask = new UiGradientDescriptor(new UiGradient.Linear(angle, 0), new float[]{0, 1}, null,
                    new int[]{from, to}, UiGradientStops.Spread.PAD,
                    UiGradientStops.Interpolation.PREMULTIPLIED_LINEAR_SRGB).bind();
        }
        var props = new HashMap<>(root.props().values());
        props.put("backdropBlur", spec);
        if (mask != null) props.put("blurMask", mask);
        return new UiNodeSpec(root.key(), root.type(), new UiProps(props), root.style(), root.styleClass(),
                root.inlineStyle(), root.events(), root.metadata(), root.children());
    }

    private static Map<?, ?> record(Object value, Set<String> fields) {
        if (!(value instanceof Map<?, ?> map) || !map.keySet().equals(fields)) {
            throw new IllegalArgumentException("Invalid backdrop blur fields");
        }
        return map;
    }

    private static float number(Object value, float min, float max) {
        if (!(value instanceof Integer || value instanceof Long || value instanceof Float || value instanceof Double
                || value instanceof Byte || value instanceof Short)) {
            throw new IllegalArgumentException("Backdrop blur requires numeric values");
        }
        if (value instanceof Long n && (n < -9007199254740991L || n > 9007199254740991L)) {
            throw new IllegalArgumentException("Backdrop blur requires a script number, not an unsafe integer");
        }
        double original = ((Number) value).doubleValue();
        float rounded = (float) original;
        if (!Float.isFinite(rounded) || original < min || original > max || (rounded == 0f && original != 0d)) {
            throw new IllegalArgumentException("Backdrop blur value outside native range");
        }
        return rounded == 0f ? 0f : rounded;
    }
}
