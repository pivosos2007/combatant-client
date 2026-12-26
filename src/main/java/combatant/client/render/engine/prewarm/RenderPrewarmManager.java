/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.prewarm;

import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.events.Events;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.render.engine.TextureStorage;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.pipeline.ui.UiGlassVisualPipelines;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.rhi.backend.vulkan.VulkanShaderCache;
import combatant.client.render.engine.renderer.ui.ItemBatchRenderer;
import combatant.client.render.engine.renderer.ui.UiPbrTextureSets;
import combatant.client.render.engine.renderer.ui.UiShaderMaterialReload;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.svg.SvgMsdfRegistry;
import combatant.client.render.engine.text.FontInfo;
import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.resources.RenderResourceReadiness;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public enum RenderPrewarmManager {
    ;

    private static boolean pickerCatalogPending;
    private static boolean gpuLifecycleReady;
    private static boolean cpuPrewarmPending;
    private static boolean gpuPrewarmPending;
    private static boolean materialDependenciesPending;
    private static boolean nativePipelinesReady;
    private static String pendingGpuReason = "deferred";
    private static final WarmupPlan warmupPlan = new WarmupPlan();
    private static boolean gpuAtlasPending;
    private static int atlasWarmModeIndex;
    private static int atlasWarmCursor;
    private static List<ItemStack> atlasWarmStacks = List.of();
    private static boolean atlasPopulationFailed;

    /**
     * Early entrypoint-safe warmup. This method performs only CPU-side work until
     * {@link #onClientStarted()} confirms that Blaze3D has created its final GpuDevice.
     *
     * <p>{@code RenderSystem.isOnRenderThread()} is not a device-readiness check: Fabric invokes
     * client entrypoints on the render thread while Minecraft is still constructing, before
     * {@code RenderSystem.getDevice()} is legal. GPU-backed fonts, SVG MSDF textures, fullscreen
     * meshes, menu textures and GuiItemAtlas allocation are therefore queued for the started
     * lifecycle instead of being touched here.</p>
     */
    public static void prewarm(String reason) {
        if (!RuntimeGate.canRunClientLogic()) return;

        long startedNs = System.nanoTime();

        RenderPrewarmContributors.CpuStats cpuStats;
        if (gpuLifecycleReady) {
            cpuStats = prewarmCpuPhase();
            cpuPrewarmPending = false;
        } else {
            // Defer registered CPU warmup until after startup resource reload and the client lifecycle barrier.
            cpuPrewarmPending = true;
            cpuStats = RenderPrewarmContributors.CpuStats.ZERO;
        }

        // Registry-backed picker catalogs are not safe during Fabric's client entrypoint: 26.2
        // binds Holder component sets later in startup. Keep them pending until BOTH the client
        // lifecycle and the initial resource publication barrier are complete.
        pickerCatalogPending = true;

        resetDeferredItemAtlasWarmup();
        requestGpuPrewarm(reason);

        double elapsedMs = (System.nanoTime() - startedNs) / 1_000_000.0;
        DebugLog.renderThread("[Combatant][Prewarm] %s: cpu phase (%s); ui-scripts=%d changed, %d cached, %d errors; gpu=%s; deferred picker+item warmup armed (%.2f ms)",
                reason, gpuLifecycleReady ? "immediate" : "deferred",
                cpuStats.changed(), cpuStats.cached(), cpuStats.errors(),
                gpuLifecycleReady ? "ready" : "waiting-for-client-started", elapsedMs);
    }

    /**
     * Fabric CLIENT_STARTED is the first lifecycle point used by Combatant where Blaze3D's device
     * is guaranteed to exist. Materialize GPU-owned warmup resources before entering normal use.
     */
    public static void onClientStarted() {
        gpuLifecycleReady = true;
        if (!gpuPrewarmPending) {
            gpuPrewarmPending = true;
            pendingGpuReason = "client started";
        }
        runReadyWarmup();
    }

    /**
     * Called immediately after the shader/resource reload publishes its final resource generation.
     * Startup ordering differs between loaders/mixins, so this forms the second half of a two-way
     * barrier with {@link #onClientStarted()}: whichever side becomes ready last starts warmup.
     */
    public static void onRenderResourcesReady() {
        runReadyWarmup();
    }

    /** Called when a material-producing module changes its active state. */
    public static void onVisualConfigurationChanged() {
        materialDependenciesPending = true;
        runReadyWarmup();
    }

    private static void requestGpuPrewarm(String reason) {
        gpuPrewarmPending = true;
        if (reason != null && !reason.isBlank()) {
            pendingGpuReason = reason;
        }
        if (gpuLifecycleReady) {
            runReadyWarmup();
        }
    }

    private static boolean warmupBarrierReady() {
        return gpuLifecycleReady
                && RenderSystem.tryGetDevice() != null
                && RenderResourceReadiness.isReady()
                && RenderSystem.isOnRenderThread();
    }

    private static void runReadyWarmup() {
        if (!warmupBarrierReady()) return;

        if (pickerCatalogPending && RenderPrewarmContributors.prepareCatalogWarmup()) {
            pickerCatalogPending = false;
        }

        runPendingGpuPrewarm();
        runPendingMaterialPrewarm();
    }

    private static void runPendingMaterialPrewarm() {
        if (!warmupBarrierReady() || !materialDependenciesPending) return;
        materialDependenciesPending = false;
        RenderPrewarmCollectEvent event = new RenderPrewarmCollectEvent("active visuals changed");
        Events.BUS.post(event);
        warmupPlan.enqueueFull(false, event.fonts(), event.fontAssets(), false,
                event.svgMsdfIcons(), event.glassVisualShaders(), event.pbrMaterials());
        warmupPlan.executeAll(LIVE_EXECUTOR);
        warmupPlan.clear();
        VulkanShaderCache.flushAll();
    }

    private static void runPendingGpuPrewarm() {
        if (!warmupBarrierReady() || !gpuPrewarmPending) return;

        String reason = pendingGpuReason;
        gpuPrewarmPending = false;
        long startedNs = System.nanoTime();

        RenderPrewarmCollectEvent event = new RenderPrewarmCollectEvent(reason);
        Events.BUS.post(event);
        warmupPlan.enqueueFull(
                cpuPrewarmPending,
                event.fonts(),
                event.fontAssets(),
                true,
                event.svgMsdfIcons(),
                event.glassVisualShaders(),
                event.pbrMaterials());
        cpuPrewarmPending = false;

        // Full synchronous materialization at the readiness barrier: no per-tick trickle for
        // fonts, SVG icons, glass visuals, PBR textures, UI meshes or registered pipelines.
        warmupPlan.executeAll(LIVE_EXECUTOR);

        ensureGpuPipelineAssets(reason);
        VulkanShaderCache.flushAll();

        double elapsedMs = (System.nanoTime() - startedNs) / 1_000_000.0;
        DebugLog.renderThread("[Combatant][Prewarm] %s: full warmup executed; fonts=%d assets=%d svg-msdf=%d glass=%d pbr=%d (%.2f ms)",
                reason, event.fonts().size(), event.fontAssets().size(), event.svgMsdfIcons().size(),
                event.glassVisualShaders().size(), event.pbrMaterials().size(), elapsedMs);
    }

    /**
     * Compiles every registered render pipeline and native UI pipeline variant, preloads catalog
     * textures and prewarms compute post-process pipelines. Each component is isolated so an
     * optional device feature failure cannot stop the remaining warmup phases.
     */
    private static void ensureGpuPipelineAssets(String reason) {
        final String phase = reason != null ? reason : "gpu warmup";

        // Resource-backed textures, including particle/effect catalogs; idempotent after reload.
        runPrewarmStep("prewarm-textures", TextureStorage::preload);

        runPrewarmStep("prewarm-render-pipelines", () -> {
            RenderPipelinePrewarmer.Stats stats = RenderPipelinePrewarmer.prewarm();
            DebugLog.renderThread("[Combatant][Prewarm] render pipelines: requested=%d compiled=%d failed=%d (%.2f ms)",
                    stats.requested(), stats.compiled(), stats.failed(), stats.elapsedMs());
        });

        if (!nativePipelinesReady) {
            try {
                nativePipelinesReady = UiShaderMaterialReload.prepareIfNeeded();
            } catch (RuntimeException | LinkageError failure) {
                DebugLog.warnOnce("prewarm-native-ui-pipelines",
                        "Native UI pipeline prewarm failed during %s", phase, failure);
            }
        }

        runPrewarmStep("prewarm-glass-builtins", UiGlassVisualPipelines::prewarmBuiltins);

        runPrewarmStep("prewarm-postprocess", () -> {
            PostProcessManager.initialize();
            PostProcessManager.prewarmAll(CombatantRenderSystem.rhi());
        });

        runPrewarmStep("prewarm-ui-gpu", () -> CombatantRenderSystem.ui().prewarmGpu());
        runPrewarmStep("prewarm-owner-gpu", () ->
                RenderPrewarmContributors.runGpuWarmups(CombatantRenderSystem.rhi()));
    }

    private static void runPrewarmStep(String key, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | LinkageError failure) {
            DebugLog.warnOnce(key, "Render prewarm step failed", failure);
        }
    }

    /**
     * Called from END_CLIENT_TICK. Async picker catalogs remain state-gated, while ready items
     * are warmed without a one-item-per-tick throttle.
     */
    public static void pumpDeferred() {
        if (!RuntimeGate.canRunClientLogic() || !RenderSystem.isOnRenderThread()) return;

        runReadyWarmup();
        if (!warmupBarrierReady()) return;

        if (!nativePipelinesReady) {
            try {
                nativePipelinesReady = UiShaderMaterialReload.prepareIfNeeded();
            } catch (RuntimeException | LinkageError failure) {
                DebugLog.warnOnce("prewarm-native-ui-pipelines",
                        "Native UI pipeline prewarm failed", failure);
            }
        }

        if (gpuAtlasPending) {
            try {
                if (ItemBatchRenderer.prewarmUiItemAtlas()) {
                    gpuAtlasPending = false;
                } else {
                    return;
                }
            } catch (RuntimeException failure) {
                gpuAtlasPending = false;
                atlasPopulationFailed = true;
                DebugLog.warnOnce("prewarm-ui-item-atlas-deferred", "Deferred UI item atlas prewarm failed", failure);
                return;
            }
        }

        if (atlasPopulationFailed) return;
        int catalogCount = RenderPrewarmContributors.catalogCount();
        if (catalogCount <= 0 || atlasWarmModeIndex >= catalogCount) return;

        if (atlasWarmStacks.isEmpty()) {
            int declaredLimit = RenderPrewarmContributors.catalogItemLimit(atlasWarmModeIndex);
            if (declaredLimit < 0) return;
            List<ItemStack> entries = RenderPrewarmContributors.completedCatalogItems(
                    atlasWarmModeIndex, declaredLimit);
            if (entries == null) return;

            int limit = Math.max(0, Math.min(declaredLimit, entries.size()));
            ArrayList<ItemStack> stacks = new ArrayList<>(limit);
            for (int i = 0; i < entries.size() && stacks.size() < limit; i++) {
                ItemStack stack = entries.get(i);
                if (stack != null && !stack.isEmpty()) stacks.add(stack);
            }
            atlasWarmStacks = List.copyOf(stacks);
            atlasWarmCursor = 0;
            if (atlasWarmStacks.isEmpty()) {
                advanceAtlasWarmMode();
                return;
            }
        }

        try {
            while (atlasWarmCursor < atlasWarmStacks.size()) {
                int consumed = ItemBatchRenderer.prewarmUiItems(
                        atlasWarmStacks,
                        atlasWarmCursor,
                        atlasWarmStacks.size() - atlasWarmCursor
                );
                if (consumed <= 0) return;
                atlasWarmCursor += consumed;
            }
            advanceAtlasWarmMode();
        } catch (RuntimeException failure) {
            atlasPopulationFailed = true;
            DebugLog.warnOnce("prewarm-ui-item-models", "UI item model prewarm failed", failure);
        }
    }

    /** Resource/language reload invalidates labels and model-backed atlas contents. */
    public static void invalidateDeferred() {
        RenderPrewarmContributors.invalidateCatalogWarmup();
        pickerCatalogPending = true;
        LayoutRender2D.invalidateTextCaches();
        if (gpuLifecycleReady && RenderSystem.isOnRenderThread()) {
            ItemBatchRenderer.onResourceReload();
        }
        resetDeferredItemAtlasWarmup();
        warmupPlan.clear();
        nativePipelinesReady = false;
    }

    private static void resetDeferredItemAtlasWarmup() {
        gpuAtlasPending = true;
        atlasWarmModeIndex = 0;
        atlasWarmCursor = 0;
        atlasWarmStacks = List.of();
        atlasPopulationFailed = false;
    }

    private static void advanceAtlasWarmMode() {
        atlasWarmModeIndex++;
        atlasWarmCursor = 0;
        atlasWarmStacks = List.of();
    }

    private static RenderPrewarmContributors.CpuStats prewarmCpuPhase() {
        Minecraft mc = Minecraft.getInstance();
        ResourceManager resources = mc == null ? null : mc.getResourceManager();
        return RenderPrewarmContributors.runCpuWarmups(resources);
    }

    interface SliceExecutor {
        void prewarmCpu();
        void prewarmFonts(Set<FontInfo> fonts, Set<Enum<?>> fontAssets);
        void prewarmUiObjects();
        void prewarmSvg(Identifier id);
        void prewarmGlassShader(Identifier shader);
        void prewarmPbrMaterial(UiSurfaceMaterialSpec.Mode mode);
    }

    private static final SliceExecutor LIVE_EXECUTOR = new SliceExecutor() {
        @Override
        public void prewarmCpu() {
            prewarmCpuPhase();
        }

        @Override
        public void prewarmFonts(Set<FontInfo> fonts, Set<Enum<?>> fontAssets) {
            if (!fonts.isEmpty() || !fontAssets.isEmpty()) {
                Fonts.prewarmRenderers(fonts, fontAssets);
            }
        }

        @Override
        public void prewarmUiObjects() {
            RenderPrewarmContributors.runUiWarmups();
        }

        @Override
        public void prewarmSvg(Identifier id) {
            try {
                SvgMsdfRegistry.preload(id);
            } catch (RuntimeException failure) {
                DebugLog.warnOnce("prewarm-svg:" + id, "Failed to prewarm SVG MSDF: %s", id, failure);
            }
        }

        @Override
        public void prewarmGlassShader(Identifier shader) {
            try {
                UiGlassVisualPipelines.prewarm(shader);
            } catch (RuntimeException failure) {
                DebugLog.warnOnce("prewarm-glass-visual:" + shader,
                        "Failed to precompile glass visual %s", shader, failure);
            }
        }

        @Override
        public void prewarmPbrMaterial(UiSurfaceMaterialSpec.Mode mode) {
            try {
                UiPbrTextureSets.resolve(mode);
            } catch (RuntimeException failure) {
                DebugLog.warnOnce("prewarm-ui-pbr:" + mode,
                        "Failed to prewarm UI PBR textures for %s", mode, failure);
            }
        }
    };

    /**
     * Full warmup batch. All queued GPU/CPU phases execute at the readiness barrier in one pass;
     * ordering remains deterministic and duplicate SVG/glass/PBR requests are coalesced.
     */
    static final class WarmupPlan {
        private boolean cpuPending;
        private boolean fontsPending;
        private Set<FontInfo> fonts = Set.of();
        private Set<Enum<?>> fontAssets = Set.of();
        private boolean uiObjectsPending;
        private final Deque<Identifier> svgQueue = new ArrayDeque<>();
        private final Deque<Identifier> glassQueue = new ArrayDeque<>();
        private final Deque<UiSurfaceMaterialSpec.Mode> pbrQueue = new ArrayDeque<>();

        void enqueueFull(boolean cpu,
                         Collection<FontInfo> fonts,
                         Collection<Enum<?>> fontAssets,
                         boolean uiObjects,
                         Collection<Identifier> svgs,
                         Collection<Identifier> glassShaders,
                         Collection<UiSurfaceMaterialSpec.Mode> pbrMaterials) {
            clear();
            this.cpuPending = cpu;
            this.fonts = fonts == null || fonts.isEmpty() ? Set.of() : Set.copyOf(new LinkedHashSet<>(fonts));
            this.fontAssets = fontAssets == null || fontAssets.isEmpty() ? Set.of() : Set.copyOf(new LinkedHashSet<>(fontAssets));
            this.fontsPending = !this.fonts.isEmpty() || !this.fontAssets.isEmpty();
            this.uiObjectsPending = uiObjects;
            if (svgs != null) this.svgQueue.addAll(svgs);
            enqueueMaterials(glassShaders, pbrMaterials);
        }

        void enqueueMaterials(Collection<Identifier> glassShaders,
                              Collection<UiSurfaceMaterialSpec.Mode> pbrMaterials) {
            if (glassShaders != null) {
                for (Identifier shader : glassShaders) {
                    if (shader != null && !glassQueue.contains(shader)) glassQueue.add(shader);
                }
            }
            if (pbrMaterials != null) {
                for (UiSurfaceMaterialSpec.Mode mode : pbrMaterials) {
                    if (mode != null && !pbrQueue.contains(mode)) pbrQueue.add(mode);
                }
            }
        }

        boolean hasWork() {
            return cpuPending || fontsPending || uiObjectsPending
                    || !svgQueue.isEmpty() || !glassQueue.isEmpty() || !pbrQueue.isEmpty();
        }

        void executeAll(SliceExecutor executor) {
            if (cpuPending) {
                cpuPending = false;
                executor.prewarmCpu();
            }
            if (fontsPending) {
                fontsPending = false;
                Set<FontInfo> f = fonts;
                Set<Enum<?>> fa = fontAssets;
                fonts = Set.of();
                fontAssets = Set.of();
                executor.prewarmFonts(f, fa);
            }
            if (uiObjectsPending) {
                uiObjectsPending = false;
                executor.prewarmUiObjects();
            }
            executeMaterials(executor);
        }

        void executeMaterials(SliceExecutor executor) {
            while (!svgQueue.isEmpty()) executor.prewarmSvg(svgQueue.poll());
            while (!glassQueue.isEmpty()) executor.prewarmGlassShader(glassQueue.poll());
            while (!pbrQueue.isEmpty()) executor.prewarmPbrMaterial(pbrQueue.poll());
        }

        void clear() {
            cpuPending = false;
            fontsPending = false;
            fonts = Set.of();
            fontAssets = Set.of();
            uiObjectsPending = false;
            svgQueue.clear();
            glassQueue.clear();
            pbrQueue.clear();
        }
    }
}
