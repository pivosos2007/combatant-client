/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module;

import combatant.client.config.ConfigSerializer;
import combatant.client.config.LegacyConfigMigration;
import combatant.client.config.SettingDef;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.model.MutationResult;
import combatant.client.config.values.OptionGroupValue;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.util.logging.DebugLog;

import java.util.Locale;

/** Loads, saves and migrates persisted module state without owning module lifecycle transitions. */
public final class ModulePersistence {
    private static final String SETTING_SHOW_IN_MODULE_LIST = "show_in_module_list";
    private static final String LEGACY_SETTING_SHOW_IN_ACTIVE_MODULES = "show_in_active_modules";

    private ModulePersistence() { }

    public static void loadAll() {
        loadAll(ModuleManager.getModules().toArray(Module[]::new), true);
    }

    public static void loadStartupSettings() {
        loadStartupSettings(ModuleManager.getModules().toArray(Module[]::new));
    }

    static void loadStartupSettings(Module[] snapshot) {
        loadAll(snapshot, false);
    }

    public static void activateStartupModules() {
        activateStartupModules(ModuleManager.getModules().toArray(Module[]::new));
    }

    static void activateStartupModules(Module[] snapshot) {
        ModuleStateEvents.runSilentConfigApply(() -> activateConfigured(snapshot));
    }

    static void activateConfigured(Module[] modules) {
        for (Module module : modules) {
            if (!ErrorHandler.canRun(module) || !module.configuredEnabled()) continue;
            try {
                MutationResult result = applyConfiguredEnabledState(module);
                if (!module.isEnabled()) {
                    DebugLog.warn("Module startup activation refused: %s (%s)", module.name(), result.reason());
                }
            } catch (RuntimeException e) {
                FailureIsolation.reportModule(module, "startup activation", e);
            }
        }
    }

    private static void loadAll(Module[] snapshot, boolean activate) {
        DebugLog.config("loadAllModuleConfigs: %d modules", snapshot.length);
        for (Module module : snapshot) {
            try {
                DebugLog.config("Loading module config -> %s", module.name());
                if (activate) loadAndApply(module);
                else ConfigSerializer.load(module);
            } catch (RuntimeException e) {
                FailureIsolation.reportModule(module, "config load", e);
            }
        }
    }

    public static void saveAll() {
        for (Module module : ModuleManager.getModules()) {
            save(module);
        }
    }

    public static void loadAndApply(Module module) {
        if (module == null) return;
        try {
            DebugLog.config("Module config load -> %s", module.name());
            ConfigSerializer.load(module);
        } catch (RuntimeException e) {
            FailureIsolation.reportModule(module, "config load", e);
            return;
        }
        if (!ErrorHandler.canRun(module)) return;
        module.applyLoadedActivation(module.configuredEnabled(), module.configuredActivationSource());
    }

    public static void save(Module module) {
        if (module == null) return;
        try {
            ConfigSerializer.requestSave(module);
        } catch (RuntimeException | LinkageError failure) {
            DebugLog.error("Failed to schedule module config save: " + module.name(), failure);
        }
    }

    /**
     * Applies the already loaded configured activation to runtime state without rewriting
     * configured values or scheduling another save.
     */
    public static MutationResult applyConfiguredEnabledState(Module module) {
        if (module == null) return MutationResult.unchanged();
        return module.applyConfiguredEnabledState(module.configuredEnabled(), module.configuredActivationSource());
    }

    /** Applies settings stored in the older map-based configuration representation. */
    public static void applyLegacySettings(Module module, Object json) {
        if (module == null || json == null) return;
        module.getSettingDefs();
        if (json instanceof de.marhali.json5.Json5Object obj) {
            for (var entry : obj.asMap().entrySet()) {
                applyLegacySetting(module, entry.getKey(), entry.getValue());
            }
        } else if (json instanceof java.util.Map<?, ?> map) {
            for (var entry : map.entrySet()) {
                if (entry.getKey() instanceof String key) {
                    applyLegacySetting(module, key, entry.getValue());
                }
            }
        }
        if (module instanceof LegacyConfigMigration migration) {
            migration.migrateLegacyConfig(json);
        }
    }

    private static void applyLegacySetting(Module module, String id, Object data) {
        if (id == null) return;
        if (SETTING_SHOW_IN_MODULE_LIST.equals(id) || LEGACY_SETTING_SHOW_IN_ACTIVE_MODULES.equals(id)) {
            ConfigValue<?> visible = module.getConfigValue(SETTING_SHOW_IN_MODULE_LIST);
            if (visible != null) visible.fromJson(data);
            return;
        }
        if (legacyRowId("bind").equals(id)) {
            module.toggleBind().value().fromJson(data);
            return;
        }
        for (SettingDef def : module.getSettingDefs()) {
            ConfigValue<?> value = def.value();
            if (value == null) continue;
            if (value instanceof OptionGroupValue group) {
                for (OptionGroupValue.OptionSection section : group.sections()) {
                    String rowId = section.key().isEmpty() ? def.id() : def.id() + "_" + section.key();
                    if (legacyRowId(rowId).equals(id)) {
                        value.fromJson(data);
                        return;
                    }
                }
                continue;
            }
            if (legacyRowId(def.id()).equals(id)) {
                value.fromJson(data);
                return;
            }
        }
    }

    private static String legacyRowId(String id) {
        return id == null ? "" : id.toLowerCase(Locale.ROOT).replace(" ", "_");
    }
}
