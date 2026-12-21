/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.values.RGBColorValue;

// TODO: Express no-alpha behavior as a color control configuration over the same color binding; remove redundant subclass presentation if no distinct model contract remains.
public class ColorSettingNoAlpha extends ColorSetting {

    public ColorSettingNoAlpha(String name, RGBColorValue value) {
        super(name, value);
    }
}
