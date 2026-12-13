/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptMountedActionsTest {
    private static final String ARGUMENT = "  row:9007199254740993:😀";
    private static final UiPointerEvent LEFT = new UiPointerEvent(10, 10, 0);
    private static final String SOURCE = """
            import { ui } from '../api/ui.js';
            import { actions } from '../api/actions.js';
            const Inner = ui.component('Inner', {}, (props, scope) => ui.button({key:scope.key,
              onClick:actions.mounted('activate', {argument:props.argument}),
              onSecondaryClick:actions.mounted('activate', {hops:1,argument:props.argument})}));
            const Outer = ui.component('Outer', {}, props => Inner({key:'inner',argument:props.argument}));
            export function render(ctx) {
              return ui.column({key:'root',children:ctx.props.keys.map(key=>Outer({key,argument:ctx.props.argument}))});
            }
            """;

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/mounted-actions.js");
        var library = UiScriptModuleId.of("combatant:api/actions.js");
        try (var stream = Objects.requireNonNull(UiScriptMountedActionsTest.class
                .getResourceAsStream("/assets/combatant/ui/api/actions.js"))) {
            String source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(
                    Map.of(entry, SOURCE, library, source)), entry);
        }
    }

    private static void publish(UiRuntime runtime, UiScriptEngine.Instance instance, UiScriptModule module,
                                String argument, String... keys) {
        var props = new UiProps(Map.of("keys", List.of(keys), "argument", argument));
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40, props));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        assertNotNull(result.root());
        assertTrue(result.root().isDetachedSnapshot());
        runtime.setTree(result.root());
    }

    private static void register(UiRuntime runtime, UiComponentIdentity owner, AtomicInteger calls) {
        runtime.actions().scoped(owner.owner()).registerMounted(owner, "activate", UiPointerEvent.class,
                ref -> ARGUMENT.equals(ref.argument()), (context, pointer) -> {
                    assertEquals("@mounted", context.ref().namespace());
                    assertEquals(ARGUMENT, context.ref().argument());
                    assertSame(LEFT, pointer);
                    calls.incrementAndGet();
                    return true;
                });
    }

    private static UiActionContext event(UiNode node) { return new UiActionContext(node, null, LEFT); }

    @Test void scriptReferencesResolveTypedMountedOwnersWithoutFallback() throws Exception {
        var module = module();
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            publish(runtime, instance, module, ARGUMENT, "a", "b");
            var a = runtime.root().children().get(0);
            var b = runtime.root().children().get(1);
            assertEquals(2, a.componentIdentities().size());
            var outerA = a.componentIdentities().get(0);
            var innerA = a.componentIdentities().get(1);
            var innerB = b.componentIdentities().get(1);
            var outerCalls = new AtomicInteger();
            var aCalls = new AtomicInteger();
            var bCalls = new AtomicInteger();
            String primary = a.events().get("click");
            String secondary = a.events().get("secondaryClick");
            assertEquals("@mounted.activate:" + ARGUMENT, primary);
            assertEquals("@mounted.1.activate:" + ARGUMENT, secondary);
            register(runtime, outerA, outerCalls);
            assertFalse(runtime.actions().dispatch(primary, event(a)));
            assertTrue(runtime.actions().dispatch(secondary, event(a)));
            register(runtime, innerA, aCalls);
            register(runtime, innerB, bCalls);
            assertFalse(runtime.actions().dispatch(primary, new UiActionContext(a, null, "wrong event")));
            assertFalse(runtime.actions().dispatch("@mounted.activate:other", event(a)));
            assertTrue(runtime.actions().dispatch(primary, event(a)));
            assertTrue(runtime.actions().dispatch(b.events().get("click"), event(b)));
            var capture = runtime.actions().capture(primary, a);
            assertNotNull(capture);
            assertFalse(runtime.actions().dispatchCaptured(capture, event(b)));
            publish(runtime, instance, module, ARGUMENT, "b", "a");
            assertSame(a, runtime.root().children().get(1));
            assertTrue(runtime.actions().dispatchCaptured(capture, event(a)));
            publish(runtime, instance, module, "wrong", "b", "a");
            assertFalse(runtime.actions().dispatch(a.events().get("click"), event(a)));
            publish(runtime, instance, module, ARGUMENT, "b");
            assertFalse(innerA.isMounted());
            assertFalse(runtime.actions().isCurrent(capture));
            assertFalse(runtime.actions().dispatchCaptured(capture, event(a)));
            assertEquals(1, outerCalls.get());
            assertEquals(2, aCalls.get());
            assertEquals(1, bCalls.get());
        } finally { runtime.releaseDocument(); }
    }
}
