/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.ui.effect.UiCoverageField;
import combatant.client.render.engine.ui.effect.UiCoverageProgram;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.effect.UiSurfaceResponse;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ItemBatchEffectTest {
    @Test
    void mergeRequiresTheSameRecordedEffectAndScissor() {
        var step = new UiEffectChain.Step(UiCoverageProgram.of(UiCoverageField.linear(
                0, 0, 100, 0, 0, 1, UiCoverageField.Curve.LINEAR)), new UiSurfaceResponse.Opacity(0.5f));
        var effect = UiEffectChain.of(step);
        var other = UiEffectChain.of(step);
        var clip = UiClipSnapshot.NONE;
        var scissor = UiScissorSnapshot.NONE;
        var batch = new ItemBatch();
        batch.begin(null, null, clip, scissor, effect);
        assertSame(effect, batch.effectChain);
        assertTrue(batch.canMerge(null, null, clip, scissor, effect));
        assertFalse(batch.canMerge(null, null, clip, scissor, other));
        assertFalse(batch.canMerge(null, null, clip, scissor, UiEffectChain.NONE));
        assertFalse(batch.canMerge(null, null, clip, new UiScissorSnapshot(1, 0, 0, 10, 10), effect));
        batch.begin(null, null, clip, scissor, UiEffectChain.NONE);
        assertSame(UiEffectChain.NONE, batch.effectChain);
        assertTrue(batch.canMerge(null, null, clip, scissor, UiEffectChain.NONE));
    }
}
