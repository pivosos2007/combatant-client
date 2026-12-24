/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;

/** Lane-owned execution context. Instances isolate ESM state and close before the engine. */
public interface UiScriptEngine extends AutoCloseable {
    Instance openInstance();

    /** Except for publication liveness, methods including disposal run on the engine's owning thread. */
    interface Instance extends AutoCloseable {
        UiScriptRenderResult render(UiScriptModule module, UiScriptRenderContext context);
        UiScriptRenderResult renderTracked(UiScriptModule module, UiScriptRenderContext context);
        /** Leaves one decoded result pending until the lane receives the owner's decision. */
        UiScriptRenderResult renderForOwner(UiScriptModule module, UiScriptRenderContext context, boolean tracked);

        /**
         * Lane-only readiness check for the exact pending result. Does not promote its module,
         * retire its predecessor, or admit callbacks. The pending result still requires exactly
         * one final {@link #completeOwnerRender} decision, including after a negative check.
         *
         * @return whether the exact successful result can enter native commit preparation
         * @throws IllegalStateException if a different result is awaiting decision
         */
        boolean prepareOwnerRender(UiScriptRenderResult result);

        /** Resolves the exact pending result; true only for an applied, live publication. */
        boolean completeOwnerRender(UiScriptRenderResult result, boolean applied);

        /**
         * Tests the exact pending or acknowledged detached publication object without entering V8.
         * Safe on the document owner thread; a false result is terminal for that publication.
         * A true result is not an ACK or permission to dispatch an action.
         */
        boolean ownsPublication(UiScriptRenderResult.Publication publication);

        /**
         * Tests only the exact acknowledged publication object, never a pending candidate.
         * Safe on the document owner thread without entering V8. Pending work may still
         * suspend action dispatch, even if the predecessor remains acknowledged.
         */
        boolean ownsAcknowledgedPublication(UiScriptRenderResult.Publication publication);

        /** Last successful deferred owner acknowledgement, not the current codec base. */
        long acknowledgedOwnerRevision();

        /** Runs an explicit settingEdit(ctx) callback for the acknowledged module on this lane.
         * Null means no command. Stale/unprepared instances, missing callbacks and failures throw.
         * The detached result is a proposal; only an owner-side ordered delivery may execute it.
         * Never retry a failed callback implicitly. */
        UiSettingEditCommand settingEditForOwner(UiScriptModule module, UiScriptRenderContext context,
                                                long expectedOwnerRevision);

        /** Lane-only exchange for the exact acknowledged publication; no native target access. */
        default void exchangeAnimations(UiScriptModule module, UiScriptRenderResult.Publication publication,
                                        UiScriptAnimationSession.Endpoint endpoint) {
            throw new IllegalStateException("Script engine does not support animation exchange");
        }

        @Override void close();
    }

    @Override
    void close();
}
