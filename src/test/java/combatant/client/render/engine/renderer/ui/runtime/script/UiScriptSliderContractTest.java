/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNumericRange;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntimeException;
import combatant.client.render.engine.renderer.ui.runtime.core.UiSlider;
import combatant.client.render.engine.renderer.ui.runtime.core.UiValueControl;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptSliderContractTest {
    private static final String ACTION = "@mounted.activate:7";
    private static final UiSlider.State STATE = new UiSlider.State("界😀", 7.5,
            new UiNumericRange(0, 10), ACTION, false, false, false);

    private static UiScriptRenderContext context(UiProps props) {
        return new UiScriptRenderContext(1, 0, 0, 200, 40, props);
    }

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/slider-contract.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import { ui } from '../api/ui.js';
                import { slider } from '../api/slider.js';
                const Slider = slider.define('Numeric', {
                  present: (props, projection) => ({children:ui.text({text:
                    props.prefix + String(projection.value) + ':' + String(projection.fraction)})})
                });
                export function render(ctx) { return Slider(ctx.props); }
                """);
        for (String file : new String[]{"slider.js", "range.js", "control.js", "interaction.js", "setting-control.js", "settings.js", "actions.js", "collection.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptSliderContractTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    @Test void rangeProjectionUsesFiniteBinary64Bounds() {
        var bounds = new UiNumericRange(-Double.MAX_VALUE, Double.MAX_VALUE);
        assertEquals(new UiNumericRange.Projection(0, 0.5), bounds.project(0));
        assertEquals(new UiNumericRange.Projection(-Double.MAX_VALUE, 0), bounds.project(-Double.MAX_VALUE));
        assertEquals(new UiNumericRange.Projection(Double.MAX_VALUE, 1), bounds.project(Double.MAX_VALUE));
        assertEquals(new UiNumericRange.Projection(Double.MIN_VALUE, 0.5),
                new UiNumericRange(0, 2 * Double.MIN_VALUE).project(Double.MIN_VALUE));
        assertEquals(new UiNumericRange.Projection(5, 0), new UiNumericRange(5, 5).project(99));
        assertEquals(new UiNumericRange.Projection(0, 0), new UiNumericRange(0, 10).project(-1));
        assertEquals(new UiNumericRange.Projection(10, 1), new UiNumericRange(0, 10).project(11));
        assertThrows(IllegalArgumentException.class, () -> new UiNumericRange(2, 1));
        assertThrows(IllegalArgumentException.class, () -> new UiNumericRange(0, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> bounds.project(Double.NaN));
    }

    @Test void javaAndScriptShareOneNativeActivationOwner() throws Exception {
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var presentation = UiScriptComponent.bind(instance, module());
            UiSlider<UiSlider.State> slider = UiScriptValueControls.slider(presentation,
                    state -> context(UiProps.of("prefix", "v=")));
            UiValueControl<Double, UiSlider.State> common = slider;
            var root = common.render(STATE);
            assertTrue(root.isDetachedSnapshot());
            assertEquals("@component:7:Numeric:3:界😀:", root.key());
            assertEquals("v=7.5:0.75", root.children().getFirst().props().get("text"));
            assertEquals(ACTION, root.events().get("click"));
            assertEquals(false, root.props().get("disabled"));
            for (var state : List.of(
                    new UiSlider.State(STATE.key(), 99.0, STATE.bounds(), ACTION, false, true, true),
                    new UiSlider.State(STATE.key(), 99.0, new UiNumericRange(5, 5), ACTION, false, false, true))) {
                var blocked = slider.render(state);
                assertEquals(root.key(), blocked.key());
                assertEquals(ACTION, blocked.events().get("click"));
                assertEquals(true, blocked.props().get("disabled"));
                assertEquals("none", blocked.children().getFirst().props().get("pointerEvents"));
            }
            UiSlider<UiSlider.State> conflict = UiScriptValueControls.slider(presentation,
                    state -> context(UiProps.of("min", -1)));
            assertThrows(IllegalArgumentException.class, () -> conflict.render(STATE));
        }
    }

    private static UiNodeSpec root(String action, boolean disabled, List<UiNodeSpec> children) {
        return new UiNodeSpec(STATE.key(), UiNodeType.BUTTON, new UiProps(Map.of(
                "interactive", true, "disabled", disabled, "stateValues", Map.of("disabled", disabled))),
                UiStyle.DEFAULT, "", Map.of("click", action), Map.of(), children);
    }

    @Test void rejectsChangedActivationAndUnexpectedInputOwners() {
        var valid = root(ACTION, false, List.of());
        UiSlider<UiSlider.State> slider = ignored -> valid;
        assertSame(valid, slider.render(STATE));
        assertThrows(UiRuntimeException.class, () -> slider.render(new UiSlider.State(STATE.key(),
                STATE.value(), STATE.bounds(), ACTION, false, true, false)));
        UiSlider<UiSlider.State> changed = ignored -> root("wrong", false, List.of());
        assertThrows(UiRuntimeException.class, () -> changed.render(STATE));
        UiSlider<UiSlider.State> nested = ignored -> root(ACTION, false, List.of(valid));
        assertThrows(UiRuntimeException.class, () -> nested.render(STATE));
        assertThrows(IllegalArgumentException.class, () -> new UiSlider.State("x", null,
                STATE.bounds(), ACTION, false, false, false));
    }
}
