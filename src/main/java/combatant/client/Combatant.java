/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client;

import combatant.client.addon.AddonManager;
import combatant.client.addon.AddonRenderPipelineManager;
import combatant.client.api.v0.render.CombatantRenderStage;
import combatant.client.automation.AutomationRuntime;
import combatant.client.compat.seedcracker.SeedCrackerRuntime;
import combatant.client.compat.xaero.XaeroWaypointHudOverlay;
import combatant.client.config.MainConfig;
import combatant.client.events.Events;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.features.account.AccountConfig;
import combatant.client.features.command.CommandManager;
import combatant.client.features.command.VanillaChatRuntimeCleanup;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.settings.I18nPreflightContributors;
import combatant.client.features.gui.hud.HudElements;
import combatant.client.features.gui.hud.HudRenderSpace;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementBootstrap;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.impl.SwapTooltip;
import combatant.client.features.map.heuristic.HeuristicRuntime;
import combatant.client.features.map.runtime.MapLocationRuntime;
import combatant.client.features.maplink.runtime.MapLinkRuntime;
import combatant.client.features.module.HudPhase;
import combatant.client.features.module.ModuleAutoLoader;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.module.WorldPhase;
import combatant.client.input.CombatantInput;
import combatant.client.input.ModuleBindInputHandler;
import combatant.client.input.minecraft.CombatantTextInputBridge;
import combatant.client.input.minecraft.MinecraftInputAdapter;
import combatant.client.mixininterface.IGuiGraphics;
import combatant.client.render.effects.NetherPortalRiftPass;
import combatant.client.render.effects.SleepOverlayPass;
import combatant.client.render.effects.mask.WorldPostProcessMasks;
import combatant.client.render.effects.orbit.WorldOrbitGravity;
import combatant.client.render.effects.shockwave.WorldBlastShockwaves;
import combatant.client.render.effects.shockwave.WorldExplosionWaves;
import combatant.client.render.effects.shockwave.WorldGlassVapor;
import combatant.client.render.effects.shockwave.WorldHitBubbles;
import combatant.client.render.effects.shockwave.WorldScanWaves;
import combatant.client.render.effects.shockwave.WorldJumpShockwaves;
import combatant.client.render.engine.CombatantRenderEngineBootstrap;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderPhase;
import combatant.client.render.engine.core.RenderPhaseScope;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.prewarm.RenderPrewarmContributors;
import combatant.client.render.engine.prewarm.RenderPrewarmManager;
import combatant.client.render.engine.profiler.ProfilerPhase;
import combatant.client.render.engine.profiler.RenderProfiler2D;
import combatant.client.render.engine.renderer.FullScreenRenderer;
import combatant.client.render.engine.renderer.ui.UiDeferredScheduler;
import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.render.engine.renderer.ui.runtime.script.JavetRuntimeBootstrap;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.helpers.SystemCursor;
import combatant.client.render.helpers.TickDelta;
import combatant.client.render.map.PlayerLocationHudOverlay;
import combatant.client.runtime.*;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.block.bed.SelfBedTracker;
import combatant.client.util.click.AttackPressing;
import combatant.client.util.combat.AntiBotTracker;
import combatant.client.util.combat.ClientAttackEffectListener;
import combatant.client.util.combat.SprintController;
import combatant.client.util.combat.VulcanReachController;
import combatant.client.util.combat.protocol.CombatProtocolHeuristics;
import combatant.client.util.entity.simulation.BoatSimulationCache;
import combatant.client.util.media.MediaSessionService;
import combatant.client.util.network.BacktrackController;
import combatant.client.util.network.BlinkManager;
import combatant.client.util.network.FakeLagController;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.simulation.PlayerSimulationCache;
import combatant.client.util.proxy.ProxyBackend;
import combatant.client.util.pvp.PvpTargetTracker;
import combatant.client.util.pvp.PvpTracker;
import combatant.client.util.session.SessionStatisticsTracker;
import combatant.client.util.target.TargetManager;
import combatant.client.util.time.TimerController;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

public class Combatant implements ClientModInitializer {

    private static void registerRuntimeLifecycle() {
        AddonManager.registerRuntimeLifecycle();
        ClientRuntime.setCallbackCounter(Events.BUS::listenerCount);
        ClientRuntime.setModuleCounter(ModuleManager::registeredCount);

        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override
            public String id() {
                return "modules";
            }

            @Override
            public void shutdown(RuntimeShutdownContext context) {
                ModuleManager.shutdownForRuntime(context);
            }
        });
        ClientRuntime.registerResumeParticipant(new RuntimeResumeParticipant() {
            @Override
            public String id() {
                return "modules";
            }

            @Override
            public void resume(String reason) {
                ModuleManager.restoreAfterSoftPanic(reason);
            }
        });
        ClientRuntime.registerParticipant(AutomationRuntime.INSTANCE.shutdownParticipant());
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override
            public String id() {
                return "clickgui";
            }

            @Override
            public void shutdown(RuntimeShutdownContext context) {
                ClickGuiRenderer.shutdownForRuntime();
            }
        });
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override
            public String id() {
                return "map-duplex";
            }

            @Override
            public void shutdown(RuntimeShutdownContext context) {
                MapLocationRuntime.get().suspend();
                context.increment("duplexStopped", 1);
            }
        });
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override
            public String id() {
                return "vanilla_chat";
            }

            @Override
            public void shutdown(RuntimeShutdownContext context) {
                VanillaChatRuntimeCleanup.clearVanillaChatCache();
                context.increment("vanillaChatCleared", 1);
            }
        });
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override
            public String id() {
                return "hud";
            }

            @Override
            public void shutdown(RuntimeShutdownContext context) {
                if (context.jarReplacement()) {
                    DraggableHudElementRegistry.clearRuntimeReferences();
                    StaticHudElementRegistry.clearRuntimeReferences();
                }
            }
        });
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override
            public String id() {
                return "render";
            }

            @Override
            public void shutdown(RuntimeShutdownContext context) {
                if (context.jarReplacement()) {
                    PostProcessManager.shutdownForRuntime();
                    CombatantRenderSystem.shutdown();
                }
            }
        });
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override
            public String id() {
                return "config-flush";
            }

            @Override
            public void shutdown(RuntimeShutdownContext context) {
                combatant.client.config.profile.ConfigServerBindings.INSTANCE.flushActive();
                combatant.client.config.ConfigSerializer.flushPending();
            }
        });
    }

    private static void renderWorldPhase(WorldPhase phase,
                                         com.mojang.blaze3d.vertex.PoseStack matrices,
                                         net.minecraft.client.renderer.SubmitNodeCollector consumers) {
        if (!RuntimeGate.canRunRender()) return;

        ModuleManager.renderWorld(
                phase,
                matrices,
                consumers,
                TickDelta.tickProgress(false)
        );
    }

    private static void refreshHudFrameTiming(DeltaTracker tickCounter) {
        CombatantRenderSystem.updateFrameTiming(
                TickDelta.tickProgress(tickCounter, false),
                TickDelta.frameDeltaTicks(tickCounter),
                TickDelta.fixedDeltaTicks(tickCounter)
        );
    }

    private static void renderHudPhase(HudPhase phase, GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        if (ClickGuiRenderer.suppressesBackgroundRendering()) return;
        if (!RuntimeGate.canRunHud()) return;
        float tickProgress = TickDelta.tickProgress(tickCounter, false);
        ModuleManager.renderHud(phase, ctx, tickProgress);
        UiLayer layer = deferredLayerForHudPhase(phase);
        if (renderHudEngine(phase, layer, ctx, tickCounter)) {
            appendHudDeferredMarker(layer, ctx);
            DraggableHudElementRegistry.renderNativeHudOverlays(phase, ctx);
        }
    }

    private static boolean renderHudEngine(HudPhase phase,
                                           UiLayer layer,
                                           GuiGraphicsExtractor ctx,
                                           DeltaTracker tickCounter) {
        boolean rawMain = hasHudMainPassWork(phase, HudRenderSpace.UNSCALED)
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_RAW);
        boolean scaledMain = hasHudMainPassWork(phase, HudRenderSpace.SCALED)
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_SCALED);
        boolean xaeroWaypointHudWork = hasXaeroWaypointHudWork(phase);
        boolean playerLocationHudWork = hasPlayerLocationHudWork(phase);
        boolean logicalMain = hasHudMainPassWork(phase, HudRenderSpace.UNSCALED_LOGICAL)
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_LOGICAL)
                || xaeroWaypointHudWork
                || playerLocationHudWork;
        boolean rawForeground = hasHudForegroundPassWork(phase, HudRenderSpace.UNSCALED)
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_RAW_FOREGROUND);
        boolean scaledForeground = hasHudForegroundPassWork(phase, HudRenderSpace.SCALED)
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_SCALED_FOREGROUND);
        boolean logicalForeground = hasHudForegroundPassWork(phase, HudRenderSpace.UNSCALED_LOGICAL)
                || AddonRenderPipelineManager.hasActiveCallbacks(CombatantRenderStage.HUD_LOGICAL_FOREGROUND)
                || xaeroWaypointHudWork
                || playerLocationHudWork;
        boolean moduleRawMain = ModuleManager.hasHudEngineWork(phase, HudRenderSpace.UNSCALED);
        boolean moduleScaledMain = ModuleManager.hasHudEngineWork(phase, HudRenderSpace.SCALED);
        boolean moduleLogicalMain = ModuleManager.hasHudEngineWork(phase, HudRenderSpace.UNSCALED_LOGICAL);
        boolean moduleRawForeground = ModuleManager.hasHudEngineForegroundWork(phase, HudRenderSpace.UNSCALED);
        boolean moduleScaledForeground = ModuleManager.hasHudEngineForegroundWork(phase, HudRenderSpace.SCALED);
        boolean moduleLogicalForeground = ModuleManager.hasHudEngineForegroundWork(phase, HudRenderSpace.UNSCALED_LOGICAL);
        if (!rawMain && !scaledMain && !logicalMain && !rawForeground && !scaledForeground && !logicalForeground) {
            return false;
        }

        float tickProgress = TickDelta.tickProgress(tickCounter, false);
        TextRenderer textRenderer = TextRenderer.get();

        FullScreenRenderer.ensureInit();
        ViewportContext.beginUnscaled(ctx);
        refreshHudFrameTiming(tickCounter);

        UiDeferredScheduler.withLayer(layer, () -> {
            SystemCursor.beginFrame(ctx);
            try (RenderPhaseScope hudPhase = CombatantRenderSystem.phase(RenderPhase.HUD_MAIN, "2d:phase:" + phase.name())) {
                // Raw HUD pass
                if (rawMain) {
                    if (moduleRawMain) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            ModuleManager.renderHudEngine(phase, HudRenderSpace.UNSCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngine(phase, HudRenderSpace.UNSCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_RAW, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Scaled fixed HUD pass
                if (scaledMain) {
                    ViewportContext.beginScaled(ctx);
                    if (moduleScaledMain) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            ModuleManager.renderHudEngine(phase, HudRenderSpace.SCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngine(phase, HudRenderSpace.SCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_SCALED, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Logical HUD pass
                if (logicalMain) {
                    ViewportContext.beginUnscaledLogical(ctx);
                    if (moduleLogicalMain) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            ModuleManager.renderHudEngine(phase, HudRenderSpace.UNSCALED_LOGICAL, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngine(phase, HudRenderSpace.UNSCALED_LOGICAL, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    DraggableHudElementRegistry.renderAllEngine(phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    if (xaeroWaypointHudWork) {
                        XaeroWaypointHudOverlay.renderBackground(CombatantRenderSystem.ui().drawContext(), textRenderer, tickProgress);
                    }
                    if (playerLocationHudWork) {
                        PlayerLocationHudOverlay.renderBackground(CombatantRenderSystem.ui().drawContext(), textRenderer, tickProgress);
                    }
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_LOGICAL, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Raw foreground
                if (rawForeground) {
                    ViewportContext.beginUnscaled(ctx);
                    if (moduleRawForeground) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            ModuleManager.renderHudEngineForeground(phase, HudRenderSpace.UNSCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngineForeground(phase, HudRenderSpace.UNSCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_RAW_FOREGROUND, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Scaled fixed HUD foreground
                if (scaledForeground) {
                    ViewportContext.beginScaled(ctx);
                    if (moduleScaledForeground) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            ModuleManager.renderHudEngineForeground(phase, HudRenderSpace.SCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngineForeground(phase, HudRenderSpace.SCALED, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_SCALED_FOREGROUND, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                }

                // Logical foreground
                if (logicalForeground) {
                    ViewportContext.beginUnscaledLogical(ctx);
                    if (moduleLogicalForeground) {
                        CombatantRenderSystem.ui().withHudBackdropContribution(() -> {
                            CombatantRenderSystem.ui().drawContext().beginLayer();
                            ModuleManager.renderHudEngineForeground(phase, HudRenderSpace.UNSCALED_LOGICAL, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                            CombatantRenderSystem.ui().drawContext().endLayer();
                        });
                    }
                    CombatantRenderSystem.ui().drawContext().beginLayer();
                    StaticHudElementRegistry.renderAllEngineForeground(phase, HudRenderSpace.UNSCALED_LOGICAL, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    DraggableHudElementRegistry.renderAllEngineForeground(phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    AddonRenderPipelineManager.render2D(CombatantRenderStage.HUD_LOGICAL_FOREGROUND, phase, CombatantRenderSystem.ui().drawContext(), textRenderer, ctx, tickProgress);
                    CombatantRenderSystem.ui().drawContext().endLayer();
                    if (xaeroWaypointHudWork) {
                        XaeroWaypointHudOverlay.renderForeground(textRenderer);
                    }
                    if (playerLocationHudWork) {
                        PlayerLocationHudOverlay.renderForeground(textRenderer);
                    }
                }
            } finally {
                SystemCursor.endFrame();
                ViewportContext.end(ctx);
            }
        });
        return true;
    }

    private static void renderHudAfterHotbar(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        if (ClickGuiRenderer.suppressesBackgroundRendering()) return;
        if (!RuntimeGate.canRunHud()) return;
        boolean swapTooltipWork = SwapTooltip.hasWork();
        boolean targetHudWork = DraggableHudElementRegistry.hasEngineWidgetWork("target_hud");
        if (!swapTooltipWork && !targetHudWork) return;

        float tickProgress = TickDelta.tickProgress(tickCounter, false);
        TextRenderer textRenderer = TextRenderer.get();
        UiLayer layer = UiLayer.HUD_AFTER_MISC_OVERLAYS;

        FullScreenRenderer.ensureInit();
        ViewportContext.beginUnscaled(ctx);
        refreshHudFrameTiming(tickCounter);

        UiDeferredScheduler.withLayer(layer, () -> {
            SystemCursor.beginFrame(ctx);
            try (RenderPhaseScope hudPhase = CombatantRenderSystem.phase(RenderPhase.HUD_EFFECTS, "2d:after_hotbar")) {
                // Raw pass
                if (swapTooltipWork) {
                    try (ProfilerPhase.Scope tooltipsScope = ProfilerPhase.scope("2d:after_hotbar:swap_tooltip");
                         RenderProfiler2D.Section ignoredTooltips = RenderProfiler2D.section("swap_tooltip")) {
                        CombatantRenderSystem.ui().drawContext().beginLayer();
                        SwapTooltip.render();
                        CombatantRenderSystem.ui().drawContext().endLayer();
                    }
                }

                // Logical pass
                if (targetHudWork) {
                    ViewportContext.beginUnscaledLogical(ctx);
                    try (ProfilerPhase.Scope targetHudScope = ProfilerPhase.scope("2d:after_hotbar:target_hud");
                         RenderProfiler2D.Section ignoredTargetHud = RenderProfiler2D.section("target_hud")) {
                        CombatantRenderSystem.ui().drawContext().beginLayer();
                        DraggableHudElementRegistry.renderEngineWidget(
                                "target_hud",
                                CombatantRenderSystem.ui().drawContext(),
                                textRenderer,
                                ctx,
                                tickProgress
                        );
                        CombatantRenderSystem.ui().drawContext().endLayer();
                    }
                }
            } finally {
                SystemCursor.endFrame();
                ViewportContext.end(ctx);
            }
        });
        appendHudDeferredMarker(layer, ctx);
    }

    private static void appendHudDeferredMarker(UiLayer layer, GuiGraphicsExtractor ctx) {
        if (!(ctx instanceof IGuiGraphics graphics)
                || !combatant.client.render.engine.renderer.ui.UiDeferredScheduler.markNewHudWork(layer)) return;
        ctx.nextStratum();
        graphics.combatant$addDeferredHudMarker(layer);
        ctx.nextStratum();
    }

    private static UiLayer deferredLayerForHudPhase(HudPhase phase) {
        if (phase == null) return UiLayer.BEFORE_VANILLA_GUI;
        return switch (phase) {
            case NONE -> UiLayer.BEFORE_VANILLA_GUI;
            case FIRST -> UiLayer.HUD_FIRST;
            case BEFORE_MISC_OVERLAYS -> UiLayer.HUD_BEFORE_MISC_OVERLAYS;
            case AFTER_MISC_OVERLAYS -> UiLayer.HUD_AFTER_MISC_OVERLAYS;
            case BEFORE_HOTBAR -> UiLayer.HUD_AFTER_MISC_OVERLAYS;
            case AFTER_BOSS_BAR -> UiLayer.HUD_AFTER_BOSS_BAR;
            case BEFORE_DEMO_TIMER -> UiLayer.HUD_BEFORE_DEMO_TIMER;
            case BEFORE_CHAT -> UiLayer.HUD_BEFORE_CHAT;
            case AFTER_SUBTITLES -> UiLayer.HUD_AFTER_SUBTITLES;
            case LAST -> UiLayer.HUD_LAST;
        };
    }

    private static boolean hasPlayerLocationHudWork(HudPhase phase) {
        // Projected world HUD must remain under the vanilla/custom hotbar. BEFORE_HOTBAR is an
        // explicit extraction slot, so its deferred marker is emitted before CustomHotbar queues
        // its own replacement layer work.
        return phase == HudPhase.BEFORE_HOTBAR && PlayerLocationHudOverlay.hasHudWork();
    }

    private static boolean hasXaeroWaypointHudWork(HudPhase phase) {
        // Keep projected Xaero labels below the hotbar while retaining a dedicated extraction slot
        // after ordinary AFTER_MISC_OVERLAYS content. The BEFORE_HOTBAR marker drains this work
        // before CustomHotbar is extracted even though both use the same deferred HUD layer.
        if (phase != HudPhase.BEFORE_HOTBAR) return false;
        if (!FabricLoader.getInstance().isModLoaded("xaerominimap")) return false;
        return XaeroWaypointHudOverlay.hasHudWork();
    }

    private static boolean hasHudMainPassWork(HudPhase phase, HudRenderSpace space) {
        boolean moduleWork = ModuleManager.hasHudEngineWork(phase, space);
        boolean staticWork = StaticHudElementRegistry.hasEngineWork(phase, space, false);
        boolean draggableWork = space == HudRenderSpace.UNSCALED_LOGICAL && DraggableHudElementRegistry.hasEngineWork(phase, false);
        return moduleWork || staticWork || draggableWork;
    }

    private static boolean hasHudForegroundPassWork(HudPhase phase, HudRenderSpace space) {
        boolean moduleWork = ModuleManager.hasHudEngineForegroundWork(phase, space);
        boolean staticWork = StaticHudElementRegistry.hasEngineWork(phase, space, true);
        boolean draggableWork = space == HudRenderSpace.UNSCALED_LOGICAL && DraggableHudElementRegistry.hasEngineWork(phase, true);
        return moduleWork || staticWork || draggableWork;
    }

    @Override
    public void onInitializeClient() {
        combatant.client.config.ConfigPaths.root();
        CombatantRenderEngineBootstrap.init();
        PostProcessManager.register(new NetherPortalRiftPass());
        PostProcessManager.register(new SleepOverlayPass());
        PostProcessManager.register(WorldPostProcessMasks.INSTANCE);
        PostProcessManager.register(WorldJumpShockwaves.INSTANCE);
        PostProcessManager.register(WorldBlastShockwaves.INSTANCE);
        PostProcessManager.register(WorldExplosionWaves.INSTANCE);
        PostProcessManager.register(WorldGlassVapor.INSTANCE);
        PostProcessManager.register(WorldHitBubbles.INSTANCE);
        PostProcessManager.register(WorldScanWaves.INSTANCE);
        PostProcessManager.register(WorldOrbitGravity.INSTANCE);
        MainConfig.get(); // Load global settings (debug flag)
        AccountConfig.get();
        ProxyBackend.init();
        combatant.client.features.gui.chat.diagnostics.FailureDiagnostics.initialize();
        CommandManager.init();
        MediaSessionService.get().init();
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> RenderPrewarmManager.onClientStarted());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            // Stop all Combatant callbacks before native-backed subsystems begin one-way shutdown.
            // Minecraft can still extract one final GUI frame while disconnecting.
            ClientRuntime.beginShutdown("client stopping");
            combatant.client.config.ConfigSerializer.flushPending();
            combatant.client.render.engine.renderer.ui.UiPbrTextureSets.close();
            MediaSessionService.get().shutdown();
            JavetRuntimeBootstrap.shutdown();
            MapLocationRuntime.get().shutdown();
            HeuristicRuntime.get().shutdown();
            MapLinkRuntime.get().shutdown();
        });

        // Enabled addons declare built-in module exclusions before auto-discovery.
        AddonManager.prepareModuleLoading();
        ModuleAutoLoader.load("combatant.client.features.module.modules");
        AddonManager.init();
        ModuleManager.loadAllModuleConfigs();
        Events.BUS.register(ModuleBindInputHandler.INSTANCE);
        AddonManager.notifyClientReady();
        HudElements.init();
        StaticHudElementBootstrap.init(); // init vanilla HUD elements config
        Events.BUS.register(I18nPreflightContributors.INSTANCE);
        Events.BUS.register(RenderPrewarmContributors.INSTANCE);
        Events.BUS.register(RotationManager.INSTANCE);
        Events.BUS.register(AttackPressing.INSTANCE);
        Events.BUS.register(InventorySwap.INSTANCE);
        Events.BUS.register(SprintController.INSTANCE);
        Events.BUS.register(AntiBotTracker.INSTANCE);
        Events.BUS.register(VulcanReachController.INSTANCE);
        Events.BUS.register(CombatProtocolHeuristics.INSTANCE);
        Events.BUS.register(PvpTracker.INSTANCE);
        Events.BUS.register(PvpTargetTracker.INSTANCE);
        Events.BUS.register(SessionStatisticsTracker.INSTANCE);
        Events.BUS.register(ClientAttackEffectListener.INSTANCE);
        Events.BUS.register(combatant.client.util.player.ServerAbilitiesObserver.INSTANCE);
        Events.BUS.register(combatant.client.features.relations.StaffPacketObserver.INSTANCE);
        Events.BUS.registerIsolated(MapLinkRuntime.get());
        Events.BUS.registerIsolated(MapLocationRuntime.get());
        Events.BUS.register(SelfBedTracker.INSTANCE);
        Events.BUS.register(combatant.client.util.player.TeleportImpulseTracker.INSTANCE);
        Events.BUS.register(BoatSimulationCache.INSTANCE);
        Events.BUS.register(PlayerSimulationCache.INSTANCE);
        Events.BUS.register(BlinkManager.INSTANCE);
        Events.BUS.register(FakeLagController.INSTANCE);
        Events.BUS.register(BacktrackController.INSTANCE);
        Events.BUS.register(TimerController.INSTANCE);
        Events.BUS.register(AutomationRuntime.INSTANCE);
        AutomationRuntime.INSTANCE.install();
        Events.BUS.register(combatant.client.automation.placement.PlacementTracker.INSTANCE);
        Events.BUS.register(combatant.client.config.profile.ConfigServerBindings.INSTANCE);
        Events.BUS.register(combatant.client.features.relations.VanishProbe.INSTANCE);

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            MinecraftInputAdapter.refreshFocus();
            if (!client.isWindowActive()) {
                CombatantInput.clearState();
                CombatantTextInputBridge.clear();
            }
            if (client.player == null) return;
            if (!RuntimeGate.canRunClientLogic()) return;
            try (ProfilerPhase.Scope tickScope = ProfilerPhase.scope("combatant:client_tick:start")) {
                Events.BUS.post(new GameTickEvent());
            }
        });

        SeedCrackerRuntime.bootstrap();
        ClientTickEvents.END_CLIENT_TICK.register(SeedCrackerRuntime::tick);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // Keep startup/reload warmup moving even on title/menu screens where no player exists.
            RenderPrewarmManager.pumpDeferred();

            if (!ProfilerPhase.isActive()) {
                ModuleManager.tickRuntimeControllers();
                if (!RuntimeGate.canRunClientLogic()) return;
                TargetManager.tick();
                ModuleManager.tickAll();
                DraggableHudElementRegistry.tickAll();
                StaticHudElementRegistry.tickAll();
                return;
            }

            try (ProfilerPhase.Scope tickScope = ProfilerPhase.scope("combatant:client_tick:end")) {
                try (ProfilerPhase.Scope ignored = ProfilerPhase.scope("runtime_controllers")) {
                    ModuleManager.tickRuntimeControllers();
                }
                if (!RuntimeGate.canRunClientLogic()) return;

                try (ProfilerPhase.Scope ignored = ProfilerPhase.scope("target_manager")) {
                    TargetManager.tick();
                }
                ModuleManager.tickAll();
                DraggableHudElementRegistry.tickAll();
                StaticHudElementRegistry.tickAll();
            }
        });

        /* ====================== WORLD RENDER ====================== */

        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> renderWorldPhase(
                WorldPhase.BEFORE_ENTITIES,
                ctx.poseStack(),
                ctx.submitNodeCollector()
        ));

        LevelRenderEvents.AFTER_SOLID_FEATURES.register(ctx -> renderWorldPhase(
                WorldPhase.AFTER_ENTITIES,
                ctx.poseStack(),
                ctx.submitNodeCollector()
        ));

        LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(ctx -> renderWorldPhase(
                WorldPhase.BEFORE_TRANSLUCENT,
                ctx.poseStack(),
                ctx.submitNodeCollector()
        ));

        LevelRenderEvents.END_MAIN.register(ctx -> renderWorldPhase(
                WorldPhase.END_MAIN,
                ctx.poseStack(),
                ctx.submitNodeCollector()
        ));

        HudElementRegistry.addFirst(
                Identifier.fromNamespaceAndPath("combatant", "hud_first"),
                (ctx, tc) -> renderHudPhase(HudPhase.FIRST, ctx, tc)
        );

        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath("combatant", "hud_last"),
                (ctx, tc) -> renderHudPhase(HudPhase.LAST, ctx, tc)
        );

        HudElementRegistry.attachElementBefore(
                net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.MISC_OVERLAYS,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_misc"),
                (ctx, tc) -> renderHudPhase(HudPhase.BEFORE_MISC_OVERLAYS, ctx, tc)
        );

        HudElementRegistry.attachElementAfter(
                net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.MISC_OVERLAYS,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_misc"),
                (ctx, tc) -> renderHudPhase(HudPhase.AFTER_MISC_OVERLAYS, ctx, tc)
        );

        HudElementRegistry.attachElementBefore(
                net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_hotbar"),
                (ctx, tc) -> renderHudPhase(HudPhase.BEFORE_HOTBAR, ctx, tc)
        );

        HudElementRegistry.attachElementAfter(
                net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.SLEEP,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_boss"),
                (ctx, tc) -> renderHudPhase(HudPhase.AFTER_BOSS_BAR, ctx, tc)
        );

        HudElementRegistry.attachElementBefore(
                net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.DEMO_TIMER,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_demo"),
                (ctx, tc) -> renderHudPhase(HudPhase.BEFORE_DEMO_TIMER, ctx, tc)
        );

        HudElementRegistry.attachElementBefore(
                net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("combatant", "hud_before_chat"),
                (ctx, tc) -> renderHudPhase(HudPhase.BEFORE_CHAT, ctx, tc)
        );

        HudElementRegistry.attachElementAfter(
                net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements.SUBTITLES,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_subtitles"),
                (ctx, tc) -> renderHudPhase(HudPhase.AFTER_SUBTITLES, ctx, tc)
        );

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.HOTBAR,
                Identifier.fromNamespaceAndPath("combatant", "hud_after_hotbar"),
                (ctx, tc) -> renderHudAfterHotbar(ctx, tc)
        );

        registerRuntimeLifecycle();
        ClientRuntime.markActive("client initialized");
        RenderPrewarmManager.prewarm("client initialized");
    }
}
