/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.values.*;
import combatant.client.features.gui.clickgui.settings.TextListSetting;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * GUI-neutral setting descriptor. UI layer can build actual widgets from these.
 */
public final class SettingDef {

    private final Kind kind;
    private final String id;
    private final ConfigValue<?> value;
    private final BindMode bindMode;
    private final TextListSetting.PickerMode pickerMode;
    private final SettingRestrictionSet restrictions = new SettingRestrictionSet();
    private final List<String> commonI18nKeys = new ArrayList<>();
    private Predicate<String> optionVisibility;
    private boolean i18nNameEnabled = true;
    private boolean i18nOptionsEnabled = true;

    private SettingDef(Kind kind, String id, ConfigValue<?> value) {
        this(kind, id, value, null, null);
    }

    private SettingDef(Kind kind, String id, ConfigValue<?> value, BindMode bindMode) {
        this(kind, id, value, bindMode, null);
    }

    private SettingDef(Kind kind,
                       String id,
                       ConfigValue<?> value,
                       BindMode bindMode,
                       TextListSetting.PickerMode pickerMode) {
        this.kind = kind;
        this.id = id;
        this.value = value;
        this.bindMode = bindMode;
        this.pickerMode = pickerMode;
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
                                      TextListSetting.PickerMode pickerMode) {
        return new SettingDef(Kind.TEXT_LIST, id, value, null, pickerMode);
    }

    public static SettingDef textList(SetValue value) {
        return new SettingDef(Kind.TEXT_LIST, value.getName(), value);
    }

    public static SettingDef textList(SetValue value,
                                      TextListSetting.PickerMode pickerMode) {
        return new SettingDef(Kind.TEXT_LIST, value.getName(), value, null, pickerMode);
    }

    public static SettingDef textList(String id, ItemIdSetValue value) {
        return new SettingDef(Kind.TEXT_LIST, id, value);
    }

    public static SettingDef textList(String id,
                                      ItemIdSetValue value,
                                      TextListSetting.PickerMode pickerMode) {
        return new SettingDef(Kind.TEXT_LIST, id, value, null, pickerMode);
    }

    public static SettingDef textList(ItemIdSetValue value) {
        return new SettingDef(Kind.TEXT_LIST, value.getName(), value);
    }

    public static SettingDef textList(ItemIdSetValue value,
                                      TextListSetting.PickerMode pickerMode) {
        return new SettingDef(Kind.TEXT_LIST, value.getName(), value, null, pickerMode);
    }

    public static SettingDef colorList(String id,
                                       ColorListValue value,
                                       TextListSetting.PickerMode pickerMode) {
        return new SettingDef(Kind.COLOR_LIST, id, value, null, pickerMode);
    }

    public static SettingDef cooldownRules(String id, ItemCooldownRulesValue value) {
        return new SettingDef(Kind.COOLDOWN_RULES, id, value);
    }

    public static SettingDef cooldownRules(ItemCooldownRulesValue value) {
        return new SettingDef(Kind.COOLDOWN_RULES, value.getName(), value);
    }

    public static SettingDef protocolHeuristics(String id, OptionGroupValue value) {
        return new SettingDef(Kind.PROTOCOL_HEURISTICS, id, value);
    }

    public static SettingDef protocolHeuristics(OptionGroupValue value) {
        return new SettingDef(Kind.PROTOCOL_HEURISTICS, value.getName(), value);
    }

    public static SettingDef group(String id, OptionGroupValue value) {
        return new SettingDef(Kind.GROUP, id, value);
    }

    public static SettingDef group(OptionGroupValue value) {
        return new SettingDef(Kind.GROUP, value.getName(), value);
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

    private record AnnotatedSettingField(Field field, CommonSetting common, DisableSettingI18n disableI18n) { }

    private static final ClassValue<List<AnnotatedSettingField>> ANNOTATED_FIELDS = new ClassValue<>() {
        @Override
        protected List<AnnotatedSettingField> computeValue(Class<?> type) {
            List<AnnotatedSettingField> found = new ArrayList<>();
            Class<?> current = type;
            while (current != null && current != Object.class) {
                for (Field field : current.getDeclaredFields()) {
                    CommonSetting common = field.getAnnotation(CommonSetting.class);
                    DisableSettingI18n disableI18n = field.getAnnotation(DisableSettingI18n.class);
                    if (common == null && disableI18n == null) continue;
                    if (!ConfigValue.class.isAssignableFrom(field.getType())) continue;
                    field.setAccessible(true);
                    found.add(new AnnotatedSettingField(field, common, disableI18n));
                }
                current = current.getSuperclass();
            }
            return List.copyOf(found);
        }
    };

    /** Resolves @CommonSetting and @DisableSettingI18n metadata once per class and attaches it to matching SettingDefs. */
    public static void applyFieldAnnotations(Object owner, Iterable<SettingDef> defs) {
        if (owner == null || defs == null) return;

        List<AnnotatedSettingField> fields = ANNOTATED_FIELDS.get(owner.getClass());
        if (fields.isEmpty()) return;

        Map<ConfigValue<?>, List<SettingDef>> defsByValue = new IdentityHashMap<>();
        for (SettingDef def : defs) {
            if (def != null && def.value() != null) {
                defsByValue.computeIfAbsent(def.value(), ignored -> new ArrayList<>(1)).add(def);
            }
        }
        if (defsByValue.isEmpty()) return;

        for (AnnotatedSettingField entry : fields) {
            try {
                if (entry.field().get(owner) instanceof ConfigValue<?> value) {
                    List<SettingDef> matching = defsByValue.get(value);
                    if (matching == null) continue;
                    for (SettingDef def : matching) {
                        if (entry.common() != null) {
                            def.common(entry.common().value());
                        }
                        if (entry.disableI18n() != null) {
                            def.disableI18n(entry.disableI18n().name(), entry.disableI18n().options());
                        }
                    }
                }
            } catch (IllegalAccessException ignored) {
            }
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

    public TextListSetting.PickerMode pickerMode() {
        return pickerMode;
    }

    public SettingRestrictionSet restrictions() {
        return restrictions;
    }

    public Predicate<String> optionVisibility() {
        return optionVisibility;
    }

    public SettingDef optionVisibility(Predicate<String> predicate) {
        this.optionVisibility = predicate;
        return this;
    }

    public boolean isOptionVisible(String key) {
        if (!(value instanceof OptionGroupValue group)) return false;
        if (!group.isOptionVisible(key)) return false;
        return optionVisibility == null || optionVisibility.test(key);
    }

    public List<String> visibleOptionIds() {
        if (!(value instanceof OptionGroupValue group)) return List.of();
        List<String> out = new ArrayList<>();
        for (String key : group.optionIds()) {
            if (isOptionVisible(key)) {
                out.add(key);
            }
        }
        return List.copyOf(out);
    }

    public MutationResult toggleOption(String ownerName, String key, MutationPolicy policy) {
        if (!(value instanceof OptionGroupValue group)) {
            return MutationResult.invalid(SettingReason.literal("Not an option group"));
        }
        MutationPolicy effective = policy != null ? policy : MutationPolicy.INTERACTIVE;
        if (effective == MutationPolicy.INTERACTIVE) {
            SettingStatus status = evaluateStatus(ownerName);
            if (!status.visible()) {
                return MutationResult.prohibited(SettingReason.literal("Setting is hidden"));
            }
            if (!status.editable()) {
                SettingReason reason = status.primaryEditRefusal();
                return MutationResult.prohibited(reason != null ? reason : SettingReason.literal("Setting is not editable"));
            }
            if (!isOptionVisible(key)) {
                return MutationResult.prohibited(SettingReason.literal("Option is hidden"));
            }
        }
        return group.toggle(key, effective);
    }

    public Object failureKey() {
        return value != null ? value : this;
    }

    public SettingStatus evaluateStatus(String ownerName) {
        return restrictions.evaluate(failureKey(), ownerName, id);
    }

    public MutationResult checkEdit(String ownerName, MutationPolicy policy) {
        return restrictions.checkEdit(failureKey(), ownerName, id, policy);
    }

    public Supplier<Boolean> visibility() {
        if (!restrictions.hasVisibilityRules()) return null;
        return () -> evaluateStatus("settings").visible();
    }

    public Supplier<String> unavailableReason() {
        if (!restrictions.hasEditRestrictions() && !restrictions.hasApplicabilityRules()) return null;
        return () -> {
            SettingStatus status = evaluateStatus("settings");
            if (!status.editable() && status.primaryEditRefusal() != null) {
                return status.primaryEditRefusal().resolve();
            }
            if (!status.applicable() && status.primaryInapplicabilityReason() != null) {
                return status.primaryInapplicabilityReason().resolve();
            }
            return null;
        };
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
        if (supplier != null) {
            restrictions.addVisibility(() -> Boolean.TRUE.equals(supplier.get()));
        }
        return this;
    }

    public SettingDef editProhibitedWhen(Supplier<Boolean> prohibited, SettingReason reason) {
        if (prohibited != null) {
            SettingReason required = java.util.Objects.requireNonNull(reason, "reason");
            restrictions.addEditProhibition(() -> Boolean.TRUE.equals(prohibited.get()), () -> required);
        }
        return this;
    }

    public SettingDef editProhibitedWhen(Supplier<Boolean> prohibited, Supplier<SettingReason> reason) {
        if (prohibited != null) {
            restrictions.addEditProhibition(
                    () -> Boolean.TRUE.equals(prohibited.get()),
                    java.util.Objects.requireNonNull(reason, "reason"));
        }
        return this;
    }

    public SettingDef editableWhen(Supplier<Boolean> editable, SettingReason reasonWhenProhibited) {
        if (editable != null) {
            SettingReason required = java.util.Objects.requireNonNull(reasonWhenProhibited, "reasonWhenProhibited");
            restrictions.addEditProhibition(() -> !Boolean.TRUE.equals(editable.get()), () -> required);
        }
        return this;
    }

    public SettingDef inapplicableWhen(Supplier<Boolean> inapplicable, SettingReason reason) {
        if (inapplicable != null) {
            SettingReason required = java.util.Objects.requireNonNull(reason, "reason");
            restrictions.addInapplicability(() -> Boolean.TRUE.equals(inapplicable.get()), () -> required);
        }
        return this;
    }

    public SettingDef inapplicableWhen(Supplier<Boolean> inapplicable, Supplier<SettingReason> reason) {
        if (inapplicable != null) {
            restrictions.addInapplicability(
                    () -> Boolean.TRUE.equals(inapplicable.get()),
                    java.util.Objects.requireNonNull(reason, "reason"));
        }
        return this;
    }

    public SettingDef applicableWhen(Supplier<Boolean> applicable, SettingReason reasonWhenInapplicable) {
        if (applicable != null) {
            SettingReason required = java.util.Objects.requireNonNull(reasonWhenInapplicable, "reasonWhenInapplicable");
            restrictions.addInapplicability(() -> !Boolean.TRUE.equals(applicable.get()), () -> required);
        }
        return this;
    }

    public SettingDef unavailableWhen(Supplier<Boolean> supplier, String reason) {
        return unavailableWhen(supplier, () -> reason);
    }

    public SettingDef unavailableWhen(Supplier<Boolean> supplier, Supplier<String> reason) {
        if (supplier == null) {
            return this;
        }
        Supplier<SettingReason> resolvedReason = () -> {
            String raw = reason == null ? null : reason.get();
            return (raw == null || raw.isBlank()) ? SettingReason.invalidReasonProvider() : SettingReason.literal(raw);
        };
        restrictions.addEditProhibition(() -> Boolean.TRUE.equals(supplier.get()), resolvedReason);
        restrictions.addInapplicability(() -> Boolean.TRUE.equals(supplier.get()), resolvedReason);
        return this;
    }

    public SettingDef availableWhen(Supplier<Boolean> supplier, String reasonWhenUnavailable) {
        return availableWhen(supplier, () -> reasonWhenUnavailable);
    }

    public SettingDef availableWhen(Supplier<Boolean> supplier, Supplier<String> reasonWhenUnavailable) {
        if (supplier == null) {
            return this;
        }
        return unavailableWhen(() -> !Boolean.TRUE.equals(supplier.get()), reasonWhenUnavailable);
    }

    public SettingDef common(String... keys) {
        if (keys != null) {
            for (String key : keys) {
                addCommonKey(key);
            }
        }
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
