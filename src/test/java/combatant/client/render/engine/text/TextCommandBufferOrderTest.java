/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import combatant.client.render.engine.renderer.ui.TextBatch;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.text.backend.TextPlacementMode;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.effect.UiCoverageField;
import combatant.client.render.engine.ui.effect.UiCoverageProgram;
import combatant.client.render.engine.ui.effect.UiSurfaceResponse;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextCommandBufferOrderTest {
    private static TextBatch text() {
        TextBatch batch = new TextBatch();
        batch.placement = TextPlacementMode.UI;
        return batch;
    }

    private static TextBatch adjacent(List<Object> order) {
        return TextCommandBuffer.adjacent(order, null, null, TextPlacementMode.UI,
                UiScissorSnapshot.NONE, UiClipSnapshot.NONE, UiEffectChain.NONE);
    }

    @Test
    void adjacentOrdinaryTextDoesNotCrossOtherEntries() {
        TextBatch batch = text();
        assertSame(batch, adjacent(List.of(batch)));
        assertNull(adjacent(List.of(batch, new Object())));
        assertNull(adjacent(List.of()));
    }

    @Test
    void differentSurfaceResponsesNeverMerge() {
        TextBatch batch = text();
        var field = UiCoverageProgram.of(UiCoverageField.radialWave(0, 0, 8, 2, UiCoverageField.Curve.SMOOTH));
        var chain = UiEffectChain.of(new UiEffectChain.Step(field, new UiSurfaceResponse.ColorMix(0, 1f)));
        batch.effectChain = chain;
        assertNull(adjacent(List.of(batch)));
        assertSame(batch, TextCommandBuffer.adjacent(List.of(batch), null, null, TextPlacementMode.UI,
                UiScissorSnapshot.NONE, UiClipSnapshot.NONE, chain));
        batch.releaseSubmission();
        assertSame(UiEffectChain.NONE, batch.effectChain);
    }

    @Test
    void ordinaryTextDoesNotMergeAcrossScissorOrPlacementChanges() {
        TextBatch batch = text();
        assertSame(batch, adjacent(List.of(batch)));
        assertNull(TextCommandBuffer.adjacent(List.of(batch), null, null, TextPlacementMode.SCREEN_SPACE,
                UiScissorSnapshot.NONE, UiClipSnapshot.NONE, UiEffectChain.NONE));
        batch.scissorSnapshot = new UiScissorSnapshot(1, 0, 0, 20, 20);
        assertNull(adjacent(List.of(batch)));
        batch.releaseSubmission();
        assertNull(batch.placement);
        assertSame(UiScissorSnapshot.NONE, batch.scissorSnapshot);
    }
}
