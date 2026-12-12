/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiButton;
import combatant.client.render.engine.renderer.ui.runtime.core.UiCheckbox;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiControl;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntimeException;
import combatant.client.render.engine.renderer.ui.runtime.core.UiToggle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptControlContractTest {
    private static final String KEY = "row:🟩";
    private static final UiButton.Actions ACTIONS = new UiButton.Actions("test:activate", "test:secondary", "test:auxiliary");
    private static final UiButton.State ACTIVE = new UiButton.State(KEY, ACTIONS, false, false);
    private static final UiButton.State DISABLED = new UiButton.State(KEY, ACTIONS, true, true);

    private static UiNodeSpec nativeButton(UiButton.Snapshot snapshot, Map<String, Boolean> values,
                                          Map<String, String> events, List<UiNodeSpec> children) {
        return new UiNodeSpec(snapshot.key(), UiNodeType.BUTTON, new UiProps(Map.of(
                "disabled", snapshot.disabled(), "interactive", true, "stateValues", values)),
                UiStyle.DEFAULT, "", events, Map.of(), children);
    }

    @Test
    void javaControlHierarchyPreservesOneActivationAndAuthoritativeSelection() {
        UiCheckbox<UiCheckbox.State> checkbox = snapshot -> nativeButton(snapshot,
                UiButton.stateValues(snapshot), snapshot.activation().actions().events(), List.of());
        UiToggle<UiCheckbox.State> toggle = checkbox;
        UiButton<UiCheckbox.State> button = toggle;
        UiControl<UiCheckbox.State> control = button;
        UiComponent<UiCheckbox.State> component = control;
        var snapshot = new UiCheckbox.State(ACTIVE, true, false);
        var root = component.render(snapshot);
        assertEquals(Map.of("disabled", false, "selected", true, "indeterminate", false), root.props().get("stateValues"));
        assertEquals(ACTIONS.events(), root.events());
        assertTrue(snapshot.selected());
        assertFalse(snapshot.indeterminate());
        assertEquals(KEY, root.key());
        var wrapped = component.named("NativeCheckbox", UiCheckbox.State::key).render(snapshot);
        assertTrue(wrapped.key().startsWith("@component:14:NativeCheckbox:"));
        UiCheckbox<UiCheckbox.State> wrongState = value -> nativeButton(value,
                Map.of("disabled", false, "selected", false, "indeterminate", false), ACTIONS.events(), List.of());
        assertThrows(UiRuntimeException.class, () -> wrongState.render(snapshot));
        UiCheckbox<UiCheckbox.State> wrongAction = value -> nativeButton(value,
                UiButton.stateValues(value), Map.of("click", "test:other"), List.of());
        assertThrows(UiRuntimeException.class, () -> wrongAction.render(snapshot));
        UiCheckbox<UiCheckbox.State> activeChild = value -> nativeButton(value,
                UiButton.stateValues(value), ACTIONS.events(), List.of(nativeButton(value,
                        UiButton.stateValues(value), ACTIONS.events(), List.of())));
        assertThrows(UiRuntimeException.class, () -> activeChild.render(snapshot));
        assertThrows(UiRuntimeException.class, () -> checkbox.render(new UiCheckbox.State(DISABLED, false, false)));
        assertThrows(IllegalArgumentException.class, () -> new UiButton.Actions(" "));
    }

    private static String resource(String name) throws IOException {
        try (var stream = UiScriptControlContractTest.class.getResourceAsStream("/assets/combatant/ui/api/" + name)) {
            assertNotNull(stream, name);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static UiScriptModule module(String source) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/typed-control.js");
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                entry, source,
                UiScriptModuleId.of("combatant:api/control.js"), resource("control.js"),
                UiScriptModuleId.of("combatant:api/interaction.js"), resource("interaction.js"))), entry);
    }

    private static UiScriptRenderContext context(UiProps props) {
        return new UiScriptRenderContext(1, 0, 0, 100, 100, props);
    }

    @Test
    void realScriptControlConsumesTypedSnapshotsAcrossIndependentInstances() throws Exception {
        var module = module("""
                import { control } from '../api/control.js';
                const Checkbox = control.defineButton('TypedCheckbox', 'checkbox', {
                  motions: {hover: 40},
                  present: props => ({children: ui.text(String(props.label) + ':' + String(props.exact))})
                });
                export function render(ctx) { return Checkbox(ctx.props); }
                """);
        try (var engine = new JavetUiEngine(); var first = engine.openInstance(); var second = engine.openInstance()) {
            UiCheckbox<UiCheckbox.State> checkbox = UiScriptControls.checkbox(UiScriptComponent.bind(first, module),
                    state -> context(new UiProps(Map.of("label", "first", "exact", Long.MAX_VALUE))));
            UiCheckbox<UiCheckbox.State> independent = UiScriptControls.checkbox(UiScriptComponent.bind(second, module),
                    state -> context(new UiProps(Map.of("label", "second", "exact", 42L))));
            var active = checkbox.render(new UiCheckbox.State(ACTIVE, true, false));
            var disabled = checkbox.render(new UiCheckbox.State(DISABLED, false, true));
            var other = independent.render(new UiCheckbox.State(ACTIVE, true, true));
            assertEquals(active.key(), disabled.key());
            assertEquals("first:9223372036854775807", active.children().getFirst().props().get("text"));
            assertEquals("second:42", other.children().getFirst().props().get("text"));
            assertEquals(Map.of("disabled", true, "selected", false, "indeterminate", true), disabled.props().get("stateValues"));
            assertEquals(ACTIONS.events(), disabled.events());
            assertEquals(false, active.children().getFirst().props().get("interactive"));
            assertTrue(active.isDetachedSnapshot());
            UiCheckbox<UiCheckbox.State> conflicting = UiScriptControls.checkbox(UiScriptComponent.bind(first, module),
                    state -> context(UiProps.of("selected", false)));
            assertThrows(IllegalArgumentException.class, () -> conflicting.render(new UiCheckbox.State(ACTIVE, true, false)));
        }
    }

    @Test
    void wrongScriptPresentationCannotSubstituteTheHostAction() throws Exception {
        var module = module("""
                export function render(ctx) {
                  return ui.button({key:ctx.props.key, interactive:true, disabled:ctx.props.disabled,
                    stateValues:{disabled:ctx.props.disabled}, onClick:'test:wrong'});
                }
                """);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            UiButton<UiButton.State> button = UiScriptControls.button(UiScriptComponent.bind(instance, module),
                    state -> context(UiProps.EMPTY));
            assertThrows(UiRuntimeException.class, () -> button.render(ACTIVE));
        }
    }
}
