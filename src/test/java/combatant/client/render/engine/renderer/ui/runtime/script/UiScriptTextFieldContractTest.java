/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntimeException;
import combatant.client.render.engine.renderer.ui.runtime.core.UiTextField;
import combatant.client.render.engine.renderer.ui.runtime.core.UiSearchField;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptTextFieldContractTest {
    private static UiScriptRenderContext context(UiProps props) {
        return new UiScriptRenderContext(1, 0, 0, 200, 40, props);
    }

    private static UiScriptModule module(boolean search) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/text-field-contract.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import {ui} from '../api/ui.js';
                import {textField, searchField} from '../api/text-field.js';
                const present = p => ({children: ui.text({text:p.prefix + p.text})});
                const Field = %s;
                export function render(ctx) {
                  if (%s && ('onClear' in ctx.props || 'canClear' in ctx.props)) throw new Error('Unexpected search facet');
                  return Field(ctx.props);
                }
                """.formatted(search ? "searchField.define('Search', {present,presentClear:()=>({children:'x'})})"
                        : "textField.define('Text', {present})", !search));
        for (String file : new String[]{"text-field.js", "control.js", "interaction.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptTextFieldContractTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static UiSearchField.State search(String draft, boolean canClear, boolean readOnly) {
        return new UiSearchField.State("query", "old", draft, "@mounted.1.focus", "@mounted.1.clear",
                canClear, false, readOnly, true);
    }

    @Test void searchActionsRemainIndependentAndClearIdentitySurvivesUnavailableState() throws Exception {
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var presentation = UiScriptComponent.bind(instance, module(true));
            UiSearchField<UiSearchField.State> field = UiScriptValueControls.searchField(presentation,
                    state -> context(UiProps.of("prefix", "v=")));
            var first = field.render(search("😀", true, false));
            assertTrue(first.isDetachedSnapshot());
            assertEquals("v=😀", first.children().getFirst().children().getFirst().props().get("text"));
            var runtime = new UiRuntime();
            try {
                runtime.setTree(first);
                var root = runtime.root();
                var identity = root.componentIdentities().getFirst();
                var calls = new ArrayList<String>();
                var scope = runtime.actions().scoped(identity.owner());
                for (String name : List.of("focus", "clear")) {
                    scope.registerMounted(identity, name, UiPointerEvent.class, ref -> ref.argument().isEmpty(),
                            (ctx, pointer) -> calls.add(name));
                }
                var focus = root.children().getFirst();
                var clear = root.children().get(1);
                var pointer = new UiPointerEvent(0, 0, 0);
                assertTrue(runtime.actions().dispatch("@mounted.1.focus", new UiActionContext(focus, null, pointer)));
                assertTrue(runtime.actions().dispatch("@mounted.1.clear", new UiActionContext(clear, null, pointer)));
                assertEquals(List.of("focus", "clear"), calls);
                runtime.setTree(field.render(search("", false, false)));
                assertSame(focus, runtime.root().children().getFirst());
                assertSame(clear, runtime.root().children().get(1));
                assertFalse(runtime.actions().dispatch("@mounted.1.clear", new UiActionContext(clear, null, pointer)));
                assertTrue(runtime.actions().dispatch("@mounted.1.focus", new UiActionContext(focus, null, pointer)));
                runtime.setTree(field.render(search("draft", true, true)));
                assertFalse(runtime.actions().dispatch("@mounted.1.clear", new UiActionContext(clear, null, pointer)));
                assertFalse(runtime.actions().dispatch("@mounted.1.focus", new UiActionContext(focus, null, pointer)));
            } finally { runtime.releaseDocument(); }
            UiSearchField<UiSearchField.State> conflict = UiScriptValueControls.searchField(presentation,
                    state -> context(UiProps.of("canClear", true)));
            assertThrows(IllegalArgumentException.class, () -> conflict.render(search("", false, false)));
        }
    }

    @Test void plainFieldUsesExactDraftAndRejectsWrongRoot() throws Exception {
        var state = new UiTextField.State("text", "old", "", "@mounted.focus", false, true, false);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            UiTextField<UiTextField.State> field = UiScriptValueControls.textField(
                    UiScriptComponent.bind(instance, module(false)), input -> context(UiProps.of("prefix", "v=")));
            var root = field.render(state);
            assertEquals("v=", root.children().getFirst().props().get("text"));
            assertEquals(true, root.props().get("disabled"));
            assertEquals("@mounted.focus", root.events().get("click"));
            UiTextField<UiSearchField.State> plain = UiScriptValueControls.textField(
                    UiScriptComponent.bind(instance, module(false)), input -> context(UiProps.of("prefix", "v=")));
            var projected = plain.render(new UiSearchField.State("text", "old", "draft", "@mounted.focus",
                    "clear", true, false, false, false));
            assertEquals(root.key(), projected.key());
            assertEquals("v=draft", projected.children().getFirst().props().get("text"));
            assertEquals("@mounted.focus", projected.events().get("click"));
            for (String reserved : List.of("onClear", "canClear")) {
                UiTextField<UiTextField.State> injected = UiScriptValueControls.textField(
                        UiScriptComponent.bind(instance, module(false)), input -> context(UiProps.of(reserved, "injected")));
                assertThrows(IllegalArgumentException.class, () -> injected.render(state));
            }
        }
        UiTextField<UiTextField.State> wrong = input -> UiNodeSpec.text(input.key(), input.text(), null);
        assertThrows(UiRuntimeException.class, () -> wrong.render(state));
        assertThrows(NullPointerException.class, () -> new UiTextField.State("k", null, "", "focus", false, false, false));
    }
}
