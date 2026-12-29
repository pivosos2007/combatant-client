/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.config.SettingDef;
import combatant.client.config.values.ColorValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.setting.ColorSetting;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;

import java.util.List;

final class ColorSettingType implements ConfigSettingType {

    @Override
    public boolean supports(SettingDef def, ConfigValue<?> value) {
        return value instanceof ColorValue;
    }

    @Override
    public List<? extends Setting> read(ConfigBinding binding) {
        ColorValue color = (ColorValue) binding.value();
        return List.of(new ColorSetting(ConfigSettingSupport.key(binding, binding.def().getId()),
                binding.value().getName(), fallbackArgb(color), color.supportsAlpha(), color.isRainbow(),
                ConfigSettingSupport.availability(binding.value())));
    }

    private static int fallbackArgb(ColorValue color) {
        if (color.isRainbow()) {
            ColorValue.Semantic fallback = ColorValue.Semantic.parse(color.rainbowFallbackHex(), color.supportsAlpha());
            if (fallback != null) return fallback.argb();
        }
        return color.getArgb();
    }

    @Override
    public EditReceipt apply(ConfigBinding binding, Setting setting, SettingEdit edit) {
        if (!(setting instanceof ColorSetting) || !(edit instanceof ColorSetting.SetArgb set)) {
            return ConfigSettingSupport.wrongKind(edit.key());
        }
        ColorValue color = (ColorValue) binding.value();
        boolean alpha = color.supportsAlpha();
        String hex = String.format(alpha ? "#%08X" : "#%06X",
                alpha ? set.argb() : set.argb() & 0xFFFFFF);
        return ConfigSettingSupport.receipt(color.set(set.rainbow() ? "RNB" + hex : hex));
    }
}
