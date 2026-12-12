/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

/** Optional owner-side lifecycle attached to an existing mounted action registration. */
public interface UiControlLifecycle {
    boolean dragEnabled();
    boolean keyboardEnabled();
    /** Opt in to semantic Enter/Space activation when no explicit keyboard route owns the key. */
    default boolean activationEnabled() { return false; }
    /** Text admission is distinct from keyboard activation. */
    default boolean textEnabled() { return false; }

    /** A new drag must not displace a previously released but still pending gesture. */
    boolean canBeginDrag();

    /** Invalidates outstanding work even after the registration or node has retired. */
    void cancel();

    /** Nonblocking owner turn. Returns true while a draft, queued event or receipt is pending. */
    boolean pump();
}
