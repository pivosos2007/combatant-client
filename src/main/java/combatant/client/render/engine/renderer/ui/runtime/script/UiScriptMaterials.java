/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRetainedMaterial;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiMaterialSpec;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Resolves detached authoring values through a current, host-admitted material definition.
 * Resource selection and input capabilities remain native; no shader, texture or scene
 * binding is accepted from the script. Resolve at publication, not during draw packing. */
public final class UiScriptMaterials {
    private UiScriptMaterials() { }

    /**
     * Composes one owner-selected material with the root background of a synchronous
     * script presentation. The owner supplies the exact definition and document registry;
     * the script receives only detached metadata in {@code ctx.props.material} and
     * returns sparse values in root metadata {@code overrides}. Paint, including the
     * background color, remains part of the node's ordinary authored style.
     *
     * <p>Define once per owner generation. Replacing the definition requires a new
     * admission and component. This component must run on the owner's synchronous
     * script lane. It cannot consume a deferred publication or acknowledge a worker
     * result; those paths must project the candidate before their own commit.
     * Omission removes the material; an explicit empty record selects defaults.
     * Other surface declarations and descendant declarations are rejected.</p>
     *
     * @param presentation synchronous detached script component
     * @param registry exact document asset registry used during recording
     * @param admission exact owner-local material admission
     * @param <T> native content material value type
     * @return component producing a native candidate root, not a detached V8 snapshot
     * @throws NullPointerException if a required argument is null
     * @throws IllegalArgumentException if the owner admission is stale or metadata is invalid;
     *         candidate-specific failures occur when the component is rendered
     */
    public static <T extends UiMaterialSpec.Content> UiComponent<UiScriptRenderContext> bindBackground(
            UiScriptComponent presentation, UiAssetRegistry registry, UiMaterialContract.Admission<T> admission) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(registry, "document registry");
        Objects.requireNonNull(admission, "owner admission");
        var metadata = UiScriptMaterialMetadata.describe(admission);
        var reserved = Set.of("material");
        return context -> {
            admission.requireCurrent();
            var props = UiScriptPresentation.authoredProps(context, reserved, "material background");
            props.put("material", metadata);
            var root = UiScriptPresentation.render(presentation, context, props);
            UiScriptSurfaceTree.requireRootOnly(root, Set.of("overrides"));
            // Omitting the modifier removes the previous retained material; an
            // explicit empty record selects defaults and an explicit null is invalid.
            admission.requireCurrent();
            return root.metadata().containsKey("overrides")
                    ? projectBackgroundNode(registry, admission, root, root.metadata().get("overrides")) : root;
        };
    }

    /**
     * Projects a detached candidate into the existing native background-material slot.
     * Use on the publication thread after verifying the candidate's owner and generation,
     * before publishing or acknowledging it. The supplied admission must be the one that
     * authorized the metadata given to the script, not a lookup by an authored material ID.
     *
     * <p>The original spec and retained tree are not modified. The returned shell is
     * deliberately native (not a detached snapshot); child snapshots and unrelated node
     * fields are preserved. No texture lease is acquired and no GPU work is performed.</p>
     *
     * @param registry exact document registry for the retained binding
     * @param admission current owner admission used to produce the editor metadata
     * @param root detached candidate root
     * @param declaration sparse detached override record, including an explicit empty record
     * @param <T> native content material value type
     * @return new root carrying an admitted {@link UiRetainedMaterial}
     * @throws IllegalArgumentException if the candidate is not detached, a native slot is
     *         authored directly, overrides are invalid, or the material is not admitted
     * @throws NullPointerException if registry, admission or root is null
     */
    public static <T extends UiMaterialSpec.Content> UiNodeSpec projectBackground(UiAssetRegistry registry,
            UiMaterialContract.Admission<T> admission, UiNodeSpec root, Object declaration) {
        UiScriptSurfaceTree.requireRootOnly(root, Set.of("overrides"));
        return projectBackgroundNode(registry, admission, root, declaration);
    }

    /** Local material lowering for an already admitted detached node. */
    static <T extends UiMaterialSpec.Content> UiNodeSpec projectBackgroundNode(UiAssetRegistry registry,
            UiMaterialContract.Admission<T> admission, UiNodeSpec root, Object declaration) {
        return projectBackgroundNode(registry, admission, root, declaration, null);
    }

    /** Local lowering using the resource authority captured before deferred dispatch. */
    static <T extends UiMaterialSpec.Content> UiNodeSpec projectBackgroundNode(UiAssetRegistry registry,
            UiMaterialContract.Admission<T> admission, UiNodeSpec root, Object declaration,
            UiRetainedMaterial.ResourceGrants resourceGrants) {
        Objects.requireNonNull(registry, "document registry");
        Objects.requireNonNull(admission, "owner admission");
        switch (root.type()) {
            case PANEL, ROW, COLUMN, STACK -> { }
            default -> throw new IllegalArgumentException("Unsupported material background root: " + root.type());
        }
        if (root.props().bool("materialRippleSurface", false)) {
            throw new IllegalArgumentException("Conflicting material background route");
        }
        var instance = instantiate(admission, declaration);
        var binding = new UiRetainedMaterial<>(registry, admission, instance, resourceGrants);
        var props = new HashMap<>(root.props().values());
        props.put("backgroundMaterial", binding);
        return new UiNodeSpec(root.key(), root.type(), new UiProps(props), root.style(), root.styleClass(),
                root.inlineStyle(), root.events(), root.metadata(), root.children());
    }

    /** Decodes detached overrides under the owner-local native admission. */
    public static <T> UiMaterialContract.Instance<T> instantiate(UiMaterialContract.Admission<T> admission,
            Object declaration) {
        var definition = Objects.requireNonNull(admission, "owner admission").requireCurrent();
        if (!(declaration instanceof Map<?, ?> fields)) {
            throw new IllegalArgumentException("Material overrides require a detached record");
        }
        var decoded = new HashMap<String, Object>();
        for (var entry : fields.entrySet()) {
            if (!(entry.getKey() instanceof String name)) {
                throw new IllegalArgumentException("Material parameter name must be a string");
            }
            UiMaterialContract.Parameter<T, ?> match = null;
            for (var parameter : definition.parameters()) {
                if (parameter.name().equals(name)) {
                    match = parameter;
                    break;
                }
            }
            if (match == null) throw new IllegalArgumentException("Unknown material parameter: " + name);
            if (!match.writable()) throw new IllegalArgumentException("Read-only material parameter: " + name);
            decoded.put(name, decode(match, entry.getValue()));
        }
        // The native definition remains authoritative for ranges, cross-field constraints,
        // defaults, factory behavior and the resulting input requirements.
        return admission.instantiate(decoded);
    }

    static String kind(UiMaterialContract.Parameter<?, ?> parameter) {
        if (!parameter.writable()) return null;
        var type = parameter.valueType();
        var unit = parameter.unit();
        if (type == Float.class && unit != UiMaterialContract.Unit.ARGB && unit != UiMaterialContract.Unit.VALUE) {
            return "float";
        }
        if (type == Integer.class && unit == UiMaterialContract.Unit.ARGB) return "argb";
        if (type == Integer.class && parameter.intRange() != null) return "int";
        if (type == Boolean.class && unit == UiMaterialContract.Unit.VALUE) return "bool";
        if (unit != UiMaterialContract.Unit.ARGB && unit != UiMaterialContract.Unit.VALUE
                && parameter.range() != null) {
            if (type == UiMaterialContract.Vector2.class) return "vec2";
            if (type == UiMaterialContract.Vector3.class) return "vec3";
            if (type == UiMaterialContract.Vector4.class) return "vec4";
        }
        return null;
    }

    private static Object decode(UiMaterialContract.Parameter<?, ?> parameter, Object value) {
        String kind = kind(parameter);
        String name = parameter.name();
        if ("float".equals(kind)) return decodeFloat(value, name);
        if ("argb".equals(kind)) {
            if (value instanceof String text) return parseArgb(text, name);
            double number = finiteNumber(value, name);
            if (number != Math.rint(number) || number < Integer.MIN_VALUE || number > 0xffffffffL) {
                throw invalid(name);
            }
            return (int) (long) number;
        }
        if ("int".equals(kind)) {
            double number = finiteNumber(value, name);
            if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE || number != Math.rint(number)
                    || Double.doubleToRawLongBits(number) == Double.doubleToRawLongBits(-0.0)) {
                throw invalid(name);
            }
            int decoded = (int) number;
            var range = parameter.intRange();
            if (range == null || decoded < range.min() || decoded > range.max()) throw invalid(name);
            return decoded;
        }
        if ("bool".equals(kind) && value instanceof Boolean flag) return flag;
        if ("vec2".equals(kind) || "vec3".equals(kind) || "vec4".equals(kind)) {
            int lanes = kind.equals("vec2") ? 2 : kind.equals("vec3") ? 3 : 4;
            float[] components = vectorComponents(value, lanes, parameter, name);
            if (lanes == 2) return new UiMaterialContract.Vector2(components[0], components[1]);
            if (lanes == 3) return new UiMaterialContract.Vector3(components[0], components[1], components[2]);
            return new UiMaterialContract.Vector4(components[0], components[1], components[2], components[3]);
        }
        throw invalid(name);
    }

    private static float decodeFloat(Object value, String name) {
        double number = finiteNumber(value, name);
        float narrowed = (float) number;
        if (!Float.isFinite(narrowed) || (narrowed == 0f && number != 0d)) throw invalid(name);
        return narrowed;
    }

    private static float[] vectorComponents(Object value, int lanes, UiMaterialContract.Parameter<?, ?> parameter,
                                             String name) {
        if (!(value instanceof List<?> list) || list.size() != lanes) throw invalid(name);
        var range = parameter.range();
        var components = new float[lanes];
        for (int i = 0; i < lanes; i++) {
            float component = decodeFloat(list.get(i), name);
            if (range != null && (component < range.min() || component > range.max())) throw invalid(name);
            components[i] = component;
        }
        return components;
    }

    private static double finiteNumber(Object value, String name) {
        // Only ordinary detached numeric values, not BigInteger or arbitrary Number implementations.
        if (!(value instanceof Byte || value instanceof Short || value instanceof Integer ||
                value instanceof Long || value instanceof Float || value instanceof Double)) throw invalid(name);
        if (value instanceof Long n && (n < -9007199254740991L || n > 9007199254740991L)) throw invalid(name);
        double number = ((Number) value).doubleValue();
        if (!Double.isFinite(number)) throw invalid(name);
        return number;
    }

    private static int parseArgb(String value, String name) {
        int length = value.length();
        if ((length != 7 && length != 9) || value.charAt(0) != '#') throw invalid(name);
        int argb = 0;
        for (int i = 1; i < length; i++) {
            char c = value.charAt(i);
            int digit = c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10
                    : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
            if (digit < 0) throw invalid(name);
            argb = (argb << 4) | digit;
        }
        return length == 7 ? argb | 0xff000000 : argb;
    }

    private static IllegalArgumentException invalid(String name) {
        return new IllegalArgumentException("Unsupported or invalid script material parameter: " + name);
    }
}
