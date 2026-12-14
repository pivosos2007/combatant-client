/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.NumberValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptNumericStepperTest {
    private static final String SOURCE = """
            import { ui } from '../api/ui.js';
            import { settings } from '../api/settings.js';
            import { stepper } from '../api/stepper.js';
            const Stepper = stepper.define('Numeric', {
              presentValue: props => ui.text({text:String(props.value)}),
              presentStep: props => ({children:ui.text({text:props.direction})})
            });
            const Binding = ui.component('Binding', {}, props => {
              const p = settings.stepper('int',props.view,'inc','dec',2);
              return p === null ? ui.panel({interactive:false}) : Stepper({key:'number',...p});
            });
            export function render(ctx) { return Binding({key:'binding',view:ctx.props.view ?? null}); }
            """;

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/numeric-stepper.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, SOURCE);
        for (String file : new String[]{"settings.js", "actions.js", "stepper.js", "control.js", "interaction.js", "range.js", "setting-control.js", "collection.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptNumericStepperTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static void publish(UiRuntime runtime, UiScriptEngine.Instance instance, UiScriptModule module,
                                Map<String, Object> view) {
        var props = new HashMap<String, Object>();
        props.put("view", view);
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40, new UiProps(props)));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        runtime.setTree(result.root());
    }

    private static UiActionContext click(UiNode node) {
        return new UiActionContext(node, null, new UiPointerEvent(0, 0, 0));
    }

    @Test void nativeStepperRechecksRevisionAndAvailabilityThroughSharedPresentation() throws Exception {
        var module = module();
        var runtime = new UiRuntime();
        var model = new NumberValue<>("count", 2, 0, 3);
        var writable = new AtomicBoolean(true);
        var available = new AtomicBoolean(true);
        var calls = new AtomicInteger();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            publish(runtime, instance, module, null);
            var identity = runtime.root().componentIdentities().getFirst();
            var control = UiScriptSettingViews.openNumericStepper(runtime.actions(), identity, "inc", "dec", model,
                    Integer.class, available::get, writable::get,
                    value -> { calls.incrementAndGet(); return value < 3 ? value + 1 : null; },
                    value -> value > 0 ? value - 1 : null);
            publish(runtime, instance, module, control.snapshot());
            assertSame(identity, runtime.root().componentIdentities().getFirst());
            var increment = runtime.root().children().getLast();
            var decrement = runtime.root().children().getFirst();
            String raw = increment.events().get("click");
            assertEquals("@mounted.2.inc:0", raw);
            assertEquals("@mounted.2.dec:0", decrement.events().get("click"));
            var capture = runtime.actions().capture(raw, increment);
            assertNotNull(capture);
            assertTrue(runtime.actions().dispatchCaptured(capture, click(increment)));
            assertEquals(3, model.get().intValue());
            assertEquals(1L, model.revision());
            assertEquals(1L, control.binding().readCommands().acceptedThrough());
            assertFalse(runtime.actions().dispatchCaptured(capture, click(increment)));
            int before = calls.get();
            assertFalse(runtime.actions().dispatch("@mounted.2.inc:01", click(increment)));
            assertEquals(before, calls.get());
            publish(runtime, instance, module, control.snapshot());
            assertSame(increment, runtime.root().children().getLast());
            assertTrue(increment.state().disabled());
            assertFalse(decrement.state().disabled());
            String down = decrement.events().get("click");
            var edit = control.binding().begin(1);
            assertNotNull(edit);
            assertEquals(UiSettingBinding.Result.PREVIEWED, control.binding().preview(edit, 1));
            var draft = control.snapshot();
            assertEquals(false, draft.get("canIncrement"));
            assertEquals(false, draft.get("canDecrement"));
            assertFalse(runtime.actions().dispatch(down, click(decrement)));
            assertEquals(UiSettingBinding.Result.CANCELLED, control.binding().cancel(edit));
            writable.set(false);
            assertFalse(runtime.actions().dispatch(down, click(decrement)));
            available.set(false);
            assertNull(control.snapshot());
            assertFalse(runtime.actions().dispatch(down, click(decrement)));
            available.set(true);
            writable.set(true);
            assertTrue(runtime.actions().dispatch(down, click(decrement)));
            assertEquals(2, model.get().intValue());
            assertEquals(2L, model.revision());
            runtime.setTree(null);
            assertFalse(identity.isMounted());
            assertNull(control.snapshot());
            assertFalse(runtime.actions().isCurrent(capture));
        } finally { runtime.releaseDocument(); }
    }
}
