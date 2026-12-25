/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.model.Reason;
import combatant.client.config.values.*;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Immutable semantic declaration of one setting: identity, typed value and semantic
 * kind/category/binding metadata. Localized text metadata is resolved by presentation.
 */
public final class SettingDef {

    private final Kind kind;
    private final String id;
    private final ConfigValue<?> value;
    private final BindMode bindMode;
    private final PickerMode pickerMode;
    private final ActionBind actionBind;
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

    public SettingDef visibleWhen(BooleanSupplier condition) {
        if (value != null && condition != null) {
            value.visibleWhen(condition);
        }
        return this;
    }

    public SettingDef editableWhen(BooleanSupplier blocked, Reason refusal) {
        if (value != null && blocked != null) {
            value.editableWhen(blocked, refusal);
        }
        return this;
    }

    public SettingDef editableWhen(BooleanSupplier blocked, Supplier<Reason> refusalSupplier) {
        if (value != null && blocked != null) {
            value.editableWhen(blocked, refusalSupplier);
        }
        return this;
    }

    public SettingDef applicableWhen(BooleanSupplier applicable, Reason inapplicableReason) {
        if (value != null && applicable != null) {
            value.applicableWhen(applicable, inapplicableReason);
        }
        return this;
    }

    public SettingDef unavailableWhen(BooleanSupplier unavailable, Reason reason) {
        if (value != null && unavailable != null) {
            value.unavailableWhen(unavailable, reason);
        }
        return this;
    }

    public SettingDef unavailableWhen(BooleanSupplier unavailable, Supplier<Reason> reason) {
        if (value != null && unavailable != null) {
            value.unavailableWhen(unavailable, reason);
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
