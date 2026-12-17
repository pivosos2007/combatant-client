/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;

import java.util.Locale;
import java.util.Objects;

/** Cold-path access to the actual shape renderer's gradient admission. */
public final class UiShapePaintAdmission {
    private UiShapePaintAdmission() { }

    /**
     * Validates projected shape paint before publishing a script candidate. Uses the
     * same shape classification and legacy-channel conflicts as the recorder.
     * Geometry, resolved styles and device capacity still belong to native rendering.
     * @param props owner-projected native shape properties
     * @throws IllegalArgumentException if no gradient or a conflicting route is supplied
     */
    public static void require(UiProps props) {
        Objects.requireNonNull(props, "native shape properties");
        var fill = props.get("fill") instanceof UiGradientDescriptor.Binding b ? b : null;
        var stroke = props.get("stroke") instanceof UiGradientDescriptor.Binding b ? b : null;
        if (fill == null && stroke == null) throw new IllegalArgumentException("Missing native shape paint");
        // This authoring route does not admit any material/gradient combination yet.
        Object materialMode = props.get("materialMode");
        if (props.get("material") != null || (materialMode != null
                && (!(materialMode instanceof String mode) || !mode.isBlank()))) {
            throw new IllegalArgumentException("Shape material and native gradient require combined paint admission");
        }
        var route = route(props);
        UiShapeRenderer.requireNativeGradients(props, route.shape(), route.primitive(), route.compound(), route.box(), fill, stroke);
    }

    /** Validates a shape material route before allocating its owner-local retained binding.
     * A native stroke gradient is independent of material fill; variable-stop fill is not
     * admitted here because not all content material lowerers support it.
     * @throws IllegalArgumentException for unsupported geometry or conflicting paint
     */
    public static void requireMaterial(UiProps props) {
        Objects.requireNonNull(props, "native shape properties");
        var route = route(props);
        Object mode = props.get("materialMode");
        if (props.containsKey("material") || (mode != null && !(mode instanceof String))
                || props.bool("materialRippleSurface", false)
                || !UiRetainedMaterial.supportsRoute(props, route.primitive(), route.compound(), route.box())) {
            throw new IllegalArgumentException("Unsupported or conflicting native shape material route");
        }
        if (props.get("fill") instanceof UiGradientDescriptor.Binding) {
            throw new IllegalArgumentException("Shape material and variable-stop fill require combined paint admission");
        }
    }

    private record Route(String shape, boolean primitive, boolean compound, boolean box) { }

    private static Route route(UiProps props) {
        Object rawShape = props.get("shape");
        if (rawShape != null && !(rawShape instanceof String)) {
            throw new IllegalArgumentException("Shape paint requires a native shape name");
        }
        String shape = props.string("shape", "chamfered").toLowerCase(Locale.ROOT);
        boolean primitive = UiShapeGeometry.isPrimitiveShape(shape);
        boolean compound = UiShapeGeometry.isCompoundShape(shape);
        boolean box = !primitive && !compound && UiShapeGeometry.isBoxShape(shape, props);
        return new Route(shape, primitive, compound, box);
    }
}
