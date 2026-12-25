/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import net.minecraft.server.packs.resources.ResourceManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps one module handle per normalized identifier and aggregates resource-reload results.
 * Reload failures remain associated with their individual handles.
 */
// TODO: Integrate design kit and component registration with existing module loading; preserve resource identity, reload and disposal semantics.
public final class UiScriptModuleRegistry {
    private final Map<UiScriptModuleId, UiScriptModuleHandle> handles = new LinkedHashMap<>();
    private final UiScriptModuleLoader loader = new UiScriptModuleLoader();

    public UiScriptModuleHandle handle(UiScriptModuleId id) {
        UiScriptModuleId moduleId = id != null ? id : UiScriptModuleId.of("combatant:main");
        return handles.computeIfAbsent(moduleId, key -> new UiScriptModuleHandle(key, loader));
    }

    public ReloadStats reloadChanged(ResourceManager manager) {
        return reload(manager, false);
    }

    public ReloadStats ensureLoaded(ResourceManager manager) {
        return reload(manager, true);
    }

    private ReloadStats reload(ResourceManager manager, boolean initialOnly) {
        int changed = 0;
        int unchanged = 0;
        int errors = 0;
        String firstError = "";
        Throwable firstCause = null;
        ArrayList<ReloadFailure> failures = new ArrayList<>();
        if (handles.isEmpty()) return new ReloadStats(0, 0, 0, "", null);
        UiScriptModuleLoader.SourceSet sources = null;
        Exception sourceFailure = null;
        try {
            sources = initialOnly ? loader.sources(manager) : loader.refresh(manager);
        } catch (Exception failure) {
            sourceFailure = failure;
        }
        for (UiScriptModuleHandle handle : handles.values()) {
            UiScriptModuleHandle.ReloadResult result;
            if (sourceFailure != null) {
                handle.recordLoadError(sourceFailure.getMessage(), sourceFailure);
                result = UiScriptModuleHandle.ReloadResult.ERROR;
            } else {
                result = handle.reload(sources);
            }
            switch (result) {
                case CHANGED -> changed++;
                case UNCHANGED -> unchanged++;
                case ERROR -> {
                    errors++;
                    String moduleId = handle.getId().toString();
                    String message = handle.lastError();
                    Throwable cause = handle.lastErrorCause();
                    failures.add(new ReloadFailure(moduleId, message, cause));
                    if (firstError.isBlank()) {
                        firstError = moduleId + ": " + message;
                        firstCause = cause;
                    }
                }
            }
        }
        return new ReloadStats(changed, unchanged, errors, firstError, firstCause, failures);
    }

    public record ReloadStats(
            int changed,
            int unchanged,
            int errors,
            String firstError,
            Throwable firstCause,
            List<ReloadFailure> failures
    ) {
        public ReloadStats {
            failures = failures == null ? List.of() : List.copyOf(failures);
        }

        public ReloadStats(int changed, int unchanged, int errors, String firstError, Throwable firstCause) {
            this(changed, unchanged, errors, firstError, firstCause, List.of());
        }
    }

    public record ReloadFailure(String moduleId, String message, Throwable cause) {
    }
}
