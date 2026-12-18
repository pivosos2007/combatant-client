/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptDataStore.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class UiMountedPrimitiveProjectionTest {
    @Test void narrowPrimitiveSnapshotsTraverseJavetWithoutCoercion() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/mounted-primitive-projection.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String library;
        try (var stream = getClass().getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            library = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api, library, entry, """
                import {mounted} from '../api/mounted.js';
                const panel = mounted.project({name:'panel'}, {
                    index:'int',fraction:'float',wide:'long',amount:'double'
                });
                const read = panel.select(['index','fraction','wide','amount'], (i,f,w,d) => {
                    if (w !== 9223372036854775807n || d !== .1) throw Error('wide field changed');
                    if (i === -2147483648 && Object.is(f,-0)) return 'minimum/negative-zero';
                    if (i === 2147483647 && Object.is(f,Math.fround(.1))) return 'maximum/f32';
                    if (i === 0 && Number.isNaN(f)) return 'zero/nan';
                    if (i === 1 && f === Infinity) return 'one/infinity';
                    throw Error('narrow field changed');
                });
                export function render(ctx) {
                    return ui.node('shape',{key:'primitive',meta:{observed:read(ctx.props) ?? 'absent'}});
                }
                """)), entry);
        var schema = new UiScriptDataStore.Schema(
                new UiScriptDataStore.Field("index", INT), new UiScriptDataStore.Field("fraction", FLOAT),
                new UiScriptDataStore.Field("wide", LONG), new UiScriptDataStore.Field("amount", DOUBLE));
        int[] indices = {Integer.MIN_VALUE, Integer.MAX_VALUE, 0, 1};
        float[] fractions = {-0f, .1f, Float.NaN, Float.POSITIVE_INFINITY};
        String[] expected = {"minimum/negative-zero", "maximum/f32", "zero/nan", "one/infinity"};
        try (var store = new UiScriptDataStore(schema); var engine = new JavetUiEngine();
             var instance = engine.openInstance()) {
            var absent = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 40, UiProps.EMPTY));
            assertTrue(absent.success(), () -> String.valueOf(absent.error()));
            assertEquals("absent", absent.root().metadata().get("observed"));
            for (int i = 0; i < indices.length; i++) {
                try (var update = store.begin(store.snapshot().revision())) {
                    update.setInt(0, indices[i]);
                    update.setFloat(1, fractions[i]);
                    update.setLong(2, Long.MAX_VALUE);
                    update.setDouble(3, .1);
                    update.commit();
                }
                var props = UiProps.fromDetachedSnapshot(Map.of("panel", store.snapshot()));
                var result = instance.renderTracked(module, new UiScriptRenderContext(i + 2, 0, 0, 100, 40, props));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                assertEquals(expected[i], result.root().metadata().get("observed"));
            }
        }
    }
}
