/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import com.caoccao.javet.exceptions.JavetException;
import com.caoccao.javet.interop.V8Host;
import com.caoccao.javet.interop.V8Runtime;
import com.caoccao.javet.interop.options.V8RuntimeOptions;
import combatant.client.util.logging.DebugLog;
import combatant.client.runtime.distribution.DistributionCapabilities;
import combatant.client.runtime.distribution.AndroidRuntime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Shared owner of Combatant's bundled Javet V8 native runtime. */
public final class JavetRuntimeBootstrap {
    private static final Map<JavetScriptSession, AutoCloseable> RUNTIMES = new IdentityHashMap<>();
    private static boolean shuttingDown;
    private static boolean nativeUsed;

    private JavetRuntimeBootstrap() {
    }

    public static synchronized void installNativeLoader() {
        if (shuttingDown || !isJavetRuntimeAvailable()) return;
        JavetNativeResourceLoader.install();
    }

    static synchronized boolean isShuttingDown() {
        return shuttingDown;
    }

    static synchronized void markNativeUsed() {
        nativeUsed = true;
    }

    public static synchronized JavetScriptSession createRuntime(AutoCloseable owner) throws JavetException {
        return createRuntime(owner, null);
    }

    /** Creates a candidate generation; the owner closes the previous generation after publication. */
    public static synchronized JavetScriptSession createRuntime(AutoCloseable owner, V8RuntimeOptions options) throws JavetException {
        if (owner == null) throw new IllegalArgumentException("Javet runtime owner must not be null");
        if (shuttingDown) throw new IllegalStateException("Javet runtime is shutting down");
        if (!isJavetRuntimeAvailable()) {
            if (AndroidRuntime.isAndroid()) {
                throw new IllegalStateException("Bundled Android Javet V8 native is unavailable for "
                        + DistributionCapabilities.currentTargetId() + ". Use a universal or Android ARM64 distribution.");
            }
            throw new IllegalStateException(DistributionCapabilities.javetUnavailableReason());
        }

        JavetNativeResourceLoader.install();
        V8Runtime runtime = options == null
                ? V8Host.getV8Instance().createV8Runtime()
                : V8Host.getV8Instance().createV8Runtime(options);
        nativeUsed = true;
        try {
            JavetScriptSession session = new JavetScriptSession(owner, runtime);
            RUNTIMES.put(session, owner);
            return session;
        } catch (JavetException | RuntimeException | Error failure) {
            try { runtime.close(); } catch (Exception closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }

    private static boolean isJavetRuntimeAvailable() {
        // The actual bundled native is authoritative. Release metadata is useful for
        // diagnostics and intentional omissions, but it must never veto a native
        // resource that is physically present in the running artifact.
        return JavetNativeResourceLoader.hasBundledNativeForCurrentRuntime()
                || (!AndroidRuntime.isAndroid() && DistributionCapabilities.isJavetAvailable());
    }

    static synchronized boolean closeSession(AutoCloseable owner, JavetScriptSession session, V8Runtime runtime) {
        // Javet 6.0.3 invalidates the Java handle even if the native host refuses close.
        // All project-owned host creation/close operations share this monitor.
        if (runtime.isClosed()) return false;
        V8Host host = V8Host.getV8Instance();
        int before = host.getV8RuntimeCount();
        try {
            runtime.close();
        } catch (Throwable failure) {
            DebugLog.errorOnce("javet-runtime-close", "[Javet] Failed to close isolate", failure);
            return false;
        }
        if (!runtime.isClosed() || host.getV8RuntimeCount() != before - 1) {
            DebugLog.warn("[Javet] Native isolate closure could not be confirmed; retaining ownership and admission charge");
            return false;
        }
        if (RUNTIMES.get(session) == owner) RUNTIMES.remove(session);
        return true;
    }

    /** Final process-exit cleanup. This is one-way. */
    public static void shutdown() {
        synchronized (JavetRuntimeBootstrap.class) {
            if (shuttingDown) return;
            shuttingDown = true;
        }

        if (!UiScriptWorkerPool.shutdown()) {
            DebugLog.warn("[Javet] UI workers did not terminate; skipping native unload to avoid an active-isolate crash");
            return;
        }
        closeRuntimeOwners();
        if (nativeUsed) {
            unloadNativeLibrary();
        }
    }

    private static void closeRuntimeOwners() {
        List<AutoCloseable> owners;
        synchronized (JavetRuntimeBootstrap.class) {
            Set<AutoCloseable> uniqueOwners = Collections.newSetFromMap(new IdentityHashMap<>());
            uniqueOwners.addAll(RUNTIMES.values());
            owners = new ArrayList<>(uniqueOwners);
        }

        for (AutoCloseable owner : owners) {
            try {
                owner.close();
            } catch (Throwable t) {
                DebugLog.errorOnce("javet-owner-shutdown-" + owner.getClass().getName(),
                        "[Javet] Failed to close runtime owner " + owner.getClass().getName(), t);
            }
        }

        // Safety net for a broken owner.close(): make sure no isolate remains registered.
        List<JavetScriptSession> remaining;
        synchronized (JavetRuntimeBootstrap.class) {
            remaining = new ArrayList<>(RUNTIMES.keySet());
        }
        for (JavetScriptSession runtime : remaining) {
            try {
                runtime.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void unloadNativeLibrary() {
        boolean previousReloadable = false;
        boolean reloadableChanged = false;
        try {
            V8Host host = V8Host.getV8Instance();
            if (!host.isLibraryLoaded()) return;
            if (host.getV8RuntimeCount() != 0) {
                DebugLog.warn("[Javet] Refusing native unload with %d V8 runtime(s) still registered",
                        host.getV8RuntimeCount());
                return;
            }

            previousReloadable = V8Host.isLibraryReloadable();
            V8Host.setLibraryReloadable(true);
            reloadableChanged = true;
            if (!host.unloadLibrary()) {
                DebugLog.warn("[Javet] Native V8 library remained loaded during client shutdown");
            }
        } catch (Throwable t) {
            DebugLog.errorOnce("javet-native-shutdown", "[Javet] Failed to unload native V8 library", t);
        } finally {
            if (reloadableChanged) {
                try {
                    V8Host.setLibraryReloadable(previousReloadable);
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
