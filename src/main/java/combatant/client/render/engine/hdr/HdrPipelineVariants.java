/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.hdr;

import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.*;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import combatant.client.mixininterface.IRenderPipeline;
import combatant.client.render.engine.pipeline.PipelineColorFormats;
import combatant.client.render.engine.rhi.pipeline.PipelineDomain;
import combatant.client.render.engine.rhi.pipeline.RenderPipelineRegistry;
import net.minecraft.client.renderer.ShaderDefines;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Logical variants share RenderPearl's compiled-pipeline cache and resource-reload lifetime. */
public final class HdrPipelineVariants {
    public static final String LEGACY_COLOR = "COMBATANT_HDR_LEGACY_COLOR";
    public static final String PREMULTIPLIED_COLOR = "COMBATANT_HDR_PREMULTIPLIED_COLOR";
    /** Source shader switches authored color inputs to linear when LINEAR_COLOR is enabled. */
    public static final String MANAGED_COLOR = "COMBATANT_HDR_MANAGED_COLOR";
    public static final String LINEAR_COLOR = "COMBATANT_SCENE_LINEAR_COLOR";
    public static final String DATA_OUTPUT = "COMBATANT_DATA_OUTPUT";
    /** Display-authored material opacity, separate from texture and geometric coverage. */
    public static final String DISPLAY_OPACITY = "COMBATANT_HDR_DISPLAY_OPACITY";
    // Vanilla item permutations share locations but differ in defines and vertex layouts.
    // Weak identity keys keep each association scoped to its compiled pipeline's lifetime.
    private static final Map<CompiledRenderPipeline, RenderPipeline> SOURCES = new MapMaker().weakKeys().makeMap();
    private static final Map<RenderPipeline, Map<String, RenderPipeline>> VARIANTS = new WeakHashMap<>();
    private static long nextVariantId;

    private HdrPipelineVariants() { }

    /** Associates successful compilation results before callers can bind them, including after reload. */
    public static CompletableFuture<CompiledRenderPipeline.Pending> trackCompilation(RenderPipeline pipeline,
            CompletableFuture<CompiledRenderPipeline.Pending> pending) {
        return pending.thenApply(result -> () -> {
            CompiledRenderPipeline compiled = result.finishCompile();
            if (compiled != null) SOURCES.put(compiled, pipeline);
            return compiled;
        });
    }

    /**
     * Associates a synchronous cache compilation with its logical pipeline once the pending
     * result is finalized by {@code PipelineCache}.
     */
    public static CompiledRenderPipeline.Pending trackSynchronousCompilation(RenderPipeline pipeline,
            CompiledRenderPipeline.Pending pending) {
        if (pending == null || pending == CompiledRenderPipeline.Pending.NULL) return pending;
        return () -> {
            CompiledRenderPipeline compiled = pending.finishCompile();
            if (compiled != null) SOURCES.put(compiled, pipeline);
            return compiled;
        };
    }

    /** Returns the exact logical pipeline used to compile this object, or null for untracked results. */
    public static RenderPipeline sourceOf(CompiledRenderPipeline compiled) {
        return SOURCES.get(compiled);
    }

    public static CompiledRenderPipeline select(CompiledRenderPipeline compiled,
                                                RenderPassLayout.Subpass subpass,
                                                List<GpuTextureView> colorAttachments) {
        if (!HdrScene.active() || subpass == null || colorAttachments.isEmpty()
                || colorAttachments.getFirst() == null) return compiled;
        RenderPipeline base = sourceOf(compiled);
        if (base == null || base instanceof Variant) return compiled;
        List<GpuFormat> formats = colorAttachments.stream().map(view -> view == null ? null
                : view.texture().getFormat()).toList();
        RenderPipeline variant = variantFor(base, formats,
                HdrScene.ownsColorAttachment(colorAttachments.getFirst()));
        return variant == base ? compiled : RenderSystem.getCompiledPipeline(variant, subpass);
    }

    /** Resolves the logical pipeline before RHI command validation, only for owned world targets. */
    public static RenderPipeline forWorldAttachment(RenderPipeline base, GpuTextureView attachment) {
        if (!HdrScene.active() || attachment == null) return base;
        RenderPipeline variant = worldVariantFor(base, attachment.texture().getFormat(),
                HdrScene.ownsColorAttachment(attachment));
        if (variant != base) {
            RenderPipelineRegistry registry = RenderPipelineRegistry.global();
            if (registry.get(variant) == null) registry.registerPipeline(variant);
        }
        return variant;
    }

    static RenderPipeline worldVariantFor(RenderPipeline base, GpuFormat format, boolean sceneAttachment) {
        if (!sceneAttachment || format != SceneColor.FORMAT) return base;
        return variantFor(base, List.of(format), true);
    }

    public static RenderPipeline hdrWorldVariantFor(RenderPipeline base) {
        return worldVariantFor(base, SceneColor.FORMAT, true);
    }

    static RenderPipeline variantFor(RenderPipeline base, List<GpuFormat> formats, boolean sceneAttachment) {
        if (base instanceof Variant || formats.isEmpty() || formats.getFirst() == null) return base;
        if (base.getColorTargetStates().size() != formats.size()) return base;
        // OIT accumulates into its own FP16 color attachment and composites into the HDR world later.
        // That attachment is deliberately not owned by HdrScene, but its *color* must be scene-linear.
        boolean oitColor = !sceneAttachment && isOitColorAccumulation(base, formats);
        if (!sceneAttachment && !oitColor) return base;
        boolean hdr = false;
        boolean changed = false;
        List<GpuFormat> declared = PipelineColorFormats.declared(base);
        for (int i = 0; i < formats.size(); i++) {
            GpuFormat format = formats.get(i);
            if (format == SceneColor.FORMAT) hdr = true;
            GpuFormat sourceFormat = i < declared.size() ? declared.get(i) : GpuFormat.RGBA8_UNORM;
            if (sourceFormat == GpuFormat.RGBA8_UNORM && format == SceneColor.FORMAT) changed = true;
        }
        if (!hdr) return base;
        boolean legacy = legacyColor(base);
        boolean managed = base.getShaderDefines().flags().contains(MANAGED_COLOR)
                && !base.getShaderDefines().flags().contains(LINEAR_COLOR);
        if (!changed && !legacy && !managed) return base;
        String key = formats + ":" + legacy + ":" + managed;
        return VARIANTS.computeIfAbsent(base, ignored -> new HashMap<>())
                .computeIfAbsent(key, ignored -> new Variant(base, formats, legacy, managed));
    }

    private static boolean isOitColorAccumulation(RenderPipeline pipeline,
            List<GpuFormat> formats) {
        if (formats.size() != 1 || formats.getFirst() != SceneColor.FORMAT) return false;
        var flags = pipeline.getShaderDefines().flags();
        if (!flags.contains("OIT_ACCUMULATE") || flags.contains("OIT_ALPHA_ONLY")
                || flags.contains("OIT_TRANSMITTANCE") || flags.contains("OIT_DEPTH_BOUNDS")) return false;
        String namespace = pipeline.getLocation().getNamespace();
        return namespace.equals("minecraft") || namespace.equals("sodium")
                || namespace.equals("combatant") && legacyColor(pipeline);
    }

    private static boolean legacyColor(RenderPipeline base) {
        var flags = base.getShaderDefines().flags();
        if (flags.contains("OIT_ALPHA_ONLY") || flags.contains(DATA_OUTPUT)
                || flags.contains(LINEAR_COLOR) || flags.contains(MANAGED_COLOR)) return false;
        String namespace = base.getLocation().getNamespace();
        String path = base.getLocation().getPath();
        if (namespace.equals("minecraft") || namespace.equals("sodium")) {
            String fragment = String.valueOf(base.getShaders().get(ShaderType.FRAGMENT));
            return !fragment.contains("oit_composite") && !fragment.contains("blit")
                    && !fragment.contains("post/") && !fragment.contains("depth");
        }
        if (PipelineColorFormats.first(base) == SceneColor.FORMAT) return false;
        return base instanceof IRenderPipeline extended
                && extended.combatant$getMetadata().domain() == PipelineDomain.WORLD
                || path.startsWith("pipeline/world_") || path.startsWith("pipeline/rig_");
    }

    private static final class Variant extends RenderPipeline {
        Variant(RenderPipeline base, List<GpuFormat> formats, boolean legacy, boolean managed) {
            super(base.getLocation().withSuffix("__hdr_" + Long.toUnsignedString(nextVariantId++, 36)
                            + (legacy ? "_linear" : "")),
                    base.getShaders(), variantDefines(base, legacy, managed),
                    base.getBindGroupLayouts(), base.getColorTargetStates().toArray(ColorTargetState[]::new),
                    base.getDepthStencilState(), base.getPolygonMode(),
                    base.isCull(), base.getVertexFormatBindings().toArray(VertexFormat[]::new),
                    base.getPrimitiveTopology(), base.pushConstantSize());
            PipelineColorFormats.register(this, formats);
            if (base instanceof IRenderPipeline from && (Object) this instanceof IRenderPipeline to) {
                to.combatant$setMetadata(from.combatant$getMetadata());
                to.combatant$setContract(from.combatant$getContract());
                to.combatant$setLineSmooth(from.combatant$getLineSmooth());
            }
            RenderPipelineRegistry.global().registerPipeline(this);
        }
    }

    static ShaderDefines variantDefines(RenderPipeline base, boolean legacy, boolean managed) {
        var defines = ShaderDefines.builder();
        if (legacy) {
            defines.define(LEGACY_COLOR);
        }
        var blend = base.getColorTargetStates().getFirst().blendFunction().orElse(null);
        boolean premultiplied = BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA.equals(blend);
        if ((legacy || managed) && premultiplied) defines.define(PREMULTIPLIED_COLOR);
        if (managed) {
            defines.define(LINEAR_COLOR);
            if (premultiplied || BlendFunction.TRANSLUCENT.equals(blend)) defines.define(DISPLAY_OPACITY);
        }
        return base.getShaderDefines().withOverrides(defines.build());
    }
}
