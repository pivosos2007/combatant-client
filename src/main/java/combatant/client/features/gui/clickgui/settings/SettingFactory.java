/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.SettingDef;
import combatant.client.config.values.TargetFilterFlag;
import combatant.client.config.values.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;

public enum SettingFactory {
    ;

    private static final Map<Class<? extends ConfigValue<?>>, Function<SettingDef, List<Setting>>> EXPANSION_ADAPTERS =
            new ConcurrentHashMap<>();

    static {
        registerAdapter(TargetFilterValue.class, SettingFactory::targetFilterGroups);
    }

    /** Registers a presentation expansion adapter for a specific {@link ConfigValue} subtype. */
    public static <V extends ConfigValue<?>> void registerAdapter(
            Class<V> valueType,
            BiFunction<SettingDef, V, List<Setting>> adapter) {
        Objects.requireNonNull(valueType, "valueType");
        Objects.requireNonNull(adapter, "adapter");
        EXPANSION_ADAPTERS.put(valueType, def -> adapter.apply(def, valueType.cast(def.value())));
    }

    public static Setting fromDef(SettingDef def) {
        if (def == null) return null;
        Setting setting = switch (def.kind()) {
            case BOOLEAN -> def.value() instanceof BooleanValue v
                    ? new BooleanSetting(def.getId(), v) : null;
            case NUMBER -> def.value() instanceof NumberValue<?> v
                    ? new SliderSetting<>(def.getId(), v) : null;
            case MODE -> def.value() instanceof ModeValue v
                    ? new ModeSetting(def.getId(), v)
                    : def.value() instanceof EnumValue<?> ev
                    ? new ModeSetting(def.getId(), ev)
                    : null;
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
            case GROUP -> def.value() instanceof FlagSetValue<?> v
                    ? new GroupSetting(def.getId(), v) : null;
            case BIND -> def.value() instanceof KeyBindValue v
                    ? new KeyBindSetting(def.getId(), v, def.bindMode() != null ? def.bindMode() : BindMode.PRESS)
                    : null;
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
            ConfigValue<?> value = def.value();
            Function<SettingDef, List<Setting>> adapter = value != null
                    ? EXPANSION_ADAPTERS.get(value.getClass())
                    : null;
            if (adapter != null) {
                List<Setting> expanded = adapter.apply(def);
                if (expanded != null && !expanded.isEmpty()) {
                    out.addAll(expanded);
                    continue;
                }
            }
            Setting setting = fromDef(def);
            if (setting != null) out.add(setting);
        }
        return out;
    }

    private static List<Setting> targetFilterGroups(SettingDef def, TargetFilterValue filters) {
        List<Setting> groups = new ArrayList<>();
        for (TargetFilterFlag.Section section : TargetFilterFlag.Section.values()) {
            String id = section == TargetFilterFlag.Section.GENERAL ? def.getId()
                    : def.getId() + "_" + section.name().toLowerCase(Locale.ROOT);
            GroupSetting group = new GroupSetting(id, filters).visibleOptionsWhen(
                    key -> {
                    TargetFilterFlag flag = TargetFilterFlag.bySettingId(key);
                    return flag != null && TargetFilters.optionVisible(section, flag,
                            (TargetFilterFlag f) -> filters.get(f), filters.fixedPlayersOnly());
                });
            group.setCommonI18nKeys(List.of(section.i18nKey, "target"));
            group.setI18nEnabled(def.i18nNameEnabled(), def.i18nOptionsEnabled());
            group.visibleWhen(() -> TargetFilters.sectionVisible(section, (TargetFilterFlag flag) -> filters.get(flag), filters.fixedPlayersOnly()));
            groups.add(group);
        }
        return groups;
    }
}
