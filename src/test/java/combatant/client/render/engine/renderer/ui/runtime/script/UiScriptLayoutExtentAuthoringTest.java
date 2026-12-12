/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiSizingPolicy;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptLayoutExtentAuthoringTest {
    @Test void authoringReachesNativeLayoutThroughJavetPacket() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/layout-extents.js");
        var layoutId = UiScriptModuleId.of("combatant:api/layout.js");
        String layout;
        try (var stream = getClass().getResourceAsStream("/assets/combatant/ui/api/layout.js")) {
            assertNotNull(stream);
            layout = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(layoutId, layout, entry, """
                import { ui } from '../api/ui.js';
                import { layout } from '../api/layout.js';
                const select = layout.responsive({frame:{width:'50%',height:10}}, [
                  {minWidth:50,layout:{frame:{width:null,aspectRatio:2}}}
                ]);
                export function render(ctx) {
                  return ui.row({style:{padding:10,gap:4}},
                    select(ctx.width)(ui.node('shape',{key:'fraction',intrinsicWidth:20,intrinsicHeight:10})),
                    ui.node('shape',{key:'fit',width:'fit',height:10,intrinsicWidth:20,intrinsicHeight:10}),
                    ui.node('shape',{key:'zero',width:0,height:10,intrinsicWidth:20,intrinsicHeight:10}));
                }
                """));
        var module = UiScriptModuleLoader.load(sources, entry);
        var context = new UiScriptRenderContext(1, 0, 0, 100, 50, UiProps.EMPTY);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.render(module, context);
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            var runtime = new UiRuntime();
            try {
                runtime.setTree(result.root());
                runtime.layout(null, 0, 0, 100, 50);
                var children = runtime.root().children();
                assertEquals(3, children.size());
                assertEquals(.5f, children.get(0).style().relativeSizing().width());
                assertEquals(2f, children.get(0).style().aspectRatio());
                assertEquals(UiSizingPolicy.FIT, children.get(1).style().widthPolicy());
                assertEquals(40f, children.get(0).bounds().width(), .001f);
                assertEquals(10f, children.get(0).bounds().height(), .001f);
                assertEquals(20f, children.get(1).bounds().width(), .001f);
                assertEquals(0f, children.get(2).bounds().width(), .001f);
            } finally {
                runtime.releaseDocument();
            }
        }
    }
}
