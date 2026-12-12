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
import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyleResolver;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptVirtualCollectionAuthoringTest {
    private static final String ID = "界😀:items";
    private static final UiVirtualCollectionKeys KEYS = new UiVirtualCollectionKeys(ID);
    private static final long EXACT = 9007199254740993L;
    private static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("rows", UiScriptDataStore.Kind.VALUE),
            new UiScriptDataStore.Field("label", UiScriptDataStore.Kind.VALUE),
            new UiScriptDataStore.Field("estimate", UiScriptDataStore.Kind.FLOAT),
            new UiScriptDataStore.Field("unrelated", UiScriptDataStore.Kind.INT));

    private static UiScriptModule module(String source) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/virtual-authoring.js");
        var sources = new java.util.HashMap<UiScriptModuleId, String>();
        sources.put(entry, source);
        for (String file : new String[]{"collection.js", "control.js", "interaction.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptVirtualCollectionAuthoringTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static final String SOURCE = """
            import { collection } from '../api/collection.js';
            import { ui } from '../api/ui.js';
            const Row = ui.component('NestedRow', {}, (props, scope) => ui.button({key:scope.key,
              onClick:'test:row', style:{height:20}, children:ui.text({text:props.label,interactive:false})}));
            const List = collection.virtual('界😀:items', 'y', item => item,
              (item, key, label) => Row({key:'body',label:label + ':' + typeof key + ':' + String(item)}));
            export function render(ctx) {
              return ui.panel({key:'root', children:List({key:'list', items:ctx.props.rows ?? [],
                context:ctx.props.label ?? 'bootstrap', style:{width:100,height:40}, smoothScroll:false})});
            }
            """;

    private static UiNodeSpec render(UiScriptEngine.Instance instance, UiScriptModule module, UiProps props) {
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40, props));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        assertNotNull(result.root());
        assertTrue(result.root().isDetachedSnapshot());
        return result.root();
    }

    @Test void exactTransportKindsAndUtf16NamespaceMatchJavaScript() throws Exception {
        var inputs = List.of("1", 1, 1L, BigInteger.ONE, EXACT, Long.MAX_VALUE, Long.MIN_VALUE,
                -0.0, 9007199254740991L, "😀:\u00a0");
        var source = module("""
                import { collection } from '../api/collection.js';
                export function render(ctx) {
                  return {type:'panel', children:ctx.props.keys.map((key,i) =>
                    ({type:'text', key:String(i), text:collection.virtualKey('界😀:items', key)}))};
                }
                """);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var root = render(instance, source, UiProps.of("keys", inputs));
            for (int i = 0; i < inputs.size(); i++) {
                assertEquals(KEYS.key(inputs.get(i)), root.children().get(i).props().string("text", ""));
            }
        }
        assertEquals("@collection:virtual:2:😀:n:1", new UiVirtualCollectionKeys("😀").key(1));
        assertNotEquals(KEYS.key(1L), KEYS.key(BigInteger.ONE));
        assertNotEquals(KEYS.key(1L), KEYS.key("1"));
        assertEquals(KEYS.key(0L), KEYS.key(-0.0));
        assertThrows(IllegalArgumentException.class, () -> KEYS.key(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> KEYS.key(0.5));
        assertThrows(IllegalArgumentException.class, () -> KEYS.key(9007199254740992.0));
        assertThrows(IllegalArgumentException.class, () -> KEYS.key("\uFEFF\u00A0"));
        assertThrows(IllegalArgumentException.class, () -> KEYS.key((Object) null));
        assertThrows(IllegalArgumentException.class, () -> KEYS.key(true));
        assertThrows(IllegalArgumentException.class, () -> new UiVirtualCollectionKeys("\u3000"));
    }

    @Test void nativeSourceProjectsAndPublishesOnlyScriptAuthoredWindow() throws Exception {
        var module = module(SOURCE);
        var rootScope = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
        var producer = new OwnerScope(UiScriptVirtualCollectionAuthoringTest.class, OwnerScope.Lifetime.FEATURE, () -> true);
        var document = new OwnerScope(UiRuntime.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            new UiScriptSources().start(rootScope);
            var registration = UiScriptSources.register(producer, SCHEMA);
            try (var update = registration.begin(0)) {
                update.setValue(0, new long[]{1, EXACT, EXACT + 1, 4, 5, 6});
                update.setValue(1, "label");
                update.setFloat(2, 20);
                update.setInt(3, 42);
                update.commit();
            }
            runtime.setTree(render(instance, module, UiProps.EMPTY));
            var owner = runtime.root().children().getFirst();
            assertEquals(UiNodeType.SCROLL, owner.type());
            assertEquals(UiOverflow.SCROLL_Y, owner.style().overflow());
            assertTrue(owner.style().clip());
            assertTrue(owner.children().isEmpty());
            owner.setBounds(new UiBounds(0, 0, 100, 40));
            var viewport = owner.state().virtualViewport(false);
            viewport.replace(new String[0], new float[0], 0, false, 40);
            viewport.setNaturalMeasurement(true);
            var window = new UiVirtualWindowBinding(runtime, owner, 0);
            try {
                var definition = new UiVirtualCollectionSource(registration.view(), 0, new int[]{1}, new int[]{2},
                        KEYS.indexFactory(0, (row, snapshot) -> row, (row, snapshot) -> snapshot.getFloat(2), 0, false));
                try (var binding = definition.bind(document, window)) {
                    assertTrue(binding.synchronize());
                    var first = window.sample();
                    assertEquals(2, first.size());
                    var projection = binding.project(first);
                    assertEquals(List.of(1L, EXACT), projection.get("rows"));
                    assertFalse(projection.isPresent(2));
                    assertFalse(projection.isPresent(3));
                    var tree = render(instance, module, UiProps.fromDetachedSnapshot(projection));
                    var rows = tree.children().getFirst().children();
                    assertTrue(first.matches(rows));
                    assertTrue(window.accepts(first, tree));
                    assertEquals(KEYS.key(EXACT), rows.get(1).key());
                    assertEquals("test:row", rows.get(1).children().getFirst().events().get("click"));
                    assertTrue(viewport.acceptsNaturalItemStyle(new UiStyleResolver(null).resolve(rows.get(1))));
                    window.publish(first, tree);
                    binding.observePublication();
                    assertEquals(first.generation(), viewport.generation());
                    assertEquals(6, viewport.size());
                    assertEquals(2, owner.children().size());
                    var overlap = owner.children().get(1);
                    owner.state().setScroll(0, 20);
                    var second = window.sample();
                    assertNotSame(first, second);
                    assertEquals(1, second.first());
                    assertFalse(window.accepts(first, tree));
                    var next = render(instance, module, UiProps.fromDetachedSnapshot(binding.project(second)));
                    assertTrue(window.accepts(second, next));
                    window.publish(second, next);
                    binding.observePublication();
                    assertSame(overlap, owner.children().getFirst());
                    assertEquals(2, owner.children().size());
                    assertEquals(KEYS.key(EXACT + 1), owner.children().get(1).key());
                    // Stage a changed source, but reject its result if another revision wins.
                    try (var update = registration.begin(registration.view().snapshot().revision())) {
                        update.setValue(0, new long[]{10, 11, 12});
                        update.commit();
                    }
                    assertTrue(binding.synchronize());
                    var stale = window.sample();
                    var staleTree = render(instance, module, UiProps.fromDetachedSnapshot(binding.project(stale)));
                    try (var update = registration.begin(registration.view().snapshot().revision())) {
                        update.setValue(0, new long[]{20, 21, 22});
                        update.commit();
                    }
                    assertTrue(binding.synchronize());
                    var newest = window.sample();
                    assertFalse(window.accepts(stale, staleTree));
                    assertNotEquals(stale.generation(), newest.generation());
                    var newestTree = render(instance, module, UiProps.fromDetachedSnapshot(binding.project(newest)));
                    assertTrue(window.accepts(newest, newestTree));
                    window.publish(newest, newestTree);
                    binding.observePublication();
                    assertEquals(newest.generation(), viewport.generation());
                    assertEquals(3, viewport.size());
                }
            } finally { window.release(); }
        } finally {
            try { runtime.releaseDocument(); }
            finally { document.close(); producer.close(); rootScope.close(); }
        }
    }
}
