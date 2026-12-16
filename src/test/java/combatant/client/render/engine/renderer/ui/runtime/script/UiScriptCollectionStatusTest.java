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
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptCollectionStatusTest {
    private static final UiVirtualCollectionKeys KEYS = new UiVirtualCollectionKeys("status");

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/collection-status.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import {ui} from '../api/ui.js';
                import {collection} from '../api/collection.js';
                import {collectionView} from '../api/collection-view.js';
                const Frame = collectionView.defineFrame('CollectionStatus', {
                  presentStatus: status => ui.text({text:status})
                });
                const List = collection.virtual('status','y', item=>item,
                  item=>ui.text({text:String(item), style:{height:20}}));
                export function render(ctx) {
                  return Frame({key:'frame', source:ctx.props.source, style:{width:100,height:40},
                    children:List({key:'viewport',items:ctx.props.rows,style:{width:100,height:40}})});
                }
                """);
        for (String file : new String[]{"collection.js", "collection-view.js", "control.js", "interaction.js",
                "action-group.js", "collection-actions.js", "navigation-route.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptCollectionStatusTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static UiNodeSpec render(UiScriptEngine.Instance instance, UiScriptModule module,
                                     Map<String, Object> source, List<Long> rows) {
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40,
                new UiProps(Map.of("source", source, "rows", rows))));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        assertNotNull(result.root());
        assertTrue(result.root().isDetachedSnapshot());
        return result.root();
    }

    @Test void statusChangesPreserveNativeWindowAndKeepChromeOutsideIndexedRows() throws Exception {
        var module = module();
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var loading = render(instance, module, Map.of("phase", "loading"), List.of());
            assertEquals(2, loading.children().size());
            assertTrue(new UiStyleResolver(null).resolve(loading.children().get(1)).absolute());
            runtime.setTree(loading);
            var frame = runtime.root();
            var owner = frame.children().getFirst();
            assertEquals(UiNodeType.SCROLL, owner.type());
            assertTrue(owner.children().isEmpty());
            var identity = owner.componentIdentities().getFirst();
            owner.setBounds(new UiBounds(0, 0, 100, 40));
            var viewport = owner.state().virtualViewport(false);
            viewport.replace(new String[]{KEYS.key(1L), KEYS.key(2L), KEYS.key(3L)},
                    new float[]{20, 20, 20}, 0, false, 40);
            var binding = new UiVirtualWindowBinding(runtime, owner, 0);
            try {
                var ticket = binding.sample();
                assertEquals(2, ticket.size());
                var ready = render(instance, module, Map.of("phase", "ready", "totalCount", 3), List.of(1L, 2L));
                assertEquals(1, ready.children().size());
                assertTrue(binding.accepts(ticket, ready));
                binding.publish(ticket, ready);
                assertSame(frame, runtime.root());
                assertSame(owner, frame.children().getFirst());
                assertSame(identity, owner.componentIdentities().getFirst());
                var overlap = owner.children().get(1);
                owner.state().setScroll(0, 20);
                var next = binding.sample();
                assertEquals(1, next.first());
                var refresh = render(instance, module, Map.of("phase", "loading"), List.of(2L, 3L));
                assertTrue(binding.accepts(next, refresh));
                binding.publish(next, refresh);
                assertSame(owner, frame.children().getFirst());
                assertSame(viewport, owner.state().existingVirtualViewport());
                assertSame(overlap, owner.children().getFirst());
                assertEquals(2, frame.children().size());
                assertEquals(2, owner.children().size());
                assertEquals(KEYS.key(3L), owner.children().get(1).key());
            } finally { binding.release(); }
        } finally { runtime.releaseDocument(); }
    }
}
