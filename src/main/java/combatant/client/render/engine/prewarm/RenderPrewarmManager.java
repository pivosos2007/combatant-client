/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.prewarm;

import combatant.client.config.values.PickerMode;

import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.addon.ClickGuiSectionManager;
import combatant.client.events.Events;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.picker.PickerCatalogFactory;
import combatant.client.features.gui.clickgui.picker.PickerEntryData;
import combatant.client.features.gui.clickgui.settings.TextListSetting;
import combatant.client.features.gui.hud.script.HudScriptLayouts;
import combatant.client.render.engine.pipeline.ui.UiGlassVisualPipelines;
import combatant.client.render.engine.renderer.ui.ItemBatchRenderer;
import combatant.client.render.engine.renderer.ui.UiPbrTextureSets;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.svg.SvgMsdfRegistry;
import combatant.client.render.engine.text.FontInfo;
import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.resources.RenderResourceReadiness;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public enum RenderPrewarmManager {
    ;

    private static final PickerMode[] ITEM_ATLAS_WARM_MODES = {
            PickerMode.ITEMS,
            PickerMode.BLOCKS
    };
    private static final int[] ITEM_ATLAS_WARM_LIMITS = {64, 32};
    private static final int ITEM_ATLAS_ITEMS_PER_TICK = Math.max(1,
            Integer.getInteger("combatant.render.prewarm.itemsPerTick", 1));
    private static final int SVG_MSDF_PER_TICK = Math.max(1,
            Integer.getInteger("combatant.render.prewarm.svgPerTick", 2));

    private static boolean pickerCatalogPending;
    private static boolean gpuLifecycleReady;
    private static boolean cpuPrewarmPending;
    private static boolean gpuPrewarmPending;
    private static boolean materialDependenciesPending;
    private static String pendingGpuReason = "deferred";
    private static final IncrementalPlan incrementalPlan = new IncrementalPlan(SVG_MSDF_PER_TICK);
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

        UiScriptStats uiScripts;
        if (gpuLifecycleReady) {
            ClickGuiSectionManager.prewarm();
            uiScripts = prewarmUiScripts();
            cpuPrewarmPending = false;
        } else {
            // Defer section/script warmup until after startup resource reload + title screen.
            cpuPrewarmPending = true;
            uiScripts = new UiScriptStats(0, 0, 0);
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
                uiScripts.changed(), uiScripts.cached(), uiScripts.errors(),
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
                && RenderResourceReadiness.isReady()
                && RenderSystem.isOnRenderThread();
    }

    private static void runReadyWarmup() {
        if (!warmupBarrierReady()) return;

        if (pickerCatalogPending) {
            if (PickerCatalogFactory.prewarmAsync()) {
                pickerCatalogPending = false;
            }
        }

        runPendingGpuPrewarm();
        runPendingMaterialPrewarm();
    }

    private static void runPendingMaterialPrewarm() {
        if (!warmupBarrierReady() || !materialDependenciesPending) return;
        materialDependenciesPending = false;
        RenderPrewarmCollectEvent event = new RenderPrewarmCollectEvent("active visuals changed");
        Events.BUS.post(event);
        incrementalPlan.enqueueMaterials(event.glassVisualShaders(), event.pbrMaterials());
    }

    private static void runPendingGpuPrewarm() {
        if (!warmupBarrierReady() || !gpuPrewarmPending) return;

        String reason = pendingGpuReason;
        gpuPrewarmPending = false;
        long startedNs = System.nanoTime();

        RenderPrewarmCollectEvent event = new RenderPrewarmCollectEvent(reason);
        Events.BUS.post(event);
        incrementalPlan.enqueueFull(
                cpuPrewarmPending,
                event.fonts(),
                event.fontAssets(),
                true,
                event.svgMsdfIcons(),
                event.glassVisualShaders(),
                event.pbrMaterials());
        cpuPrewarmPending = false;

        double elapsedMs = (System.nanoTime() - startedNs) / 1_000_000.0;
        DebugLog.renderThread("[Combatant][Prewarm] %s: queued incremental gpu warmup; fonts=%d svg-msdf=%d pbr=%d glass=%d (%.2f ms)",
                reason, event.fonts().size(), event.svgMsdfIcons().size(),
                event.pbrMaterials().size(), event.glassVisualShaders().size(), elapsedMs);
    }

    /**
     * Called from END_CLIENT_TICK. GPU work remains on the render thread, but only one tiny slice
     * is materialized per tick so startup assets and item catalogs cannot hitch the title screen.
     */
    public static void pumpDeferred() {
        if (!RuntimeGate.canRunClientLogic() || !RenderSystem.isOnRenderThread()) return;

        runReadyWarmup();
        if (!warmupBarrierReady()) return;

        if (incrementalPlan.hasWork()) {
            incrementalPlan.step(LIVE_EXECUTOR);
            return;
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

        if (atlasPopulationFailed || atlasWarmModeIndex >= ITEM_ATLAS_WARM_MODES.length) return;

        if (atlasWarmStacks.isEmpty()) {
            PickerMode mode = ITEM_ATLAS_WARM_MODES[atlasWarmModeIndex];
            List<PickerEntryData> entries = PickerCatalogFactory.completedEntries(mode);
            if (entries == null) return;

            int limit = Math.min(ITEM_ATLAS_WARM_LIMITS[atlasWarmModeIndex], entries.size());
            ArrayList<ItemStack> stacks = new ArrayList<>(limit);
            for (int i = 0; i < entries.size() && stacks.size() < limit; i++) {
                ItemStack stack = entries.get(i).stack();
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
            int consumed = ItemBatchRenderer.prewarmUiItems(
                    atlasWarmStacks,
                    atlasWarmCursor,
                    ITEM_ATLAS_ITEMS_PER_TICK
            );
            if (consumed <= 0) return;
            atlasWarmCursor += consumed;
            if (atlasWarmCursor >= atlasWarmStacks.size()) {
                advanceAtlasWarmMode();
            }
        } catch (RuntimeException failure) {
            atlasPopulationFailed = true;
            DebugLog.warnOnce("prewarm-ui-item-models", "Incremental UI item model prewarm failed", failure);
        }
    }

    /** Resource/language reload invalidates labels and model-backed atlas contents. */
    public static void invalidateDeferred() {
        PickerCatalogFactory.invalidateAsyncCaches();
        pickerCatalogPending = true;
        LayoutRender2D.invalidateTextCaches();
        if (gpuLifecycleReady && RenderSystem.isOnRenderThread()) {
            ItemBatchRenderer.onResourceReload();
        }
        resetDeferredItemAtlasWarmup();
        incrementalPlan.clear();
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

    private static UiScriptStats prewarmUiScripts() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) {
            return new UiScriptStats(0, 0, 0);
        }
        var stats = HudScriptLayouts.prewarmRegistered(mc.getResourceManager());
        return new UiScriptStats(stats.changed(), stats.unchanged(), stats.errors());
    }

    private record UiScriptStats(int changed, int cached, int errors) {
    }

    interface SliceExecutor {
        void prewarmCpu();
        void prewarmFonts(Set<FontInfo> fonts, Set<Enum<?>> fontAssets);
        void prewarmClickGuiUiObjects();
        void prewarmSvg(Identifier id);
        void prewarmGlassShader(Identifier shader);
        void prewarmPbrMaterial(UiSurfaceMaterialSpec.Mode mode);
    }

    private static final SliceExecutor LIVE_EXECUTOR = new SliceExecutor() {
        @Override
        public void prewarmCpu() {
            ClickGuiSectionManager.prewarm();
            prewarmUiScripts();
        }

        @Override
        public void prewarmFonts(Set<FontInfo> fonts, Set<Enum<?>> fontAssets) {
            if (!fonts.isEmpty() || !fontAssets.isEmpty()) {
                Fonts.prewarmRenderers(fonts, fontAssets);
            }
        }

        @Override
        public void prewarmClickGuiUiObjects() {
            try {
                ClickGuiRenderer.prewarmUiObjects();
            } catch (RuntimeException failure) {
                DebugLog.warnOnce("prewarm-clickgui-ui", "Failed to prewarm ClickGUI UI objects", failure);
            }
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
     * Pure incremental warmup queue drained one small slice per tick so title-screen startup
     * never blocks on synchronous font/SVG/PBR/shader compilation.
     */
    static final class IncrementalPlan {
        private final int svgPerTick;
        private boolean cpuPending;
        private boolean fontsPending;
        private Set<FontInfo> fonts = Set.of();
        private Set<Enum<?>> fontAssets = Set.of();
        private boolean clickGuiPending;
        private final Deque<Identifier> svgQueue = new ArrayDeque<>();
        private final Deque<Identifier> glassQueue = new ArrayDeque<>();
        private final Deque<UiSurfaceMaterialSpec.Mode> pbrQueue = new ArrayDeque<>();

        IncrementalPlan(int svgPerTick) {
            this.svgPerTick = Math.max(1, svgPerTick);
        }

        void enqueueFull(boolean cpu,
                         Collection<FontInfo> fonts,
                         Collection<Enum<?>> fontAssets,
                         boolean clickGui,
                         Collection<Identifier> svgs,
                         Collection<Identifier> glassShaders,
                         Collection<UiSurfaceMaterialSpec.Mode> pbrMaterials) {
            clear();
            this.cpuPending = cpu;
            this.fonts = fonts == null || fonts.isEmpty() ? Set.of() : Set.copyOf(new LinkedHashSet<>(fonts));
            this.fontAssets = fontAssets == null || fontAssets.isEmpty() ? Set.of() : Set.copyOf(new LinkedHashSet<>(fontAssets));
            this.fontsPending = !this.fonts.isEmpty() || !this.fontAssets.isEmpty();
            this.clickGuiPending = clickGui;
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
            return cpuPending || fontsPending || clickGuiPending
                    || !svgQueue.isEmpty() || !glassQueue.isEmpty() || !pbrQueue.isEmpty();
        }

        boolean step(SliceExecutor executor) {
            if (cpuPending) {
                cpuPending = false;
                executor.prewarmCpu();
                return true;
            }
            if (fontsPending) {
                fontsPending = false;
                Set<FontInfo> f = fonts;
                Set<Enum<?>> fa = fontAssets;
                fonts = Set.of();
                fontAssets = Set.of();
                executor.prewarmFonts(f, fa);
                return true;
            }
            if (clickGuiPending) {
                clickGuiPending = false;
                executor.prewarmClickGuiUiObjects();
                return true;
            }
            if (!svgQueue.isEmpty()) {
                for (int i = 0; i < svgPerTick && !svgQueue.isEmpty(); i++) {
                    executor.prewarmSvg(svgQueue.poll());
                }
                return true;
            }
            if (!glassQueue.isEmpty()) {
                executor.prewarmGlassShader(glassQueue.poll());
                return true;
            }
            if (!pbrQueue.isEmpty()) {
                executor.prewarmPbrMaterial(pbrQueue.poll());
                return true;
            }
            return false;
        }

        void clear() {
            cpuPending = false;
            fontsPending = false;
            fonts = Set.of();
            fontAssets = Set.of();
            clickGuiPending = false;
            svgQueue.clear();
            glassQueue.clear();
            pbrQueue.clear();
        }
    }
}
