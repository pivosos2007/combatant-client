/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiButton;
import combatant.client.render.engine.renderer.ui.runtime.core.UiColorControl;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComboBox;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNumberField;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNumericRange;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiSearchField;
import combatant.client.render.engine.renderer.ui.runtime.core.UiSelect;
import combatant.client.render.engine.renderer.ui.runtime.core.UiSlider;
import combatant.client.render.engine.renderer.ui.runtime.core.UiStepper;
import combatant.client.render.engine.renderer.ui.runtime.core.UiTextField;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptPresentationProjectionTest {
    private static final UiStepper.Actions STEPS = new UiStepper.Actions("test:up", "test:down");
    private static final UiStepper.State STEPPER = new UiStepper.State("number", 4.0, STEPS,
            false, false, false, true, true);
    private static final UiNumberField.State NUMBER = new UiNumberField.State("number", 4.0, "-",
            "test:focus", STEPS, false, false, false, true, false);
    private static final UiScriptComponent UNREACHABLE = context -> fail("Reserved props reached script presentation");

    private static UiScriptRenderContext context(UiProps props) {
        return new UiScriptRenderContext(1, 0, 0, 100, 40, props);
    }

    @Test void allFamiliesRejectCommonHostFieldsBeforeInvokingScript() {
        var slider = new UiSlider.State("slider", 2.0, new UiNumericRange(0, 4), "test:slide", false, false, false);
        var color = new UiColorControl.State("color", 0xff123456, UiColorControl.Channel.AREA, 0.0,
                true, "test:color", false, false, false);
        var text = new UiTextField.State("text", "value", "draft", "test:focus", false, false, false);
        var search = new UiSearchField.State("search", "value", "draft", "test:focus", "test:clear",
                true, false, false, false);
        var select = new UiSelect.State<Long>("select", null, false, "test:toggle", List.of(), false, false, false);
        var combo = new UiComboBox.State<Long>("combo", null, false, "test:toggle", List.of(), "", "draft",
                "test:focus", false, false, false);
        var button = new UiButton.State("button", new UiButton.Actions("test:click"), false, false);
        for (String field : List.of("key", "disabled", "reducedMotion", "selected", "indeterminate", "onClick",
                "onSecondaryClick", "onAuxiliaryClick", "interactive", "pointerEvents", "events", "stateValues",
                "stateMotions", "stateSource", "modifiers")) {
            // Even a null authored value is a collision, not an absent optional field.
            var input = context(UiProps.of(field, null));
            assertThrows(IllegalArgumentException.class, () -> UiScriptControls.<UiButton.State>button(
                    UNREACHABLE, state -> input).present(button), field);
            assertThrows(IllegalArgumentException.class, () -> UiScriptValueControls.<UiStepper.State>stepper(
                    UiStepper.Arrangement.INLINE, UNREACHABLE, state -> input).present(STEPPER), field);
            assertThrows(IllegalArgumentException.class, () -> UiScriptValueControls.<UiNumberField.State>numberField(
                    UiStepper.Arrangement.INLINE, UNREACHABLE, state -> input).present(NUMBER), field);
            assertThrows(IllegalArgumentException.class, () -> UiScriptValueControls.<UiSlider.State>slider(
                    UNREACHABLE, state -> input).present(slider), field);
            assertThrows(IllegalArgumentException.class, () -> UiScriptValueControls.<UiColorControl.State>color(
                    UNREACHABLE, state -> input).present(color), field);
            assertThrows(IllegalArgumentException.class, () -> UiScriptValueControls.<UiTextField.State>textField(
                    UNREACHABLE, state -> input).present(text), field);
            assertThrows(IllegalArgumentException.class, () -> UiScriptValueControls.<UiSearchField.State>searchField(
                    UNREACHABLE, state -> input).present(search), field);
            assertThrows(IllegalArgumentException.class, () -> UiScriptValueControls.<Long, UiSelect.State<Long>>select(
                    null, UNREACHABLE, state -> input).present(select), field);
            assertThrows(IllegalArgumentException.class, () -> UiScriptValueControls.<Long, UiComboBox.State<Long>>comboBox(
                    null, UNREACHABLE, state -> input).present(combo), field);
        }
        for (String field : List.of("value", "readOnly", "canIncrement", "canDecrement", "onIncrement", "onDecrement",
                "arrangement", "text", "onFocus")) {
            var input = context(UiProps.of(field, null));
            assertThrows(IllegalArgumentException.class, () -> UiScriptValueControls.<UiNumberField.State>numberField(
                    UiStepper.Arrangement.INLINE, UNREACHABLE, state -> input).present(NUMBER), field);
        }
    }

    private static String resource(String name) throws IOException {
        try (var stream = UiScriptPresentationProjectionTest.class.getResourceAsStream("/assets/combatant/ui/api/" + name)) {
            assertNotNull(stream, name);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test void realNumberFieldPreservesDraftAndIndependentActionsAcrossInstances() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/number-projection.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                entry, """
                import { numberField } from '../api/stepper.js';
                const NumberField = numberField.define('NumberProjection', {
                  presentValue: props => ({children:ui.text(props.label + ':' + props.text + ':' + String(props.exact))}),
                  presentStep: props => ({children:ui.text(props.direction)})
                });
                export function render(ctx) { return NumberField(ctx.props); }
                """,
                UiScriptModuleId.of("combatant:api/stepper.js"), resource("stepper.js"),
                UiScriptModuleId.of("combatant:api/range.js"), resource("range.js"),
                UiScriptModuleId.of("combatant:api/setting-control.js"), resource("setting-control.js"),
                UiScriptModuleId.of("combatant:api/settings.js"), resource("settings.js"),
                UiScriptModuleId.of("combatant:api/actions.js"), resource("actions.js"),
                UiScriptModuleId.of("combatant:api/collection.js"), resource("collection.js"),
                UiScriptModuleId.of("combatant:api/control.js"), resource("control.js"),
                UiScriptModuleId.of("combatant:api/interaction.js"), resource("interaction.js"))), entry);
        try (var engine = new JavetUiEngine(); var first = engine.openInstance(); var second = engine.openInstance()) {
            var a = UiScriptValueControls.<UiNumberField.State>numberField(UiStepper.Arrangement.INLINE,
                    UiScriptComponent.bind(first, module), state -> context(new UiProps(Map.of("label", "a", "exact", Long.MAX_VALUE))));
            var b = UiScriptValueControls.<UiNumberField.State>numberField(UiStepper.Arrangement.INLINE,
                    UiScriptComponent.bind(second, module), state -> context(new UiProps(Map.of("label", "b", "exact", 42L))));
            var root = a.render(NUMBER);
            var readOnly = a.render(new UiNumberField.State("number", 4.0, "4", "test:focus", STEPS,
                    false, true, false, true, false));
            var other = b.render(new UiNumberField.State("number", null, "", "other:focus",
                    new UiStepper.Actions("other:up", "other:down"), false, false, false, false, false));
            assertEquals(root.key(), readOnly.key());
            assertEquals("a:-:9223372036854775807", root.children().get(1).children().getFirst().props().get("text"));
            assertEquals("a:4:9223372036854775807", readOnly.children().get(1).children().getFirst().props().get("text"));
            assertEquals("b::42", other.children().get(1).children().getFirst().props().get("text"));
            assertEquals(Map.of("click", "test:down"), root.children().getFirst().events());
            assertEquals(Map.of("click", "test:focus"), root.children().get(1).events());
            assertEquals(Map.of("click", "test:up"), root.children().getLast().events());
            assertEquals(Map.of("click", "other:focus"), other.children().get(1).events());
            assertEquals(true, root.children().getFirst().props().get("disabled"));
            assertEquals(false, root.children().getLast().props().get("disabled"));
            for (var child : readOnly.children()) assertEquals(true, child.props().get("disabled"));
            assertTrue(root.isDetachedSnapshot());
            assertTrue(other.isDetachedSnapshot());
        }
    }
}
