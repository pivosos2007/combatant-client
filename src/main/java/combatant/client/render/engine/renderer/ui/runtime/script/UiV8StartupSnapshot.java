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

/**
 * JVM-lifetime snapshot of the resource-pack-independent UI core. V8 functions, contracts,
 * and dependency tracking are installed once in a temporary isolate and reused by UI workers.
 * The blob is never persisted: native V8 versions and the embedded UI API must match exactly.
 */
final class UiV8StartupSnapshot {
    private static byte[] snapshot;
    private static boolean disabled;

    private UiV8StartupSnapshot() { }

    static synchronized PreparedRuntime createRuntime(AutoCloseable owner) throws JavetException {
        if (JavetRuntimeBootstrap.isShuttingDown()) {
            throw new IllegalStateException("Javet runtime is shutting down");
        }
        if (!disabled && snapshot == null) initialize();
        if (snapshot != null) {
            JavetScriptSession session = null;
            try {
                V8RuntimeOptions options = new V8RuntimeOptions();
                options.setSnapshotBlob(snapshot);
                session = JavetRuntimeBootstrap.createRuntime(owner, options);
                V8Runtime runtime = session.runtime();
                // A native version or snapshot incompatibility may return an empty context
                // without throwing. Verify the actual API before skipping the normal bootstrap.
                try (var guard = runtime.getGuard()) {
                    if (!runtime.getExecutor("typeof ui === 'object' && "
                            + "typeof ui.root === 'function' && "
                            + "typeof __combatant_render_tracked === 'function' && "
                            + "__combatant_render_tracked.length === 2").executeBoolean()) {
                        throw new IllegalStateException("Snapshot restored without the Combatant UI API");
                    }
                }
                return new PreparedRuntime(session, true);
            } catch (JavetException | RuntimeException | LinkageError error) {
                if (session != null) session.close();
                disable("V8 rejected the UI startup snapshot", error);
            }
        }
        return new PreparedRuntime(JavetRuntimeBootstrap.createRuntime(owner), false);
    }

    private static void initialize() {
        if (JavetRuntimeBootstrap.isShuttingDown()) return;
        try {
            JavetRuntimeBootstrap.installNativeLoader();
            V8RuntimeOptions options = new V8RuntimeOptions();
            options.setCreateSnapshotEnabled(true);
            try (V8Runtime runtime = V8Host.getV8Instance().createV8Runtime(options)) {
                JavetRuntimeBootstrap.markNativeUsed();
                JavetUiEngine.installCore(runtime);
                byte[] created = runtime.createSnapshot();
                if (created == null || created.length == 0) {
                    disable("V8 returned an empty UI startup snapshot", null);
                    return;
                }
                snapshot = created;
            }
        } catch (Exception | LinkageError error) {
            disable("Cannot initialize V8 UI startup snapshot", error);
        }
    }

    private static void disable(String reason, Throwable error) {
        snapshot = null;
        disabled = true;
        DebugLog.warn("[Javet] %s; falling back to ordinary UI bootstrap%s",
                reason, error != null ? ": " + error : "");
    }

    record PreparedRuntime(JavetScriptSession session, boolean hasUiCore) { }
}
