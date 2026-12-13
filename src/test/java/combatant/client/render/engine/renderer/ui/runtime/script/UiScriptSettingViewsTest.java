/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptSettingViewsTest {
    private static final UiPointerEvent LEFT = new UiPointerEvent(10, 10, 0);
    private static final String SOURCE = """
            import { ui } from '../api/ui.js';
            import { settings } from '../api/settings.js';
            const Toggle = ui.component('Toggle', {}, (props, scope) => {
              const p = settings.toggle(props.view, 'toggle');
              return p === null ? ui.panel({key:scope.key, interactive:false}) :
                ui.button({key:scope.key, disabled:p.disabled, onClick:p.onClick, text:String(p.selected)});
            });
            export function render(ctx) {
              return ui.column({key:'root', children:ctx.props.keys.map(key=>Toggle({key,view:ctx.props[key]}))});
            }
            """;

    private static String resource(String name) throws Exception {
        try (var stream = Objects.requireNonNull(UiScriptSettingViewsTest.class
                .getResourceAsStream("/assets/combatant/ui/api/" + name))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/setting-views.js");
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(entry, SOURCE,
                UiScriptModuleId.of("combatant:api/settings.js"), resource("settings.js"),
                UiScriptModuleId.of("combatant:api/actions.js"), resource("actions.js"))), entry);
    }

    private static void publish(UiRuntime runtime, UiScriptEngine.Instance instance, UiScriptModule module,
                                Map<String, Object> a, Map<String, Object> b, String... keys) {
        var props = new java.util.HashMap<String, Object>();
        props.put("keys", List.of(keys));
        props.put("a", a);
        props.put("b", b);
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40, new UiProps(props)));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        assertTrue(result.root().isDetachedSnapshot());
        runtime.setTree(result.root());
    }

    private static UiActionContext event(UiNode node) { return new UiActionContext(node, null, LEFT); }

    @Test void snapshotPreservesExactScalarAndUnnormalizedDraftWithoutPublishing() {
        var model = new NumberValue<>("wide", 9007199254740993L, Long.MIN_VALUE, Long.MAX_VALUE);
        try (var owner = new OwnerScope(UiScriptSettingViewsTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var binding = UiSettingBinding.open(owner, model, Long.class, () -> true, () -> true);
            var first = UiScriptSettingViews.snapshot(binding);
            assertEquals(9007199254740993L, first.get("committed"));
            var edit = binding.begin(0);
            assertEquals(UiSettingBinding.Result.PREVIEWED, binding.preview(edit, Long.MAX_VALUE));
            var draft = UiScriptSettingViews.snapshot(binding);
            assertEquals(9007199254740993L, draft.get("committed"));
            assertEquals(Long.MAX_VALUE, draft.get("display"));
            assertEquals(true, draft.get("editing"));
            assertEquals(0L, model.revision());
            assertThrows(UnsupportedOperationException.class, () -> draft.put("display", 0L));
            model.setSensitive(true);
            assertNull(UiScriptSettingViews.snapshot(binding));
            assertEquals(9007199254740993L, first.get("display"));
        }
    }

    @Test void nativeBooleanToggleRoundTripRejectsStaleRevisionAndRetiredCapture() throws Exception {
        var runtime = new UiRuntime();
        var model = new BooleanValue("toggle", false);
        var visible = new AtomicBoolean(true);
        var writable = new AtomicBoolean(true);
        var module = module();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            // Bootstrap logical identities before binding. Null supplies passive placeholders.
            publish(runtime, instance, module, null, null, "a", "b");
            var identityA = runtime.root().children().get(0).componentIdentities().getFirst();
            var identityB = runtime.root().children().get(1).componentIdentities().getFirst();
            var a = UiScriptSettingViews.openBooleanToggle(runtime.actions(), identityA, "toggle", model,
                    visible::get, writable::get);
            var b = UiScriptSettingViews.openBooleanToggle(runtime.actions(), identityB, "toggle", model,
                    () -> true, () -> true);
            publish(runtime, instance, module, UiScriptSettingViews.snapshot(a), UiScriptSettingViews.snapshot(b), "a", "b");
            var nodeA = runtime.root().children().get(0);
            var nodeB = runtime.root().children().get(1);
            assertSame(identityA, nodeA.componentIdentities().getFirst());
            String raw = nodeA.events().get("click");
            assertEquals("@mounted.toggle:0", raw);
            var capture = runtime.actions().capture(raw, nodeA);
            assertNotNull(capture);
            assertFalse(runtime.actions().dispatchCaptured(capture, event(nodeB)));
            assertFalse(runtime.actions().dispatch(raw, new UiActionContext(nodeA, null, "wrong event")));
            assertFalse(runtime.actions().dispatch(raw, new UiActionContext(nodeA, null, new UiPointerEvent(0, 0, 1))));
            for (String invalid : List.of("", "01", "-1", "+0", "9223372036854775808")) {
                assertFalse(runtime.actions().dispatch("@mounted.toggle:" + invalid, event(nodeA)));
            }
            assertTrue(runtime.actions().dispatchCaptured(capture, event(nodeA)));
            assertTrue(model.get());
            assertEquals(1L, model.revision());
            assertEquals(1L, a.readCommands().acceptedThrough());
            assertFalse(runtime.actions().dispatch(raw, event(nodeB)));
            assertFalse(runtime.actions().dispatchCaptured(capture, event(nodeA)));
            publish(runtime, instance, module, UiScriptSettingViews.snapshot(a), UiScriptSettingViews.snapshot(b), "b", "a");
            assertSame(nodeA, runtime.root().children().get(1));
            assertEquals("true", nodeA.props().string("text", ""));
            String next = nodeA.events().get("click");
            assertEquals("@mounted.toggle:1", next);
            var edit = a.begin(1);
            assertNotNull(edit);
            assertEquals(UiSettingBinding.Result.PREVIEWED, a.preview(edit, false));
            assertFalse(runtime.actions().dispatch(next, event(nodeA)));
            assertEquals(UiSettingBinding.Result.CANCELLED, a.cancel(edit));
            writable.set(false);
            assertFalse(runtime.actions().dispatch(next, event(nodeA)));
            writable.set(true);
            visible.set(false);
            assertNull(UiScriptSettingViews.snapshot(a));
            assertFalse(runtime.actions().dispatch(next, event(nodeA)));
            visible.set(true);
            assertTrue(runtime.actions().dispatch(next, event(nodeA)));
            assertFalse(model.get());
            assertEquals(2L, model.revision());
            var retire = runtime.actions().capture(next, nodeA);
            assertNotNull(retire);
            publish(runtime, instance, module, null, UiScriptSettingViews.snapshot(b), "b");
            assertFalse(identityA.isMounted());
            assertFalse(runtime.actions().isCurrent(retire));
            assertNull(UiScriptSettingViews.snapshot(a));
        } finally { runtime.releaseDocument(); }
    }
}
