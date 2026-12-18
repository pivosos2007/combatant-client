/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderer;
import combatant.client.render.engine.ui.effect.UiCoverageField;
import combatant.client.render.engine.ui.effect.UiCoverageProgram;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.effect.UiEffectScope;
import combatant.client.render.engine.ui.effect.UiSurfaceResponse;
import combatant.client.render.engine.ui.effect.UiSurfaceRole;
import combatant.client.runtime.OwnerScope;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Compiles detached source-response policy values into the existing retained effect resolver.
 * No destination sampling, isolated surface, GPU resource or mutable script state is created. */
public final class UiScriptSourceEffects {
    private static final int MAX_STEPS = 64;
    private static final int MAX_POLICIES = 256;

    private UiScriptSourceEffects() { }

    /** Source operations independently admitted by the document owner. */
    public enum Operation { MIX, OPACITY, SATURATION, BRIGHTNESS, CONTRAST, INVERT, DUOTONE, SOLARIZE, MASK }

    /**
     * Owner-selected capability for one semantic policy key. Neither role/operation authority,
     * coordinate mapping nor inheritance can be supplied by a script value.
     * @param roles allowed source draw roles; BACKDROP is not supported on this route
     * @param operations allowed per-fragment operations, including identity operations
     * @param space mapping from authored field coordinates to the native root's render bounds
     * @param inheritance native lexical inheritance (ISOLATE is not framebuffer isolation)
     * @throws IllegalArgumentException if roles are empty or include BACKDROP
     */
    public record Grant(Set<UiSurfaceRole> roles, Set<Operation> operations,
                        UiEffectScope.CoordinateSpace space, UiEffectScope.Inheritance inheritance) {
        public Grant {
            roles = Set.copyOf(roles);
            operations = Set.copyOf(operations);
            Objects.requireNonNull(space, "coordinate space");
            Objects.requireNonNull(inheritance, "inheritance");
            if (roles.isEmpty() || roles.contains(UiSurfaceRole.BACKDROP)) throw invalid("invalid granted roles");
        }
    }

    /**
     * Prepares one complete owner-selected policy map from immutable detached script values.
     * The owner extracts values and keys from its admitted publication candidate, checks the
     * current generation, and installs the returned resolver only with successful reconciliation.
     * Unused grants are allowed for conditional policies; definitions without a grant fail.
     * Existing native policies share the same resolver and cannot be replaced by script values.
     * Each returned policy uses the existing native root-space binding, not a JS evaluator.
     * No policy is installed or acknowledged by this method. A failure leaves the existing
     * resolver and mounted tree untouched. The owner must also admit actual draw families and
     * aggregate renderer capacity, and retire the resolver on generation change.
     *
     * @param owner active document owner, whose lifetime gates the resulting resolver
     * @param nativePolicies existing owner-defined native policies; keys must not collide with definitions
     * @param definitions detached source scopes keyed by semantic policy key
     * @param grants exact owner-authorized policy capabilities for this generation
     * @return existing semantic effect resolver, or null when both policy maps are empty
     * @throws IllegalArgumentException for malformed definitions, invalid keys or missing grants
     * @throws IllegalStateException if owner authority is inactive or called off the owner thread
     * @throws NullPointerException if a required input, policy map key or policy map value is null
     */
    public static UiRenderer.EffectResolver prepare(OwnerScope owner,
            Map<String, UiRenderer.EffectResolver> nativePolicies, Map<String, ?> definitions,
            Map<String, Grant> grants) {
        Objects.requireNonNull(owner, "document owner").requireOpen();
        if (!owner.isActive()) throw new IllegalStateException("Inactive source effect owner");
        Objects.requireNonNull(nativePolicies, "native effect policies");
        Objects.requireNonNull(definitions, "source effect definitions");
        Objects.requireNonNull(grants, "source effect grants");
        if (nativePolicies.size() > MAX_POLICIES || definitions.size() > MAX_POLICIES - nativePolicies.size()
                || grants.size() > MAX_POLICIES) throw invalid("too many policies");
        var values = Map.copyOf(definitions);
        var allowed = Map.copyOf(grants);
        var policies = new HashMap<>(Map.copyOf(nativePolicies));
        for (var entry : values.entrySet()) {
            if (policies.containsKey(entry.getKey())) throw invalid("native policy collision " + entry.getKey());
            Grant grant = allowed.get(entry.getKey());
            if (grant == null) throw invalid("unadmitted policy " + entry.getKey());
            var scope = record(entry.getValue(), "roles", "field");
            var declaration = decode(scope, grant);
            // Unit coverage is already target-independent. Do not rebase it or require
            // nonempty root bounds merely because the owner selected normalized space.
            var space = scope.get("field") == null ? UiEffectScope.CoordinateSpace.TARGET : grant.space();
            var binding = declaration.bind(space);
            policies.put(entry.getKey(), (node, bounds) -> binding.resolve(bounds.x(), bounds.y(), bounds.width(), bounds.height()));
        }
        if (!owner.isActive()) throw new IllegalStateException("Source effect owner changed during preparation");
        return UiScriptSurfaceEffects.resolver(owner, policies);
    }

    /**
     * Decodes a single policy against the owner grant, preserving response order and one shared
     * coverage program across all roles. Native response constructors remain authoritative.
     * Empty role chains are retained as explicit NONE for native OVERRIDE semantics.
     * @param value detached scope record with exact roles and field fields
     * @param grant immutable owner authority
     * @return native declaration in authored coordinates, before binding to render bounds
     * @throws IllegalArgumentException for malformed data, unsupported values or unadmitted operations
     */
    public static UiEffectScope.Declaration decode(Object value, Grant grant) {
        Objects.requireNonNull(grant, "source effect grant");
        var scope = record(value, "roles", "field");
        if (!(scope.get("roles") instanceof Map<?, ?> roles) || roles.isEmpty() || roles.size() > 4) {
            throw invalid("expected source roles");
        }
        var field = field(scope.get("field"));
        var chains = new EnumMap<UiSurfaceRole, UiEffectChain>(UiSurfaceRole.class);
        int remaining = MAX_STEPS;
        for (var entry : roles.entrySet()) {
            var role = role(entry.getKey());
            if (!grant.roles().contains(role)) throw invalid("unadmitted role " + role);
            if (!(entry.getValue() instanceof List<?> steps) || steps.size() > remaining) {
                throw invalid("expected bounded response list");
            }
            remaining -= steps.size();
            var decoded = new ArrayList<UiEffectChain.Step>(steps.size());
            for (Object step : steps) decoded.add(new UiEffectChain.Step(field, response(step, grant.operations())));
            chains.put(role, UiEffectChain.of(decoded));
        }
        return new UiEffectScope.Declaration(UiEffectScope.of(chains), grant.inheritance());
    }

    /** Maps only source draw roles; a framebuffer backdrop is never implied by a response. */
    private static UiSurfaceRole role(Object value) {
        if (!(value instanceof String text)) throw invalid("invalid role");
        return switch (text) {
            case "BACKGROUND" -> UiSurfaceRole.BACKGROUND;
            case "CONTENT" -> UiSurfaceRole.CONTENT;
            case "BORDER" -> UiSurfaceRole.BORDER;
            case "DECORATION" -> UiSurfaceRole.DECORATION;
            default -> throw invalid("unsupported role " + text);
        };
    }

    /** Uses one native scalar program for every admitted response, including explicit masks. */
    private static UiCoverageProgram field(Object value) {
        if (value == null) return UiCoverageProgram.FULL;
        var m = record(value, "x0", "y0", "x1", "y1", "from", "to", "curve");
        var curve = switch (string(m.get("curve"))) {
            case "LINEAR" -> UiCoverageField.Curve.LINEAR;
            case "SMOOTH" -> UiCoverageField.Curve.SMOOTH;
            default -> throw invalid("unsupported field curve");
        };
        return UiCoverageProgram.of(UiCoverageField.linear(number(m.get("x0")), number(m.get("y0")),
                number(m.get("x1")), number(m.get("y1")), fraction(m.get("from")), fraction(m.get("to")), curve));
    }

    /** Dispatches the detached wire discriminator once at owner preparation, never during drawing. */
    private static UiSurfaceResponse response(Object value, Set<Operation> allowed) {
        if (!(value instanceof Map<?, ?> raw)) throw invalid("expected response record");
        Operation operation = switch (string(raw.get("kind"))) {
            case "mix" -> Operation.MIX;
            case "opacity" -> Operation.OPACITY;
            case "saturation" -> Operation.SATURATION;
            case "brightness" -> Operation.BRIGHTNESS;
            case "contrast" -> Operation.CONTRAST;
            case "invert" -> Operation.INVERT;
            case "duotone" -> Operation.DUOTONE;
            case "solarize" -> Operation.SOLARIZE;
            case "mask" -> Operation.MASK;
            default -> throw invalid("unsupported response");
        };
        if (!allowed.contains(operation)) throw invalid("unadmitted response " + operation);
        return switch (operation) {
            case MIX -> { var m = record(raw, "kind", "rgb", "strength");
                yield new UiSurfaceResponse.ColorMix(rgb(m.get("rgb")), fraction(m.get("strength"))); }
            case OPACITY -> { var m = record(raw, "kind", "multiplier");
                yield new UiSurfaceResponse.Opacity(fraction(m.get("multiplier"))); }
            case SATURATION -> { var m = record(raw, "kind", "factor");
                yield new UiSurfaceResponse.Saturation(factor(m.get("factor"))); }
            case BRIGHTNESS -> { var m = record(raw, "kind", "factor");
                yield new UiSurfaceResponse.Brightness(factor(m.get("factor"))); }
            case CONTRAST -> { var m = record(raw, "kind", "factor");
                yield new UiSurfaceResponse.Contrast(factor(m.get("factor"))); }
            case INVERT -> { var m = record(raw, "kind", "strength");
                yield new UiSurfaceResponse.SourceInvert(fraction(m.get("strength"))); }
            case DUOTONE -> { var m = record(raw, "kind", "shadowRgb", "highlightRgb", "strength");
                yield new UiSurfaceResponse.Duotone(rgb(m.get("shadowRgb")), rgb(m.get("highlightRgb")), fraction(m.get("strength"))); }
            case SOLARIZE -> { var m = record(raw, "kind", "threshold", "softness", "strength");
                yield new UiSurfaceResponse.Solarize(fraction(m.get("threshold")), fraction(m.get("softness")), fraction(m.get("strength"))); }
            case MASK -> { var m = record(raw, "kind", "inverted");
                if (!(m.get("inverted") instanceof Boolean inverted)) throw invalid("expected mask boolean");
                yield new UiSurfaceResponse.Mask(inverted); }
        };
    }

    private static Map<?, ?> record(Object value, String... names) {
        if (!(value instanceof Map<?, ?> map) || !map.keySet().equals(Set.of(names))) throw invalid("unexpected fields");
        return map;
    }

    private static String string(Object value) {
        if (!(value instanceof String text)) throw invalid("expected string");
        return text;
    }

    /** Accepts only numeric packet values; no string coercion, unsafe integer or nonfinite value. */
    private static double numeric(Object value) {
        if (!(value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long
                || value instanceof Float || value instanceof Double)) throw invalid("expected number");
        if (value instanceof Long n && (n < -9007199254740991L || n > 9007199254740991L)) throw invalid("unsafe integer");
        double original = ((Number) value).doubleValue();
        if (!Double.isFinite(original)) throw invalid("nonfinite number");
        return original;
    }

    /** Range is checked before rounding; nonzero underflow and overflow are refused. */
    private static float scalar(Object value, double min, double max) {
        double original = numeric(value);
        float rounded = (float) original;
        if (original < min || original > max || !Float.isFinite(rounded) || (rounded == 0f && original != 0d)) {
            throw invalid("number outside native range");
        }
        return rounded == 0f ? 0f : rounded;
    }

    private static float number(Object value) { return scalar(value, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY); }
    private static float fraction(Object value) { return scalar(value, 0, 1); }
    private static float factor(Object value) { return scalar(value, 0, 2); }

    /** Packed display RGB without alpha, not a native texture or material handle. */
    private static int rgb(Object value) {
        double n = numeric(value);
        if (n < 0 || n > 0xffffff || n != Math.rint(n)) throw invalid("expected packed RGB");
        return (int) n;
    }

    private static IllegalArgumentException invalid(String reason) {
        return new IllegalArgumentException("Invalid source effect: " + reason);
    }
}
