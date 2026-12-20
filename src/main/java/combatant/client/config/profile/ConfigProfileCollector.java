/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;


import combatant.client.features.theme.Theme;
import net.minecraft.client.Minecraft;
import combatant.client.config.ConfigObject;
import combatant.client.config.values.ConfigValue;
import combatant.client.addon.AddonManager;
import combatant.client.features.gui.hud.AbstractHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.nondraggable.StaticHudElementRegistry;
import combatant.client.features.theme.Themes;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleManager;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.logging.DebugLog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Captures live module, HUD or theme configuration into profile data without saving
 * or applying it. Collection traverses the current registries and reads their values
 * directly; it does not coordinate a transaction across owners or deep-copy arbitrary
 * serialized setting values.
 */
public final class ConfigProfileCollector {
    /**
     * Captures a new profile with an ID derived from its display name, the current
     * wall-clock time for both timestamps and the current binary format version.
     * @param type the category to collect; null selects modules
     * @param name the display name; null or blank selects the category default
     * @return the captured snapshot, not yet persisted
     */
    public ConfigProfileSnapshot collect(ConfigProfileType type, String name) {
        long now = System.currentTimeMillis();
        String safeName = (name == null || name.isBlank()) ? defaultName(type) : name.trim();
        String id = ConfigProfileStorage.sanitizeFileName(safeName);
        ConfigProfileMeta meta = new ConfigProfileMeta(
                id,
                safeName,
                type,
                currentAuthorName(),
                now,
                now,
                ConfigProfileBinaryCodec.VERSION
        );
        return new ConfigProfileSnapshot(meta, collectEntries(type));
    }

    /**
     * Captures current entries of the category specified by existing metadata.
     * The supplied metadata, including its timestamps, is retained unchanged.
     * @param meta the profile metadata
     * @return a snapshot containing the supplied metadata and newly collected entries
     * @throws IllegalArgumentException if {@code meta} is null
     */
    public ConfigProfileSnapshot collectWithMeta(ConfigProfileMeta meta) {
        if (meta == null) throw new IllegalArgumentException("profile meta is null");
        return new ConfigProfileSnapshot(meta, collectEntries(meta.type()));
    }

    /**
     * Captures entries from the selected category. HUD entries contain draggable
     * elements followed by static elements. Theme entries start with the active
     * theme ID and then contain custom themes. Module entries follow the module registry.
     * @param type the category to collect; null selects modules
     * @return a new mutable list in collection order
     */
    public List<ConfigProfileEntry> collectEntries(ConfigProfileType type) {
        List<ConfigProfileEntry> entries = new ArrayList<>();
        if (type == ConfigProfileType.HUD) {
            for (DraggableHudElement widget : DraggableHudElementRegistry.getWidgets()) {
                String ownerId = AddonManager.draggableHudProfileOwnerId(widget.getId());
                entries.add(entry(ownerId, AddonManager.profileDisplayName(ownerId, widget.getTitle()), widget));
            }
            for (AbstractHudElement element : StaticHudElementRegistry.getAll()) {
                String ownerId = AddonManager.staticHudProfileOwnerId(element.getId());
                entries.add(entry(ownerId, AddonManager.profileDisplayName(ownerId, element.getTitle()), element));
            }
        } else if (type == ConfigProfileType.THEMES) {
            Map<String, Object> state = new LinkedHashMap<>();
            state.put("current", Theme.currentId());
            entries.add(new ConfigProfileEntry("theme-state:current", "Current Theme", state));
            for (Themes.ThemeEntry theme : Theme.customThemes()) {
                entries.add(new ConfigProfileEntry("theme:" + theme.getId(), theme.name(), Themes.toProfileValues(theme)));
            }
        } else {
            for (Module module : ModuleManager.getModules()) {
                String ownerId = AddonManager.moduleProfileOwnerId(module.name());
                entries.add(entry(ownerId, AddonManager.profileDisplayName(ownerId, module.getDisplayName()), module));
            }
        }
        return entries;
    }

    /**
     * Captures the module's named, non-sensitive settings using its addon-aware profile identity.
     * @param module the module to capture
     * @return the module's profile entry
     * @throws IllegalArgumentException if {@code module} is null
     */
    public ConfigProfileEntry collectModule(Module module) {
        if (module == null) throw new IllegalArgumentException("module is null");
        String ownerId = AddonManager.moduleProfileOwnerId(module.name());
        return entry(ownerId, AddonManager.profileDisplayName(ownerId, module.getDisplayName()), module);
    }

    /** Returns the current client username, or {@code Unknown} if it cannot be obtained. */
    public String authorName() {
        return currentAuthorName();
    }

    /**
     * Serializes named, non-sensitive values from an owner. Null values in the
     * settings list and settings with null names are skipped; repeated names replace
     * earlier entries. A null owner produces an empty map. Serialized objects are not
     * recursively copied here, and serialization failures are not suppressed.
     */
    private ConfigProfileEntry entry(String ownerId, String displayName, ConfigObject owner) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (owner != null) {
            for (ConfigValue<?> value : owner.getConfigValues()) {
                if (value != null && value.getName() != null && !value.isSensitive()) {
                    values.put(value.getName(), value.toJson());
                }
            }
        }
        return new ConfigProfileEntry(ownerId, displayName, values);
    }

    /** Returns a nonblank session username, falling back to {@code Unknown} even if lookup throws. */
    private String currentAuthorName() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getUser() != null) {
                String username = mc.getUser().getName();
                if (username != null && !username.isBlank()) return username;
            }
        } catch (RuntimeException failure) {
            FailureBoundary.requireRecoverable(failure);
            DebugLog.error("Could not resolve current session author name", failure);
        }
        return "Unknown";
    }

    /** Returns the default display name for the category; null uses the module default. */
    private String defaultName(ConfigProfileType type) {
        return type == ConfigProfileType.HUD ? "Hud Config" : type == ConfigProfileType.THEMES ? "Themes Config" : "Modules Config";
    }
}
