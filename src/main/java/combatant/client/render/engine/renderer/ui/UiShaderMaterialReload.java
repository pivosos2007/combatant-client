/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.FrameLifecycle;
import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;
import combatant.client.render.engine.rhi.resource.NativeMeshPipelineCache;
import combatant.client.render.engine.shader.CombatantShaderSources;
import combatant.client.render.engine.shader.CombatantShaderSources.SurfaceOutput;
import combatant.client.render.engine.ui.material.UiTintBandMaterial;
import combatant.client.render.engine.ui.material.UiMaterialContract;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/** Validate shader contracts and prepare the initial native UI pipelines during resource reload. */
public final class UiShaderMaterialReload {
    private static boolean nativeGenerationPrepared;

    private UiShaderMaterialReload() {}

    public static void prepare(ResourceManager resources) {
        Objects.requireNonNull(resources, "resources");
        prepareGeneration(resources, List.of(UiTintBandMaterial.DEFINITION));
    }

    private static void prepareGeneration(ResourceManager resources, List<UiMaterialContract.Definition<?>> definitions) {
        var seen = validateSources(resources, definitions);
        if (RenderSystem.tryGetDevice() == null) return;
        if (!RenderSystem.isOnRenderThread() || CombatantRenderSystem.lifecycle() != FrameLifecycle.IDLE)
            throw new IllegalStateException("Native material reload requires an idle render thread");
        // Native GL/Vulkan compilers resolve sources through the active Minecraft manager.
        // Do not validate one candidate resource pack and compile a different one.
        var minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.getResourceManager() != resources)
            throw new IllegalStateException("Native material reload resource manager is not active");
        var rhi = CombatantRenderSystem.rhi();
        rhi.resources().retireNativeComputePipelines();
        var candidates = new LinkedHashSet<MeshPipelineDescriptor>();
        var minimal = new LinkedHashSet<MeshPipelineDescriptor>();
        boolean nativePaint = UiNativeClip.supportsNativeClip(rhi);
        boolean nativeStorage = nativePaint && UiNativeClip.supportsNativeStorage(rhi);
        if (nativePaint) {
            var initial = UiNativeClip.initialPipelines(rhi.advancedShaders(), nativeStorage);
            minimal.addAll(initial);
            candidates.addAll(UiNativeClip.allPipelines(rhi.advancedShaders(), nativeStorage));
            candidates.addAll(UiNativeTablePaint.gradientDescriptors(rhi.advancedShaders(), nativeStorage));
        }
        for (var definition : definitions) {
            if (!(definition.defaults() instanceof UiShaderMaterialSpec material)) continue;
            var variants = nativePaint ? UiNativeTablePaint.materialDescriptors(
                    rhi.advancedShaders(), nativeStorage, material) : List.<MeshPipelineDescriptor>of();
            if (variants.isEmpty()) {
                DebugLog.warnOnce("ui.material.precompile.unavailable." + definition.key().id()
                                + "." + rhi.capabilities().backendName(),
                        "[UI] No compatible shader material descriptors for {} on {}", definition.key().id(),
                        rhi.capabilities().backendName());
                continue;
            }
            for (var variant : variants) {
                validateSource(resources, seen, variant.fragmentShader(), definition.key().id());
                candidates.add(variant);
            }
            minimal.add(initialMaterial(variants, material));
        }
        long start = System.nanoTime();
        NativeMeshPipelineCache.GenerationStats stats;
        try {
            stats = rhi.resources().replaceNativePipelineGeneration(rhi.advancedShaders(), candidates);
        } catch (RuntimeException | LinkageError failure) {
            DebugLog.warnOnce("ui.pipeline-prewarm." + rhi.capabilities().backendName(),
                    "[UI] Full native pipeline prewarm failed on {}; preparing the minimal set",
                    rhi.capabilities().backendName(), failure);
            stats = rhi.resources().replaceNativePipelineGeneration(rhi.advancedShaders(), minimal);
        }
        nativeGenerationPrepared = true;
        DebugLog.info("[UI] Prepared {} native pipelines on {} in {} ms ({} unsupported)",
                stats.compiled(), rhi.capabilities().backendName(), (System.nanoTime() - start) / 1_000_000L,
                stats.unsupported());
    }

    /** Re-runs deferred native compilation once the render lifecycle barrier allows GPU work. */
    public static boolean prepareIfNeeded() {
        if (nativeGenerationPrepared) return true;
        if (!RenderSystem.isOnRenderThread()
                || CombatantRenderSystem.lifecycle() != FrameLifecycle.IDLE) {
            return false;
        }
        var minecraft = Minecraft.getInstance();
        if (minecraft == null) return false;
        prepare(minecraft.getResourceManager());
        return nativeGenerationPrepared;
    }

    public static void invalidate() {
        nativeGenerationPrepared = false;
    }

    static MeshPipelineDescriptor initialMaterial(List<MeshPipelineDescriptor> variants, UiShaderMaterialSpec material) {
        var storage = UiNativeTablePaint.descriptor(0, true, 0, material);
        return variants.contains(storage) ? storage : UiNativeTablePaint.descriptor(0, false, 0, material);
    }

    /** Validate every registered shader's ABI and include graph, even if a device is not yet
     * available. Sampled-only variants cover each semantic combination. */
    static LinkedHashSet<Identifier> validateSources(ResourceManager resources, List<UiMaterialContract.Definition<?>> definitions) {
        var seen = new LinkedHashSet<Identifier>();
        for (var definition : definitions) {
            if (!(definition.defaults() instanceof UiShaderMaterialSpec material)) continue;
            for (int gradient : new int[]{-1, 0}) for (int clip : new int[]{0, 2}) {
                var fragment = material.fragmentVariant(clip, false, gradient);
                validateSource(resources, seen, fragment, definition.key().id());
                validateSource(resources, seen, CombatantShaderSources.surfaceEffectVariantId(fragment,
                        SurfaceOutput.FRAG_COLOR), definition.key().id());
            }
        }
        return seen;
    }

    private static void validateSource(ResourceManager resources, LinkedHashSet<Identifier> seen,
                                       Identifier fragment, Identifier material) {
        if (!seen.add(fragment)) return;
        try {
            CombatantShaderSources.load(resources, fragment, ShaderType.FRAGMENT);
        } catch (RuntimeException failure) {
            throw new IllegalStateException("Invalid shader material " + material + ": " + fragment, failure);
        }
    }
}
