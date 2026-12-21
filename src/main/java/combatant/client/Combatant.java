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
import combatant.client.compat.appleskin.FoodSyncRuntime;
import combatant.client.compat.geardiff.GearCompare;
import combatant.client.compat.seedcracker.SeedCrackerRuntime;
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
import combatant.client.features.map.heuristic.HeuristicRuntime;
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
import combatant.client.util.logging.DebugLog;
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

import java.util.List;
import java.util.Objects;

/**
 * Fabric entry point for client services and lifecycle callbacks.
 * Tick listeners remain registered across soft panic. Discord checks the runtime
 * gate on each tick and also receives explicit stop requests during teardown.
 */
public class Combatant implements ClientModInitializer {
    private static final java.util.concurrent.atomic.AtomicBoolean CONFIG_SHUTDOWN_HOOK_REGISTERED =
            new java.util.concurrent.atomic.AtomicBoolean();

    private static void registerConfigShutdownHook() {
        if (!CONFIG_SHUTDOWN_HOOK_REGISTERED.compareAndSet(false, true)) {
            return;
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> runShutdownSteps(List.of(
                new ShutdownStep("config.shutdownHook.flushServerBindings",
                        combatant.client.config.profile.ConfigServerBindings.INSTANCE::flushActive),
                new ShutdownStep("config.shutdownHook.flushScheduled",
                        combatant.client.config.ConfigSerializer::flushScheduledOnly)
        )), "Combatant-ConfigShutdownHook"));
    }

    record ShutdownStep(String name, Runnable action) {
        ShutdownStep {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(action, "action");
        }
    }

    static void runShutdownSteps(List<ShutdownStep> steps) {
        for (ShutdownStep step : steps) {
            try {
                step.action().run();
            } catch (Error err) {
                throw err;
            } catch (Throwable t) {
                DebugLog.error("Client shutdown step failed: %s", t, step.name());
            }
        }
    }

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

    /**
     * Installs client callbacks and activates the runtime after participant registration.
     * The stopping callback requests Discord withdrawal before service cleanup.
     * The daemon may still be closing its connection when this callback returns.
     */
    @Override
    public void onInitializeClient() {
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
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            ModulePersistence.activateStartupModules();
            AddonManager.notifyClientReady();
            RenderPrewarmManager.onClientStarted();
        });
        registerConfigShutdownHook();
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            // Stop all Combatant callbacks before native-backed subsystems begin one-way shutdown.
            // Minecraft can still extract one final GUI frame while disconnecting.
            // beginShutdown certifies the owning GPU before stopping GPU-backed services.
            runShutdownSteps(List.of(
                    new ShutdownStep("runtime.beginShutdown", () -> ClientRuntime.beginShutdown("client stopping")),
                    new ShutdownStep("discord.stop", DiscordPresence.INSTANCE::stop),
                    new ShutdownStep("config.flushServerBindings",
                            combatant.client.config.profile.ConfigServerBindings.INSTANCE::flushActive),
                    new ShutdownStep("config.flushPending", combatant.client.config.ConfigSerializer::flushPending),
                    new ShutdownStep("modules.closeOwnerScopes", ModuleManager::closeOwnerScopes),
                    new ShutdownStep("events.clear", Events.BUS::clear),
                    new ShutdownStep("ui.closePbrTextureSets",
                            combatant.client.render.engine.renderer.ui.UiPbrTextureSets::close),
                    new ShutdownStep("media.shutdown", () -> MediaSessionService.get().shutdown()),
                    new ShutdownStep("javet.shutdown", JavetRuntimeBootstrap::shutdown),
                    new ShutdownStep("mapLocation.shutdown", () -> MapLocationRuntime.get().shutdown()),
                    new ShutdownStep("heuristic.shutdown", () -> HeuristicRuntime.get().shutdown()),
                    new ShutdownStep("mapLink.shutdown", () -> MapLinkRuntime.get().shutdown()),
                    new ShutdownStep("render.shutdown", CombatantRenderSystem::shutdown),
                    new ShutdownStep("runtime.markDead", () -> ClientRuntime.markDead("client stopped"))
            ));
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
        SeedCrackerRuntime.bootstrap();
        ClientTickEvents.END_CLIENT_TICK.register(SeedCrackerRuntime::tick);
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
        ClientRuntime.markActive("client initialized");
        RenderPrewarmManager.prewarm("client initialized");
    }
}
