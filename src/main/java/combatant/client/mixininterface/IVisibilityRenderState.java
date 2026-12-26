/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixininterface;

/**
 * Extraction-time visibility decision for the primary view. Auxiliary passes either use a
 * separate {@code VisibilityViewKey} or an explicit render bypass instead of this flag.
 */
public interface IVisibilityRenderState {
    boolean combatant$isPrimaryViewCulled();

    void combatant$setPrimaryViewCulled(boolean culled);
}
