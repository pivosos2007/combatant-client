/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

/** Optional owner-side hook run after a configuration profile applies values to the owner. */
public interface ConfigProfileAppliedOwner {
    void afterProfileApplied(boolean allowSave);
}
