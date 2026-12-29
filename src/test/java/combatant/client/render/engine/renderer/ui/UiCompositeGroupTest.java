/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.ui.effect.UiBloom;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import combatant.client.render.engine.ui.effect.UiContentBlur;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class UiCompositeGroupTest {
    private static final UiCompositeSpec NORMAL = new UiCompositeSpec(
            new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), 1f);
    private static final UiCompositeSpec INVERT = new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 1f);
    private static final UiSpatialEffect GLOW = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW,
            UiSpatialEffect.Placement.INNER, new UiCoverageFilter(3f, 0f), 0f, 0f, 0xff00ff00, 1f);
    private static final UiSpatialEffect SHADOW = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW,
            UiSpatialEffect.Placement.OUTER, new UiCoverageFilter(3f, 0f), 0f, 0f, 0xff000000, 1f);

    private static UiCompositeGroup.Direct draw() {
        return new UiCompositeGroup.Direct(source -> fail("Unexpected source recording"));
    }

    private static UiCompositeGroup group(UiCompositeSpec spec, List<? extends UiCompositeGroup.Entry> entries,
                                           UiSpatialEffect... layers) {
        return new UiCompositeGroup(spec, entries, List.of(layers), null, null);
    }

    @Test
    void childEmissionPropagatesThroughEveryTransparentAncestor() {
        var leaf = group(NORMAL, List.of(draw()), GLOW);
        assertTrue(leaf.emits());
        assertFalse(leaf.transportSource()); // Local glow is generated after the source recording.
        for (int i = 0; i < 64; i++) {
            leaf = group(NORMAL, List.of(draw(), new UiCompositeGroup.Child(leaf), draw()));
            assertTrue(leaf.emits());
            assertTrue(leaf.transportSource());
            assertEquals(3, leaf.entries().size());
        }
        var submission = UiCompositeSubmission.group((frame, rhi) -> fail("Unexpected resolution"), leaf);
        assertTrue(submission.transportSource());
        assertFalse(submission.spec().identity());
    }

    @Test
    void spatialLayersSnapshotFiltersInactiveLayersAndDetectsActiveGlow() {
        var inactiveGlow = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(3f, 0f), 0f, 0f, 0xff00ff00, 0f);
        var source = new ArrayList<>(List.of(SHADOW, inactiveGlow, GLOW));
        var group = new UiCompositeGroup(NORMAL, List.of(draw()), source, null, null);
        source.clear();
        assertEquals(List.of(SHADOW, GLOW), group.spatial());
        assertThrows(UnsupportedOperationException.class, () -> group.spatial().clear());
        assertTrue(group.emits());
        var inactive = new UiCompositeGroup(NORMAL, List.of(draw()), List.of(inactiveGlow), null, null);
        assertTrue(inactive.spatial().isEmpty());
        assertFalse(inactive.emits());
    }

    @Test
    void shadowsAndContentBlurDoNotAllocateIncomingEnergyByThemselves() {
        var leaf = new UiCompositeGroup(NORMAL, List.of(draw()), List.of(SHADOW), null,
                UiContentBlur.uniform(8f, .5f));
        assertFalse(leaf.emits());
        assertFalse(leaf.transportSource());
        var parent = group(NORMAL, List.of(new UiCompositeGroup.Child(leaf)));
        assertFalse(parent.emits());
        assertFalse(parent.transportSource());
        var bloom = new UiCompositeGroup(NORMAL, List.of(draw()), List.of(), new UiBloom(.5f, .1f, 4f, 1f), null);
        assertTrue(bloom.emits());
        assertFalse(bloom.transportSource());
        assertTrue(group(NORMAL, List.of(new UiCompositeGroup.Child(bloom))).transportSource());
    }

    @Test
    void adjacentDirectRecordersAreFoldedWithoutCrossingChildBoundary() {
        var events = new ArrayList<Integer>();
        var first = new UiCompositeGroup.Direct(source -> events.add(1));
        var second = new UiCompositeGroup.Direct(source -> events.add(2));
        var child = new UiCompositeGroup.Child(group(NORMAL, List.of(draw()), GLOW));
        var third = new UiCompositeGroup.Direct(source -> events.add(3));
        var fourth = new UiCompositeGroup.Direct(source -> events.add(4));
        var source = new ArrayList<UiCompositeGroup.Entry>(List.of(first, second, child, third, fourth));
        var result = group(NORMAL, source);
        source.clear();
        assertTrue(events.isEmpty());
        assertEquals(3, result.entries().size());
        assertSame(child, result.entries().get(1));
        assertThrows(UnsupportedOperationException.class, () -> result.entries().clear());
        ((UiCompositeGroup.Direct) result.entries().getFirst()).recorder().accept(null);
        assertEquals(List.of(1, 2), events);
        ((UiCompositeGroup.Direct) result.entries().getLast()).recorder().accept(null);
        assertEquals(List.of(1, 2, 3, 4), events);
    }

    @Test
    void emptyOrIdentityChildrenDoNotForceAnEnergyPlaneOrSplitDirectRuns() {
        var hidden = group(new UiCompositeSpec(INVERT.operation(), 0f), List.of(draw()), GLOW);
        var empty = group(NORMAL, List.of(), GLOW);
        var parent = group(NORMAL, List.of(draw(), new UiCompositeGroup.Child(hidden),
                new UiCompositeGroup.Child(empty), draw()));
        assertTrue(hidden.spec().identity());
        assertTrue(empty.spec().identity());
        assertFalse(parent.emits());
        assertFalse(parent.transportSource());
        assertEquals(1, parent.entries().size());
        var compiler = new UiPassCompiler();
        var submission = UiCompositeSubmission.group((frame, rhi) -> fail("Unexpected resolution"), empty);
        submission.enqueue(compiler);
        assertFalse(compiler.hasPendingWork());
        assertDoesNotThrow(() -> submission.execute(null, null));
    }

    @Test
    void inversionOnAnyImmediatePairedChildDestinationIsRefusedBeforeRecording() {
        var invert = new UiCompositeGroup.Child(group(INVERT, List.of(draw())));
        var light = new UiCompositeGroup.Child(group(NORMAL, List.of(draw()), GLOW));
        assertThrows(IllegalArgumentException.class, () -> group(NORMAL, List.of(invert, light)));
        assertThrows(IllegalArgumentException.class, () -> group(NORMAL, List.of(light, invert)));
        assertThrows(IllegalArgumentException.class, () -> group(INVERT, List.of(light)));
        assertThrows(IllegalArgumentException.class, () -> group(INVERT, List.of(draw()), GLOW));
        // Inversion confined to an unpaired child remains a valid local operation.
        var colorOnly = new UiCompositeGroup.Child(group(NORMAL, List.of(invert)));
        assertDoesNotThrow(() -> group(NORMAL, List.of(colorOnly, light)));
    }

    @Test
    void localClipIsDetachedAndRejectsAnInvalidFramebufferRectangle() {
        var child = group(NORMAL, List.of(draw()));
        var rect = new GlobalScissorState.Snapshot(3, 4, 17, 18);
        var boundary = new UiCompositeGroup.Child(child, UiClipSnapshot.NONE, rect);
        assertSame(rect, boundary.scissor());
        assertSame(UiClipSnapshot.NONE, boundary.clip());
        assertThrows(IllegalArgumentException.class, () -> new UiCompositeGroup.Child(child,
                UiClipSnapshot.NONE, new GlobalScissorState.Snapshot(0, 0, 0, 1)));
    }

    @Test
    void rootResolvesOnlyAtTheExistingOrderedBoundary() {
        var sentinel = new IllegalStateException("stop before GPU submission");
        var group = group(NORMAL, List.of(new UiCompositeGroup.Child(group(NORMAL, List.of(draw()), GLOW))));
        var compiler = new UiPassCompiler();
        UiCompositeSubmission.group((frame, rhi) -> { throw sentinel; }, group).enqueue(compiler);
        var pass = compiler.compile(null).passes().getFirst();
        assertEquals(UiCompositeSubmission.PASS_LABEL, pass.label());
        assertFalse(pass.canCoalesceDirect());
        assertTrue(pass.transientTargets().isEmpty());
        assertSame(sentinel, assertThrows(IllegalStateException.class, () -> pass.executeWork(null, null)));
    }
}
