/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.ColorListValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.FlagSetValue;
import combatant.client.config.values.ItemCooldownRulesValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.KeyBindValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.OptionGroupValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.config.values.Selection;
import combatant.client.config.values.SetValue;
import combatant.client.config.values.StringValue;

import java.util.ArrayList;
import java.util.List;

public enum SettingFactory {
    ;

    public static Setting fromDef(SettingDef def) {
        if (def == null) return null;
        if (def.kind() == SettingDef.Kind.GROUP) {
            if (!(def.value() instanceof OptionGroupValue group)) return null;
            List<Setting> expanded = fromGroupDef(def, group);
            return expanded.isEmpty() ? null : expanded.getFirst();
        }
        Setting setting = switch (def.kind()) {
            case BOOLEAN -> def.value() instanceof BooleanValue v
                    ? new BooleanSetting(def.getId(), v) : null;
            case NUMBER -> def.value() instanceof NumberValue<?> v
                    ? new SliderSetting<>(def.getId(), v) : null;
            case MODE -> def.value() instanceof Selection v
                    ? new ModeSetting(def.getId(), v) : null;
            case COLOR -> def.value() instanceof RGBAColorValue v
                    ? new ColorSetting(def.getId(), v) : null;
            case COLOR_NO_ALPHA -> def.value() instanceof RGBColorValue v
                    ? new ColorSetting(def.getId(), v) : null;
            case TEXT -> def.value() instanceof StringValue v
                    ? new TextSetting(def.getId(), v) : null;
            case TEXT_LIST -> def.value() instanceof SetValue v
                    ? new TextListSetting(def.getId(), v, def.pickerMode())
                    : def.value() instanceof ItemIdSetValue iv
                    ? new TextListSetting(def.getId(), iv, def.pickerMode())
                    : null;
            case COLOR_LIST -> def.value() instanceof ColorListValue v
                    ? new ColorListSetting(def.getId(), v, def.pickerMode()) : null;
            case COOLDOWN_RULES -> def.value() instanceof ItemCooldownRulesValue v
                    ? new CooldownRulesSetting(def.getId(), v) : null;
            case PROTOCOL_HEURISTICS -> def.value() instanceof FlagSetValue<?> v
                    ? new ProtocolHeuristicsSetting(def.getId(), v) : null;
            case BIND -> def.actionBind() != null
                    ? new KeyBindSetting(def.getId(), def.actionBind())
                    : def.value() instanceof KeyBindValue v
                    ? new KeyBindSetting(def.getId(), v, def.bindMode() != null ? def.bindMode() : BindMode.PRESS)
                    : null;
            case GROUP -> null;
        };
        if (setting != null) {
            setting.setCommonI18nKeys(def.commonI18nKeys());
            setting.setI18nEnabled(def.i18nNameEnabled(), def.i18nOptionsEnabled());
        }
        return setting;
    }

    public static List<Setting> fromDefs(List<SettingDef> defs) {
        if (defs == null || defs.isEmpty()) return List.of();
        List<Setting> out = new ArrayList<>();
        for (SettingDef def : defs) {
            if (def == null) continue;
            if (def.kind() == SettingDef.Kind.GROUP && def.value() instanceof OptionGroupValue group) {
                out.addAll(fromGroupDef(def, group));
                continue;
            }
            Setting setting = fromDef(def);
            if (setting != null) out.add(setting);
        }
        return out;
    }

    private static List<Setting> fromGroupDef(SettingDef def, OptionGroupValue group) {
        List<Setting> out = new ArrayList<>();
        for (OptionGroupValue.OptionSection section : group.sections()) {
            String id = section.key().isEmpty() ? def.getId() : def.getId() + "_" + section.key();
            GroupSetting setting = new GroupSetting(id, group, section);
            List<String> commonKeys = new ArrayList<>();
            if (section.i18nKey() != null) commonKeys.add(section.i18nKey());
            commonKeys.addAll(def.commonI18nKeys());
            setting.setCommonI18nKeys(commonKeys);
            setting.setI18nEnabled(def.i18nNameEnabled(), def.i18nOptionsEnabled());
            setting.visibleWhen(section::visible);
            out.add(setting);
        }
        return out;
    }
}
