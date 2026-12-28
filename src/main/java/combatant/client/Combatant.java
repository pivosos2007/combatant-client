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
import combatant.client.discord.DiscordPresence;
import combatant.client.features.food.FoodSyncRuntime;
import combatant.client.compat.geardiff.GearCompare;
import combatant.client.config.MainConfig;
import combatant.client.events.Events;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.features.account.AccountConfig;
import combatant.client.features.command.CommandManager;
import combatant.client.features.command.VanillaChatRuntimeCleanup;
import combatant.client.features.gui.chat.diagnostics.FailureDiagnostics;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.settings.I18nPreflightContributors;
import combatant.client.features.gui.hud.HudElements;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementBootstrap;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementRegistry;
import combatant.client.features.map.runtime.MapLocationRuntime;
import combatant.client.features.maplink.runtime.MapLinkRuntime;
import combatant.client.features.module.ModuleAutoLoader;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.module.ModulePersistence;
import combatant.client.input.CombatantInput;
import combatant.client.input.ModuleBindInputHandler;
import combatant.client.input.minecraft.CombatantTextInputBridge;
import combatant.client.input.minecraft.MinecraftInputAdapter;
import combatant.client.render.engine.CombatantRenderEngineBootstrap;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.postprocess.PostProcessManager;
import combatant.client.render.engine.prewarm.RenderPrewarmManager;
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
import combatant.client.util.player.inventory.PacketWindow;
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

/**
 * Fabric entry point for client services and lifecycle callbacks.
 * Tick listeners remain registered across soft panic. Discord checks the runtime
 * gate on each tick and also receives explicit stop requests during teardown.
 */
public class Combatant implements ClientModInitializer {
    /**
     * Binds client subsystems to panic transitions during initialization.
     * Window branding participates in shutdown and resume. Discord requests withdrawal
     * on shutdown and derives its next snapshot from the first eligible end tick.
     */
    private static void registerRuntimeLifecycle() {
        ClientRuntime.registerParticipant(WindowBranding.INSTANCE);
        ClientRuntime.registerParticipant(DiscordPresence.INSTANCE);
        ClientRuntime.registerResumeParticipant(WindowBranding.INSTANCE);
        AddonManager.registerRuntimeLifecycle();
        ClientRuntime.setCallbackCounter(Events.BUS::listenerCount);
        ClientRuntime.setModuleCounter(ModuleManager::registeredCount);

        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override
            public String id() {
                return "failure-diagnostics";
            }

            @Override
            public void shutdown(RuntimeShutdownContext context) {
                if (!context.jarReplacement()) return;
                FailureDiagnostics.drain();
                FailureDiagnostics.shutdown();
            }
        });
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
                    combatant.client.util.target.hud.TargetHudStatusRegistry.clear();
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
        ClientRuntime.registerParticipant(new RuntimeShutdownParticipant() {
            @Override
            public String id() {
                return "input";
            }

            @Override
            public void shutdown(RuntimeShutdownContext context) {
                if (context.jarReplacement()) {
                    CombatantInput.clearState();
                } else {
                    CombatantInput.bindings().clearPendingPresses();
                }
                CombatantTextInputBridge.clear();
            }
        });
        ClientRuntime.registerResumeParticipant(new RuntimeResumeParticipant() {
            @Override
            public String id() {
                return "input";
            }

            @Override
            public void resume(String reason) {
                CombatantInput.bindings().clearPendingPresses();
            }
        });
    }

    @Override
    public void onInitializeClient() {
        ClientShutdown shutdown = ClientShutdown.install();
        combatant.client.config.ConfigPaths.root();
        CombatantRenderEngineBootstrap.init();
        PostProcessManager.initialize();
        MainConfig.get(); // Load global settings (debug flag)
        GearCompare.registerTooltip();
        FoodSyncRuntime.init();
        ProxyBackend.init();
        combatant.client.features.gui.chat.diagnostics.FailureDiagnostics.initialize();
        CommandManager.init();
        MediaSessionService.get().init();
        shutdown.servicesStarted();
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            ModulePersistence.activateStartupModules();
            AddonManager.notifyClientReady();
            RenderPrewarmManager.onClientStarted();
        });

        combatant.client.runtime.discovery.ClientServices.start();
        AccountConfig.get();

        // Enabled addons declare built-in module exclusions before auto-discovery.
        AddonManager.prepareModuleLoading();
        ModuleAutoLoader.load("combatant.client.features.module.modules");
        AddonManager.init();
        // Fabric invokes this initializer before Minecraft assigns its game thread.
        ModulePersistence.loadStartupSettings();
        Events.BUS.register(ModuleBindInputHandler.INSTANCE);
        HudElements.init();
        StaticHudElementBootstrap.init(); // init vanilla HUD elements config
        Events.BUS.register(I18nPreflightContributors.INSTANCE);
        Events.BUS.register(RotationManager.INSTANCE);
        Events.BUS.register(AttackPressing.INSTANCE);
        Events.BUS.register(PacketWindow.INSTANCE);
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
        Events.BUS.register(MapLinkRuntime.get());
        Events.BUS.register(MapLocationRuntime.get());
        Events.BUS.register(SelfBedTracker.INSTANCE);
        Events.BUS.register(combatant.client.util.player.TeleportImpulseTracker.INSTANCE);
        Events.BUS.register(BoatSimulationCache.INSTANCE);
        Events.BUS.register(PlayerSimulationCache.INSTANCE);
        Events.BUS.register(BlinkManager.INSTANCE);
        BlinkManager.INSTANCE.registerPacketHandlers(Events.BUS);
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

        ClientTickEvents.END_CLIENT_TICK.register(client -> FailureDiagnostics.drain());
        ClientTickEvents.END_CLIENT_TICK.register(DiscordPresence.INSTANCE::tick);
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
        shutdown.clientReady();
        ClientRuntime.markActive("client initialized");
        RenderPrewarmManager.prewarm("client initialized");
    }
}
