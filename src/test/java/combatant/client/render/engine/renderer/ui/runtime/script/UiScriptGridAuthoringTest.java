/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiGridPlacement;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptGridAuthoringTest {
    @Test void gridFlowGridReusesNativeNodesAndResetsRows() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/grid-authoring.js");
        var layoutId = UiScriptModuleId.of("combatant:api/layout.js");
        String layout;
        try (var stream = getClass().getResourceAsStream("/assets/combatant/ui/api/layout.js")) {
            assertNotNull(stream);
            layout = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(layoutId, layout, entry, """
                import { ui } from '../api/ui.js';
                import { layout } from '../api/layout.js';
                const t = layout.track;
                const select = layout.responsive({grid:{columns:[t.fixed(20),t.fixed(30)],rows:[10],gap:2,align:'stretch'}}, [
                  {minWidth:100,layout:{flow:{direction:'row'}}},
                  {minWidth:200,layout:{grid:{columns:[20,30]}}}
                ]);
                export function render(ctx) {
                  const a = ui.h('shape',{key:'a',gridRow:0,gridColumn:0,columnSpan:2,intrinsicWidth:4,intrinsicHeight:10});
                  const b = ui.h('shape',{key:'b',intrinsicWidth:4,intrinsicHeight:6});
                  return select(ctx.width)(ui.panel({key:'root'},
                    ctx.width >= 200 ? layout.gridItem({column:1,columnSpan:1})(a) : a,b));
                }
                """));
        var module = UiScriptModuleLoader.load(sources, entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var runtime = new UiRuntime();
            try {
                var first = instance.render(module, new UiScriptRenderContext(1,0,0,80,100,UiProps.EMPTY));
                assertTrue(first.success(), () -> String.valueOf(first.error()));
                runtime.setTree(first.root());
                runtime.layout(null,0,0,80,100);
                var a = runtime.root().children().get(0);
                var b = runtime.root().children().get(1);
                assertEquals(52f,a.bounds().width(),.001f);
                assertEquals(12f,b.bounds().y(),.001f);
                assertEquals(1,runtime.root().style().grid().rows().size());
                long revision = runtime.layoutRevision();

                var flow = instance.render(module, new UiScriptRenderContext(2,1,1,120,100,UiProps.EMPTY));
                assertTrue(flow.success(), () -> String.valueOf(flow.error()));
                runtime.setTree(flow.root());
                runtime.layout(null,0,0,120,100);
                assertSame(a,runtime.root().children().get(0));
                assertSame(b,runtime.root().children().get(1));
                assertNull(runtime.root().style().grid());
                assertEquals(new UiGridPlacement(0,0,1,2),a.style().gridPlacement());
                assertTrue(runtime.layoutRevision() > revision);

                var last = instance.render(module, new UiScriptRenderContext(3,2,1,220,100,UiProps.EMPTY));
                assertTrue(last.success(), () -> String.valueOf(last.error()));
                runtime.setTree(last.root());
                runtime.layout(null,0,0,220,100);
                assertSame(a,runtime.root().children().get(0));
                assertSame(b,runtime.root().children().get(1));
                assertTrue(runtime.root().style().grid().rows().isEmpty());
                assertEquals(new UiGridPlacement(0,1,1,1),a.style().gridPlacement());
                assertEquals(22f,a.bounds().x(),.001f);
                assertEquals(30f,a.bounds().width(),.001f);
                assertEquals(0f,b.bounds().x(),.001f);
                assertEquals(0f,b.bounds().y(),.001f);
            } finally {
                runtime.releaseDocument();
            }
        }
    }
}
