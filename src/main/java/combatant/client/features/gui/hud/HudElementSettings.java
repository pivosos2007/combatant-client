/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud;

import combatant.client.config.SettingDef;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.values.*;
import combatant.client.input.CombatantInput;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/** Configuration declaration state for one HUD element, independent of its rendering shell. */
final class HudElementSettings {
    private final String ownerId;
    private final BooleanValue enabled;
    private final BooleanSupplier bindExecutionGate;
    private final List<SettingDef> definitions = new ArrayList<>();
    private final Map<ConfigValue<?>, SettingDef> definitionsByValue = new IdentityHashMap<>();
    private final List<HudGlassSettings> glassTextSources = new ArrayList<>();

    HudElementSettings(String ownerId, boolean defaultEnabled, BooleanSupplier bindExecutionGate) {
        this.ownerId = ownerId;
        this.enabled = new BooleanValue("enabled", defaultEnabled);
        this.bindExecutionGate = bindExecutionGate;
    }

    BooleanValue enabledValue() {
        return enabled;
    }

    BooleanValue bool(String configName, boolean def) {
        return bool(configName, configName, def);
    }

    BooleanValue bool(String configName, String settingId, boolean def) {
        BooleanValue value = new BooleanValue(configName, def);
        declare(value, SettingDef.bool(settingId, value));
        return value;
    }

    NumberValue<Integer> num(String configName, int def, int min, int max) {
        return num(configName, configName, def, min, max);
    }

    NumberValue<Integer> num(String configName, String settingId, int def, int min, int max) {
        NumberValue<Integer> value = new NumberValue<>(configName, def, min, max);
        declare(value, SettingDef.number(settingId, value));
        return value;
    }

    NumberValue<Float> num(String configName, float def, float min, float max) {
        return num(configName, configName, def, min, max);
    }

    NumberValue<Float> num(String configName, String settingId, float def, float min, float max) {
        NumberValue<Float> value = new NumberValue<>(configName, def, min, max);
        declare(value, SettingDef.number(settingId, value));
        return value;
    }

    NumberValue<Double> num(String configName, double def, double min, double max) {
        return num(configName, configName, def, min, max);
    }

    NumberValue<Double> num(String configName, String settingId, double def, double min, double max) {
        NumberValue<Double> value = new NumberValue<>(configName, def, min, max);
        declare(value, SettingDef.number(settingId, value));
        return value;
    }

    ModeValue mode(String configName, String def, String... options) {
        return mode(configName, configName, def, options);
    }

    ModeValue mode(String configName, String settingId, String def, String... options) {
        ModeValue value = new ModeValue(configName, def, options);
        declare(value, SettingDef.mode(settingId, value));
        return value;
    }

    <E extends Enum<E>> EnumValue<E> enumSetting(String configName, E def) {
        return enumSetting(configName, configName, def);
    }

    <E extends Enum<E>> EnumValue<E> enumSetting(String configName, String settingId, E def) {
        Class<E> enumClass = def.getDeclaringClass();
        EnumValue<E> value = new EnumValue<>(configName, def, enumClass);
        declare(value, SettingDef.mode(settingId, value));
        return value;
    }

    <E extends Enum<E>> EnumValue<E> enumSetting(String configName, E def, Class<E> enumClass) {
        return enumSetting(configName, configName, def, enumClass);
    }

    <E extends Enum<E>> EnumValue<E> enumSetting(String configName, String settingId, E def, Class<E> enumClass) {
        EnumValue<E> value = new EnumValue<>(configName, def, enumClass);
        declare(value, SettingDef.mode(settingId, value));
        return value;
    }

    @SafeVarargs
    final <E extends Enum<E>> EnumValue<E> enumSetting(String configName, E def, E... options) {
        return enumSetting(configName, configName, def, options);
    }

    @SafeVarargs
    final <E extends Enum<E>> EnumValue<E> enumSetting(String configName, String settingId, E def, E... options) {
        EnumValue<E> value = new EnumValue<>(configName, def, options);
        declare(value, SettingDef.mode(settingId, value));
        return value;
    }

    RGBAColorValue color(String configName, String defHex) {
        return color(configName, configName, defHex);
    }

    RGBAColorValue color(String configName, String settingId, String defHex) {
        RGBAColorValue value = new RGBAColorValue(configName, defHex);
        declare(value, SettingDef.color(settingId, value));
        return value;
    }

    RGBColorValue colorNoAlpha(String configName, String defHex) {
        return colorNoAlpha(configName, configName, defHex);
    }

    RGBColorValue colorNoAlpha(String configName, String settingId, String defHex) {
        RGBColorValue value = new RGBColorValue(configName, defHex);
        declare(value, SettingDef.colorNoAlpha(settingId, value));
        return value;
    }

    SetValue textList(String configName) {
        return textList(configName, configName, PickerMode.ALL);
    }

    SetValue textList(String configName, String settingId, PickerMode pickerMode) {
        SetValue value = new SetValue(configName);
        declare(value, SettingDef.textList(settingId, value, pickerMode));
        return value;
    }

    ActionBind bind(String configName, String def, BindMode mode) {
        return bind(configName, configName, def, mode);
    }

    ActionBind bind(String configName, String settingId, String def, BindMode mode) {
        KeyBindValue value = new KeyBindValue(configName, def);
        declare(value, SettingDef.bind(settingId, value, mode));
        ActionBind bind = new ActionBind(value, mode, bindExecutionGate);
        bind.attach(CombatantInput.bindings(), ownerId + ":" + configName);
        return bind;
    }

    BooleanGroupValue group(String configName, List<BooleanGroupValue.Member> members) {
        return group(configName, configName, members);
    }

    BooleanGroupValue group(String configName, String settingId, List<BooleanGroupValue.Member> members) {
        BooleanGroupValue value = new BooleanGroupValue(configName, members);
        declare(value, SettingDef.group(settingId, value));
        return value;
    }

    <V extends ConfigValue<?>> V visibleWhen(V value, BooleanSupplier supplier) {
        SettingDef def = definitionsByValue.get(value);
        if (def != null) def.visibleWhen(supplier);
        return value;
    }

    <V extends ConfigValue<?>> V declareSetting(V value, Function<V, SettingDef> factory) {
        return declareSetting(value, factory.apply(value));
    }

    <V extends ConfigValue<?>> V declareSetting(V value, SettingDef def) {
        declare(value, def);
        return value;
    }

    HudGlassSettings declareGlassSettings(HudGlassSettings settings) {
        if (settings == null) return null;
        addGlassTextSource(settings);
        for (SettingDef def : settings.settings()) declare(def.value(), def);
        return settings;
    }

    void addGlassTextSource(HudGlassSettings settings) {
        if (settings == null || glassTextSources.contains(settings)) return;
        glassTextSources.add(settings);
    }

    SettingTextMetadata textMetadata(ConfigValue<?> value) {
        for (HudGlassSettings settings : glassTextSources) {
            SettingTextMetadata metadata = settings.textMetadata(value);
            if (metadata != null) return metadata;
        }
        return null;
    }

    void exposeEnabledSetting() {
        SettingDef def = enabledSettingDef();
        definitions.addFirst(def);
        definitionsByValue.put(enabled, def);
    }

    SettingDef settingDef(ConfigValue<?> value) {
        return definitionsByValue.get(value);
    }

    SettingDef enabledSettingDef() {
        return SettingDef.bool(enabled);
    }

    List<SettingDef> definitionsCopy() {
        return new ArrayList<>(definitions);
    }

    void declare(ConfigValue<?> value, SettingDef def) {
        definitions.add(def);
        definitionsByValue.put(value, def);
    }
}
