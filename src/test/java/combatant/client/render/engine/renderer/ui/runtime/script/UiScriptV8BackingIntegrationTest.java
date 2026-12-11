/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptV8BackingIntegrationTest {
    @Test
    void privateBackingReportSurvivesTrackedUntrackedAndMultipleInstances() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/backing.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, """
                export function render(ctx) {
                  return {type:'text', key:'label', text:'stable', props:{value:ctx.props.value}};
                }
                """)), id);
        var context = new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.of("value", 1));
        try (var engine = new JavetUiEngine(); var first = engine.openInstance(); var second = engine.openInstance()) {
            for (int i = 0; i < 4; i++) {
                var result = first.renderTracked(module, context);
                assertTrue(result.success(), () -> String.valueOf(result.error()));
            }
            var warm = engine.backingMemorySnapshot();
            assertTrue(warm.inputCapacityBytes() >= 4096);
            assertEquals(UiScriptV8BackingMemory.CONTROL_BYTES, warm.controlAllocatedBytes());
            assertTrue(warm.resultCapacityBytes() >= 4096);
            assertTrue(warm.slotClaimBytes() > 0);
            assertTrue(warm.indexClaimBytes() > 0);
            assertTrue(warm.subtreeClaimBytes() > 0);
            assertEquals(warm.resultClaimBytes() + warm.slotClaimBytes() + warm.indexClaimBytes()
                    + warm.subtreeClaimBytes(), warm.encoderConfirmedBytes());
            assertTrue(first.render(module, context).success());
            var stable = engine.backingMemorySnapshot();
            assertEquals(warm.chargedBytes(), stable.chargedBytes());
            assertTrue(second.renderTracked(module, context).success());
            var other = engine.backingMemorySnapshot();
            assertEquals(stable.resultClaimBytes(), other.resultClaimBytes());
            assertTrue(other.slotClaimBytes() > stable.slotClaimBytes());
            assertEquals(0, other.pendingGrantBytes());
        }
    }
}
