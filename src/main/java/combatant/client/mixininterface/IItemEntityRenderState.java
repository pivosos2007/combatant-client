/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixininterface;

import combatant.client.features.module.modules.visuals.lootview.LootViewCapture;

public interface IItemEntityRenderState {
    boolean combatant$isOnGround();

    void combatant$setOnGround(boolean onGround);

    LootViewCapture.Source combatant$getLootViewSource();

    void combatant$setLootViewSource(LootViewCapture.Source source);
}
