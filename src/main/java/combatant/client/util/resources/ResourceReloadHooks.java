/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.resources;

import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.util.logging.DebugMode;
import combatant.client.config.MainConfig;
import combatant.client.features.module.Modules;
import combatant.client.features.gui.clickgui.settings.I18nDuplicateScanner;
import combatant.client.features.gui.clickgui.settings.I18nPreflightManager;
import combatant.client.features.gui.clickgui.settings.SettingI18n;
import net.minecraft.server.packs.resources.ResourceManager;
import combatant.client.features.module.modules.visuals.NameTags;
import combatant.client.util.resources.asset.AssetAutoLoader;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.blockentity.ModelPartGeometryCache;
import combatant.client.render.engine.blockentity.StaticModelGeometryCache;
import combatant.client.render.engine.prewarm.RenderPrewarmManager;
import combatant.client.render.engine.renderer.ui.UiBlurResources;
import combatant.client.render.engine.renderer.ui.UiShaderMaterialReload;
import combatant.client.render.engine.depth.EntityDepthLayer;
import combatant.client.render.engine.depth.PreTranslucentDepth;
import combatant.client.render.engine.depth.SeeInvisiblesVisualDepth;
import combatant.client.render.engine.depth.WorldSceneDepth;
import combatant.client.render.engine.material.MaterialRegistry;
import combatant.client.render.engine.shader.ShaderSourceGeneration;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.media.MediaSessionService;

public enum ResourceReloadHooks {
    ;

    public static void onReload(ResourceManager manager) {
        if (manager == null) return;
        ShaderSourceGeneration.refresh(manager);
        UiShaderMaterialReload.invalidate();
        UiBlurResources.invalidateRetainedCaches();
        StaticModelGeometryCache.global().clear();
        ModelPartGeometryCache.global().clear();
        if (RenderSystem.isOnRenderThread()) {
            SeeInvisiblesVisualDepth.releaseResources();
            EntityDepthLayer.releaseResources();
            PreTranslucentDepth.releaseResources();
            WorldSceneDepth.reset();
            combatant.client.render.engine.visibility.SharedHiZ.get().releaseBackendResources(null);
        }

        boolean shaderResourcesPublished = false;
        try {
            // Static resource-backed systems are discovered through @AssetLoad.
            AssetAutoLoader.reload(manager);
            MaterialRegistry.global().reload(manager);

            SettingI18n.prepareI18nPreflightPass();
            if (isI18nDiagnosticsEnabled()) {
                I18nDuplicateScanner.scan(manager, "resource reload");
                I18nPreflightManager.preflight("resource reload");
            }

            // Per-instance/dynamic caches keep their explicit owners.
            NameTags tags = Modules.get(NameTags.class);
            if (tags != null) {
                tags.onResourceReload();
            }

            MediaSessionService.get().onResourceReload();

            // Shader compilation is a discovered post-reload asset hook.
            AssetAutoLoader.postReload(manager);
            UiShaderMaterialReload.prepare(manager);
            shaderResourcesPublished = true;

            try {
                RenderPrewarmManager.invalidateDeferred();
                RenderPrewarmManager.prewarm("shader reload complete");
            } catch (RuntimeException t) {
                DebugLog.error("[Combatant] Render prewarm failed after resource reload", t);
            }
        } catch (RuntimeException e) {
            DebugLog.error("Combatant resource reload failed before render resources were published", e);
            throw e;
        } finally {
            // A failed reload must not authorize custom UI/pipeline compilation.
            // Optional prewarm failures do not invalidate already published shaders.
            if (shaderResourcesPublished) {
                RenderResourceReadiness.markReady("shader reload complete");
                RenderPrewarmManager.onRenderResourcesReady();
            }
        }
    }

    static boolean isI18nDiagnosticsEnabled() {
        return isI18nDiagnosticsEnabled(MainConfig.get().getDebugMode());
    }

    static boolean isI18nDiagnosticsEnabled(DebugMode debugMode) {
        return (debugMode != null && debugMode != DebugMode.OFF)
                || Boolean.getBoolean("combatant.i18n.preflight");
    }
}
