/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.subsystem;

import combatant.client.config.ConfigSingleton;
import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ModeValue;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.logging.DebugMode;

import java.util.List;

/**
 * Persisted system settings exposed through the main configuration.
 * Discord publishes game activity by default. Server and profile disclosure
 * each require a separate opt-in. Stored values override these defaults.
 * Disabling publication hides the detail controls without resetting their values.
 * The client tick samples the settings independently of disk persistence.
 */
@ConfigSubsystem(value = "runtime", legacyNames = "mainconfig", settingOwner = "main_config")
@ConfigSingleton
public final class RuntimeConfig extends SubsystemConfig {
    public static final RuntimeConfig INSTANCE = new RuntimeConfig();

    private final ModeValue debug = mode(
            "debug", "off", "off", "error_only", "error_and_warnings", "info", "config", "render_thread", "serverdebug", "all"
    );
    private final BooleanValue forcePvp = bool("forcePvp", false);
    private final BooleanValue disableNarrator = bool("disableNarrator", true);
    private final BooleanValue discordPresence = bool("discordPresence", true);
    private final BooleanValue discordShowServer = bool("discordShowServer", false);
    private final BooleanValue discordShowName = bool("discordShowName", false);

    private RuntimeConfig() {
        loadConfig();
    }

    public static RuntimeConfig get() {
        return INSTANCE;
    }

    public DebugMode getDebugMode() {
        try {
            return DebugMode.valueOf(debug.get().toUpperCase());
        } catch (IllegalArgumentException e) {
            return DebugMode.OFF;
        }
    }

    public void setDebugMode(DebugMode mode) {
        if (mode == null) mode = DebugMode.OFF;
        debug.set(mode.name().toLowerCase());
        saveConfig();
    }

    public boolean isForcePvp() {
        return forcePvp.get();
    }

    public boolean isNarratorDisabled() {
        return disableNarrator.get();
    }

    public boolean discordEnabled() { return discordPresence.get(); }
    public boolean discordShowServer() { return discordShowServer.get(); }
    public boolean discordShowName() { return discordShowName.get(); }

    /**
     * Builds the system controls with live visibility predicates for Discord details.
     *
     * @return definitions backed by this subsystem's persistent values
     */
    @Override
    public List<SettingDef> getSettingDefs() {
        return settings(
                SettingDef.mode(debug),
                SettingDef.bool(forcePvp),
                SettingDef.bool(disableNarrator),
                SettingDef.bool(discordPresence),
                SettingDef.bool(discordShowServer).visibleWhen(discordPresence::get),
                SettingDef.bool(discordShowName).visibleWhen(discordPresence::get)
        );
    }

    @Override
    protected void afterLoad() {
        applyDebugMode();
    }

    @Override
    protected void beforeSave() {
        applyDebugMode();
    }

    private void applyDebugMode() {
        DebugLog.setMode(getDebugMode());
    }
}
