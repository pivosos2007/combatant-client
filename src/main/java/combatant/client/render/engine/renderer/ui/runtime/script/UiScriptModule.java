/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** One entry revision with a detached source catalog and the imports actually resolved by V8. */
public final class UiScriptModule {
    private final UiScriptModuleId id;
    private final String source;
    private final UiProps metadata;
    private volatile UiScriptModuleLoader.SourceSet sources;
    // Guarded by this; source publication and observations must be one transaction.
    private Set<ImportRequest> imports;

    UiScriptModule(UiScriptModuleId id, UiScriptModuleLoader.SourceSet sources, UiProps metadata) {
        this.id = Objects.requireNonNull(id);
        this.sources = Objects.requireNonNull(sources);
        this.source = Objects.requireNonNull(sources.code(id));
        this.metadata = metadata != null ? metadata : UiProps.EMPTY;
    }

    public UiScriptModuleId id() { return id; }
    public UiScriptModuleId getId() { return id; }
    public String source() { return source; }
    public UiProps metadata() { return metadata; }
    UiScriptModuleLoader.SourceSet sources() { return sources; }

    record ImportRequest(UiScriptModuleId requested, UiScriptModuleId resolved) { }

    synchronized boolean recordImports(UiScriptModuleLoader.SourceSet linked, Set<ImportRequest> observed) {
        // A worker can finish linking after a resource reload on the client thread.
        // Only publish observations that still describe the current resource generation.
        if (!sameEntryAndCore(linked, sources) || !sameImports(linked, sources, observed)) return false;
        if (imports == null) {
            imports = Set.copyOf(observed);
        } else if (!imports.containsAll(observed)) {
            var union = new HashSet<>(imports);
            union.addAll(observed);
            imports = Set.copyOf(union);
        }
        return true;
    }

    synchronized boolean refreshIfUnchanged(UiScriptModule fresh) {
        if (!id.equals(fresh.id) || !source.equals(fresh.source)) return false;
        var previous = sources;
        var next = fresh.sources;
        Set<ImportRequest> observed = imports;
        if (!sameEntryAndCore(previous, next)) return false;
        if (observed == null) {
            // Until linking has completed, dependencies (including missing imports) are unknown.
            if (!previous.sameContent(next)) return false;
        } else if (!sameImports(previous, next, observed)) {
            return false;
        }
        sources = next;
        return true;
    }

    private boolean sameEntryAndCore(UiScriptModuleLoader.SourceSet previous, UiScriptModuleLoader.SourceSet next) {
        return sameSource(previous, next, id)
                && sameSource(previous, next, UiScriptModuleLoader.API)
                && sameSource(previous, next, UiScriptModuleLoader.TRACKER);
    }

    private static boolean sameImports(UiScriptModuleLoader.SourceSet previous, UiScriptModuleLoader.SourceSet next,
                                       Set<ImportRequest> observed) {
        for (ImportRequest request : observed) {
            UiScriptModuleId resolved = request.resolved();
            if (!resolved.equals(previous.resolve(request.requested()))
                    || !resolved.equals(next.resolve(request.requested()))
                    || !sameSource(previous, next, resolved)) return false;
        }
        return true;
    }

    private static boolean sameSource(UiScriptModuleLoader.SourceSet previous, UiScriptModuleLoader.SourceSet next,
                                      UiScriptModuleId id) {
        return previous.failure(id) == null && next.failure(id) == null
                && previous.code(id) != null && Objects.equals(previous.code(id), next.code(id));
    }
}
