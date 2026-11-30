/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

/**
 * Optional lifecycle callbacks for retained UI nodes during mounting, reconciliation and removal.
 */
// TODO: Manage component subscriptions, input capture, actions and native resources through explicit lifecycle hooks. Dispose replaced or unmounted components exactly once.
public interface UiLifecycle {
    default void onMount(UiNode node) {
    }

    default void onUpdate(UiNode node) {
    }

    default void onUnmount(UiNode node) {
    }
}
