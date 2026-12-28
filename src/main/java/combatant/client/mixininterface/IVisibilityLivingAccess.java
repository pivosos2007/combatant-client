/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixininterface;

/** Exposes LivingEntity effect ticking to the minimal tick path used while culled. */
public interface IVisibilityLivingAccess {
    void combatant$tickEffectsForCulledEntity();
}
