/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import net.minecraft.server.packs.resources.ResourceManager;
import combatant.client.util.logging.DebugLog;

import java.nio.charset.StandardCharsets;

/**
 * Maintains the loaded revision, reload state and last error of one UI script module.
 * Runtime failures block that revision until a changed source is loaded.
 */
public final class UiScriptModuleHandle {
    private final UiScriptModuleId id;
    private final UiScriptModuleLoader loader;
    private UiScriptModule module;
    private boolean changed;
    private String lastError = "";
    private Throwable lastErrorCause;
    private boolean runtimeBlocked;
    private String lastReportedError = "";

    public UiScriptModuleHandle(UiScriptModuleId id) {
        this(id, new UiScriptModuleLoader());
    }

    public UiScriptModuleHandle(UiScriptModuleId id, UiScriptModuleLoader loader) {
        this.id = id != null ? id : UiScriptModuleId.of("combatant:main");
        this.loader = loader != null ? loader : new UiScriptModuleLoader();
        DebugLog.renderThread("[UI Scripts] handle init id=%s", this.id);
    }

    public UiScriptModuleId id() {
        return id;
    }

    public UiScriptModuleId getId() {
        return id;
    }

    public UiScriptModule module() {
        return module;
    }

    public String lastError() {
        return lastError;
    }

    public Throwable lastErrorCause() {
        return lastErrorCause;
    }

    public boolean isRuntimeBlocked() {
        return runtimeBlocked;
    }

    /** Blocks execution of this revision and reports whether the error differs from the last reported one. */
    public boolean recordRuntimeError(UiScriptRuntimeError error) {
        runtimeBlocked = true;
        String phase = error != null && error.phase() != null && !error.phase().isBlank() ? error.phase() : "runtime";
        String message = error != null && error.message() != null && !error.message().isBlank() ? error.message() : "unknown error";
        lastError = phase + ": " + message;
        lastErrorCause = error != null ? error.cause() : null;
        return shouldReport(lastError);
    }

    public boolean recordLoadError(String message, Throwable cause) {
        String line = message != null && !message.isBlank() ? message : "unknown error";
        lastError = "load: " + line;
        lastErrorCause = cause;
        return shouldReport(lastError);
    }

    public boolean ensureLoaded(ResourceManager manager) {
        if (module != null) return true;
        try {
            return reload(loader.sources(manager)) == ReloadResult.CHANGED;
        } catch (Exception failure) {
            lastError = failure.getMessage();
            lastErrorCause = failure;
            return false;
        }
    }

    public ReloadResult reloadIfChanged(ResourceManager manager) {
        try {
            return reload(loader.refresh(manager));
        } catch (Exception failure) {
            lastError = failure.getMessage();
            lastErrorCause = failure;
            return ReloadResult.ERROR;
        }
    }

    /** Returns and clears the flag indicating that a new module revision was published. */
    public boolean consumeChanged() {
        boolean out = changed;
        changed = false;
        return out;
    }

    ReloadResult reload(UiScriptModuleLoader.SourceSet sources) {
        try {
            UiScriptModule fresh = UiScriptModuleLoader.load(sources, id);
            if (module != null && module.refreshIfUnchanged(fresh)) {
                if (!runtimeBlocked) {
                    lastError = "";
                    lastErrorCause = null;
                }
                return ReloadResult.UNCHANGED;
            }
            module = fresh;
            changed = true;
            lastError = "";
            lastErrorCause = null;
            runtimeBlocked = false;
            lastReportedError = "";
            DebugLog.renderThread("[UI Scripts] load ok id=%s generation=%d bytes=%d resource=%s",
                    id, sources.generation(), fresh.source().getBytes(StandardCharsets.UTF_8).length,
                    fresh.metadata().string("resource", ""));
            return ReloadResult.CHANGED;
        } catch (Exception failure) {
            lastError = failure.getMessage();
            lastErrorCause = failure;
            return ReloadResult.ERROR;
        }
    }

    private boolean shouldReport(String line) {
        String key = line != null && !line.isBlank() ? line : "unknown error";
        if (key.equals(lastReportedError)) return false;
        lastReportedError = key;
        return true;
    }

    public enum ReloadResult {
        CHANGED,
        UNCHANGED,
        ERROR
    }
}
