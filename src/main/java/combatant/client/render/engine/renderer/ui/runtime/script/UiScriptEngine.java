/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

/** Lane-owned execution context. Instances isolate ESM state and close before the engine. */
public interface UiScriptEngine extends AutoCloseable {
    Instance openInstance();

    /** All methods, including disposal, run on the engine's owning thread. */
    interface Instance extends AutoCloseable {
        UiScriptRenderResult render(UiScriptModule module, UiScriptRenderContext context);
        UiScriptRenderResult renderTracked(UiScriptModule module, UiScriptRenderContext context);
        /** Leaves one decoded result pending until the lane receives the owner's decision. */
        UiScriptRenderResult renderForOwner(UiScriptModule module, UiScriptRenderContext context, boolean tracked);

        /** Resolves the exact pending result; true only for an applied, live publication. */
        boolean completeOwnerRender(UiScriptRenderResult result, boolean applied);

        /** Last successful deferred owner acknowledgement, not the current codec base. */
        long acknowledgedOwnerRevision();

        @Override void close();
    }

    @Override
    void close();
}
