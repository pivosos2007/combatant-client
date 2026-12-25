/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.picker;

import net.minecraft.world.item.ItemStack;

// TODO: Retain immutable picker entry identity and metadata suitable for keyed collection rendering; keep selection and hover out of the model.
public record PickerEntryData(String id, String label, ItemStack stack) {
    public String getId() {
        return id;
    }
}
