/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.addon;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.api.v0.render.CombatantPostProcessCallback;
import combatant.client.api.v0.render.CombatantPostProcessContext;
import combatant.client.api.v0.render.CombatantRenderCallback;
import combatant.client.api.v0.render.CombatantRenderContext;
import combatant.client.api.v0.render.CombatantRenderStage;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.postprocess.PostProcessExecutionContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.postprocess.PostProcessPass;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.util.logging.DebugLog;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public enum AddonRenderPipelineManager {
    ;

    // Writers publish a new map under the registration lock. A frame can safely
    // finish iterating its snapshot even if a callback unregisters itself.
    private static volatile EnumMap<CombatantRenderStage, RegisteredRenderCallback[]> stages =
            new EnumMap<>(CombatantRenderStage.class);
    private static final RegisteredRenderCallback[] EMPTY = new RegisteredRenderCallback[0];

    public static synchronized boolean register(String addonId,
                                                String callbackId,
                                                CombatantRenderStage stage,
                                                CombatantRenderCallback callback) {
        String normalizedAddonId = normalize(addonId);
        String normalizedCallbackId = normalize(callbackId);
        if (normalizedAddonId.isBlank() || normalizedCallbackId.isBlank() || stage == null || callback == null) {
            return false;
        }
        RegisteredRenderCallback[] callbacks = stages.getOrDefault(stage, EMPTY);
        for (RegisteredRenderCallback registered : callbacks) {
            if (registered.addonId().equals(normalizedAddonId) && registered.callbackId().equals(normalizedCallbackId)) {
                return false;
            }
        }
        var next = new EnumMap<>(stages);
        var entries = Arrays.copyOf(callbacks, callbacks.length + 1);
        entries[callbacks.length] = new RegisteredRenderCallback(normalizedAddonId, normalizedCallbackId, callback);
        next.put(stage, entries);
        stages = next;
        return true;
    }

    public static boolean hasActiveCallbacks(CombatantRenderStage stage) {
        if (stage == null) return false;
        RegisteredRenderCallback[] callbacks = stages.getOrDefault(stage, EMPTY);
        for (RegisteredRenderCallback callback : callbacks) {
            if (AddonManager.isActive(callback.addonId())) return true;
        }
        return false;
    }

    public static boolean registerPostProcess(String addonId,
                                              String passId,
                                              PostProcessPass.Phase phase,
                                              int priority,
                                              CombatantPostProcessCallback callback) {
        String normalizedAddonId = normalize(addonId);
        String normalizedPassId = normalize(passId);
        if (normalizedAddonId.isBlank() || normalizedPassId.isBlank() || phase == null || callback == null) {
            return false;
        }
        PostProcessManager.register(new AddonPostProcessPass(normalizedAddonId, normalizedPassId, phase, priority, callback));
        return true;
    }

    public static void render2D(CombatantRenderStage stage,
                                HudAnchor hudAnchor,
                                UiDrawContext renderer,
                                TextRenderer textRenderer,
                                GuiGraphicsExtractor guiContext,
                                float tickDelta) {
        render(stage, hudAnchor, renderer, null, null, textRenderer, guiContext, null, tickDelta);
    }

    public static void render3D(CombatantRenderStage stage,
                                Renderer3D renderer,
                                Renderer3D depthRenderer,
                                PoseStack poseStack,
                                float tickDelta) {
        render(stage, null, null, renderer, depthRenderer, null, null, poseStack, tickDelta);
    }

    public static synchronized void unregisterAddon(String addonId) {
        String normalizedAddonId = normalize(addonId);
        var next = new EnumMap<>(stages);
        next.replaceAll((stage, entries) -> Arrays.stream(entries)
                .filter(entry -> !entry.addonId().equals(normalizedAddonId))
                .toArray(RegisteredRenderCallback[]::new));
        stages = next;
    }

    private static void render(CombatantRenderStage stage,
                               HudAnchor hudAnchor,
                               UiDrawContext renderer2D,
                               Renderer3D renderer3D,
                               Renderer3D depthRenderer3D,
                               TextRenderer textRenderer,
                               GuiGraphicsExtractor guiContext,
                               PoseStack poseStack,
                               float tickDelta) {
        RegisteredRenderCallback[] callbacks = stages.getOrDefault(stage, EMPTY);
        for (RegisteredRenderCallback registered : callbacks) {
            if (!AddonManager.isActive(registered.addonId())) continue;
            try {
                registered.callback().render(new CombatantRenderContext(
                        registered.addonId(),
                        registered.callbackId(),
                        stage,
                        hudAnchor,
                        renderer2D,
                        renderer3D,
                        depthRenderer3D,
                        textRenderer,
                        guiContext,
                        poseStack,
                        tickDelta
                ));
            } catch (Throwable t) {
                DebugLog.error("[Addons] Render callback failed: addon=%s id=%s",
                        t, registered.addonId(), registered.callbackId());
            }
        }
    }

    private static String normalize(String id) {
        return id == null ? "" : id.trim().toLowerCase(Locale.ROOT);
    }

    private record RegisteredRenderCallback(String addonId,
                                            String callbackId,
                                            CombatantRenderCallback callback) {
    }

    private record AddonPostProcessPass(String addonId,
                                        String passId,
                                        PostProcessPass.Phase phase,
                                        int priority,
                                        CombatantPostProcessCallback callback) implements PostProcessPass {
        @Override
        public boolean isActive() {
            return AddonManager.isActive(addonId);
        }

        @Override
        public boolean render(PostProcessExecutionContext execution) {
            if (!isActive() || execution == null || execution.context() == null) return false;
            GpuTextureView src = execution.source();
            GpuTextureView dst = execution.destination();
            float tickDelta = execution.context().tickDelta();
            try {
                return callback.render(new CombatantPostProcessContext(addonId, passId, phase, src, dst, tickDelta));
            } catch (Throwable t) {
                DebugLog.error("[Addons] Post-process callback failed: addon=%s id=%s", t, addonId, passId);
                return false;
            }
        }

        @Override
        public int getPriority() {
            return priority;
        }

        @Override
        public Phase getPhase() {
            return phase;
        }
    }
}
