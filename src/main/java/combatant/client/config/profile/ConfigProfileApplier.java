/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;


import combatant.client.features.theme.Theme;
import combatant.client.config.ConfigObject;
import combatant.client.config.model.LoadResult;
import combatant.client.config.values.FlagSetValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.addon.AddonManager;
import combatant.client.features.gui.hud.BaseHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementRegistry;
import combatant.client.features.theme.Themes;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.module.ModulePersistence;
import combatant.client.features.module.ModuleStateEvents;
import combatant.client.util.logging.DebugLog;

import java.util.HashMap;
import java.util.Map;

public final class ConfigProfileApplier {
    public ApplyResult apply(ConfigProfileSnapshot snapshot) {
        if (snapshot == null) return new ApplyResult(0, 0, 0);
        ApplyCounter counter = new ApplyCounter();
        if (snapshot.meta().type() == ConfigProfileType.MODULES) {
            ModuleStateEvents.runSilentConfigApply(() -> applyEntries(snapshot, counter));
        } else {
            applyEntries(snapshot, counter);
        }
        return new ApplyResult(counter.appliedOwners, counter.missingOwners, counter.missingValues,
                counter.rejectedValues, counter.preservedIntentValues);
    }

    /**
     * Reports which profile entries can be applied without changing any settings.
     * Theme entries count as recognized because they are imported rather than matched to existing owners.
     */
    public Inspection inspect(ConfigProfileSnapshot snapshot) {
        int knownOwners = 0;
        int unknownOwners = 0;
        int knownValues = 0;
        int unknownValues = 0;
        if (snapshot == null) return new Inspection(0, 0, 0, 0);
        boolean themes = snapshot.meta().type() == ConfigProfileType.THEMES;
        for (ConfigProfileEntry entry : snapshot.entries()) {
            if (themes) {
                knownOwners++;
                knownValues += entry.values().size();
                continue;
            }
            ConfigObject owner = resolveOwner(entry.ownerId());
            if (owner == null) {
                unknownOwners++;
                unknownValues += entry.values().size();
                continue;
            }
            knownOwners++;
            Map<String, ConfigValue<?>> byName = new HashMap<>();
            for (ConfigValue<?> value : owner.getConfigValues()) {
                if (value != null && value.getName() != null && !value.isSensitive()) byName.put(value.getName(), value);
            }
            for (String key : entry.values().keySet()) {
                if (byName.containsKey(key) || legacyGroupKey(byName, key)) knownValues++;
                else unknownValues++;
            }
        }
        return new Inspection(knownOwners, unknownOwners, knownValues, unknownValues);
    }

    private void applyEntries(ConfigProfileSnapshot snapshot, ApplyCounter counter) {
        if (snapshot.meta().type() == ConfigProfileType.THEMES) {
            applyThemeEntries(snapshot, counter);
            return;
        }
        for (ConfigProfileEntry entry : snapshot.entries()) {
            ConfigObject owner = resolveOwner(entry.ownerId());
            if (owner == null) {
                counter.missingOwners++;
                DebugLog.config("Config profile missing owner: %s", entry.ownerId());
                continue;
            }
            int rejectedBefore = counter.rejectedValues;
            applyValues(owner, entry, counter);
            counter.appliedOwners++;
            afterOwnerApplied(owner, counter.rejectedValues == rejectedBefore);
        }
    }

    private void applyThemeEntries(ConfigProfileSnapshot snapshot, ApplyCounter counter) {
        String currentId = null;
        for (ConfigProfileEntry entry : snapshot.entries()) {
            String ownerId = entry.ownerId();
            if (ownerId == null) {
                counter.missingOwners++;
                continue;
            }
            if (ownerId.equals("theme-state:current")) {
                Object current = entry.values().get("current");
                if (current instanceof CharSequence s && !s.toString().isBlank()) {
                    currentId = s.toString();
                }
                counter.appliedOwners++;
                continue;
            }
            if (!ownerId.startsWith("theme:")) {
                counter.missingOwners++;
                continue;
            }
            String id = ownerId.substring("theme:".length());
            try {
                Themes.importProfileValues(id, entry.displayName(), entry.values());
                counter.appliedOwners++;
            } catch (Throwable t) {
                counter.missingValues++;
                DebugLog.error("Failed to apply theme profile entry %s", t, ownerId);
            }
        }
        if (currentId != null) {
            String selectedId = currentId.toLowerCase(java.util.Locale.ROOT);
            if (Theme.themes().stream().anyMatch(theme -> theme.getId().equals(selectedId))) {
                Theme.setTheme(selectedId);
            }
        }
    }

    private void applyValues(ConfigObject owner, ConfigProfileEntry entry, ApplyCounter counter) {
        Map<String, ConfigValue<?>> byName = new HashMap<>();
        for (ConfigValue<?> value : owner.getConfigValues()) {
            if (value != null && value.getName() != null && !value.isSensitive()) byName.put(value.getName(), value);
        }
        for (ConfigValue<?> value : byName.values()) {
            if (value instanceof FlagSetValue<?> group && !entry.values().containsKey(group.getName())) {
                LoadResult migrated = group.loadLegacy(entry.values()::get);
                if (migrated.status() != LoadResult.Status.IGNORED) {
                    if (migrated.status() == LoadResult.Status.INVALID
                            || migrated.status() == LoadResult.Status.FAILED) {
                        counter.rejectedValues++;
                        DebugLog.config("Config profile rejected legacy value %s.%s: %s",
                                entry.ownerId(), group.getName(), migrated.reason());
                    } else if (migrated.status() == LoadResult.Status.PRESERVED_INTENT) {
                        counter.preservedIntentValues++;
                    }
                }
            }
        }
        for (Map.Entry<String, Object> saved : entry.values().entrySet()) {
            ConfigValue<?> value = byName.get(saved.getKey());
            if (value == null) {
                if (legacyGroupKey(byName, saved.getKey())) continue;
                counter.missingValues++;
                continue;
            }
            applyProfileValue(value, saved.getValue(), entry.ownerId(), saved.getKey(), counter);
        }
    }

    private void applyProfileValue(ConfigValue<?> value, Object raw, String ownerId, String key, ApplyCounter counter) {
        try {
            LoadResult result = value.fromJson(raw);
            LoadResult.Status status = result.status();
            if (status == LoadResult.Status.APPLIED || status == LoadResult.Status.UNCHANGED) return;
            if (status == LoadResult.Status.PRESERVED_INTENT) {
                counter.preservedIntentValues++;
                return;
            }
            counter.rejectedValues++;
            if (status == LoadResult.Status.INVALID || status == LoadResult.Status.FAILED) {
                DebugLog.config("Config profile rejected value %s.%s: %s", ownerId, key, result.reason());
            }
        } catch (Throwable t) {
            counter.rejectedValues++;
            DebugLog.error("Failed to apply profile value %s.%s", t, ownerId, key);
        }
    }

    private static boolean legacyGroupKey(Map<String, ConfigValue<?>> values, String key) {
        return values.values().stream().anyMatch(value -> value instanceof FlagSetValue<?> group && group.hasLegacyKey(key));
    }

    private ConfigObject resolveOwner(String ownerId) {
        if (ownerId == null) return null;
        if (ownerId.startsWith("addon:")) {
            ownerId = stripAddonPrefix(ownerId);
            if (ownerId.isEmpty()) return null;
        }
        if (ownerId.startsWith("module:")) return ModuleManager.get(ownerId.substring("module:".length()));
        if (ownerId.startsWith("hud.draggable:")) {
            return DraggableHudElementRegistry.getById(ownerId.substring("hud.draggable:".length()));
        }
        if (ownerId.startsWith("hud.static:")) {
            return StaticHudElementRegistry.getById(ownerId.substring("hud.static:".length()));
        }
        return null;
    }

    private String stripAddonPrefix(String ownerId) {
        String addonId = AddonManager.addonIdFromProfileOwner(ownerId);
        if (addonId == null) return "";
        String prefix = "addon:" + addonId + ":";
        if (!ownerId.startsWith(prefix)) return "";
        return ownerId.substring(prefix.length());
    }

    private void afterOwnerApplied(ConfigObject owner, boolean allowSave) {
        if (owner instanceof Module module) {
            ModulePersistence.applyConfiguredEnabledState(module);
            if (allowSave) ModulePersistence.save(module);
            return;
        }
        if (owner instanceof BaseHudElement hud && allowSave) {
            hud.saveConfig();
        }
    }

    private static final class ApplyCounter {
        int appliedOwners;
        int missingOwners;
        int missingValues;
        int rejectedValues;
        int preservedIntentValues;
    }

    public record ApplyResult(int appliedOwners, int missingOwners, int missingValues,
                              int rejectedValues, int preservedIntentValues) {
        public ApplyResult(int appliedOwners, int missingOwners, int missingValues) {
            this(appliedOwners, missingOwners, missingValues, 0, 0);
        }
    }

    public record Inspection(int knownOwners, int unknownOwners, int knownValues, int unknownValues) {
    }
}
