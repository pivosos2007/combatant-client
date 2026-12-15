/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNumberField;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntimeException;
import combatant.client.render.engine.renderer.ui.runtime.core.UiStepper;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptNumberFieldContractTest {
    private static final String FOCUS = "@mounted.1.focus";
    private static final UiStepper.Actions STEPS = new UiStepper.Actions("@mounted.1.inc", "@mounted.1.dec");

    private static UiNumberField.State state(String text, boolean readOnly) {
        return new UiNumberField.State("界😀", 7.5, text, FOCUS, STEPS,
                false, readOnly, true, true, false);
    }

    private static UiScriptRenderContext context(UiProps props) {
        return new UiScriptRenderContext(1, 0, 0, 200, 40, props);
    }

    private static UiScriptModule module(UiStepper.Arrangement arrangement) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/number-field-contract.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import { ui } from '../api/ui.js';
                import { numberField } from '../api/stepper.js';
                const Field = numberField.define('Numeric', {
                  arrangement: '%s',
                  presentValue: props => ({children:ui.text({text:props.prefix + props.text})}),
                  presentStep: props => ({children:ui.text({text:props.direction})})
                });
                export function render(ctx) { return Field(ctx.props); }
                """.formatted(arrangement == UiStepper.Arrangement.INLINE ? "inline" : "stacked"));
        for (String file : new String[]{"stepper.js", "control.js", "interaction.js", "range.js", "setting-control.js", "settings.js", "actions.js", "collection.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptNumberFieldContractTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    @Test void exactHostDraftAndIndependentActionsAcrossUpdates() throws Exception {
        for (var arrangement : UiStepper.Arrangement.values()) {
            try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
                var presentation = UiScriptComponent.bind(instance, module(arrangement));
                UiNumberField<UiNumberField.State> field = UiScriptValueControls.numberField(arrangement, presentation,
                        state -> context(UiProps.of("prefix", "v=")));
                var first = field.render(state("-", false));
                var second = field.render(state("1e", true));
                boolean inline = arrangement == UiStepper.Arrangement.INLINE;
                int valueIndex = inline ? 1 : 0;
                var focus = first.children().get(valueIndex);
                var blocked = second.children().get(valueIndex);
                assertTrue(first.isDetachedSnapshot());
                assertEquals(first.key(), second.key());
                assertEquals(focus.key(), blocked.key());
                assertEquals(UiNodeType.BUTTON, focus.type());
                assertEquals(FOCUS, focus.events().get("click"));
                assertEquals("v=-", focus.children().getFirst().props().get("text"));
                assertEquals("v=1e", blocked.children().getFirst().props().get("text"));
                assertEquals(true, blocked.props().get("disabled"));
                assertEquals("none", focus.children().getFirst().props().get("pointerEvents"));
                var runtime = new UiRuntime();
                try {
                    runtime.setTree(first);
                    var root = runtime.root();
                    var owner = root.componentIdentities().getFirst();
                    var calls = new ArrayList<String>();
                    var scope = runtime.actions().scoped(owner.owner());
                    for (String name : List.of("focus", "inc", "dec")) {
                        scope.registerMounted(owner, name, UiPointerEvent.class, ref -> ref.argument().isEmpty(),
                                (ctx, pointer) -> calls.add(name));
                    }
                    var focusNode = root.children().get(valueIndex);
                    var inc = inline ? root.children().get(2) : root.children().get(1).children().getFirst();
                    var event = new UiPointerEvent(0, 0, 0);
                    assertTrue(runtime.actions().dispatch(FOCUS, new UiActionContext(focusNode, null, event)));
                    assertTrue(runtime.actions().dispatch(STEPS.increment(), new UiActionContext(inc, null, event)));
                    assertEquals(List.of("focus", "inc"), calls);
                    runtime.setTree(second);
                    assertSame(focusNode, runtime.root().children().get(valueIndex));
                    assertFalse(runtime.actions().dispatch(FOCUS, new UiActionContext(focusNode, null, event)));
                } finally { runtime.releaseDocument(); }
                UiNumberField<UiNumberField.State> conflict = UiScriptValueControls.numberField(arrangement,
                        presentation, state -> context(UiProps.of("text", "replacement")));
                assertThrows(IllegalArgumentException.class, () -> conflict.render(state("", false)));
            }
        }
    }

    @Test void rejectsMissingFocusOwnerAndInvalidHostSnapshot() {
        UiNumberField<UiNumberField.State> wrong = state -> UiNodeSpec.text(state.key(), state.text(), null);
        assertThrows(UiRuntimeException.class, () -> wrong.render(state("", false)));
        assertThrows(NullPointerException.class, () -> state(null, false));
        assertThrows(IllegalArgumentException.class, () -> new UiNumberField.State("k", Double.NaN, "", FOCUS,
                STEPS, false, false, false, true, true));
    }
}
