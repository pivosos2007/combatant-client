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
import combatant.client.render.engine.shader.CombatantShaderSources;
import combatant.client.render.engine.shader.CombatantShaderSources.SurfaceOutput;
import combatant.client.render.engine.ui.material.UiMaterialCatalog;
import combatant.client.render.engine.ui.material.UiMaterialRegistry;
import combatant.client.render.engine.ui.material.UiMaterialResources;
import combatant.client.render.engine.ui.material.UiShaderMaterialSpec;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/** Resource publication hook for the existing material registry and native mesh pipeline cache.
 * The registry lock freezes definitions only for this infrequent reload operation. No live
 * material instance, provider pin, framebuffer or table allocation participates in precompile. */
public final class UiShaderMaterialReload {
    private UiShaderMaterialReload() {}

    public static void prepare(ResourceManager resources) {
        Objects.requireNonNull(resources, "resources");
        var registry = UiMaterialCatalog.registry();
        UiMaterialResources.reload(resources, registry, definitions -> prepareGeneration(resources, definitions));
    }

    private static void prepareGeneration(ResourceManager resources, List<UiMaterialRegistry.Definition<?>> definitions) {
        validateSources(resources, definitions);
        if (RenderSystem.tryGetDevice() == null) return;
        if (!RenderSystem.isOnRenderThread() || CombatantRenderSystem.lifecycle() != FrameLifecycle.IDLE)
            throw new IllegalStateException("Native material reload requires an idle render thread");
        // Native GL/Vulkan compilers resolve sources through the active Minecraft manager.
        // Do not validate one candidate resource pack and compile a different one.
        var minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.getResourceManager() != resources)
            throw new IllegalStateException("Native material reload resource manager is not active");
        var rhi = CombatantRenderSystem.rhi();
        var candidates = new LinkedHashSet<MeshPipelineDescriptor>();
        boolean nativePaint = UiNativeClip.supportsNativeClip(rhi);
        boolean nativeStorage = nativePaint && UiNativeClip.supportsNativeStorage(rhi);
        for (var definition : definitions) {
            if (!(definition.defaults() instanceof UiShaderMaterialSpec material)) continue;
            var variants = nativePaint ? UiNativeTablePaint.materialDescriptors(
                    rhi.advancedShaders(), nativeStorage, material) : List.<MeshPipelineDescriptor>of();
            if (variants.isEmpty()) {
                DebugLog.warnOnce("ui.material.precompile.unavailable." + definition.key().id()
                                + "." + rhi.capabilities().backendName(),
                        "[UI] No compatible shader material descriptors for {} on {}", definition.key().id(),
                        rhi.capabilities().backendName());
            }
            candidates.addAll(variants);
        }
        var stats = rhi.resources().replaceNativePipelineGeneration(rhi.advancedShaders(), candidates);
        DebugLog.renderThread("[UI] Native material generation prepared: " + stats.compiled()
                + " pipelines, " + stats.unsupported() + " unsupported descriptors");
    }

    /** Validate every registered shader's ABI and include graph, even if a device is not yet
     * available. Sampled-only variants cover each semantic combination. Storage-specific
     * permutations are compiled by the active backend during generation preparation. */
    static void validateSources(ResourceManager resources, List<UiMaterialRegistry.Definition<?>> definitions) {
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
