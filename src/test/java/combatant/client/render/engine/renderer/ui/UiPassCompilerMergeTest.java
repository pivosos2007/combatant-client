/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.resource.TransientTargetDescriptor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiPassCompilerMergeTest {
    @Test
    void mergedTransientTargetsDeduplicatesByOwnerAndLogicalNamePreservingFirst() {
        var effects = UiEffectTargets.Attachment.EFFECTS.descriptor(320, 180);
        var effectsOtherExtent = UiEffectTargets.Attachment.EFFECTS.descriptor(640, 360);
        var underlay = UiEffectTargets.Attachment.UI_UNDERLAY.descriptor(320, 180);
        var firstPass = new UiBatchPlan.Pass("first", 0, List.of(), List.of(effects, underlay),
                UiBatchPlan.TargetAcquisition.ON_DEMAND, (context, rhi) -> { });
        var secondPass = new UiBatchPlan.Pass("second", 0, List.of(), List.of(effectsOtherExtent, underlay),
                UiBatchPlan.TargetAcquisition.ON_DEMAND, (context, rhi) -> { });

        List<TransientTargetDescriptor> merged = UiPassCompiler.mergedTransientTargets(
                List.of(firstPass, secondPass));
        assertEquals(List.of(effects, underlay), merged);
        assertSame(effects, merged.getFirst());
        assertThrows(UnsupportedOperationException.class, () -> merged.add(effects));
        assertTrue(UiPassCompiler.mergedTransientTargets(null).isEmpty());
        assertTrue(UiPassCompiler.mergedTransientTargets(List.of()).isEmpty());
        var emptyPass = new UiBatchPlan.Pass("empty", 0, List.of(), List.of(),
                UiBatchPlan.TargetAcquisition.ON_DEMAND, (context, rhi) -> { });
        assertTrue(UiPassCompiler.mergedTransientTargets(List.of(emptyPass)).isEmpty());
    }
}
