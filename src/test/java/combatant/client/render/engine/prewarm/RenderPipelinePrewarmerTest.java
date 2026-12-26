/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.prewarm;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import combatant.client.render.engine.hdr.HdrFullscreenPipelines;
import combatant.client.render.engine.hdr.HdrPipelineVariants;
import combatant.client.render.engine.hdr.HdrRenderPassLayouts;
import combatant.client.render.engine.hdr.SceneColor;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.postprocess.ScreenEffectPipelines;
import combatant.client.render.engine.pipeline.ui.LogoPipelines;
import combatant.client.render.engine.pipeline.world.WorldLitPipelines;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.ui.effect.UiSurfaceEffectPipelines;
import net.minecraft.client.renderer.RenderPassLayouts;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class RenderPipelinePrewarmerTest {

    @Test
    void plansEveryRegisteredPipelineAndDynamicVariantsWithRuntimeLayouts() {
        List<RenderPipeline> registered = CombatantRenderPipelines.all();
        assertTrue(registered.size() > 100, "expected the registered pipeline graph");
        var plan = RenderPipelinePrewarmer.plan();
        assertFalse(plan.targets().isEmpty());

        Set<RenderPipeline> covered = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var target : plan.targets()) {
            covered.add(target.pipeline());
            assertNotNull(target.subpass(), "missing prewarm subpass for " + target.pipeline().getLocation());
            assertEquals(0, target.subpass().index());
        }
        for (RenderPipeline pipeline : registered) {
            assertTrue(covered.contains(pipeline), "missing base pipeline " + pipeline.getLocation());
        }

        var worldTarget = plan.targets().stream()
                .filter(target -> target.pipeline() == WorldLitPipelines.TEXTURED
                        && target.kind() == RenderPipelinePrewarmer.Kind.SDR_COLOR_DEPTH)
                .findFirst().orElseThrow();
        assertEquals(RenderPassLayouts.COLOR_DEPTH, worldTarget.layout());
        assertEquals(RenderPassLayouts.COLOR_DEPTH.subpass(0), worldTarget.subpass());

        RenderPipeline fullscreenHdr = HdrFullscreenPipelines.hdrVariantFor(
                ScreenEffectPipelines.POSTPROCESS_DISTORTION_RIPPLE);
        assertNotSame(ScreenEffectPipelines.POSTPROCESS_DISTORTION_RIPPLE, fullscreenHdr);
        assertTrue(plan.targets().stream().anyMatch(target ->
                target.pipeline() == fullscreenHdr && target.kind() == RenderPipelinePrewarmer.Kind.HDR_COLOR_ONLY));
        RenderPassLayout expectedHdrColor = HdrRenderPassLayouts.withAttachmentFormat(
                RenderPassLayouts.COLOR_ONLY, 0, SceneColor.FORMAT);
        assertEquals(expectedHdrColor, plan.targets().stream()
                .filter(target -> target.pipeline() == fullscreenHdr)
                .findFirst().orElseThrow().layout());

        RenderPipeline worldHdr = HdrPipelineVariants.hdrWorldVariantFor(WorldRenderPipelines.WORLD_COLORED);
        assertNotSame(WorldRenderPipelines.WORLD_COLORED, worldHdr);
        assertTrue(plan.targets().stream().anyMatch(target ->
                target.pipeline() == worldHdr && target.kind() == RenderPipelinePrewarmer.Kind.HDR_COLOR_DEPTH));

        assertTrue(plan.targets().stream().anyMatch(target ->
                target.kind() == RenderPipelinePrewarmer.Kind.SURFACE_EFFECT_COLOR_ONLY
                        && target.pipeline() == UiSurfaceEffectPipelines.resolve(
                                combatant.client.render.engine.pipeline.ui.UiGeometryPipelines.UI_ROUNDED_BATCH)));

        var mrt = RenderPipelinePrewarmer.targetsFor(LogoPipelines.MESH_SDR);
        assertTrue(mrt.stream().anyMatch(target -> target.layout().subpass(0).colorAttachments().size() == 2));
        assertTrue(mrt.stream().allMatch(target -> target.layout().subpass(0).colorAttachments().size() == 2));
    }

    @Test
    void compilesEachPlannedTargetOnceAndIsolatesFailures() {
        var plan = RenderPipelinePrewarmer.plan();
        RenderPipeline failingPipeline = plan.targets().getFirst().pipeline();
        List<RenderPipeline> calls = new ArrayList<>();

        var stats = RenderPipelinePrewarmer.prewarm((pipeline, subpass) -> {
            calls.add(pipeline);
            if (pipeline == failingPipeline) throw new IllegalStateException("synthetic compile failure");
            return new Object();
        });

        assertEquals(plan.targets().size(), stats.requested());
        assertEquals(plan.targets().size() - 1, stats.compiled());
        assertEquals(1, stats.failed());
        assertEquals(plan.targets().size(), calls.size(), "targets must be deduplicated");

        var failureOnlyForOther = RenderPipelinePrewarmer.prewarm((pipeline, subpass) -> new Object());
        assertEquals(plan.targets().size(), failureOnlyForOther.compiled());
        assertEquals(0, failureOnlyForOther.failed());
    }
}
