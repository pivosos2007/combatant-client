/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.prewarm;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import combatant.client.render.engine.hdr.HdrFullscreenPipelines;
import combatant.client.render.engine.hdr.HdrPipelineVariants;
import combatant.client.render.engine.hdr.HdrRenderPassLayouts;
import combatant.client.render.engine.hdr.SceneColor;
import combatant.client.render.engine.pipeline.CombatantRenderPipelines;
import combatant.client.render.engine.pipeline.PipelineColorFormats;
import combatant.client.render.engine.renderer.ui.effect.UiSurfaceEffectPipelines;
import combatant.client.render.engine.rhi.pipeline.PipelineMetadata;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineRegistry;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineSpec;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.renderer.RenderPassLayouts;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Compiles the registered render pipelines and their HDR/fullscreen/surface variants eagerly. */
public final class RenderPipelinePrewarmer {
    private static final List<GpuFormat> SDR_FALLBACK_FORMATS = List.of(GpuFormat.RGBA8_UNORM);
    private static final RenderPassLayout SDR_COLOR_ONLY = RenderPassLayouts.COLOR_ONLY;
    private static final RenderPassLayout SDR_COLOR_DEPTH = RenderPassLayouts.COLOR_DEPTH;
    private static final RenderPassLayout HDR_COLOR_ONLY =
            HdrRenderPassLayouts.withAttachmentFormat(SDR_COLOR_ONLY, 0, SceneColor.FORMAT);
    private static final RenderPassLayout HDR_COLOR_DEPTH =
            HdrRenderPassLayouts.withAttachmentFormat(SDR_COLOR_DEPTH, 0, SceneColor.FORMAT);

    public enum Kind {
        SDR_COLOR_ONLY,
        SDR_COLOR_DEPTH,
        HDR_COLOR_ONLY,
        HDR_COLOR_DEPTH,
        SURFACE_EFFECT_COLOR_ONLY
    }

    public record Target(RenderPipeline pipeline, RenderPassLayout layout, Kind kind) {
        public RenderPassLayout.Subpass subpass() {
            return layout.subpass(0);
        }
    }

    public record Plan(List<Target> targets) {
        public Plan {
            targets = List.copyOf(targets);
        }
    }

    public record Stats(int requested, int compiled, int failed, long elapsedNanos) {
        public double elapsedMs() {
            return elapsedNanos / 1_000_000.0;
        }
    }

    @FunctionalInterface
    public interface Compiler {
        @Nullable Object compile(RenderPipeline pipeline, RenderPassLayout.Subpass subpass);
    }

    private RenderPipelinePrewarmer() {
    }

    /** Complete deterministic prewarm set for the active registered pipeline graph. */
    public static Plan plan() {
        Set<Target> targets = new LinkedHashSet<>();
        List<RenderPipeline> pipelines = CombatantRenderPipelines.all();
        for (RenderPipeline pipeline : pipelines) {
            addBaseTargets(targets, pipeline);
        }
        for (RenderPipeline variant : UiSurfaceEffectPipelines.prewarmVariants()) {
            targets.add(new Target(variant, SDR_COLOR_ONLY, Kind.SURFACE_EFFECT_COLOR_ONLY));
        }
        return new Plan(new ArrayList<>(targets));
    }

    /** Compiles plan targets through the active RenderSystem pipeline cache. */
    public static Stats prewarm() {
        return prewarm((pipeline, subpass) ->
                RenderSystem.getCompiledPipelineNullable(pipeline, subpass));
    }

    /** Compiles every planned pipeline/subpass pair, isolating failures per target. */
    public static Stats prewarm(Compiler compiler) {
        if (compiler == null) throw new IllegalArgumentException("compiler");
        Plan plan = plan();
        long start = System.nanoTime();
        int compiled = 0;
        int failed = 0;
        for (Target target : plan.targets()) {
            String key = "prewarm-pipeline:" + target.pipeline().getLocation() + ":" + target.kind();
            try {
                if (compiler.compile(target.pipeline(), target.subpass()) != null) {
                    compiled++;
                } else {
                    failed++;
                    DebugLog.warnOnce(key, "Render pipeline unavailable during prewarm: {} ({})",
                            target.pipeline().getLocation(), target.kind());
                }
            } catch (RuntimeException | LinkageError failure) {
                failed++;
                DebugLog.warnOnce(key, "Render pipeline prewarm failed: {} ({})",
                        target.pipeline().getLocation(), target.kind(), failure);
            }
        }
        return new Stats(plan.targets().size(), compiled, failed, System.nanoTime() - start);
    }

    /** Testable description of the canonical layouts produced for one registered pipeline. */
    static List<Target> targetsFor(RenderPipeline pipeline) {
        Set<Target> targets = new LinkedHashSet<>();
        addBaseTargets(targets, pipeline);
        return List.copyOf(targets);
    }

    private static void addBaseTargets(Set<Target> targets, @Nullable RenderPipeline pipeline) {
        if (pipeline == null) return;
        List<GpuFormat> declared = declaredFormats(pipeline);
        boolean customFormats = !declared.equals(SDR_FALLBACK_FORMATS);
        targets.add(new Target(pipeline,
                customFormats ? layout(declared, false) : SDR_COLOR_ONLY, Kind.SDR_COLOR_ONLY));
        if (needsDepthPass(pipeline)) {
            targets.add(new Target(pipeline,
                    customFormats ? layout(declared, true) : SDR_COLOR_DEPTH, Kind.SDR_COLOR_DEPTH));
        }

        RenderPipeline fullscreen = HdrFullscreenPipelines.hdrVariantFor(pipeline);
        if (fullscreen != pipeline) {
            targets.add(new Target(fullscreen, HDR_COLOR_ONLY, Kind.HDR_COLOR_ONLY));
        }
        RenderPipeline world = HdrPipelineVariants.hdrWorldVariantFor(pipeline);
        if (world != pipeline) {
            targets.add(new Target(world, HDR_COLOR_ONLY, Kind.HDR_COLOR_ONLY));
            targets.add(new Target(world, HDR_COLOR_DEPTH, Kind.HDR_COLOR_DEPTH));
        }
    }

    private static List<GpuFormat> declaredFormats(RenderPipeline pipeline) {
        List<GpuFormat> declared = PipelineColorFormats.declared(pipeline);
        if (declared.isEmpty()) return SDR_FALLBACK_FORMATS;
        List<GpuFormat> resolved = new ArrayList<>(declared.size());
        for (GpuFormat format : declared) resolved.add(format == null ? null : format);
        return List.copyOf(resolved);
    }

    private static boolean needsDepthPass(RenderPipeline pipeline) {
        if (pipeline.getDepthStencilState() != null && pipeline.getDepthStencilState().depthTest() != null) {
            return true;
        }
        RenderPipelineSpec spec = RenderPipelineRegistry.global().get(pipeline);
        PipelineMetadata metadata = spec != null ? spec.metadata() : null;
        return metadata != null && metadata.depthPolicy().needsDepthAttachment();
    }

    private static RenderPassLayout layout(List<GpuFormat> colorFormats, boolean depth) {
        RenderPassLayout.Builder builder = RenderPassLayout.builder("prewarm_layout");
        List<RenderPassLayout.Builder.Attachment> attachments = new ArrayList<>();
        int[] physicalBySlot = new int[colorFormats.size()];
        for (int slot = 0; slot < colorFormats.size(); slot++) {
            GpuFormat format = colorFormats.get(slot);
            if (format == null) {
                physicalBySlot[slot] = -1;
                continue;
            }
            physicalBySlot[slot] = attachments.size();
            attachments.add(builder.withAttachment(format));
        }
        RenderPassLayout.Builder.Attachment depthAttachment = depth
                ? builder.withAttachment(GpuFormat.D32_FLOAT)
                : null;
        RenderPassLayout.Builder.Subpass subpass = builder.withSubpass("main");
        for (int slot = 0; slot < physicalBySlot.length; slot++) {
            int physical = physicalBySlot[slot];
            if (physical >= 0) subpass.withColorAttachment(attachments.get(physical), slot);
        }
        if (depthAttachment != null) subpass.withDepthAttachment(depthAttachment);
        return builder.build();
    }
}
