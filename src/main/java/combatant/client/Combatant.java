/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client;

import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.addon.AddonManager;
import combatant.client.automation.AutomationRuntime;
import combatant.client.compat.seedcracker.SeedCrackerRuntime;
import combatant.client.config.MainConfig;
import combatant.client.events.Events;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.features.account.AccountConfig;
import combatant.client.features.command.CommandManager;
import combatant.client.features.command.VanillaChatRuntimeCleanup;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.settings.I18nPreflightContributors;
import combatant.client.features.gui.hud.HudElements;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementBootstrap;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementRegistry;
import combatant.client.features.map.heuristic.HeuristicRuntime;
import combatant.client.features.map.runtime.MapLocationRuntime;
import combatant.client.features.maplink.runtime.MapLinkRuntime;
import combatant.client.features.module.ModuleAutoLoader;
import combatant.client.features.module.ModuleManager;
import combatant.client.input.CombatantInput;
import combatant.client.input.ModuleBindInputHandler;
import combatant.client.input.minecraft.CombatantTextInputBridge;
import combatant.client.input.minecraft.MinecraftInputAdapter;
import combatant.client.render.engine.CombatantRenderEngineBootstrap;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.prewarm.RenderPrewarmManager;
import combatant.client.render.engine.renderer.ui.runtime.script.JavetRuntimeBootstrap;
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

    @Override
    public void onInitializeClient() {
        combatant.client.config.ConfigPaths.root();
        CombatantRenderEngineBootstrap.init();
        PostProcessManager.initialize();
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
            // beginShutdown certifies the owning GPU before stopping GPU-backed services.
            ClientRuntime.beginShutdown("client stopping");
            try {
                ModuleManager.closeOwnerScopes();
                combatant.client.config.ConfigSerializer.flushPending();
                combatant.client.render.engine.renderer.ui.UiPbrTextureSets.close();
                MediaSessionService.get().shutdown();
                JavetRuntimeBootstrap.shutdown();
                MapLocationRuntime.get().shutdown();
                HeuristicRuntime.get().shutdown();
                MapLinkRuntime.get().shutdown();
            } finally {
                CombatantRenderSystem.shutdown();
            }
        });

        combatant.client.runtime.discovery.ClientServices.start();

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
            Events.BUS.post(new GameTickEvent());
        });

        SeedCrackerRuntime.bootstrap();
        ClientTickEvents.END_CLIENT_TICK.register(SeedCrackerRuntime::tick);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            combatant.client.config.ConfigSerializer.captureDue();
            // Keep startup/reload warmup moving even on title/menu screens where no player exists.
            RenderPrewarmManager.pumpDeferred();

            ModuleManager.tickRuntimeControllers();
            if (!RuntimeGate.canRunClientLogic()) return;
            TargetManager.tick();
            ModuleManager.tickAll();
            DraggableHudElementRegistry.tickAll();
            StaticHudElementRegistry.tickAll();
        });

        HudRenderContributions.install();

        registerRuntimeLifecycle();
        ClientRuntime.markActive("client initialized");
        RenderPrewarmManager.prewarm("client initialized");
    }
}
