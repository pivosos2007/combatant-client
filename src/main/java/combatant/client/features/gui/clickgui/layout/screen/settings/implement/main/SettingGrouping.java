/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.FlagSetValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.config.values.Selection;
import combatant.client.config.values.SetValue;
import combatant.client.config.values.StringValue;
import combatant.client.features.gui.clickgui.settings.BooleanSetting;
import combatant.client.features.gui.clickgui.settings.ColorListSetting;
import combatant.client.features.gui.clickgui.settings.ColorSetting;
import combatant.client.features.gui.clickgui.settings.CooldownRulesSetting;
import combatant.client.features.gui.clickgui.settings.GroupSetting;
import combatant.client.features.gui.clickgui.settings.KeyBindSetting;
import combatant.client.features.gui.clickgui.settings.ModeSetting;
import combatant.client.features.gui.clickgui.settings.ProtocolHeuristicsSetting;
import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.features.gui.clickgui.settings.SliderSetting;
import combatant.client.features.gui.clickgui.settings.TextListSetting;
import combatant.client.features.gui.clickgui.settings.TextSetting;

/** Groups flattened setting rows into ordered, labelled clusters for the settings list. */
public enum SettingGrouping {
    TOGGLES("toggles", "Toggles"),
    SLIDERS("sliders", "Sliders"),
    CHOICES("choices", "Choices"),
    COLORS("colors", "Colors"),
    TEXT_LISTS("text_lists", "Text & lists"),
    BINDS("binds", "Key binds"),
    OTHER("other", "Other");

    private final String keySuffix;
    private final String fallbackLabel;

    SettingGrouping(String keySuffix, String fallbackLabel) {
        this.keySuffix = keySuffix;
        this.fallbackLabel = fallbackLabel;
    }

    public String translationKey() {
        return "clickgui.settings.main.group." + keySuffix;
    }

    public String fallbackLabel() {
        return fallbackLabel;
    }

    public static SettingGrouping classify(ConfigValue<?> value) {
        if (value == null) return OTHER;
        if (value instanceof BooleanValue) return TOGGLES;
        if (value instanceof NumberValue<?>) return SLIDERS;
        if (value instanceof Selection<?> || value instanceof FlagSetValue<?>) return CHOICES;
        if (value instanceof RGBAColorValue || value instanceof RGBColorValue || value instanceof ColorListValue) return COLORS;
        if (value instanceof SetValue || value instanceof ItemIdSetValue || value instanceof StringValue) return TEXT_LISTS;
        if (value instanceof KeyBindValue) return BINDS;
        return OTHER;
    }

    public static SettingGrouping of(Setting setting) {
        if (setting == null) return OTHER;
        if (setting instanceof BooleanSetting) return TOGGLES;
        if (setting instanceof SliderSetting<?>) return SLIDERS;
        if (setting instanceof KeyBindSetting) return BINDS;
        if (setting instanceof ColorSetting || setting instanceof ColorListSetting) return COLORS;
        if (setting instanceof TextSetting || setting instanceof TextListSetting) return TEXT_LISTS;
        if (setting instanceof GroupSetting || setting instanceof ModeSetting
                || setting instanceof ProtocolHeuristicsSetting || setting instanceof CooldownRulesSetting) return CHOICES;
        return classify(setting.getConfigValue());
    }
}
