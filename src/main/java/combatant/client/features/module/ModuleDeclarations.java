/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.config.SettingDef;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.values.ConfigValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Owns module setting declarations, extension ownership and declaration caches. */
final class ModuleDeclarations {
    private final Module module;
    final List<SettingDef> declared = new ArrayList<>();
    final Map<ConfigValue<?>, SettingDef> declaredByValue = new IdentityHashMap<>();
    private final Map<ConfigValue<?>, SettingTextMetadata> textMetadata = new IdentityHashMap<>();
    private final Map<Object, List<SettingDef>> extensionSettingsByOwner = new IdentityHashMap<>();
    private List<SettingDef> settingDefsCache;
    private List<ConfigValue<?>> configValuesCache;
    private long revision;
    private boolean scanned;

    ModuleDeclarations(Module module) {
        this.module = module;
    }

    boolean scanned() {
        return scanned;
    }

    void markScanned() {
        scanned = true;
    }

    void declare(ConfigValue<?> value, SettingDef def) {
        if (value != null && value.owner() == null) value.attachOwner(module.settingOwner());
        declared.add(def);
        declaredByValue.put(value, def);
        invalidate();
    }

    boolean addExtension(Object owner, SettingDef def) {
        if (owner == null || def == null || def.value() == null) return false;
        if (declaredByValue.containsKey(def.value())) return false;
        declare(def.value(), def);
        extensionSettingsByOwner.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(def);
        return true;
    }

    int removeExtension(Object owner) {
        if (owner == null) return 0;
        List<SettingDef> defs = extensionSettingsByOwner.remove(owner);
        if (defs == null || defs.isEmpty()) return 0;
        int removed = 0;
        for (SettingDef def : defs) {
            if (!declared.remove(def)) continue;
            declaredByValue.remove(def.value(), def);
            ConfigValue<?> value = def.value();
            if (value != null) textMetadata.remove(value);
            if (value != null && value.owner() == module.settingOwner()) value.dispose();
            removed++;
        }
        if (removed > 0) invalidate();
        return removed;
    }

    void clearExtensions() {
        extensionSettingsByOwner.clear();
    }

    void invalidate() {
        settingDefsCache = null;
        configValuesCache = null;
        revision++;
    }

    List<SettingDef> definitions() {
        module.ensureDeclarationsScanned();
        if (settingDefsCache == null) settingDefsCache = List.copyOf(declared);
        return settingDefsCache;
    }

    List<ConfigValue<?>> configValues() {
        module.ensureDeclarationsScanned();
        if (configValuesCache != null) return configValuesCache;
        Map<String, ConfigValue<?>> map = new LinkedHashMap<>();
        map.put(module.enabledValue.getName(), module.enabledValue);
        map.put(module.activationSourceValue.getName(), module.activationSourceValue);
        map.put(module.moduleListVisibleValue.getName(), module.moduleListVisibleValue);
        ConfigValue<?> keyBind = module.toggleBind.value();
        if (keyBind != null) map.put(keyBind.getName(), keyBind);
        for (SettingDef def : declared) {
            ConfigValue<?> value = def.value();
            if (value != null && value.owner() == module.settingOwner()) map.put(value.getName(), value);
        }
        configValuesCache = Collections.unmodifiableList(new ArrayList<>(map.values()));
        return configValuesCache;
    }

    void setTextMetadata(ConfigValue<?> value, SettingTextMetadata metadata) {
        if (value == null || metadata == null) return;
        textMetadata.put(value, metadata);
    }

    SettingTextMetadata textMetadata(ConfigValue<?> value) {
        return value == null ? null : textMetadata.get(value);
    }

    long revision() {
        module.ensureDeclarationsScanned();
        return revision;
    }

    int rawDefinitionCount() {
        return declared.size();
    }
}
