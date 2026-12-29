/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiShapePaintAdmission;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.material.UiGradientStops;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Owner-side lowering for native variable-stop box and shape paint slots. */
public final class UiScriptGradients {
    private static final int MAX_STOPS = 256;
    private UiScriptGradients() { }

    /**
     * Decodes the detached gradient declaration. No GPU objects are created; stop
     * placement and interpolation use the native descriptor, not JS approximations.
     * Mixed fraction/length stops use the actual logical domain basis during resolution;
     * only non-repeating linear and radial domains admit this size-dependent form.
     * The owner must bind it separately for each retained property.
     * @throws IllegalArgumentException if fields, domain, stops or sampling policy are invalid
     */
    public static UiGradientDescriptor decode(Object declaration) {
        if (!(declaration instanceof Map<?, ?> map)) throw invalid("expected descriptor record");
        var kind = string(map, "kind");
        UiGradient.Domain domain = switch (kind) {
            case "linear" -> {
                exact(map, "kind", "angle", "offset", "spread", "interpolation", "stops");
                yield new UiGradient.Linear(number(map.get("angle")), number(map.get("offset")));
            }
            case "radial" -> {
                exact(map, "kind", "centerX", "centerY", "radiusX", "radiusY", "spread", "interpolation", "stops");
                yield new UiGradient.Radial(number(map.get("centerX")), number(map.get("centerY")),
                        number(map.get("radiusX")), number(map.get("radiusY")));
            }
            case "conic" -> {
                exact(map, "kind", "centerX", "centerY", "angle", "spread", "interpolation", "stops");
                yield new UiGradient.Conic(number(map.get("centerX")), number(map.get("centerY")), number(map.get("angle")));
            }
            default -> throw invalid("unknown domain");
        };
        var spread = switch (string(map, "spread")) {
            case "pad" -> UiGradientStops.Spread.PAD;
            case "repeat" -> UiGradientStops.Spread.REPEAT;
            default -> throw invalid("unknown spread");
        };
        var interpolation = switch (string(map, "interpolation")) {
            case "straight-srgb" -> UiGradientStops.Interpolation.STRAIGHT_SRGB;
            case "premultiplied-srgb" -> UiGradientStops.Interpolation.PREMULTIPLIED_SRGB;
            case "premultiplied-linear-srgb" -> UiGradientStops.Interpolation.PREMULTIPLIED_LINEAR_SRGB;
            default -> throw invalid("unknown interpolation");
        };
        if (!(map.get("stops") instanceof List<?> stops) || stops.isEmpty() || stops.size() > MAX_STOPS) {
            throw invalid("expected 1–256 stops");
        }
        var fractions = new float[stops.size()];
        var colors = new int[stops.size()];
        float[] lengths = null;
        for (int i = 0; i < fractions.length; i++) {
            if (!(stops.get(i) instanceof Map<?, ?> stop)) throw invalid("expected stop record");
            exact(stop, "color", "at");
            Object at = stop.get("at");
            if (at instanceof Map<?, ?> position) {
                if (domain instanceof UiGradient.Conic || spread != UiGradientStops.Spread.PAD) {
                    throw invalid("mixed stop positions require a non-repeating linear or radial gradient");
                }
                exact(position, "fraction", "px");
                fractions[i] = number(position.get("fraction"));
                if (lengths == null) lengths = new float[stops.size()];
                lengths[i] = number(position.get("px"));
            } else {
                fractions[i] = at == null ? Float.NaN : number(at);
            }
            String color = string(stop, "color");
            if (color.length() != 9 || color.charAt(0) != '#') throw invalid("expected canonical #AARRGGBB");
            for (int j = 1; j < 9; j++) {
                char c = color.charAt(j);
                if (!(c >= '0' && c <= '9') && !(c >= 'A' && c <= 'F')) throw invalid("expected canonical #AARRGGBB");
            }
            colors[i] = (int) Long.parseLong(color.substring(1), 16);
        }
        return new UiGradientDescriptor(domain, fractions, lengths, colors, spread, interpolation);
    }

    /**
     * Binds a synchronous script component to this document owner's admitted root slots.
     * Permissions are captured by the host, never decoded from authored props. The owner
     * remains responsible for retiring this component when its generation changes.
     * @return component producing a projected candidate, without mounting it
     */
    public static UiComponent<UiScriptRenderContext> bind(UiScriptComponent presentation,
            boolean background, boolean border) {
        Objects.requireNonNull(presentation, "script presentation");
        return context -> project(presentation.render(context), background, border);
    }

    /**
     * Projects only the admitted root's background and/or inside-border paint slots.
     * Shape paint requires the keyed surface tree route. This is a separate opt-in box
     * root route: do not feed a native shell into the detached
     * packet bank or surface tree projector. The owner must validate the candidate's
     * current generation, resolved style and render bounds before publication. A failure
     * returns no candidate and leaves the original and mounted tree untouched.
     * @param root original detached candidate
     * @param background owner permission for background paint
     * @param border owner permission for inside-border paint
     * @return the original root if no declaration, otherwise a native shell
     * @throws IllegalArgumentException if the declaration is invalid, unadmitted or conflicting
     */
    public static UiNodeSpec project(UiNodeSpec root, boolean background, boolean border) {
        UiScriptSurfaceTree.requireRootOnly(root, Set.of("gradientPaint"));
        return projectNode(root, background, border, false, false);
    }

    /** Local slot lowering for the tree projector, after its detached/authority checks.
     * Receives the original detached node, never an intermediate native shell. */
    static UiNodeSpec projectNode(UiNodeSpec root, boolean background, boolean border,
                                  boolean fill, boolean stroke) {
        if (!root.metadata().containsKey("gradientPaint")) return root;
        boolean shape = root.type() == UiNodeType.SHAPE;
        if (!shape) {
            switch (root.type()) {
                case PANEL, ROW, COLUMN, STACK -> { }
                default -> throw invalid("unsupported paint node");
            }
        }
        if (root.props().bool("materialRippleSurface", false)) throw invalid("conflicting paint route");
        var allowed = shape ? Set.of("fill", "stroke") : Set.of("background", "border");
        if (!(root.metadata().get("gradientPaint") instanceof Map<?, ?> slots) || slots.isEmpty()
                || slots.keySet().stream().anyMatch(key -> !(key instanceof String) || !allowed.contains(key))) {
            throw invalid("invalid gradient paint slots for node kind");
        }
        if ((slots.containsKey("background") && !background) || (slots.containsKey("border") && !border)
                || (slots.containsKey("fill") && !fill) || (slots.containsKey("stroke") && !stroke)) {
            throw invalid("paint slot not admitted");
        }
        // Decode all requested values before returning any native shell.
        var props = new HashMap<>(root.props().values());
        if (slots.containsKey("background")) props.put("backgroundPaint", decode(slots.get("background")).bind());
        if (slots.containsKey("border")) props.put("borderPaint", decode(slots.get("border")).bind());
        if (shape) {
            for (String slot : allowed) {
                if (!slots.containsKey(slot)) continue;
                if (props.get(slot) != null) throw invalid("conflicting shape " + slot + " property");
                props.put(slot, decode(slots.get(slot)).bind());
            }
        }
        var snapshotProps = new UiProps(props);
        if (shape) UiShapePaintAdmission.require(snapshotProps);
        return new UiNodeSpec(root.key(), root.type(), snapshotProps, root.style(), root.styleClass(),
                root.inlineStyle(), root.events(), root.metadata(), root.children());
    }

    private static void exact(Map<?, ?> map, String... keys) {
        if (!map.keySet().equals(Set.of(keys))) throw invalid("unexpected or missing fields");
    }

    private static String string(Map<?, ?> map, String key) {
        if (!(map.get(key) instanceof String value)) throw invalid("expected string " + key);
        return value;
    }

    /** Converts a primitive packet number to binary32 without accepting overflow or
     * silently dropping a nonzero coordinate below the representable range. */
    private static float number(Object raw) {
        // Packet numeric tags use primitive boxed values; do not coerce strings, bigints or booleans.
        if (!(raw instanceof Integer || raw instanceof Long || raw instanceof Float || raw instanceof Double)) {
            throw invalid("expected native numeric value");
        }
        float value = ((Number) raw).floatValue();
        if (!Float.isFinite(value) || (value == 0f && ((Number) raw).doubleValue() != 0d)) {
            throw invalid("unrepresentable native float");
        }
        return value == 0f ? 0f : value;
    }

    private static IllegalArgumentException invalid(String reason) {
        return new IllegalArgumentException("Script gradient: " + reason);
    }
}
