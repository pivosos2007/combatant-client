/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.material.UiGradient;
import combatant.client.render.engine.ui.material.UiGradientDescriptor;
import combatant.client.render.engine.ui.material.UiGradientStops;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiNativeGradientAdmissionTest {
    private static UiGradientDescriptor.Binding binding() {
        return new UiGradientDescriptor(new UiGradient.Linear(0, 0), new float[]{0, .5f, 1},
                null, new int[]{0, -1, 0}, UiGradientStops.Spread.PAD,
                UiGradientStops.Interpolation.PREMULTIPLIED_SRGB).bind();
    }

    private static void admit(String shape, UiProps props) {
        boolean primitive = UiShapeGeometry.isPrimitiveShape(shape);
        boolean compound = UiShapeGeometry.isCompoundShape(shape);
        boolean box = !primitive && !compound && UiShapeGeometry.isBoxShape(shape, props);
        var fill = props.get("fill") instanceof UiGradientDescriptor.Binding value ? value : null;
        var stroke = props.get("stroke") instanceof UiGradientDescriptor.Binding value ? value : null;
        UiShapeRenderer.requireNativeGradients(props, shape, primitive, compound, box, fill, stroke);
    }

    @Test
    void admitsBothIndependentSlotsOnNativeShapeRoutes() {
        for (String shape : new String[]{"box", "squircle", "hexagon", "compound-sdf"}) {
            var props = new UiProps(Map.of("fill", binding(), "stroke", binding()));
            assertDoesNotThrow(() -> admit(shape, props));
        }
        assertDoesNotThrow(() -> admit("box", new UiProps(Map.of("fill", binding(), "strokeStartColor", -1))));
        assertDoesNotThrow(() -> admit("box", new UiProps(Map.of("startColor", -1, "stroke", binding()))));
    }

    @Test
    void rejectsUnsupportedRoutesAndAmbiguousLegacyColorInputs() {
        assertThrows(IllegalArgumentException.class,
                () -> admit("rounded", UiProps.of("fill", binding())));
        assertThrows(IllegalArgumentException.class,
                () -> admit("hexagon", new UiProps(Map.of("fill", binding(), "materialMode", "ice"))));
        assertThrows(IllegalArgumentException.class,
                () -> admit("box", new UiProps(Map.of("fill", binding(), "startColor", -1))));
        assertThrows(IllegalArgumentException.class,
                () -> admit("box", new UiProps(Map.of("stroke", binding(), "strokeTopLeftColor", -1))));
        assertThrows(IllegalArgumentException.class,
                () -> admit("box", new UiProps(Map.of("fill", binding(), "fillReactive", Map.of("base", -1)))));
    }
}
