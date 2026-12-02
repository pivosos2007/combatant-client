/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.picker;

import combatant.client.features.gui.clickgui.settings.TextListSetting;

import java.util.List;

// TODO: Keep catalog data contract separate from view composition; expose stable item identity and localized display data to shared picker components.
@FunctionalInterface
public interface PickerCatalog {
    List<PickerEntryData> entries(TextListSetting owner);
}
