/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

/** Optional module-owned precondition for interactive activation requests. */
public interface ModuleActivationGuard {
    boolean allowActivation();
}
