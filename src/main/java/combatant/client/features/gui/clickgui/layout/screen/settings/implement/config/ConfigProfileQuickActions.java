/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.config;

import combatant.client.config.profile.ConfigProfileMeta;
import combatant.client.config.profile.ConfigProfileService;
import combatant.client.config.profile.ConfigProfileStorage;
import combatant.client.config.profile.ConfigProfileType;
import combatant.client.features.gui.clickgui.util.ClickGuiI18n;
import combatant.client.util.logging.DebugLog;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;

/**
 * Reusable profile save/import/export actions shared by the CONFIGS tab and the compact
 * tools popover in Main Settings. Native dialogs and validation stay in the config layer.
 */
public final class ConfigProfileQuickActions {
    private static final DateTimeFormatter GENERATED_NAME_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss");

    private ConfigProfileQuickActions() { }

    public static ConfigProfileMeta latest(ConfigProfileType type) {
        if (type == null) return null;
        List<ConfigProfileMeta> profiles = ConfigProfileService.INSTANCE.list(type);
        return profiles.isEmpty() ? null : profiles.get(0);
    }

    public static ConfigProfileMeta saveSnapshot(ConfigProfileType type) throws Exception {
        if (type == null) throw new IllegalArgumentException("profile type is null");
        String name = type.folderName() + " " + GENERATED_NAME_TIME.format(LocalDateTime.now());
        return ConfigProfileService.INSTANCE.saveCurrent(type, name).meta();
    }

    /** Exports the newest profile, saving a fresh snapshot first when none exists yet. */
    public static void exportLatest(ConfigProfileType type, Consumer<String> onStatus, Consumer<String> onFailure) {
        if (ConfigFileDialogs.busy()) return;
        ConfigProfileMeta meta = latest(type);
        if (meta == null) {
            try {
                meta = saveSnapshot(type);
            } catch (Exception e) {
                DebugLog.error("Failed to save config profile snapshot", e);
                if (onFailure != null) onFailure.accept(ClickGuiI18n.tr(
                        "clickgui.settings.config.status.save_failed", "Save failed"));
                return;
            }
        }
        ConfigProfileMeta target = meta;
        String suggested = target.getId() + ConfigProfileStorage.EXTENSION;
        ConfigFileDialogs.saveProfile(suggested, dest -> {
            try {
                Path written = ConfigProfileService.INSTANCE.exportProfileFile(target.type(), target.getId(), dest);
                if (onStatus != null) onStatus.accept(ClickGuiI18n.tr(
                        "clickgui.settings.config.status.exported", "Exported: %s", written.getFileName()));
            } catch (Exception e) {
                DebugLog.error("Failed to export profile file", e);
                if (onFailure != null) onFailure.accept(ClickGuiI18n.tr(
                        "clickgui.settings.config.status.export_failed", "Export failed"));
            }
        }, () -> {
            if (onFailure != null) onFailure.accept(ClickGuiI18n.tr(
                    "clickgui.settings.config.status.dialog_failed", "Could not open file dialog"));
        });
    }

    /** Imports a validated .cbcfg file into the profiles catalogue. */
    public static void importFile(Consumer<ConfigProfileMeta> onImported, Consumer<String> onFailure) {
        if (ConfigFileDialogs.busy()) return;
        ConfigFileDialogs.openProfile(path -> {
            try {
                ConfigProfileStorage.ImportResult result = ConfigProfileService.INSTANCE.importProfileFile(path, false);
                if (result.meta() != null) {
                    if (onImported != null) onImported.accept(result.meta());
                } else if (onFailure != null) {
                    onFailure.accept(ClickGuiI18n.tr(
                            "clickgui.settings.config.status.import_failed", "Import failed"));
                }
            } catch (Exception e) {
                DebugLog.error("Failed to import profile file", e);
                if (onFailure != null) onFailure.accept(ClickGuiI18n.tr(
                        "clickgui.settings.config.status.import_failed", "Import failed"));
            }
        }, () -> {
            if (onFailure != null) onFailure.accept(ClickGuiI18n.tr(
                    "clickgui.settings.config.status.dialog_failed", "Could not open file dialog"));
        });
    }

    public static void openProfilesFolder() {
        ConfigFileDialogs.openProfilesFolder();
    }
}
