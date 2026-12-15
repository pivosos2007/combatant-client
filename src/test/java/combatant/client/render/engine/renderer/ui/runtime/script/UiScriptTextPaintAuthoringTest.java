/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptTextPaintAuthoringTest {
    @Test void textPaintReachesNativeTextPropertiesThroughJavetPacket() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/text-paint-authoring.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        for (String file : new String[]{"paint.js", "range.js"}) {
            var id = UiScriptModuleId.of("combatant:api/" + file);
            try (var stream = getClass().getResourceAsStream("/" + id.resourcePath())) {
                assertNotNull(stream);
                sources.put(id, new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        sources.put(entry, """
                import {paint} from '../api/paint.js';
                const gradient = paint.linear('#80123456','#00abcdef',37.2);
                const solid = paint.solid('#fedcba');
                export function render(ctx) {
                    return ui.text({key:'label',text:'Example',
                        props:paint.text(ctx.props.gradient ? gradient : solid)});
                }
                """);
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            for (int frame = 0; frame < 3; frame++) {
                boolean gradient = frame != 1;
                var result = instance.renderTracked(module, new UiScriptRenderContext(frame + 1, 0, 0, 100, 40,
                        UiProps.fromDetachedSnapshot(Map.of("gradient", gradient))));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                var root = result.root();
                assertEquals(UiNodeType.TEXT, root.type());
                assertEquals("label", root.key());
                assertEquals("Example", root.props().get("text"));
                assertEquals(gradient, root.props().get("textGradient"));
                if (gradient) {
                    assertEquals("#80123456", root.props().get("color"));
                    assertEquals("#80123456", root.props().get("gradientStartColor"));
                    assertEquals("#00ABCDEF", root.props().get("gradientEndColor"));
                    assertEquals(37.2f, root.props().number("gradientAngle", -1));
                } else {
                    assertEquals("#FFFEDCBA", root.props().get("color"));
                    assertNull(root.props().get("gradientStartColor"));
                    assertNull(root.props().get("gradientEndColor"));
                }
            }
        }
    }
}
