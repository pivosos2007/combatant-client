/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntimeException;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiMixedComponentTest {
    private record Model(String key, UiScriptRenderContext script) { }

    private static UiScriptRenderContext context(String id, String label) {
        return new UiScriptRenderContext(1, 0, 0, 100, 100, new UiProps(Map.of("id", id, "label", label)));
    }

    private static UiScriptModule module(String source) throws Exception {
        var id = UiScriptModuleId.of("combatant:test/mixed.js");
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, source)), id);
    }

    @Test
    void javaDefinitionsComposeAndUseExistingSemanticGrammar() {
        UiComponent<String> label = value -> UiNodeSpec.text("native", value, UiStyle.DEFAULT);
        UiComponent<String> component = label.named("Inner", value -> "i")
                .named("Outer", value -> "\uD83D\uDE00");
        var registry = new UiComponentRegistry<String>();
        registry.register("Label", component);
        var root = registry.create("Label", "x", "hello");
        assertEquals("@component:5:Label:1:x:@component:5:Outer:2:\uD83D\uDE00:@component:5:Inner:1:i:", root.key());
        assertEquals("@component:5:Label:1:x:", UiComponentIdentity.siblingKey(root.key()));
        assertEquals("hello", root.props().string("text", ""));
        assertThrows(UiRuntimeException.class, () -> registry.register("Label", label));
        assertThrows(UiRuntimeException.class, () -> registry.get("Missing"));
        assertThrows(IllegalArgumentException.class, () -> label.named("\u00A0", value -> ""));
        UiComponent<String> malformed = value -> UiNodeSpec.text("@component:broken", value, UiStyle.DEFAULT);
        assertThrows(IllegalArgumentException.class, () -> malformed.named("Wrapper", value -> "").render("x"));
        var wrapped = component.wrap((value, child) -> UiNodeSpec.panel("panel", UiStyle.DEFAULT, child)).render("hi");
        assertEquals("panel", wrapped.key());
        assertEquals("hi", wrapped.children().getFirst().props().string("text", ""));
    }

    @Test
    void scriptAndJavaDefinitionsShareRegistryAndNestedIdentity() throws Exception {
        var module = module("""
                const Label = ui.component('JsLabel', {}, (props, scope) =>
                  ui.button({key: scope.key, text: props.label, onClick: 'test:activate'}));
                export function render(ctx) { return Label({key: ctx.props.id, label: ctx.props.label}); }
                """);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance(); var other = engine.openInstance()) {
            UiScriptComponent script = UiScriptComponent.bind(instance, module);
            UiComponent<Model> composed = script.mapContext(Model::script).named("JavaOuter", Model::key);
            var registry = new UiComponentRegistry<Model>();
            registry.register("Mixed", composed);
            registry.register("Native", model -> UiNodeSpec.text("text", model.key(), UiStyle.DEFAULT));
            var model = new Model("a", context("row", "hello"));
            var root = registry.create("Mixed", "p", model);
            assertEquals("@component:5:Mixed:1:p:@component:9:JavaOuter:1:a:@component:7:JsLabel:3:row:", root.key());
            assertEquals("test:activate", root.events().get("click"));
            assertTrue(root.isDetachedSnapshot());
            assertEquals("hello", root.props().string("text", ""));
            assertEquals(root.key(), registry.create("Mixed", "p", new Model("a", context("row", "changed"))).key());
            assertEquals("a", registry.create("Native", "p", model).props().string("text", ""));
            var independent = UiScriptComponent.bind(other, module).render(context("row", "independent"));
            assertEquals("independent", independent.props().string("text", ""));
            assertEquals("hello", root.props().string("text", ""));
            var broken = module("export function render() { throw new Error('test failure'); }");
            assertThrows(UiRuntimeException.class, () -> UiScriptComponent.bind(other, broken).render(model.script()));
        }
    }
}
