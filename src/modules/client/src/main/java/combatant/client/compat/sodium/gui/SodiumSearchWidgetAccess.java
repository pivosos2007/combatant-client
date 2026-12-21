/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.compat.sodium.gui;

import net.minecraft.client.gui.components.EditBox;

public interface SodiumSearchWidgetAccess {
    String combatant$getQuery();

    EditBox combatant$getSearchBox();
}
