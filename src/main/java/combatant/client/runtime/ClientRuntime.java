/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime;

import combatant.client.runtime.loader.*;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntSupplier;

public enum ClientRuntime {
    ;
    private static final Object TRANSITION_LOCK = new Object();
    private static final Object PARTICIPANT_LOCK = new Object();
    private static final Runnable DEFAULT_SERVICE_STARTER =
            combatant.client.runtime.discovery.ClientServices::start;
    private static final Runnable DEFAULT_SERVICE_STOPPER =
            combatant.client.runtime.discovery.ClientServices::stop;

    private static final AtomicReference<ClientRuntimeState> STATE =
            new AtomicReference<>(ClientRuntimeState.BOOTING);
    private static final CopyOnWriteArrayList<RuntimeShutdownParticipant> PARTICIPANTS =
            new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<RuntimeResumeParticipant> RESUME_PARTICIPANTS =
            new CopyOnWriteArrayList<>();

    private static volatile LoaderBridge loaderBridge = new StandardFabricLoaderBridge();
    private static volatile RuntimeSourcePolicy sourcePolicy = new RuntimeGateSourcePolicy();
    private static volatile JarReplacementCoordinator jarReplacementCoordinator =
            new PanicOnlyJarReplacementCoordinator();
    private static volatile RuntimeCleanupReport lastCleanupReport;
    private static volatile boolean restartRequired;
    private static volatile IntSupplier callbackCounter = () -> 0;
    private static volatile IntSupplier moduleCounter = () -> 0;
    private static volatile IntSupplier addonCounter = () -> 0;
    private static volatile Runnable serviceStarter = DEFAULT_SERVICE_STARTER;
    private static volatile Runnable serviceStopper = DEFAULT_SERVICE_STOPPER;

    public static ClientRuntimeState state() {
        return STATE.get();
    }

    public static void markActive(String reason) {
        synchronized (TRANSITION_LOCK) {
            ClientRuntimeState current = STATE.get();
            if (current == ClientRuntimeState.JAR_REPLACEMENT_PANIC
                    || current == ClientRuntimeState.DEAD
                    || current == ClientRuntimeState.SHUTDOWN_PENDING
                    || current == ClientRuntimeState.ACTIVE) {
                return;
            }
            STATE.set(ClientRuntimeState.ACTIVE);
            DebugLog.info("Runtime state %s -> ACTIVE (%s)", current, safeReason(reason));
        }
    }

    public static boolean enterSoftPanic(String reason) {
        synchronized (TRANSITION_LOCK) {
            if (STATE.get() != ClientRuntimeState.ACTIVE) {
                return false;
            }
            STATE.set(ClientRuntimeState.SOFT_PANIC);
            stopIndexedServices();
            lastCleanupReport = runParticipants(ClientRuntimeState.SOFT_PANIC, safeReason(reason));
            DebugLog.warn("Soft panic entered: %s", lastCleanupReport.summaryLine());
            return true;
        }
    }

    public static boolean exitSoftPanic(String reason) {
        synchronized (TRANSITION_LOCK) {
            if (STATE.get() != ClientRuntimeState.SOFT_PANIC) {
                return false;
            }
            serviceStarter.run();
            STATE.set(ClientRuntimeState.ACTIVE);
            runResumeParticipants(safeReason(reason));
            DebugLog.info("Soft panic exited (%s)", safeReason(reason));
            return true;
        }
    }

    public static boolean toggleSoftPanic(String reason) {
        synchronized (TRANSITION_LOCK) {
            ClientRuntimeState current = STATE.get();
            if (current == ClientRuntimeState.ACTIVE) {
                return enterSoftPanic(reason);
            }
            if (current == ClientRuntimeState.SOFT_PANIC) {
                return exitSoftPanic(reason);
            }
            return false;
        }
    }

    public static boolean resumeSoftPanic(String reason) {
        synchronized (TRANSITION_LOCK) {
            if (STATE.get() != ClientRuntimeState.SOFT_PANIC) return false;
            return exitSoftPanic(reason);
        }
    }

    public static boolean prepareJarReplacement(String reason) {
        synchronized (TRANSITION_LOCK) {
            ClientRuntimeState current = STATE.get();
            if (current == ClientRuntimeState.JAR_REPLACEMENT_PANIC || current == ClientRuntimeState.DEAD) {
                restartRequired = true;
                return false;
            }
            if (current == ClientRuntimeState.SHUTDOWN_PENDING) {
                return false;
            }
            if (!jarReplacementCoordinator.canPrepareReplacement()) {
                return false;
            }

            STATE.set(ClientRuntimeState.JAR_REPLACEMENT_PANIC);
            restartRequired = true;
            String safeReason = safeReason(reason);
            // The terminal state already gates callbacks. Quiesce before any service or
            // shutdown participant can destroy GPU-backed state. On failure remain gated.
            CombatantRenderSystem.prepareForShutdown();
            jarReplacementCoordinator.prepareReplacement(safeReason);
            stopIndexedServices();
            lastCleanupReport = runParticipants(ClientRuntimeState.JAR_REPLACEMENT_PANIC, safeReason);
            DebugLog.warn("JAR replacement panic entered: %s", lastCleanupReport.summaryLine());
            DebugLog.warn("Client is fully disabled for safe JAR replacement. Restart Minecraft to use the new JAR.");
            return true;
        }
    }

    public static void requestRestart(String reason) {
        restartRequired = true;
        DebugLog.warn("Runtime restart requested (%s)", safeReason(reason));
    }

    public static void beginShutdown(String reason) {
        beginShutdown(reason, CombatantRenderSystem::prepareForShutdown);
    }

    static void beginShutdown(String reason, Runnable prepareDevice) {
        synchronized (TRANSITION_LOCK) {
            ClientRuntimeState current = STATE.get();
            if (current != ClientRuntimeState.DEAD) STATE.set(ClientRuntimeState.SHUTDOWN_PENDING);
            // A failed device wait must leave callbacks gated and must not authorize service cleanup.
            prepareDevice.run();
            if (current == ClientRuntimeState.DEAD) return;
            stopIndexedServices();
            if (current == ClientRuntimeState.SHUTDOWN_PENDING) return;
            DebugLog.info("Runtime state %s -> SHUTDOWN_PENDING (%s)", current, safeReason(reason));
        }
    }

    public static void markDead(String reason) {
        synchronized (TRANSITION_LOCK) {
            restartRequired = true;
            if (STATE.get() != ClientRuntimeState.DEAD) {
                STATE.set(ClientRuntimeState.DEAD);
            }
            stopIndexedServices();
            DebugLog.warn("Runtime marked DEAD (%s)", safeReason(reason));
        }
    }

    public static void registerParticipant(RuntimeShutdownParticipant participant) {
        if (participant == null) return;
        String id = participant.id();
        if (id == null || id.isBlank()) return;
        synchronized (PARTICIPANT_LOCK) {
            for (RuntimeShutdownParticipant existing : PARTICIPANTS) {
                if (id.equals(existing.id())) return;
            }
            PARTICIPANTS.add(participant);
        }
    }

    public static void registerResumeParticipant(RuntimeResumeParticipant participant) {
        if (participant == null) return;
        String id = participant.id();
        if (id == null || id.isBlank()) return;
        synchronized (PARTICIPANT_LOCK) {
            for (RuntimeResumeParticipant existing : RESUME_PARTICIPANTS) {
                if (id.equals(existing.id())) return;
            }
            RESUME_PARTICIPANTS.add(participant);
        }
    }

    public static RuntimeDiagnostics diagnostics() {
        return new RuntimeDiagnostics(
                state(),
                RuntimeGate.canRunModules(),
                RuntimeGate.canRunRender(),
                RuntimeGate.canRunHud(),
                RuntimeGate.canRunShaderBridge(),
                RuntimeGate.isJarReplacementMode(),
                restartRequired || jarReplacementCoordinator.requiresRestart(),
                safeCount(callbackCounter),
                safeCount(moduleCounter),
                safeCount(addonCounter),
                lastCleanupReport
        );
    }

    public static LoaderBridge loaderBridge() {
        return loaderBridge;
    }

    public static void setLoaderBridge(LoaderBridge bridge) {
        if (bridge != null) loaderBridge = bridge;
    }

    public static RuntimeSourcePolicy sourcePolicy() {
        return sourcePolicy;
    }

    public static void setSourcePolicy(RuntimeSourcePolicy policy) {
        if (policy != null) sourcePolicy = policy;
    }

    public static JarReplacementCoordinator jarReplacementCoordinator() {
        return jarReplacementCoordinator;
    }

    public static void setJarReplacementCoordinator(JarReplacementCoordinator coordinator) {
        if (coordinator != null) jarReplacementCoordinator = coordinator;
    }

    public static void setCallbackCounter(IntSupplier counter) {
        callbackCounter = counter != null ? counter : () -> 0;
    }

    public static void setModuleCounter(IntSupplier counter) {
        moduleCounter = counter != null ? counter : () -> 0;
    }

    public static void setAddonCounter(IntSupplier counter) {
        addonCounter = counter != null ? counter : () -> 0;
    }

    static void setServiceHooksForTest(Runnable starter, Runnable stopper) {
        synchronized (TRANSITION_LOCK) {
            serviceStarter = starter != null ? starter : DEFAULT_SERVICE_STARTER;
            serviceStopper = stopper != null ? stopper : DEFAULT_SERVICE_STOPPER;
        }
    }

    static void resetForTest() {
        synchronized (TRANSITION_LOCK) {
            synchronized (PARTICIPANT_LOCK) {
                PARTICIPANTS.clear();
                RESUME_PARTICIPANTS.clear();
            }
            STATE.set(ClientRuntimeState.BOOTING);
            loaderBridge = new StandardFabricLoaderBridge();
            sourcePolicy = new RuntimeGateSourcePolicy();
            jarReplacementCoordinator = new PanicOnlyJarReplacementCoordinator();
            lastCleanupReport = null;
            restartRequired = false;
            callbackCounter = () -> 0;
            moduleCounter = () -> 0;
            addonCounter = () -> 0;
            serviceStarter = DEFAULT_SERVICE_STARTER;
            serviceStopper = DEFAULT_SERVICE_STOPPER;
        }
    }

    private static void stopIndexedServices() {
        try { serviceStopper.run(); }
        catch (RuntimeException ex) { DebugLog.error("Indexed service cleanup failed", ex); }
    }

    private static RuntimeCleanupReport runParticipants(ClientRuntimeState targetState, String reason) {
        RuntimeCleanupReport.Builder builder = RuntimeCleanupReport.builder(targetState, reason);
        RuntimeShutdownContext context = new RuntimeShutdownContext(targetState, reason, builder);
        List<RuntimeShutdownParticipant> participants = new ArrayList<>(PARTICIPANTS);
        for (RuntimeShutdownParticipant participant : participants) {
            try {
                participant.shutdown(context);
                context.stopped(participant.id());
            } catch (Throwable t) {
                context.failed(participant.id(), t);
                DebugLog.error("Runtime shutdown participant failed: %s", t, participant.id());
            }
        }
        return builder.build();
    }

    private static void runResumeParticipants(String reason) {
        for (RuntimeResumeParticipant participant : new ArrayList<>(RESUME_PARTICIPANTS)) {
            try {
                participant.resume(reason);
            } catch (Throwable t) {
                DebugLog.error("Runtime resume participant failed: %s", t, participant.id());
            }
        }
    }

    private static String safeReason(String reason) {
        return reason == null || reason.isBlank() ? "unspecified" : reason;
    }

    private static int safeCount(IntSupplier supplier) {
        try {
            return Math.max(0, supplier.getAsInt());
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
