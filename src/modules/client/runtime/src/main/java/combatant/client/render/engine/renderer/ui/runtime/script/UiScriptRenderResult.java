/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import java.util.List;

/**
 * Outcome of a script render invocation, prior to any owner-side reconciliation required by the
 * deferred publication path. Success means no reported runtime error, not that a document commit
 * or acknowledgement has occurred. The record does not validate the root or copy dependency lists.
 *
 * @param root decoded node specification, normally null on failure
 * @param error reported script error, or null on success
 * @param dependencies tracked reads when supplied by the invocation; may be null
 * @param publication owner-publication receipt when supplied by the deferred path; may be null
 */
public record UiScriptRenderResult(UiNodeSpec root, UiScriptRuntimeError error,
                                   List<UiScriptDependencies.Dependency> dependencies,
                                   Publication publication) {
    /**
     * Identifies a specific deferred result. The engine admits the pending receipt by object identity,
     * not merely by matching these four numbers. Creating an equivalent record does not authorize
     * publication or acknowledge a revision. The fields retain their full signed 64-bit precision.
     *
     * @param generation linked source generation
     * @param instance script instance identifier
     * @param baseRevision native template base used for decoding the result
     * @param revision request revision to acknowledge only after successful owner admission
     */
    public record Publication(long generation, long instance, long baseRevision, long revision) { }

    public UiScriptRenderResult(UiNodeSpec root, UiScriptRuntimeError error,
                                List<UiScriptDependencies.Dependency> dependencies) {
        this(root, error, dependencies, null);
    }

    /** Returns a new result carrying the receipt; does not acknowledge or mutate the previous result. */
    UiScriptRenderResult withPublication(Publication publication) {
        return new UiScriptRenderResult(root, error, dependencies, publication);
    }
    public UiScriptRenderResult(UiNodeSpec root, UiScriptRuntimeError error) {
        this(root, error, null);
    }
    public static UiScriptRenderResult ok(UiNodeSpec root) {
        return new UiScriptRenderResult(root, null);
    }

    public static UiScriptRenderResult tracked(UiNodeSpec root, List<UiScriptDependencies.Dependency> dependencies) {
        return new UiScriptRenderResult(root, null, dependencies);
    }

    public static UiScriptRenderResult failed(UiScriptRuntimeError error) {
        return new UiScriptRenderResult(null, error);
    }

    /** Reports absence of a runtime error; does not test the root or owner acknowledgement. */
    public boolean success() {
        return error == null;
    }
}
