/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;

import java.util.Objects;
import java.util.Set;

/** One entry revision with a detached source catalog and the imports actually resolved by V8. */
public final class UiScriptModule {
    private final UiScriptModuleId id;
    private final String source;
    private final UiProps metadata;
    private volatile UiScriptModuleLoader.SourceSet sources;
    private volatile Set<ImportRequest> imports;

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

    void recordImports(Set<ImportRequest> observed) {
        imports = Set.copyOf(observed);
    }

    boolean refreshIfUnchanged(UiScriptModule fresh) {
        if (!id.equals(fresh.id) || !source.equals(fresh.source)) return false;
        var previous = sources;
        var next = fresh.sources;
        Set<ImportRequest> observed = imports;
        if (!Objects.equals(previous.code(UiScriptModuleLoader.API), next.code(UiScriptModuleLoader.API))
                || !Objects.equals(previous.code(UiScriptModuleLoader.TRACKER), next.code(UiScriptModuleLoader.TRACKER))) return false;
        if (observed == null) {
            // Until linking has completed, dependencies (including missing imports) are unknown.
            if (!previous.sameContent(next)) return false;
        } else {
            for (ImportRequest request : observed) {
                UiScriptModuleId resolved = next.resolve(request.requested());
                if (!request.resolved().equals(resolved)
                        || !Objects.equals(previous.code(resolved), next.code(resolved))) return false;
            }
        }
        sources = next;
        return true;
    }
}
