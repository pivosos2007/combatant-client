/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiFlexBasis;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptFlexBasisAuthoringTest {
    @Test
    void authoringReachesNativeLayoutThroughJavetPacket() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/flex-basis.js");
        var layoutId = UiScriptModuleId.of("combatant:api/layout.js");
        String layout;
        try (var stream = getClass().getResourceAsStream("/assets/combatant/ui/api/layout.js")) {
            assertNotNull(stream);
            layout = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(
                layoutId, layout,
                entry, """
                        import { ui } from '../api/ui.js';
                        import { layout } from '../api/layout.js';
                        const responsive = layout.responsive({frame:{flexBasis:'150%'}}, [
                          {minWidth:50,layout:{frame:{flexBasis:null}}}
                        ]);
                        const recipe = ui.styleRecipe({base:{flexBasis:27}});
                        const leaf = (key, init = {}) =>
                          ui.node('shape', {key, intrinsicWidth:20, intrinsicHeight:10, ...init});
                        export function render() {
                          return ui.row({style:{padding:10,gap:4}},
                            leaf('fraction', {style:{flexBasis:'50%'}}),
                            responsive(100)(leaf('overflow')),
                            leaf('zero', {flexBasis:0}),
                            ui.styleModifier({flexBasis:'auto'})(leaf('auto', {style:recipe()})));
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
                assertEquals(4, children.size());
                assertEquals(UiFlexBasis.fraction(.5f), children.get(0).style().flexBasis());
                assertEquals(UiFlexBasis.fraction(1.5f), children.get(1).style().flexBasis());
                assertEquals(UiFlexBasis.logical(0), children.get(2).style().flexBasis());
                assertEquals(UiFlexBasis.AUTO, children.get(3).style().flexBasis());
                assertEquals(40f, children.get(0).bounds().width(), .001f);
                assertEquals(120f, children.get(1).bounds().width(), .001f);
                assertEquals(0f, children.get(2).bounds().width(), .001f);
                assertEquals(20f, children.get(3).bounds().width(), .001f);
            } finally {
                runtime.releaseDocument();
            }
        }
    }
}
