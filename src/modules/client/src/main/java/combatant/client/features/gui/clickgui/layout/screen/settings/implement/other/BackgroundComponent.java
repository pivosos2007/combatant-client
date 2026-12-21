/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Portions derived from ThunderHack Recode, copyright (c) 2023-2024 Pan4ur & 06ED.
 * Upstream: https://github.com/Pan4ur/ThunderHack-Recode
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.other;

import combatant.client.features.gui.clickgui.layout.screen.settings.SettingsGuiPalette;
import combatant.client.features.gui.clickgui.layout.screen.settings.render.SettingsGlassMaterial;

// TODO: Express the existing background through shared surface/material modifiers or a specialized render slot; remove wrapper if it no longer owns independent behavior.
public final class BackgroundComponent {

    public void render(float x, float y, float w, float h) {
        SettingsGuiPalette palette = SettingsGuiPalette.at(x + w * 0.5f, y + h * 0.5f);
        SettingsGlassMaterial.workspace(x, y, w, h, palette);
    }

    public void render(float x, float y, float w, float h, float prismProgress) {
        SettingsGuiPalette palette = SettingsGuiPalette.at(x + w * 0.5f, y + h * 0.5f);
        SettingsGlassMaterial.workspace(x, y, w, h, palette, prismProgress);
    }
}
