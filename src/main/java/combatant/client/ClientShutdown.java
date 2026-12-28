/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client;

import combatant.client.config.ConfigSerializer;
import combatant.client.config.profile.ConfigServerBindings;
import combatant.client.discord.DiscordPresence;
import combatant.client.events.Events;
import combatant.client.features.map.heuristic.HeuristicRuntime;
import combatant.client.features.map.runtime.MapLocationRuntime;
import combatant.client.features.maplink.runtime.MapLinkRuntime;
import combatant.client.features.module.ModuleManager;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.UiPbrTextureSets;
import combatant.client.render.engine.renderer.ui.runtime.script.JavetRuntimeBootstrap;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.CrashExitGuard;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.media.MediaSessionService;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;

import java.util.concurrent.atomic.AtomicBoolean;

/** The Fabric initializer runs on the render thread before Minecraft publishes its game thread. */
final class ClientShutdown {
    private final Thread owner = Thread.currentThread();
    private final AtomicBoolean workersStopped = new AtomicBoolean();
    private volatile boolean servicesStarted;
    private volatile boolean ready;
    private volatile boolean stopping;

    static ClientShutdown install() {
        ClientShutdown shutdown = new ClientShutdown();
        CrashExitGuard.registerCleanup(() -> shutdown.stop(true));
        Runtime.getRuntime().addShutdownHook(new Thread(shutdown::onJvmExit, "Combatant shutdown"));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> shutdown.stop(false));
        return shutdown;
    }

    void servicesStarted() {
        servicesStarted = true;
    }

    void clientReady() {
        ready = true;
    }

    private void stop(boolean crash) {
        if (Thread.currentThread() != owner || stopping) return;
        stopping = true;
        boolean prepared;
        try {
            prepared = servicesStarted && step(crash, "runtime.beginShutdown",
                    () -> ClientRuntime.beginShutdown(crash ? "client crashed" : "client stopping"));
            stopWorkers(crash);
            if (!ready) return;

            step(crash, "config.flushServerBindings", () -> ConfigServerBindings.INSTANCE.flushActive());
            step(crash, "config.flushPending", ConfigSerializer::flushPending);
            if (prepared) step(crash, "modules.closeOwnerScopes", ModuleManager::closeOwnerScopes);
            step(crash, "events.clear", () -> Events.BUS.clear());
            if (prepared) {
                step(crash, "ui.closePbrTextureSets", UiPbrTextureSets::close);
                step(crash, "media.shutdown", () -> MediaSessionService.get().shutdown());
            }
        } finally {
            step(crash, "javet.shutdown", JavetRuntimeBootstrap::shutdown);
        }
        step(crash, "mapLocation.shutdown", () -> MapLocationRuntime.get().shutdown());
        step(crash, "heuristic.shutdown", () -> HeuristicRuntime.get().shutdown());
        step(crash, "mapLink.shutdown", () -> MapLinkRuntime.get().shutdown());
        if (prepared) {
            step(crash, "render.shutdown", CombatantRenderSystem::shutdown);
            step(crash, "runtime.markDead", () -> ClientRuntime.markDead("client stopped"));
        }
    }

    private void stopWorkers(boolean crash) {
        if (!servicesStarted || !workersStopped.compareAndSet(false, true)) return;
        if (ready) step(crash, "discord.shutdown", () -> DiscordPresence.INSTANCE.shutdown());
        step(crash, "media.stopPolling", () -> MediaSessionService.get().stopPolling());
    }

    private void onJvmExit() {
        if (!servicesStarted) return;
        stopWorkers(true);
        if (ready && !stopping) step(true, "config.flushServerBindings", () -> ConfigServerBindings.INSTANCE.flushActive());
        step(true, "config.flushScheduled", ConfigSerializer::flushScheduledOnly);
    }

    static boolean step(boolean crash, String name, Runnable action) {
        try {
            action.run();
            return true;
        } catch (Throwable failure) {
            if (!crash && failure instanceof Error error) throw error;
            try {
                DebugLog.error("Client shutdown step failed: %s", failure, name);
            } catch (Throwable ignored) {
                // Logging can already be shutting down.
            }
            return false;
        }
    }
}
