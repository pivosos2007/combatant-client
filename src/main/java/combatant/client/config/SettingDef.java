/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.model.Reason;
import combatant.client.config.values.*;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
// @CommonSetting lives in this package (combatant.client.config); no import needed.

/**
 * GUI-neutral setting descriptor. UI layer can build actual widgets from these.
 */
// TODO: Expose sufficient semantic metadata for settings component resolution without embedding screen-specific geometry or rendering. Preserve existing IDs, grouping and serialization.
public final class SettingDef {

    private final Kind kind;
    private final String id;
    private final ConfigValue<?> value;
    private final BindMode bindMode;
    private final PickerMode pickerMode;
    private final ActionBind actionBind;
    private final List<String> commonI18nKeys = new ArrayList<>();
    private boolean i18nNameEnabled = true;
    private boolean i18nOptionsEnabled = true;
    private SettingDef(Kind kind, String id, ConfigValue<?> value) {
        this(kind, id, value, null, null, null);
    }

    private SettingDef(Kind kind, String id, ConfigValue<?> value, BindMode bindMode) {
        this(kind, id, value, bindMode, null, null);
    }

    private SettingDef(Kind kind,
                       String id,
                       ConfigValue<?> value,
                       BindMode bindMode,
                       PickerMode pickerMode) {
        this(kind, id, value, bindMode, pickerMode, null);
    }

    private SettingDef(Kind kind,
                       String id,
                       ConfigValue<?> value,
                       BindMode bindMode,
                       PickerMode pickerMode,
                       ActionBind actionBind) {
        this.kind = kind;
        this.id = id;
        this.value = value;
        this.bindMode = bindMode;
        this.pickerMode = pickerMode;
        this.actionBind = actionBind;
    }

    public static SettingDef bool(String id, BooleanValue value) {
        return new SettingDef(Kind.BOOLEAN, id, value);
    }

    public static SettingDef bool(BooleanValue value) {
        return new SettingDef(Kind.BOOLEAN, value.getName(), value);
    }

    public static SettingDef number(String id, NumberValue<?> value) {
        return new SettingDef(Kind.NUMBER, id, value);
    }

    public static SettingDef number(NumberValue<?> value) {
        return new SettingDef(Kind.NUMBER, value.getName(), value);
    }

    public static SettingDef mode(String id, ModeValue value) {
        return new SettingDef(Kind.MODE, id, value);
    }

    public static SettingDef mode(String id, EnumValue<?> value) {
        return new SettingDef(Kind.MODE, id, value);
    }

    public static SettingDef mode(ModeValue value) {
        return new SettingDef(Kind.MODE, value.getName(), value);
    }

    public static SettingDef mode(EnumValue<?> value) {
        return new SettingDef(Kind.MODE, value.getName(), value);
    }

    public static SettingDef color(String id, RGBAColorValue value) {
        return new SettingDef(Kind.COLOR, id, value);
    }

    public static SettingDef color(RGBAColorValue value) {
        return new SettingDef(Kind.COLOR, value.getName(), value);
    }

    public static SettingDef colorNoAlpha(String id, RGBColorValue value) {
        return new SettingDef(Kind.COLOR_NO_ALPHA, id, value);
    }

    public static SettingDef colorNoAlpha(RGBColorValue value) {
        return new SettingDef(Kind.COLOR_NO_ALPHA, value.getName(), value);
    }

    public static SettingDef text(String id, StringValue value) {
        return new SettingDef(Kind.TEXT, id, value);
    }

    public static SettingDef text(StringValue value) {
        return new SettingDef(Kind.TEXT, value.getName(), value);
    }

    public static SettingDef textList(String id, SetValue value) {
        return new SettingDef(Kind.TEXT_LIST, id, value);
    }

    public static SettingDef textList(String id,
                                      SetValue value,
                                      PickerMode pickerMode) {
        return new SettingDef(Kind.TEXT_LIST, id, value, null, pickerMode);
    }

    public static SettingDef textList(SetValue value) {
        return new SettingDef(Kind.TEXT_LIST, value.getName(), value);
    }

    public static SettingDef textList(SetValue value,
                                      PickerMode pickerMode) {
        return new SettingDef(Kind.TEXT_LIST, value.getName(), value, null, pickerMode);
    }

    public static SettingDef textList(String id, ItemIdSetValue value) {
        return new SettingDef(Kind.TEXT_LIST, id, value);
    }

    public static SettingDef textList(String id,
                                      ItemIdSetValue value,
                                      PickerMode pickerMode) {
        return new SettingDef(Kind.TEXT_LIST, id, value, null, pickerMode);
    }

    public static SettingDef textList(ItemIdSetValue value) {
        return new SettingDef(Kind.TEXT_LIST, value.getName(), value);
    }

    public static SettingDef textList(ItemIdSetValue value,
                                      PickerMode pickerMode) {
        return new SettingDef(Kind.TEXT_LIST, value.getName(), value, null, pickerMode);
    }

    public static SettingDef colorList(String id,
                                       ColorListValue value,
                                       PickerMode pickerMode) {
        return new SettingDef(Kind.COLOR_LIST, id, value, null, pickerMode);
    }

    public static SettingDef cooldownRules(String id, ItemCooldownRulesValue value) {
        return new SettingDef(Kind.COOLDOWN_RULES, id, value);
    }

    public static SettingDef cooldownRules(ItemCooldownRulesValue value) {
        return new SettingDef(Kind.COOLDOWN_RULES, value.getName(), value);
    }

    public static SettingDef protocolHeuristics(String id, FlagSetValue<?> value) {
        return new SettingDef(Kind.PROTOCOL_HEURISTICS, id, value);
    }

    public static SettingDef protocolHeuristics(FlagSetValue<?> value) {
        return new SettingDef(Kind.PROTOCOL_HEURISTICS, value.getName(), value);
    }

    public static SettingDef group(String id, OptionGroupValue value) {
        return new SettingDef(Kind.GROUP, id, value.configValue());
    }

    public static SettingDef group(OptionGroupValue value) {
        return group(value.configValue().getName(), value);
    }

    public static SettingDef bind(String id, ActionBind actionBind) {
        if (actionBind == null) throw new NullPointerException("actionBind");
        return new SettingDef(Kind.BIND, id, actionBind.value(), actionBind.mode(), null, actionBind);
    }

    public static SettingDef bind(ActionBind actionBind) {
        return bind(actionBind.actionId(), actionBind);
    }

    public static SettingDef bind(String id, KeyBindValue value, BindMode mode) {
        return new SettingDef(Kind.BIND, id, value, mode);
    }

    public static SettingDef bind(KeyBindValue value, BindMode mode) {
        return new SettingDef(Kind.BIND, value.getName(), value, mode);
    }

    public static SettingDef bind(String id, KeyBindValue value) {
        return new SettingDef(Kind.BIND, id, value, BindMode.PRESS);
    }

    public static SettingDef bind(KeyBindValue value) {
        return new SettingDef(Kind.BIND, value.getName(), value, BindMode.PRESS);
    }

    /** Infers a def from a value's type; used by annotation scanning in Module. */
    public static SettingDef infer(String id, ConfigValue value) {
        return infer(id, value, null);
    }

    public static SettingDef infer(String id, ConfigValue value, PickerMode pickerOverride) {
        if (value instanceof BooleanValue v) return bool(id, v);
        if (value instanceof NumberValue v) return number(id, v);
        if (value instanceof ModeValue v) return mode(id, v);
        if (value instanceof EnumValue v) return mode(id, v);
        if (value instanceof RGBAColorValue v) return color(id, v);
        if (value instanceof RGBColorValue v) return colorNoAlpha(id, v);
        if (value instanceof StringValue v) return text(id, v);
        if (value instanceof ItemCooldownRulesValue v) return cooldownRules(id, v);
        if (value instanceof combatant.client.util.combat.protocol.ProtocolHeuristicsValue v) {
            return protocolHeuristics(id, v);
        }
        if (value instanceof ColorListValue v) {
            return colorList(id, v, pickerOverride != null ? pickerOverride : PickerMode.ITEMS);
        }
        if (value instanceof ItemIdSetValue v) {
            return textList(id, v, pickerOverride != null ? pickerOverride : PickerMode.ITEMS);
        }
        if (value instanceof SetValue v) {
            return textList(id, v, pickerOverride != null ? pickerOverride : PickerMode.ALL);
        }
        if (value instanceof KeyBindValue v) return bind(id, v);
        if (value instanceof OptionGroupValue v) return group(id, v);
        return null;
    }

    public static void applyI18nAnnotations(Object owner, Iterable<SettingDef> defs) {
        if (owner == null || defs == null) return;
        if (defs instanceof java.util.Collection<?> c && c.isEmpty()) return;

        Map<ConfigValue<?>, SettingDef> defsByValue = new IdentityHashMap<>();
        for (SettingDef def : defs) {
            if (def != null && def.value() != null) {
                defsByValue.put(def.value(), def);
            }
        }
        if (defsByValue.isEmpty()) return;

        Class<?> type = owner.getClass();
        while (type != null && type != Object.class
                && type != combatant.client.features.module.Module.class) {
            for (Field field : type.getDeclaredFields()) {
                DisableSettingI18n annotation = field.getAnnotation(DisableSettingI18n.class);
                CommonSetting commonSetting = field.getAnnotation(CommonSetting.class);
                if (annotation == null && commonSetting == null) continue;
                if (!ConfigValue.class.isAssignableFrom(field.getType())) continue;

                boolean accessible = field.canAccess(owner);
                try {
                    if (!accessible) {
                        field.setAccessible(true);
                    }
                    if (field.get(owner) instanceof ConfigValue<?> value) {
                        SettingDef def = defsByValue.get(value);
                        if (def != null) {
                            if (annotation != null) {
                                def.disableI18n(annotation.name(), annotation.options());
                            }
                            if (commonSetting != null) {
                                for (String key : commonSetting.value()) {
                                    def.common(key);
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (!accessible) {
                        try {
                            field.setAccessible(false);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
            type = type.getSuperclass();
        }
    }

    public Kind kind() {
        return kind;
    }

    public String id() {
        return id;
    }

    public String getId() {
        return id;
    }

    public ConfigValue<?> value() {
        return value;
    }

    public BindMode bindMode() {
        return bindMode;
    }

    public PickerMode pickerMode() {
        return pickerMode;
    }

    /** Runtime action handle for a bind declaration, when the declaration owns one. */
    public ActionBind actionBind() {
        return actionBind;
    }

    public String commonI18nKey() {
        return commonI18nKeys.isEmpty() ? null : commonI18nKeys.get(0);
    }

    public List<String> commonI18nKeys() {
        return List.copyOf(commonI18nKeys);
    }

    public boolean i18nNameEnabled() {
        return i18nNameEnabled;
    }

    public boolean i18nOptionsEnabled() {
        return i18nOptionsEnabled;
    }

    public SettingDef visibleWhen(Supplier<Boolean> supplier) {
        if (value != null) {
            value.visibleWhen(() -> supplier == null || Boolean.TRUE.equals(supplier.get()));
        }
        return this;
    }

    public SettingDef editableWhen(Supplier<Boolean> blocked, Reason refusal) {
        if (value != null && blocked != null) {
            value.editableWhen(() -> Boolean.TRUE.equals(blocked.get()), refusal);
        }
        return this;
    }

    public SettingDef editableWhen(Supplier<Boolean> blocked, Supplier<Reason> refusalSupplier) {
        if (value != null && blocked != null) {
            value.editableWhen(() -> Boolean.TRUE.equals(blocked.get()), refusalSupplier);
        }
        return this;
    }

    public SettingDef applicableWhen(Supplier<Boolean> applicable, Reason inapplicableReason) {
        if (value != null) {
            value.applicableWhen(() -> applicable == null || Boolean.TRUE.equals(applicable.get()), inapplicableReason);
        }
        return this;
    }

    public SettingDef unavailableWhen(Supplier<Boolean> supplier, Reason reason) {
        if (value != null) {
            if (supplier == null) {
                value.applicableWhen(() -> true, reason);
            } else {
                value.unavailableWhen(() -> Boolean.TRUE.equals(supplier.get()), reason);
            }
        }
        return this;
    }

    public SettingDef unavailableWhenReason(Supplier<Boolean> supplier, Supplier<Reason> reason) {
        if (value != null) {
            if (supplier == null) {
                value.applicableWhen(() -> true, null);
            } else {
                value.unavailableWhenReason(() -> Boolean.TRUE.equals(supplier.get()), reason);
            }
        }
        return this;
    }

    public SettingDef unavailableWhen(Supplier<Boolean> supplier, String reason) {
        return unavailableWhen(supplier, () -> reason);
    }

    public SettingDef unavailableWhen(Supplier<Boolean> supplier, Supplier<String> reason) {
        if (value != null) {
            if (supplier == null) {
                value.availableWhen(() -> true, reason);
            } else {
                value.unavailableWhen(() -> Boolean.TRUE.equals(supplier.get()), reason);
            }
        }
        return this;
    }

    public SettingDef availableWhen(Supplier<Boolean> supplier, String reasonWhenUnavailable) {
        return availableWhen(supplier, () -> reasonWhenUnavailable);
    }

    public SettingDef availableWhen(Supplier<Boolean> supplier, Supplier<String> reasonWhenUnavailable) {
        if (value != null) {
            if (supplier == null) {
                value.availableWhen(() -> true, reasonWhenUnavailable);
            } else {
                value.availableWhen(() -> Boolean.TRUE.equals(supplier.get()), reasonWhenUnavailable);
            }
        }
        return this;
    }

    public SettingDef common(String key) {
        addCommonKey(key);
        return this;
    }

    private void addCommonKey(String key) {
        if (key == null) return;
        String normalized = key.trim();
        if (normalized.startsWith("setting.common.")) {
            normalized = normalized.substring("setting.common.".length());
        }
        if (!normalized.isBlank() && !commonI18nKeys.contains(normalized)) {
            commonI18nKeys.add(normalized);
        }
    }

    public SettingDef disableI18n(boolean name, boolean options) {
        if (name) {
            this.i18nNameEnabled = false;
        }
        if (options) {
            this.i18nOptionsEnabled = false;
        }
        return this;
    }

    public enum Kind {
        BOOLEAN,
        NUMBER,
        MODE,
        COLOR,
        COLOR_NO_ALPHA,
        TEXT,
        TEXT_LIST,
        COLOR_LIST,
        COOLDOWN_RULES,
        PROTOCOL_HEURISTICS,
        GROUP,
        BIND
    }
}
