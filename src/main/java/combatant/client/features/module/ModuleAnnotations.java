/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.config.BindSetting;
import combatant.client.config.CommonSetting;
import combatant.client.config.DisableSettingI18n;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingId;
import combatant.client.config.SettingPicker;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.model.MutationResult;
import combatant.client.config.values.*;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.RuntimeControlModule;
import combatant.client.input.CombatantInput;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Annotation-driven declaration adapter for module metadata and settings. */
public final class ModuleAnnotations {
    private ModuleAnnotations() { }

    public static ModuleMetadata metadata(Class<?> type) {
        ModuleInfo info = type.getAnnotation(ModuleInfo.class);
        if (info == null) {
            throw new IllegalStateException(type.getName() + " must be annotated with @ModuleInfo");
        }
        String rawId = info.id();
        requireIdentifier(rawId, "id");
        String rawDisplayName = info.displayName();
        if (rawDisplayName == null || rawDisplayName.isBlank()) {
            throw new IllegalArgumentException(type.getName() + " must declare a non-blank @ModuleInfo displayName");
        }
        requireRequiredMods(info.requiredMods());
        String name = rawId.toLowerCase(Locale.ROOT);
        List<String> aliases = normalizeAliases(name, info.aliases());
        String subcategoryId = info.subcategoryId() == null ? "" : info.subcategoryId().trim();
        return new ModuleMetadata(name, rawDisplayName, aliases, info.description(), info.category(),
                info.subcategory(), subcategoryId, info.listed(), info.enabledByDefault());
    }

    private static void requireIdentifier(String value, String field) {
        if (value == null || value.isBlank() || value.chars().anyMatch(Character::isWhitespace)
                || !value.equals(value.trim())) {
            throw new IllegalArgumentException("ModuleInfo " + field + " must be non-blank and contain no whitespace: '"
                    + value + "'");
        }
    }

    private static void requireRequiredMods(String[] requiredMods) {
        if (requiredMods == null) return;
        for (String mod : requiredMods) {
            requireIdentifier(mod, "requiredMods entry");
        }
    }

    private static List<String> normalizeAliases(String id, String[] aliases) {
        if (aliases == null || aliases.length == 0) return List.of();
        List<String> out = new ArrayList<>(aliases.length);
        Set<String> seen = new HashSet<>();
        for (String alias : aliases) {
            requireIdentifier(alias, "alias");
            String key = alias.toLowerCase(Locale.ROOT);
            if (key.equals(id)) {
                throw new IllegalArgumentException("ModuleInfo alias must differ from module id '" + id + "': " + alias);
            }
            if (!seen.add(key)) {
                throw new IllegalArgumentException("Duplicate ModuleInfo alias on module '" + id + "': " + alias);
            }
            out.add(alias);
        }
        return List.copyOf(out);
    }

    private record PendingAnnotatedSetting(ConfigValue<?> value, SettingDef def,
                                           ActionBind actionBind, String bindingId,
                                           SettingTextMetadata textMetadata) { }

    public static void scan(Module module) {
        ModuleDeclarations declarations = module.declarations;
        if (declarations.scanned()) return;
        List<Class<?>> hierarchy = new ArrayList<>();
        for (Class<?> c = module.getClass(); c != null && c != Module.class && c != Object.class; c = c.getSuperclass()) {
            hierarchy.add(c);
        }
        Collections.reverse(hierarchy);

        Set<String> seenSettingIds = new LinkedHashSet<>();
        for (SettingDef existing : declarations.declared) {
            seenSettingIds.add(existing.id());
        }
        Set<String> seenPersistedKeys = new LinkedHashSet<>();
        seenPersistedKeys.add(module.enabledValue.getName());
        seenPersistedKeys.add(module.activationSourceValue.getName());
        seenPersistedKeys.add("show_in_module_list");
        seenPersistedKeys.add(module.toggleBind.value().getName());
        for (SettingDef existing : declarations.declared) {
            if (existing.value() != null && existing.value().getName() != null) {
                seenPersistedKeys.add(existing.value().getName());
            }
        }
        Set<String> seenActionIds = new LinkedHashSet<>();
        seenActionIds.add(module.toggleBind.bindingId());
        for (ActionBind existing : module.actionBinds) {
            if (existing != null) seenActionIds.add(existing.bindingId());
        }

        List<PendingAnnotatedSetting> pending = validateFields(module, hierarchy,
                seenSettingIds, seenPersistedKeys, seenActionIds);
        attachActions(module, pending);

        boolean anyDeclared = !pending.isEmpty();
        for (PendingAnnotatedSetting p : pending) {
            if (p.value() != null && p.value().owner() == null) p.value().attachOwner(module.settingOwner());
            declarations.declared.add(p.def());
            declarations.declaredByValue.put(p.value(), p.def());
            if (p.textMetadata() != null) declarations.setTextMetadata(p.value(), p.textMetadata());
            if (p.actionBind() != null) {
                module.actionBinds.add(p.actionBind());
                if (!module.ownedActionBinds.contains(p.actionBind())) module.ownedActionBinds.add(p.actionBind());
            }
        }
        if (anyDeclared) declarations.invalidate();
        declarations.markScanned();
    }

    private static List<PendingAnnotatedSetting> validateFields(Module module, List<Class<?>> hierarchy,
                                                                Set<String> seenSettingIds,
                                                                Set<String> seenPersistedKeys,
                                                                Set<String> seenActionIds) {
        List<PendingAnnotatedSetting> pending = new ArrayList<>();
        for (Class<?> c : hierarchy) {
            for (Field field : c.getDeclaredFields()) {
                if (field.isSynthetic() || Modifier.isStatic(field.getModifiers())) continue;
                SettingId settingId = field.getAnnotation(SettingId.class);
                BindSetting bind = field.getAnnotation(BindSetting.class);
                if (settingId == null && bind == null) continue;
                boolean supportedType = ConfigValue.class.isAssignableFrom(field.getType())
                        || ActionBind.class.isAssignableFrom(field.getType());
                if (!supportedType) {
                    throw new IllegalStateException("@" + (settingId != null ? "SettingId" : "BindSetting")
                            + " field must be a ConfigValue or ActionBind: " + field);
                }
                field.setAccessible(true);
                Object raw;
                try {
                    raw = field.get(module);
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException("Cannot read annotated setting field: " + field, e);
                }
                if (raw == null) {
                    throw new IllegalStateException("Annotated setting field is null: " + field);
                }
                ActionBind actionBind = null;
                String bindingId = null;
                ConfigValue<?> value;
                if (raw instanceof ActionBind ab) {
                    if (bind == null) {
                        throw new IllegalStateException("@BindSetting required for ActionBind field: " + field);
                    }
                    actionBind = ab;
                    value = ab.value();
                    bindingId = module.name() + ":" + value.getName();
                } else {
                    value = (ConfigValue<?>) raw;
                }
                if (module.declarations.declaredByValue.containsKey(value)) continue;
                String configName = value.getName();
                if (configName == null || configName.isBlank()) {
                    throw new IllegalStateException("Annotated setting has blank config name: " + field);
                }
                if (!seenPersistedKeys.add(configName)) {
                    throw new IllegalStateException("Duplicate persisted key '" + configName + "' from field: " + field);
                }
                String id = settingId != null && !settingId.value().isBlank()
                        ? settingId.value() : module.settingIdFromConfigName(configName);
                if (id == null || id.isBlank()) {
                    throw new IllegalStateException("Annotated setting has blank setting id: " + field);
                }
                if (!seenSettingIds.add(id)) {
                    throw new IllegalStateException("Duplicate setting id '" + id + "' from field: " + field);
                }
                if (actionBind != null && !seenActionIds.add(bindingId)) {
                    throw new IllegalStateException("Duplicate action identity '" + bindingId + "' from field: " + field);
                }
                SettingDef def;
                if (bind != null) {
                    if (!(value instanceof KeyBindValue keyBind)) {
                        throw new IllegalStateException("@BindSetting field must be a KeyBindValue: " + field);
                    }
                    def = actionBind != null
                            ? SettingDef.bind(id, actionBind)
                            : SettingDef.bind(id, keyBind, bind.mode());
                } else {
                    SettingPicker picker = field.getAnnotation(SettingPicker.class);
                    if (picker != null && !(value instanceof SetValue)
                            && !(value instanceof ItemIdSetValue) && !(value instanceof ColorListValue)) {
                        throw new IllegalStateException("@SettingPicker requires a list-valued field: " + field);
                    }
                    def = SettingDef.infer(id, value, picker == null ? null : picker.value());
                    if (def == null) {
                        throw new IllegalStateException("No SettingDef kind inferred for field: "
                                + field + " (" + value.getClass().getName() + ")");
                    }
                }
                CommonSetting commonSetting = field.getAnnotation(CommonSetting.class);
                DisableSettingI18n disabledI18n = field.getAnnotation(DisableSettingI18n.class);
                SettingTextMetadata metadata = null;
                if (commonSetting != null || disabledI18n != null) {
                    boolean nameEnabled = disabledI18n == null || !disabledI18n.name();
                    boolean optionsEnabled = disabledI18n == null || !disabledI18n.options();
                    metadata = SettingTextMetadata.of(
                            commonSetting == null ? List.of() : Arrays.asList(commonSetting.value()),
                            nameEnabled, optionsEnabled);
                }
                pending.add(new PendingAnnotatedSetting(value, def, actionBind, bindingId, metadata));
            }
        }
        return pending;
    }

    private static void attachActions(Module module, List<PendingAnnotatedSetting> pending) {
        List<ActionBind> attachedInBatch = new ArrayList<>();
        try {
            for (PendingAnnotatedSetting p : pending) {
                if (p.actionBind() == null) continue;
                if (!p.actionBind().hasExecutionGate()) {
                    p.actionBind().withExecutionGate(module::isEnabled);
                }
                if (p.actionBind().executionPolicy() == ActionBind.ExecutionPolicy.UNGATED) {
                    p.actionBind().withExecutionPolicy(module instanceof RuntimeControlModule
                            ? ActionBind.ExecutionPolicy.RUNTIME_CONTROL
                            : ActionBind.ExecutionPolicy.NORMAL);
                }
                MutationResult res = p.actionBind().attach(CombatantInput.bindings(), p.bindingId());
                if (res.isRejected()) {
                    throw new IllegalStateException("Failed to attach ActionBind '" + p.bindingId() + "': " + res.reason());
                }
                if (res.isApplied()) attachedInBatch.add(p.actionBind());
            }
        } catch (RuntimeException ex) {
            for (ActionBind ab : attachedInBatch) ab.detach();
            throw ex;
        }
    }
}
