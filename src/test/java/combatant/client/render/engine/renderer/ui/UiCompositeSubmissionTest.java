/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.ui.effect.UiBloom;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import combatant.client.render.engine.ui.effect.UiContentBlur;
import combatant.client.render.engine.ui.effect.UiCoverageField;
import combatant.client.render.engine.ui.effect.UiCoverageProgram;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class UiCompositeSubmissionTest {
    @Test
    void identityDoesNotCreatePassOrResolveResources() {
        var compiler = new UiPassCompiler();
        var submission = new UiCompositeSubmission(
                new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(0f), 1f),
                (frame, rhi) -> fail("Identity group resolved destinations"),
                source -> fail("Identity group invoked producer"));
        submission.enqueue(compiler);
        assertFalse(compiler.hasPendingWork());
        assertDoesNotThrow(() -> submission.execute(null, null));
    }

    @Test
    void directIdentityDoesNotRecordOrAccessRenderer() {
        var compiler = new UiPassCompiler();
        var submission = UiCompositeSubmission.direct(
                new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 0f),
                (frame, rhi) -> fail("Identity group resolved destinations"),
                source -> fail("Identity group recorded draws"));
        submission.enqueue(compiler);
        assertFalse(compiler.hasPendingWork());
        assertDoesNotThrow(() -> submission.execute(null, null));
    }

    @Test
    void transparentCoverageDoesNotSplitTheOrderedStream() {
        var compiler = new UiPassCompiler();
        var submission = UiCompositeSubmission.coverage(
                new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 1f),
                (frame, rhi) -> fail("Transparent mask resolved destinations"),
                source -> fail("Transparent mask recorded draws"), new UiCoverageFilter(4f, 2f), 0x00ffffff);
        assertTrue(submission.spec().identity());
        submission.enqueue(compiler);
        assertFalse(compiler.hasPendingWork());
        assertDoesNotThrow(() -> submission.execute(null, null));
    }

    @Test
    void nonemptyCoverageUsesAnOrderedBarrierWithoutEagerResources() {
        var compiler = new UiPassCompiler();
        var sentinel = new IllegalStateException("stop before GPU execution");
        UiCompositeSubmission.coverage(
                new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 1f),
                (frame, rhi) -> { throw sentinel; },
                source -> fail("Unexpected coverage recording"), new UiCoverageFilter(4f, -2f), 0xffffffff)
                .enqueue(compiler);
        var pass = compiler.compile(null).passes().getFirst();
        assertFalse(pass.canCoalesceDirect());
        assertTrue(pass.transientTargets().isEmpty());
        assertSame(sentinel, assertThrows(IllegalStateException.class, () -> pass.executeWork(null, null)));
    }

    @Test
    void destinationResolutionRemainsAnOrderedExecutionBarrier() {
        var compiler = new UiPassCompiler();
        var events = new ArrayList<String>();
        var sentinel = new IllegalStateException("stop before GPU execution");
        compiler.enqueue("Ui.RhiDrawSequence", 1, (frame, rhi) -> events.add("before"));
        new UiCompositeSubmission(
                new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 1f),
                (frame, rhi) -> { events.add("resolve"); throw sentinel; },
                source -> fail("Producer invoked after failed resolution")).enqueue(compiler);
        compiler.enqueue("Ui.RhiDrawSequence", 1, (frame, rhi) -> events.add("after"));

        var plan = compiler.compile(null);
        assertTrue(events.isEmpty());
        assertEquals(List.of("Ui.RhiDrawSequence", UiCompositeSubmission.PASS_LABEL, "Ui.RhiDrawSequence"),
                plan.passes().stream().map(UiBatchPlan.Pass::label).toList());
        var pass = plan.passes().get(1);
        assertFalse(pass.canCoalesceDirect());
        assertTrue(pass.drawCommands().isEmpty());
        assertTrue(pass.transientTargets().isEmpty());
        assertEquals(1, pass.orderedBatchCount());
        plan.passes().getFirst().executeWork(null, null);
        assertSame(sentinel, assertThrows(IllegalStateException.class, () -> pass.executeWork(null, null)));
        assertEquals(List.of("before", "resolve"), events);
    }

    @Test
    void identityBetweenDirectPassesDoesNotPreventCoalescing() {
        var compiler = new UiPassCompiler();
        var events = new ArrayList<String>();
        compiler.enqueue("Ui.RhiDrawSequence", 1, (frame, rhi) -> events.add("before"));
        new UiCompositeSubmission(
                new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 0f),
                (frame, rhi) -> fail("Identity group resolved destinations"),
                source -> fail("Identity group invoked producer")).enqueue(compiler);
        compiler.enqueue("Ui.RhiDrawSequence", 1, (frame, rhi) -> events.add("after"));
        var plan = compiler.compile(null);
        assertEquals(1, plan.passes().size());
        assertEquals(2, plan.passes().getFirst().orderedBatchCount());
        plan.passes().getFirst().executeWork(null, null);
        assertEquals(List.of("before", "after"), events);
    }

    @Test
    void spatialSubmissionDetachesPaintsAndPreservesOrdinaryGroupWhenInactive() {
        var spec = new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 1f);
        var paints = new ArrayList<UiSpatialEffect>();
        paints.add(new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(3f, 0f), 0f, 0f, 0x00ffffff, 1f));
        var submission = UiCompositeSubmission.spatial(spec,
                (frame, rhi) -> fail("Unexpected resolution"), source -> fail("Unexpected recording"), paints);
        paints.clear();
        assertTrue(submission.spatial().isEmpty());
        assertFalse(submission.spec().identity());
        var compiler = new UiPassCompiler();
        submission.enqueue(compiler);
        assertTrue(compiler.hasPendingWork());
    }

    @Test
    void spatialSubmissionFiltersMixedLayersAndDetachesInput() {
        var shadow = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(4f, 1f), 1f, 2f, 0xff000000, 1f);
        var inactive = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(1f, 0f), 0f, 0f, 0xffffffff, 0f);
        var glow = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(2f, 0f), 0f, 0f, 0xfff0a000, 0.8f);
        var layers = new ArrayList<>(List.of(shadow, inactive, glow));
        var submission = UiCompositeSubmission.spatial(
                new UiCompositeSpec(new UiCompositeSpec.Blend(
                        combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode.NORMAL, 1f), 1f),
                (frame, rhi) -> fail("Unexpected resolution"),
                batcher -> fail("Unexpected recording"), layers);
        layers.clear();
        assertEquals(List.of(shadow, glow), submission.spatial());
        assertThrows(UnsupportedOperationException.class, () -> submission.spatial().clear());
    }

    @Test
    void spatialSubmissionPreservesOrderAndDoesNotResolveUntilExecution() {
        var shadow = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(4f, 1f), 1f, 2f, 0xff000000, 1f);
        var glow = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.INNER,
                new UiCoverageFilter(2f, 0f), 0f, 0f, 0xfff0a000, 0.8f);
        var paints = new ArrayList<>(List.of(shadow, glow));
        var sentinel = new IllegalStateException("stop before GPU execution");
        var submission = UiCompositeSubmission.spatial(
                new UiCompositeSpec(new UiCompositeSpec.Blend(
                        combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode.NORMAL, 1f), 0.5f),
                (frame, rhi) -> { throw sentinel; }, source -> fail("Unexpected recording"), paints);
        paints.clear();
        assertEquals(List.of(shadow, glow), submission.spatial());
        assertThrows(UnsupportedOperationException.class, () -> submission.spatial().clear());
        var compiler = new UiPassCompiler();
        submission.enqueue(compiler);
        var pass = compiler.compile(null).passes().getFirst();
        assertFalse(pass.canCoalesceDirect());
        assertTrue(pass.transientTargets().isEmpty());
        assertSame(sentinel, assertThrows(IllegalStateException.class, () -> pass.executeWork(null, null)));
    }

    @Test
    void bloomIsOptionalAndUsesTheExistingOrderedBarrier() {
        var spec = new UiCompositeSpec(new UiCompositeSpec.Blend(
                combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode.NORMAL, 1f), 1f);
        var sentinel = new IllegalStateException("stop before GPU execution");
        var bloom = new UiBloom(0.5f, 0.1f, 4f, 1f);
        var active = UiCompositeSubmission.spatial(spec, (frame, rhi) -> { throw sentinel; },
                source -> fail("Unexpected recording"), List.of(), bloom);
        assertSame(bloom, active.bloom());
        var compiler = new UiPassCompiler();
        active.enqueue(compiler);
        var pass = compiler.compile(null).passes().getFirst();
        assertFalse(pass.canCoalesceDirect());
        assertTrue(pass.transientTargets().isEmpty());
        assertSame(sentinel, assertThrows(IllegalStateException.class, () -> pass.executeWork(null, null)));
        var inactive = UiCompositeSubmission.spatial(spec, (frame, rhi) -> fail("Unexpected resolution"),
                source -> fail("Unexpected recording"), List.of(), new UiBloom(0.5f, 0.1f, 4f, 0f));
        assertNull(inactive.bloom());
        assertFalse(inactive.spec().identity());
    }

    @Test
    void identityBloomSkipsGroupAndCoverageOnlyRejectsActiveBloom() {
        var bloom = new UiBloom(0.5f, 0.1f, 4f, 1f);
        var identity = UiCompositeSubmission.spatial(
                new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 0f),
                (frame, rhi) -> fail("Identity group resolved destinations"),
                source -> fail("Identity group recorded draws"), List.of(), bloom);
        var compiler = new UiPassCompiler();
        identity.enqueue(compiler);
        assertFalse(compiler.hasPendingWork());
        assertDoesNotThrow(() -> identity.execute(null, null));
        assertThrows(IllegalArgumentException.class, () -> new UiCompositeSubmission(
                new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 1f),
                (frame, rhi) -> fail("Unexpected resolution"), source -> fail("Unexpected recording"),
                new UiCompositeSubmission.Coverage(new UiCoverageFilter(4f, 0f), -1), List.of(), bloom, false));
    }

    @Test
    void transportedSubmissionUsesSameOrderedBarrierAndSkipsIdentity() {
        var spec = new UiCompositeSpec(new UiCompositeSpec.Blend(
                combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode.NORMAL, 1f), 1f);
        var sentinel = new IllegalStateException("stop before GPU execution");
        var submission = UiCompositeSubmission.transported(spec, (frame, rhi) -> { throw sentinel; },
                source -> fail("Unexpected recording"), List.of(), null);
        assertTrue(submission.transportSource());
        var compiler = new UiPassCompiler();
        submission.enqueue(compiler);
        var pass = compiler.compile(null).passes().getFirst();
        assertFalse(pass.canCoalesceDirect());
        assertTrue(pass.transientTargets().isEmpty());
        assertSame(sentinel, assertThrows(IllegalStateException.class, () -> pass.executeWork(null, null)));
        var identity = UiCompositeSubmission.transported(new UiCompositeSpec(spec.operation(), 0f),
                (frame, rhi) -> fail("Identity group resolved destinations"),
                source -> fail("Identity group recorded draws"), List.of(), null);
        identity.enqueue(compiler);
        assertFalse(compiler.hasPendingWork());
        assertDoesNotThrow(() -> identity.execute(null, null));
        assertThrows(IllegalArgumentException.class, () -> new UiCompositeSubmission(spec,
                (frame, rhi) -> fail("Unexpected resolution"), source -> fail("Unexpected recording"),
                new UiCompositeSubmission.Coverage(new UiCoverageFilter(0f, 0f), -1), List.of(), null, true));
    }

    @Test
    void inactiveContentBlurPreservesOrdinaryGroup() {
        var spec = new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 1f);
        var submission = UiCompositeSubmission.contentBlur(spec,
                (frame, rhi) -> fail("Unexpected resolution"), batcher -> fail("Unexpected recording"),
                UiContentBlur.uniform(12f, 0f));
        assertNull(submission.contentBlur());
        assertFalse(submission.spec().identity());
    }

    @Test
    void contentBlurIsAnOrderedOnDemandGroupAndElidesIdentity() {
        var compiler = new UiPassCompiler();
        var spec = new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 1f);
        var blur = UiContentBlur.uniform(12f, 1f);
        var sentinel = new IllegalStateException("stop before GPU execution");
        UiCompositeSubmission.contentBlur(spec, (frame, rhi) -> { throw sentinel; },
                batcher -> fail("Unexpected recording"), blur).enqueue(compiler);
        var pass = compiler.compile(null).passes().getFirst();
        assertFalse(pass.canCoalesceDirect());
        assertTrue(pass.transientTargets().isEmpty());
        assertSame(sentinel, assertThrows(IllegalStateException.class, () -> pass.executeWork(null, null)));
        UiCompositeSubmission.contentBlur(new UiCompositeSpec(spec.operation(), 0f),
                (frame, rhi) -> fail("Identity group resolved"), batcher -> fail("Identity group recorded"), blur)
                .enqueue(compiler);
        assertFalse(compiler.hasPendingWork());
    }

    @Test
    void contentBlurScratchDistinguishesRadiusAndStrengthVariation() {
        var full = UiCoverageProgram.FULL;
        var ramp = UiCoverageProgram.of(
                UiCoverageField.linear(0f, 0f, 100f, 0f, 0f, 1f,
                        UiCoverageField.Curve.LINEAR));
        assertEquals(2, UiContentBlurPass.scratchCount(new UiContentBlur(12f, full, 1f, full)));
        assertEquals(3, UiContentBlurPass.scratchCount(new UiContentBlur(12f, full, 1f, ramp)));
        assertEquals(5, UiContentBlurPass.scratchCount(new UiContentBlur(12f, ramp, 1f, full)));
        assertEquals(5, UiContentBlurPass.scratchCount(new UiContentBlur(12f, ramp, 1f, ramp)));
        assertEquals(0, UiContentBlurPass.scratchCount(new UiContentBlur(12f, ramp, 0f, ramp)));
    }

    @Test
    void contentBlurAdmitsSpatialAndTransportedLightAtOneOrderedBarrier() {
        var spec = new UiCompositeSpec(new UiCompositeSpec.Blend(
                combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode.NORMAL, 1f), 1f);
        var blur = UiContentBlur.uniform(12f, 1f);
        var bloom = new UiBloom(.5f, .1f, 4f, 1f);
        var glow = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(4f, 0f), 0f, 0f, -1, 2f);
        var sentinel = new IllegalStateException("stop before GPU execution");
        var direct = UiCompositeSubmission.contentBlur(spec, (frame, rhi) -> { throw sentinel; },
                source -> fail("Unexpected recording"), blur, List.of(glow), bloom);
        var paired = UiCompositeSubmission.transported(spec, (frame, rhi) -> { throw sentinel; },
                source -> fail("Unexpected recording"), List.of(glow), bloom, blur);
        assertFalse(direct.transportSource());
        assertTrue(paired.transportSource());
        for (var submission : List.of(direct, paired)) {
            assertSame(blur, submission.contentBlur());
            assertSame(bloom, submission.bloom());
            assertEquals(List.of(glow), submission.spatial());
            var compiler = new UiPassCompiler();
            submission.enqueue(compiler);
            var pass = compiler.compile(null).passes().getFirst();
            assertFalse(pass.canCoalesceDirect());
            assertTrue(pass.transientTargets().isEmpty());
            assertSame(sentinel, assertThrows(IllegalStateException.class, () -> pass.executeWork(null, null)));
        }
        assertThrows(IllegalArgumentException.class, () -> new UiCompositeSubmission(spec,
                (frame, rhi) -> fail("Unexpected resolution"), source -> fail("Unexpected recording"),
                new UiCompositeSubmission.Coverage(new UiCoverageFilter(1f, 0f), -1),
                List.of(), null, false, blur));
    }

    @Test
    void inactivePairedBlurPreservesTransportAndLocalBloom() {
        var spec = new UiCompositeSpec(new UiCompositeSpec.Blend(
                combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode.NORMAL, 1f), 1f);
        var bloom = new UiBloom(.5f, .1f, 4f, 1f);
        var submission = UiCompositeSubmission.transported(spec,
                (frame, rhi) -> fail("Unexpected resolution"), source -> fail("Unexpected recording"),
                List.of(), bloom, UiContentBlur.uniform(0f, 1f));
        assertTrue(submission.transportSource());
        assertSame(bloom, submission.bloom());
        assertNull(submission.contentBlur());
        assertFalse(submission.spec().identity());
    }

    @Test
    void blurScratchIdentityIsIndependentAcrossColorAndEnergy() {
        for (int slot = 0; slot < 5; slot++) {
            var color = UiContentBlurPass.descriptor(17, 13, slot, GpuFormat.RGBA8_UNORM);
            var energy = UiContentBlurPass.descriptor(17, 13, slot, GpuFormat.RGBA16_FLOAT);
            assertNotEquals(color.logicalKey(), energy.logicalKey());
            assertNotEquals(color.compatibilityKey(), energy.compatibilityKey());
            assertEquals(GpuFormat.RGBA16_FLOAT, energy.colorFormat());
            assertEquals(color.width(), energy.width());
            assertEquals(color.height(), energy.height());
            assertFalse(energy.depth());
        }
    }

    @Test
    void discardedSubmissionNeverInvokesItsCallbacks() {
        var compiler = new UiPassCompiler();
        new UiCompositeSubmission(
                new UiCompositeSpec(new UiCompositeSpec.DestinationInvert(1f), 1f),
                (frame, rhi) -> fail("Discarded group resolved destinations"),
                source -> fail("Discarded group invoked producer")).enqueue(compiler);
        assertTrue(compiler.hasPendingWork());
        compiler.discardPending();
        assertFalse(compiler.hasPendingWork());
        assertTrue(compiler.compile(null).passes().isEmpty());
    }
}
