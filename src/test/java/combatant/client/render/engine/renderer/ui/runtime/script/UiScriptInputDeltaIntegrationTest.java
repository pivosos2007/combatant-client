/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptDataStore.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptInputDeltaIntegrationTest {
    private static UiScriptRenderContext context(UiScriptDataStore source, long frame) {
        return new UiScriptRenderContext(frame, 0, 0, 100, 100, UiProps.fromDetachedSnapshot(source.snapshot()));
    }

    private static String text(UiScriptRenderResult result) {
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        return result.root().props().string("text", "");
    }

    @Test
    void typedInputsStayPrivateAcrossTrackedCallsFailuresAndOwnerRejection() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/input_delta.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, """
                export function render(ctx) {
                  if (ctx.frame === 4) throw new Error('test failure');
                  const p = ctx.props;
                  const out = String(p.id) + ':' + p.nested[0].value + ':' + p.counter;
                  p.nested[0].value = 'changed by author';
                  p.nested.push({value: 'extra'});
                  p.counter = -1;
                  return {type:'text', text:out};
                }
                """)), id);
        var source = new UiScriptDataStore(new UiScriptDataStore.Schema(
                new UiScriptDataStore.Field("id", LONG),
                new UiScriptDataStore.Field("nested", VALUE),
                new UiScriptDataStore.Field("counter", INT)));
        try (var update = source.begin(0)) {
            update.setLong(0, 9007199254740993L);
            update.setValue(1, List.of(Map.of("value", "original")));
            update.setInt(2, 1);
            update.commit();
        }
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance(); var other = engine.openInstance()) {
            var first = instance.renderForOwner(module, context(source, 1), false);
            assertEquals("9007199254740993:original:1", text(first));
            assertTrue(instance.completeOwnerRender(first, true));
            try (var update = source.begin(1)) { update.setInt(2, 2); update.commit(); }
            var rejected = instance.renderForOwner(module, context(source, 2), true);
            assertEquals("9007199254740993:original:2", text(rejected));
            assertFalse(instance.completeOwnerRender(rejected, false));
            var recovered = instance.renderForOwner(module, context(source, 3), false);
            assertEquals("9007199254740993:original:2", text(recovered));
            assertTrue(instance.completeOwnerRender(recovered, true));
            assertFalse(instance.renderForOwner(module, context(source, 4), false).success());
            var retry = instance.renderForOwner(module, context(source, 5), true);
            assertEquals("9007199254740993:original:2", text(retry));
            assertTrue(instance.completeOwnerRender(retry, true));
            assertEquals("9007199254740993:original:2", text(other.render(module, context(source, 6))));
        }
    }
}
