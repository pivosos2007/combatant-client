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
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyleResolver;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptVirtualTableTest {
    private static final String ID = "表😀:table";
    private static final long EXACT = 9007199254740993L;
    private static final UiVirtualCollectionKeys KEYS = new UiVirtualCollectionKeys(ID);
    private static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("rows", UiScriptDataStore.Kind.VALUE),
            new UiScriptDataStore.Field("label", UiScriptDataStore.Kind.VALUE));
    private static final String SOURCE = """
            import { collection } from '../api/collection.js';
            import { ui } from '../api/ui.js';
            const Table = collection.virtualTable('表😀:table', item => item, [
              {id:'name',width:60,header:label=>ui.text({text:label,style:{height:20}}),
                cell:item=>ui.button({onClick:'test:row',style:{height:20},children:ui.text({text:String(item)})})},
              {id:'type',width:30,cell:item=>ui.text({text:typeof item,style:{height:20}})}
            ],{columnGap:4});
            export function render(ctx) {
              const context = ctx.props.label ?? 'bootstrap';
              return ui.column({key:'root', children:[
                Table.Header({key:'header',context,height:ctx.props.headerHeight}),
                Table.Body({key:'body',items:ctx.props.rows ?? [],context,style:{width:100,height:40}})
              ]});
            }
            """;

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/virtual-table.js");
        var sources = new java.util.HashMap<UiScriptModuleId, String>();
        sources.put(entry, SOURCE);
        for (String file : new String[]{"collection.js", "control.js", "interaction.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptVirtualTableTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static UiNodeSpec render(UiScriptEngine.Instance instance, UiScriptModule module, UiProps props) {
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 60, props));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        assertNotNull(result.root());
        assertTrue(result.root().isDetachedSnapshot());
        return result.root();
    }

    @Test void fixedHeaderExtentSurvivesDetachedNativeStyleResolution() throws Exception {
        var module = module();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var styles = new UiStyleResolver(null);
            var first = render(instance, module, UiProps.of("headerHeight", 12));
            var second = render(instance, module, UiProps.of("headerHeight", 28));
            var header = first.children().getFirst();
            var next = second.children().getFirst();
            assertEquals(12f, styles.resolve(header).height().floatValue());
            assertEquals(28f, styles.resolve(next).height().floatValue());
            assertEquals(header.key(), next.key());
            assertEquals(first.children().get(1).key(), second.children().get(1).key());
            assertEquals(styles.resolve(header.children().getFirst()).width(),
                    styles.resolve(next.children().getFirst()).width());
        }
    }

    @Test void headerSurvivesNativeWindowPublicationAndSharesFixedTracks() throws Exception {
        var module = module();
        var rootScope = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
        var producer = new OwnerScope(UiScriptVirtualTableTest.class, OwnerScope.Lifetime.FEATURE, () -> true);
        var document = new OwnerScope(UiRuntime.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            new UiScriptSources().start(rootScope);
            var registration = UiScriptSources.register(producer, SCHEMA);
            try (var update = registration.begin(0)) {
                update.setValue(0, new long[]{1, EXACT, EXACT + 1, 4});
                update.setValue(1, "Column");
                update.commit();
            }
            runtime.setTree(render(instance, module, UiProps.EMPTY));
            var header = runtime.root().children().get(0);
            var owner = runtime.root().children().get(1);
            assertEquals(UiNodeType.ROW, header.type());
            assertEquals(UiNodeType.SCROLL, owner.type());
            assertTrue(owner.children().isEmpty());
            var headerIdentity = header.componentIdentities().getFirst();
            owner.setBounds(new UiBounds(0, 20, 100, 40));
            var viewport = owner.state().virtualViewport(false);
            viewport.replace(new String[0], new float[0], 0, false, 40);
            viewport.setNaturalMeasurement(true);
            var window = new UiVirtualWindowBinding(runtime, owner, 0);
            try {
                var definition = new UiVirtualCollectionSource(registration.view(), 0, new int[]{1}, new int[0],
                        KEYS.indexFactory(0, (row, snapshot) -> row, (row, snapshot) -> 20, 0, false));
                try (var binding = definition.bind(document, window)) {
                    assertTrue(binding.synchronize());
                    var first = window.sample();
                    assertEquals(2, first.size());
                    assertEquals(List.of(1L, EXACT), binding.project(first).get("rows"));
                    var tree = render(instance, module, UiProps.fromDetachedSnapshot(binding.project(first)));
                    var headerSpec = tree.children().get(0);
                    var rows = tree.children().get(1).children();
                    assertTrue(first.matches(rows));
                    assertTrue(window.accepts(first, tree));
                    assertEquals(KEYS.key(EXACT), rows.get(1).key());
                    var row = rows.get(1).children().getFirst();
                    var styles = new UiStyleResolver(null);
                    assertEquals(styles.resolve(headerSpec).gap(), styles.resolve(row).gap());
                    for (int i = 0; i < 2; i++) {
                        assertEquals(headerSpec.children().get(i).key(), row.children().get(i).key());
                        assertEquals(styles.resolve(headerSpec.children().get(i)).width(),
                                styles.resolve(row.children().get(i)).width());
                    }
                    assertEquals("test:row", row.children().getFirst().children().getFirst().events().get("click"));
                    window.publish(first, tree);
                    binding.observePublication();
                    assertSame(header, runtime.root().children().getFirst());
                    assertSame(headerIdentity, header.componentIdentities().getFirst());
                    assertEquals(4, viewport.size());
                    var overlap = owner.children().get(1);
                    owner.state().setScroll(0, 20);
                    var second = window.sample();
                    assertEquals(1, second.first());
                    assertFalse(window.accepts(first, tree));
                    var next = render(instance, module, UiProps.fromDetachedSnapshot(binding.project(second)));
                    assertTrue(window.accepts(second, next));
                    window.publish(second, next);
                    binding.observePublication();
                    assertSame(header, runtime.root().children().getFirst());
                    assertSame(headerIdentity, header.componentIdentities().getFirst());
                    assertSame(overlap, owner.children().getFirst());
                    assertEquals(KEYS.key(EXACT + 1), owner.children().get(1).key());
                }
            } finally { window.release(); }
        } finally {
            try { runtime.releaseDocument(); }
            finally { document.close(); producer.close(); rootScope.close(); }
        }
    }
}
