/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNumberField;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntimeException;
import combatant.client.render.engine.renderer.ui.runtime.core.UiStepper;
import combatant.client.render.engine.renderer.ui.runtime.core.UiValueControl;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptStepperContractTest {
    private static final UiStepper.Actions ACTIONS = new UiStepper.Actions("@mounted.1.inc:7", "@mounted.1.dec:7");
    private static final UiStepper.State STATE = new UiStepper.State("界😀", 7.5, ACTIONS, false, false, true, true, false);
    private static final Map<String, Object> PASSIVE = Map.of("interactive", false, "pointerEvents", "none");

    private static UiScriptRenderContext context(UiProps props) {
        return new UiScriptRenderContext(1, 0, 0, 200, 40, props);
    }

    private static UiScriptModule module(String arrangement) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/stepper-" + arrangement + ".js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import { ui } from '../api/ui.js';
                import { stepper } from '../api/stepper.js';
                const Stepper = stepper.define('Numeric', {
                  arrangement: '%s',
                  presentValue: props => ui.text({text:props.prefix + String(props.value)}),
                  presentStep: props => ({children:ui.text({text:props.direction})})
                });
                export function render(ctx) {
                  if ('text' in ctx.props || 'onFocus' in ctx.props) throw new Error('Unexpected editor facet');
                  return Stepper(ctx.props);
                }
                """.formatted(arrangement));
        for (String file : new String[]{"stepper.js", "control.js", "interaction.js", "range.js", "setting-control.js", "settings.js", "actions.js", "collection.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptStepperContractTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static UiNodeSpec increment(UiNodeSpec root, UiStepper.Arrangement arrangement) {
        return arrangement == UiStepper.Arrangement.INLINE ? root.children().get(2) : root.children().get(1).children().get(0);
    }

    private static UiNodeSpec decrement(UiNodeSpec root, UiStepper.Arrangement arrangement) {
        return arrangement == UiStepper.Arrangement.INLINE ? root.children().get(0) : root.children().get(1).children().get(1);
    }

    private static UiNodeSpec value(UiNodeSpec root, UiStepper.Arrangement arrangement) {
        return root.children().get(arrangement == UiStepper.Arrangement.INLINE ? 1 : 0);
    }

    @Test void scriptAndJavaShareTheTypedValueContractForBothArrangements() throws Exception {
        for (var arrangement : UiStepper.Arrangement.values()) {
            var module = module(arrangement == UiStepper.Arrangement.INLINE ? "inline" : "stacked");
            try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
                UiStepper<UiStepper.State> control = UiScriptValueControls.stepper(arrangement,
                        UiScriptComponent.bind(instance, module), state -> context(UiProps.of("prefix", "v=")));
                UiValueControl<Double, UiStepper.State> common = control;
                var root = common.render(STATE);
                assertTrue(root.isDetachedSnapshot());
                assertEquals("@component:7:Numeric:3:界😀:", root.key());
                assertEquals("v=7.5", value(root, arrangement).props().get("text"));
                assertEquals(ACTIONS.increment(), increment(root, arrangement).events().get("click"));
                assertEquals(ACTIONS.decrement(), decrement(root, arrangement).events().get("click"));
                assertEquals(false, increment(root, arrangement).props().get("disabled"));
                assertEquals(true, decrement(root, arrangement).props().get("disabled"));
                assertEquals("none", value(root, arrangement).props().get("pointerEvents"));
                var readOnly = control.render(new UiStepper.State(STATE.key(), null, ACTIONS, false, true, false, true, true));
                assertEquals(root.key(), readOnly.key());
                assertEquals(increment(root, arrangement).key(), increment(readOnly, arrangement).key());
                assertEquals(decrement(root, arrangement).key(), decrement(readOnly, arrangement).key());
                assertEquals("v=null", value(readOnly, arrangement).props().get("text"));
                assertEquals(true, increment(readOnly, arrangement).props().get("disabled"));
                assertEquals(true, decrement(readOnly, arrangement).props().get("disabled"));
                UiStepper<UiStepper.State> conflict = UiScriptValueControls.stepper(arrangement,
                        UiScriptComponent.bind(instance, module), state -> context(UiProps.of("value", 99)));
                assertThrows(IllegalArgumentException.class, () -> conflict.render(STATE));
                UiStepper<UiNumberField.State> display = UiScriptValueControls.stepper(arrangement,
                        UiScriptComponent.bind(instance, module), state -> context(UiProps.of("prefix", "v=")));
                var richer = new UiNumberField.State(STATE.key(), STATE.value(), "draft", "focus", ACTIONS,
                        STATE.disabled(), STATE.readOnly(), STATE.reducedMotion(), STATE.canIncrement(), STATE.canDecrement());
                var projected = display.render(richer);
                assertEquals(root.key(), projected.key());
                assertEquals("v=7.5", value(projected, arrangement).props().get("text"));
                for (String reserved : List.of("text", "onFocus")) {
                    UiStepper<UiStepper.State> injected = UiScriptValueControls.stepper(arrangement,
                            UiScriptComponent.bind(instance, module), ignored -> context(UiProps.of(reserved, "injected")));
                    assertThrows(IllegalArgumentException.class, () -> injected.render(STATE));
                }
            }
        }
    }

    private static UiNodeSpec button(String key, String action, boolean disabled) {
        var props = new UiProps(Map.of("interactive", true, "disabled", disabled, "stateValues", Map.of("disabled", disabled)));
        return new UiNodeSpec(key, UiNodeType.BUTTON, props, UiStyle.DEFAULT, "", Map.of("click", action), Map.of(), List.of());
    }

    private static UiNodeSpec shell(String key, UiNodeType type, List<UiNodeSpec> children) {
        return new UiNodeSpec(key, type, new UiProps(PASSIVE), UiStyle.DEFAULT, "", children);
    }

    @Test void nativeDeclarationsRejectChangedActionsAndUnexpectedInputOwners() {
        var state = new UiStepper.State("native", null, ACTIONS, false, false, false, true, false);
        var children = List.of(button("decrement", ACTIONS.decrement(), true),
                shell("value", UiNodeType.TEXT, List.of()), button("increment", ACTIONS.increment(), false));
        var valid = shell(state.key(), UiNodeType.ROW, children);
        UiStepper<UiStepper.State> component = ignored -> valid;
        assertSame(valid, component.render(state));
        for (var invalid : List.of(
                List.of(children.get(0), children.get(1), button("increment", "other", false)),
                List.of(children.get(0), children.get(1), button("increment", ACTIONS.increment(), true)),
                List.of(children.get(0), button("value", "other", false), children.get(2)),
                List.of(children.get(0), children.get(1), children.get(2), children.get(0)))) {
            UiStepper<UiStepper.State> changed = ignored -> shell(state.key(), UiNodeType.ROW, invalid);
            assertThrows(UiRuntimeException.class, () -> changed.render(state));
        }
        var duplicate = new ArrayList<>(children);
        duplicate.set(1, shell("increment", UiNodeType.TEXT, List.of()));
        UiStepper<UiStepper.State> duplicateKeys = ignored -> shell(state.key(), UiNodeType.ROW, duplicate);
        assertThrows(UiRuntimeException.class, () -> duplicateKeys.render(state));
        assertThrows(IllegalArgumentException.class, () -> new UiStepper.State("native", Double.NaN, ACTIONS,
                false, false, false, true, true));
        assertThrows(IllegalArgumentException.class, () -> new UiStepper.Actions("", "dec"));
        assertThrows(UiRuntimeException.class, () -> component.render(new UiStepper.State(state.key(), null, ACTIONS,
                false, false, true, true, false)));
    }
}
