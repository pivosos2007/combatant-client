/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptSelectTest {
    private static final String ID = "選😀:window";
    private static final long EXACT = 9007199254740993L;
    private static final UiVirtualCollectionKeys KEYS = new UiVirtualCollectionKeys(ID);
    private static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("rows", UiScriptDataStore.Kind.VALUE));

    private static UiScriptModule module(boolean virtual) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/select-contract.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import { ui } from '../api/ui.js';
                import { comboBox } from '../api/select.js';
                const Combo = comboBox.define('Combo', {
                  %s
                  presentTrigger:()=>({style:{height:20},children:'toggle'}),
                  presentQuery:p=>({children:p.query}),
                  presentOption:p=>({style:{height:20},children:ui.text({text:String(p.item.id)})})
                });
                export function render(ctx) {
                  return ui.panel({key:'root',children:Combo({key:'combo',selected:9007199254740993n,
                    selectedText:'selected',query:ctx.props.query??'',onFocus:'@mounted.1.focus',
                    onToggle:'@mounted.1.toggle',open:ctx.props.open??true,readOnly:ctx.props.readOnly??false,
                    items:ctx.props.rows??[],optionsStyle:{width:100,height:40}})});
                }
                """.formatted(virtual ? "virtualId:'選😀:window'," : ""));
        for (String file : new String[]{"select.js", "choice.js", "collection.js", "layout.js", "layout-size.js",
                "control.js", "interaction.js", "text-field.js", "menu.js", "action-group.js",
                "collection-actions.js", "portal.js", "virtual-navigation.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptSelectTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static Map<String, Object> row(long id, boolean virtual) {
        return Map.of("id", id, "onClick", "@mounted." + (virtual ? 2 : 3) + ".pick:" + id);
    }

    private static UiNodeSpec render(UiScriptEngine.Instance instance, UiScriptModule module, UiProps props) {
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 100, props));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        assertTrue(result.root().isDetachedSnapshot());
        return result.root();
    }

    @Test void eagerAndVirtualOptionsResolveTheSameOwnerAndCloseRetiresCapturedActions() throws Exception {
        for (boolean virtual : new boolean[]{false, true}) {
            var module = module(virtual);
            try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
                var runtime = new UiRuntime();
                var rows = List.of(row(1, virtual), row(EXACT, virtual));
                var props = new UiProps(Map.of("rows", rows, "query", "1e-"));
                try {
                    runtime.setTree(render(instance, module, props));
                    var combo = runtime.root().children().getFirst();
                    var header = combo.children().getFirst();
                    var focus = header.children().getFirst();
                    var trigger = header.children().get(1);
                    var list = combo.children().get(1);
                    var direct = list.children().get(1);
                    var option = virtual ? direct.children().getFirst() : direct;
                    var identity = combo.componentIdentities().getFirst();
                    var calls = new ArrayList<String>();
                    var scope = runtime.actions().scoped(identity.owner());
                    for (String name : List.of("focus", "toggle", "pick")) {
                        scope.registerMounted(identity, name, UiPointerEvent.class, ref -> true,
                                (ctx, pointer) -> calls.add(name + ":" + ctx.ref().argument()));
                    }
                    var pointer = new UiPointerEvent(0, 0, 0);
                    assertEquals("1e-", focus.children().getFirst().props().get("text"));
                    assertTrue(runtime.actions().dispatch("@mounted.1.focus", new UiActionContext(focus, null, pointer)));
                    assertTrue(runtime.actions().dispatch("@mounted.1.toggle", new UiActionContext(trigger, null, pointer)));
                    String action = "@mounted." + (virtual ? 2 : 3) + ".pick:" + EXACT;
                    var capture = runtime.actions().capture(action, option);
                    assertNotNull(capture);
                    assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(option, null, pointer)));
                    assertEquals(List.of("focus:", "toggle:", "pick:" + EXACT), calls);
                    runtime.setTree(render(instance, module, new UiProps(Map.of("rows", rows, "readOnly", true))));
                    assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(option, null, pointer)));
                    runtime.setTree(render(instance, module, new UiProps(Map.of("open", false))));
                    assertSame(combo, runtime.root().children().getFirst());
                    assertSame(trigger, combo.children().getFirst().children().get(1));
                    assertEquals(1, combo.children().size());
                    assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(option, null, pointer)));
                } finally { runtime.releaseDocument(); }
            }
        }
    }

    @Test void nativeWindowPreservesTypedKeysAndOffscreenSelection() throws Exception {
        var module = module(true);
        var rootScope = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
        var producer = new OwnerScope(UiScriptSelectTest.class, OwnerScope.Lifetime.FEATURE, () -> true);
        var document = new OwnerScope(UiRuntime.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            new UiScriptSources().start(rootScope);
            var registration = UiScriptSources.register(producer, SCHEMA);
            try (var update = registration.begin(0)) {
                update.setValue(0, List.of(row(1, true), row(2, true), row(EXACT, true), row(4, true)));
                update.commit();
            }
            runtime.setTree(render(instance, module, UiProps.EMPTY));
            var owner = runtime.root().children().getFirst().children().get(1);
            assertEquals(UiNodeType.SCROLL, owner.type());
            assertTrue(owner.children().isEmpty());
            owner.setBounds(new UiBounds(0, 0, 100, 40));
            var viewport = owner.state().virtualViewport(false);
            viewport.replace(new String[0], new float[0], 0, false, 40);
            viewport.setNaturalMeasurement(true);
            var window = new UiVirtualWindowBinding(runtime, owner, 0);
            try {
                var definition = new UiVirtualCollectionSource(registration.view(), 0, new int[0], new int[0],
                        KEYS.indexFactory(0, (item, snapshot) -> ((Map<?, ?>) item).get("id"),
                                (item, snapshot) -> 20, 0, false));
                try (var binding = definition.bind(document, window)) {
                    assertTrue(binding.synchronize());
                    var first = window.sample();
                    assertEquals(2, first.size());
                    var tree = render(instance, module, UiProps.fromDetachedSnapshot(binding.project(first)));
                    var projected = tree.children().getFirst().children().get(1).children();
                    assertTrue(first.matches(projected));
                    for (var direct : projected) {
                        var values = (Map<?, ?>) direct.children().getFirst().props().get("stateValues");
                        assertEquals(false, values.get("selected"));
                    }
                    assertTrue(window.accepts(first, tree));
                    window.publish(first, tree);
                    binding.observePublication();
                    var overlap = owner.children().get(1);
                    owner.state().setScroll(0, 20);
                    var second = window.sample();
                    assertEquals(1, second.first());
                    var next = render(instance, module, UiProps.fromDetachedSnapshot(binding.project(second)));
                    var nextRows = next.children().getFirst().children().get(1).children();
                    assertTrue(second.matches(nextRows));
                    assertEquals(KEYS.key(EXACT), nextRows.get(1).key());
                    var selected = nextRows.get(1).children().getFirst();
                    assertEquals(true, ((Map<?, ?>) selected.props().get("stateValues")).get("selected"));
                    assertEquals(Long.toString(EXACT), selected.children().getFirst().props().get("text"));
                    assertTrue(window.accepts(second, next));
                    window.publish(second, next);
                    binding.observePublication();
                    assertSame(overlap, owner.children().getFirst());
                }
            } finally { window.release(); }
        } finally {
            try { runtime.releaseDocument(); }
            finally { document.close(); producer.close(); rootScope.close(); }
        }
    }
}
