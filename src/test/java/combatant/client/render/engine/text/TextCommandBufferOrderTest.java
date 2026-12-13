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
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.renderer.ui.draw.UiBlurQuality;
import combatant.client.render.engine.text.backend.TextPlacementMode;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.effect.UiCoverageField;
import combatant.client.render.engine.ui.effect.UiCoverageProgram;
import combatant.client.render.engine.ui.effect.UiSurfaceResponse;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextCommandBufferOrderTest {
    private static final UiRect BOUNDS = new UiRect(0, 0, 40, 20);

    private static TextBatch text(UiBackdropRequest request) {
        TextBatch batch = new TextBatch();
        batch.placement = TextPlacementMode.UI;
        batch.liquidGlass = request != null;
        batch.glassBounds = request != null ? BOUNDS : null;
        batch.backdropRequest = request != null ? request : UiBackdropRequest.NONE;
        return batch;
    }

    private static TextBatch adjacent(List<Object> order, UiBackdropRequest request) {
        return TextCommandBuffer.adjacent(order, null, null, TextPlacementMode.UI,
                request != null ? BOUNDS : null, null, request,
                UiScissorSnapshot.NONE, UiClipSnapshot.NONE, UiEffectChain.NONE);
    }

    @Test
    void adjacentOrdinaryTextDoesNotCrossOtherEntries() {
        TextBatch batch = text(null);
        assertSame(batch, adjacent(List.of(batch), null));
        assertNull(adjacent(List.of(batch, new Object()), null));
        assertNull(adjacent(List.of(), null));
    }

    @Test
    void differentSurfaceResponsesNeverMerge() {
        TextBatch batch = text(null);
        var field = UiCoverageProgram.of(UiCoverageField.radialWave(0, 0, 8, 2, UiCoverageField.Curve.SMOOTH));
        var chain = UiEffectChain.of(new UiEffectChain.Step(field, new UiSurfaceResponse.ColorMix(0, 1f)));
        batch.effectChain = chain;
        assertNull(adjacent(List.of(batch), null));
        assertSame(batch, TextCommandBuffer.adjacent(List.of(batch), null, null, TextPlacementMode.UI,
                null, null, null, UiScissorSnapshot.NONE, UiClipSnapshot.NONE, chain));
        batch.releaseSubmission();
        assertSame(UiEffectChain.NONE, batch.effectChain);
    }

    @Test
    void orderedBackdropReadsNeverMerge() {
        for (UiBackdropRequest request : List.of(
                UiBackdropRequest.currentTargetGlass(BOUNDS, UiBlurQuality.MEDIUM, 1f),
                UiBackdropRequest.stackedGlass(BOUNDS, UiBlurQuality.MEDIUM, 1f),
                UiBackdropRequest.uiUnderlayGlass(BOUNDS, UiBlurQuality.MEDIUM, 1f))) {
            assertNull(adjacent(List.of(text(request)), request));
        }
    }

    @Test
    void stableSceneTextMayMergeUntilScissorChanges() {
        UiBackdropRequest request = UiBackdropRequest.capturedSceneGlass(BOUNDS, UiBlurQuality.MEDIUM, 1f);
        TextBatch batch = text(request);
        assertSame(batch, adjacent(List.of(batch), request));
        batch.scissorSnapshot = new UiScissorSnapshot(1, 0, 0, 20, 20);
        assertNull(adjacent(List.of(batch), request));
        batch.releaseSubmission();
        assertFalse(batch.liquidGlass);
        assertNull(batch.glassBounds);
        assertNull(batch.placement);
        assertSame(UiBackdropRequest.NONE, batch.backdropRequest);
        assertSame(UiScissorSnapshot.NONE, batch.scissorSnapshot);
    }
}
