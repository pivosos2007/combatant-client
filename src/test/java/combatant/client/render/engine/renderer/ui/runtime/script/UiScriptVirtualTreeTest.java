/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptVirtualTreeTest {
    private static final String ID = "樹😀:rows";
    private static final long EXACT = 9007199254740993L;
    private static final UiVirtualCollectionKeys KEYS = new UiVirtualCollectionKeys(ID);
    private static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("rows", UiScriptDataStore.Kind.VALUE),
            new UiScriptDataStore.Field("selectedKeys", UiScriptDataStore.Kind.VALUE));
    private static final String SOURCE = """
            import { collection } from '../api/collection.js';
            import { ui } from '../api/ui.js';
            const Row = ui.component('TreeRow', {}, (props, scope) => ui.button({key:scope.key,
              onClick:props.expandable?'test:expand':undefined, style:{height:20},
              children:ui.text({text:props.label,interactive:false})}));
            const Tree = collection.virtualTree('樹😀:rows', item=>item.id, {
              stateOf: item=>item,
              render: (item,key,state)=>Row({key:'body',expandable:state.expandable,
                label:state.depth+':'+state.expanded+':'+typeof key+':'+String(key)+':'+state.selected})
            });
            export function render(ctx) {
              return ui.panel({key:'root',children:Tree({key:'tree',items:ctx.props.rows??[],
                selectedKeys:ctx.props.selectedKeys??[], style:{width:100,height:40},smoothScroll:false})});
            }
            """;

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/virtual-tree.js");
        var sources = new java.util.HashMap<UiScriptModuleId, String>();
        sources.put(entry, SOURCE);
        for (String file : new String[]{"collection.js", "control.js", "interaction.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptVirtualTreeTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static Map<String, Object> row(long id, int depth, boolean expandable, boolean expanded) {
        return Map.of("id", id, "depth", depth, "expandable", expandable, "expanded", expanded);
    }

    private static UiNodeSpec render(UiScriptEngine.Instance instance, UiScriptModule module, UiProps props) {
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40, props));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        assertNotNull(result.root());
        assertTrue(result.root().isDetachedSnapshot());
        return result.root();
    }

    private static String label(UiNodeSpec direct) {
        return direct.children().getFirst().children().getFirst().props().string("text", "");
    }

    @Test void projectedDescendantsDoNotRequireParentsAndCollapsePublishesNewIndex() throws Exception {
        var module = module();
        var rootScope = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
        var producer = new OwnerScope(UiScriptVirtualTreeTest.class, OwnerScope.Lifetime.FEATURE, () -> true);
        var document = new OwnerScope(UiRuntime.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            new UiScriptSources().start(rootScope);
            var registration = UiScriptSources.register(producer, SCHEMA);
            try (var update = registration.begin(0)) {
                update.setValue(0, List.of(row(1, 0, true, true), row(EXACT, 1, true, true),
                        row(EXACT + 1, 2, false, false), row(4, 0, false, false)));
                update.setValue(1, List.of(EXACT + 1));
                update.commit();
            }
            runtime.setTree(render(instance, module, UiProps.EMPTY));
            var owner = runtime.root().children().getFirst();
            assertEquals(UiNodeType.SCROLL, owner.type());
            assertTrue(owner.children().isEmpty());
            owner.setBounds(new UiBounds(0, 0, 100, 40));
            var viewport = owner.state().virtualViewport(false);
            viewport.replace(new String[0], new float[0], 0, false, 40);
            viewport.setNaturalMeasurement(true);
            var window = new UiVirtualWindowBinding(runtime, owner, 0);
            try {
                var definition = new UiVirtualCollectionSource(registration.view(), 0, new int[]{1}, new int[0],
                        KEYS.indexFactory(0, (item, snapshot) -> ((Map<?, ?>) item).get("id"),
                                (item, snapshot) -> 20, 0, false));
                try (var binding = definition.bind(document, window)) {
                    assertTrue(binding.synchronize());
                    var first = window.sample();
                    assertEquals(2, first.size());
                    var tree = render(instance, module, UiProps.fromDetachedSnapshot(binding.project(first)));
                    var rows = tree.children().getFirst().children();
                    assertTrue(first.matches(rows));
                    assertEquals("0:true:number:1:false", label(rows.getFirst()));
                    assertEquals("1:true:bigint:" + EXACT + ":false", label(rows.get(1)));
                    assertEquals("test:expand", rows.get(1).children().getFirst().events().get("click"));
                    assertTrue(window.accepts(first, tree));
                    window.publish(first, tree);
                    binding.observePublication();
                    var overlap = owner.children().get(1);
                    owner.state().setScroll(0, 20);
                    var second = window.sample();
                    assertEquals(1, second.first());
                    var next = render(instance, module, UiProps.fromDetachedSnapshot(binding.project(second)));
                    var nextRows = next.children().getFirst().children();
                    assertTrue(second.matches(nextRows));
                    assertEquals("1:true:bigint:" + EXACT + ":false", label(nextRows.getFirst()));
                    assertEquals("2:false:bigint:" + (EXACT + 1) + ":true", label(nextRows.get(1)));
                    assertFalse(nextRows.get(1).children().getFirst().events().containsKey("click"));
                    assertTrue(window.accepts(second, next));
                    window.publish(second, next);
                    binding.observePublication();
                    assertSame(overlap, owner.children().getFirst());
                    // Selection-only changes use the existing context-field projection. A new
                    // ticket must carry the new selection, without replacing surviving row identities.
                    try (var update = registration.begin(registration.view().snapshot().revision())) {
                        update.setValue(1, List.of(EXACT));
                        update.commit();
                    }
                    assertTrue(binding.synchronize());
                    var selected = window.sample();
                    assertNotEquals(second.generation(), selected.generation());
                    assertFalse(window.accepts(second, next));
                    var selectionTree = render(instance, module, UiProps.fromDetachedSnapshot(binding.project(selected)));
                    assertTrue(window.accepts(selected, selectionTree));
                    var selectedRows = selectionTree.children().getFirst().children();
                    assertEquals("1:true:bigint:" + EXACT + ":true", label(selectedRows.getFirst()));
                    assertEquals("2:false:bigint:" + (EXACT + 1) + ":false", label(selectedRows.get(1)));
                    window.publish(selected, selectionTree);
                    binding.observePublication();
                    assertSame(overlap, owner.children().getFirst());
                    try (var update = registration.begin(registration.view().snapshot().revision())) {
                        update.setValue(0, List.of(row(1, 0, true, false), row(4, 0, false, false)));
                        update.commit();
                    }
                    assertTrue(binding.synchronize());
                    var collapsed = window.sample();
                    assertNotEquals(selected.generation(), collapsed.generation());
                    assertFalse(window.accepts(selected, selectionTree));
                    var replacement = render(instance, module, UiProps.fromDetachedSnapshot(binding.project(collapsed)));
                    assertTrue(window.accepts(collapsed, replacement));
                    assertEquals("0:false:number:1:false", label(replacement.children().getFirst().children().getFirst()));
                    window.publish(collapsed, replacement);
                    binding.observePublication();
                    assertEquals(2, viewport.size());
                    assertEquals(KEYS.key(1L), owner.children().getFirst().key());
                    assertEquals(KEYS.key(4L), owner.children().get(1).key());
                }
            } finally { window.release(); }
        } finally {
            try { runtime.releaseDocument(); }
            finally { document.close(); producer.close(); rootScope.close(); }
        }
    }
}
