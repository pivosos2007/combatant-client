/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.subsystem.AppleSkinConfig;
import combatant.client.config.subsystem.GearDiffSettings;
import combatant.client.config.subsystem.InventoryConfig;
import combatant.client.config.subsystem.RuntimeConfig;
import combatant.client.config.subsystem.SecurityConfig;
import combatant.client.config.subsystem.VisualConfig;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.util.logging.DebugMode;
import combatant.client.util.player.inventory.InventorySwapPolicy;
import combatant.client.util.player.inventory.InventorySearchScope;
import combatant.client.util.player.inventory.InventorySwapVisibility;

import java.util.List;
import java.util.Set;

/** Aggregate view over independently persisted subsystem configs. */
public final class MainConfig implements ConfigAggregate, ConfigNameProvider, SettingOwner {
    public static final MainConfig INSTANCE = new MainConfig();

    private final VisualConfig visual = VisualConfig.get();
    private final SecurityConfig security = SecurityConfig.get();
    private final InventoryConfig inventory = InventoryConfig.get();
    private final RuntimeConfig runtime = RuntimeConfig.get();
    private final AppleSkinConfig appleSkin = AppleSkinConfig.get();
    private final GearDiffSettings gearDiff = GearDiffSettings.get();
    private final List<? extends ConfigObject> children = List.of(visual, security, inventory, runtime, appleSkin, gearDiff);

    private MainConfig() {
    }

    public static MainConfig get() {
        return INSTANCE;
    }

    @Override
    public String getConfigName() {
        return "mainconfig";
    }

    @Override
    public String name() {
        return "main_config";
    }

    @Override
    public List<? extends ConfigObject> configChildren() {
        return children;
    }

    @Override
    public void saveConfig() {
        inventory.applyInventorySwapSettings();
        ConfigSerializer.requestSave(this);
    }

    public DebugMode getDebugMode() {
        return runtime.getDebugMode();
    }

    public void setDebugMode(DebugMode mode) {
        runtime.setDebugMode(mode);
    }

    public boolean isForcePvp() {
        return runtime.isForcePvp();
    }

    public boolean isCombatantMainMenuEnabled() {
        return visual.isCombatantMainMenuEnabled();
    }

    public boolean isMenuClockShowSeconds() {
        return visual.isMenuClockShowSeconds();
    }

    public int getMsaa3dSamples() {
        return visual.getMsaa3dSamples();
    }

    public int getConfiguredMsaa3dSamples() {
        return visual.getConfiguredMsaa3dSamples();
    }

    public String getAntialiasing3dMode() {
        return visual.getAntialiasing3dMode();
    }

    public boolean isTaaRuntimeActive() {
        return visual.isTaaRuntimeActive();
    }

    public boolean isTaaFxaaEnabled() {
        return visual.isTaaFxaaEnabled();
    }

    public boolean isTaaSharpenEnabled() {
        return visual.isTaaSharpenEnabled();
    }

    public float getTaaSharpeningIntensity() {
        return visual.getTaaSharpeningIntensity();
    }

    public boolean isClickGuiModulesHintsEnabled() {
        return visual.isClickGuiModulesHintsEnabled();
    }

    public boolean isClickGuiHintsEnabled() {
        return visual.isClickGuiHintsEnabled();
    }

    public void setClickGuiModulesHintsEnabled(boolean enabled) {
        visual.setClickGuiModulesHintsEnabled(enabled);
    }

    public void setClickGuiHintsEnabled(boolean enabled) {
        visual.setClickGuiHintsEnabled(enabled);
    }

    public boolean isClickGuiHudEditorHintsEnabled() {
        return visual.isClickGuiHudEditorHintsEnabled();
    }

    public boolean isModernSodiumGuiEnabled() {
        return visual.isModernSodiumGuiEnabled();
    }

    public void setClickGuiHudEditorHintsEnabled(boolean enabled) {
        visual.setClickGuiHudEditorHintsEnabled(enabled);
    }

    public InventorySwapPolicy getInventorySwapPolicy() {
        return inventory.getInventorySwapPolicy();
    }

    public void setInventorySwapPolicy(InventorySwapPolicy value) {
        inventory.setInventorySwapPolicy(value);
    }

    public EnumValue<InventorySwapPolicy> inventorySwapPolicyValue() {
        return inventory.inventorySwapPolicyValue();
    }

    public InventorySearchScope getInventorySwapScope() {
        return inventory.getInventorySwapScope();
    }

    public void setInventorySwapScope(InventorySearchScope value) {
        inventory.setInventorySwapScope(value);
    }

    public EnumValue<InventorySearchScope> inventorySwapScopeValue() {
        return inventory.inventorySwapScopeValue();
    }

    public InventorySwapVisibility getInventorySwapVisibility() {
        return inventory.getInventorySwapVisibility();
    }

    public void setInventorySwapVisibility(InventorySwapVisibility value) {
        inventory.setInventorySwapVisibility(value);
    }

    public EnumValue<InventorySwapVisibility> inventorySwapVisibilityValue() {
        return inventory.inventorySwapVisibilityValue();
    }

    public boolean isInventorySwapRestore() {
        return inventory.isInventorySwapRestore();
    }

    public void setInventorySwapRestore(boolean value) {
        inventory.setInventorySwapRestore(value);
    }

    public BooleanValue inventorySwapRestoreValue() {
        return inventory.inventorySwapRestoreValue();
    }

    public boolean isInventorySwapPreferHotbar() {
        return inventory.isInventorySwapPreferHotbar();
    }

    public void setInventorySwapPreferHotbar(boolean value) {
        inventory.setInventorySwapPreferHotbar(value);
    }

    public BooleanValue inventorySwapPreferHotbarValue() {
        return inventory.inventorySwapPreferHotbarValue();
    }

    public int getInventorySwapLegitWaitTicks() {
        return inventory.getInventorySwapLegitWaitTicks();
    }

    public void setInventorySwapLegitWaitTicks(int value) {
        inventory.setInventorySwapLegitWaitTicks(value);
    }

    public NumberValue<Integer> inventorySwapLegitWaitTicksValue() {
        return inventory.inventorySwapLegitWaitTicksValue();
    }

    public int getInventorySwapStrictInventoryWaitTicks() {
        return inventory.getInventorySwapStrictInventoryWaitTicks();
    }

    public void setInventorySwapStrictInventoryWaitTicks(int value) {
        inventory.setInventorySwapStrictInventoryWaitTicks(value);
    }

    public NumberValue<Integer> inventorySwapStrictInventoryWaitTicksValue() {
        return inventory.inventorySwapStrictInventoryWaitTicksValue();
    }

    public int getInventorySwapStrictMovementLockTicks() {
        return inventory.getInventorySwapStrictMovementLockTicks();
    }

    public void setInventorySwapStrictMovementLockTicks(int value) {
        inventory.setInventorySwapStrictMovementLockTicks(value);
    }

    public NumberValue<Integer> inventorySwapStrictMovementLockTicksValue() {
        return inventory.inventorySwapStrictMovementLockTicksValue();
    }

    public boolean isMultitask() {
        return inventory.isMultitask();
    }

    public void setMultitask(boolean enabled) {
        inventory.setMultitask(enabled);
    }

    public BooleanValue multitaskValue() {
        return inventory.multitaskValue();
    }

    public List<SettingDef> getImageSettingDefs() {
        return visual.getSettingDefs();
    }

    public List<SettingDef> getMiscellaneousSettingDefs() {
        return runtime.getSettingDefs();
    }

    /**
     * Returns the configured publication preference. Runtime gating and local
     * Discord availability determine whether an activity reaches the user's profile.
     *
     * @return whether the client should request Rich Presence on eligible ticks
     */
    public boolean discordEnabled() { return runtime.discordEnabled(); }
    /**
     * Returns the saved session disclosure permission, retained while publication is disabled.
     *
     * @return whether to show the local world name or an eligible server address with its explicit port
     */
    public boolean discordShowServer() { return runtime.discordShowServer(); }
    /**
     * Returns the saved permission to disclose the local game profile name.
     *
     * @return whether an available and accepted nickname may appear in the activity
     */
    public boolean discordShowName() { return runtime.discordShowName(); }

    public List<SettingDef> getSecuritySettingDefs() {
        return security.getSettingDefs();
    }

    public List<SettingDef> getUtilitySettingDefs() {
        return inventory.getSettingDefs();
    }

    public boolean isNarratorDisabled() {
        return runtime.isNarratorDisabled();
    }

    public boolean isBackdoorProtectionEnabled() {
        return security.isBackdoorProtectionEnabled();
    }

    public boolean isBackdoorTranslationFilterEnabled() {
        return security.isBackdoorTranslationFilterEnabled();
    }

    public boolean isBackdoorKeybindFilterEnabled() {
        return security.isBackdoorKeybindFilterEnabled();
    }

    public boolean isBackdoorLocalHttpGuardEnabled() {
        return security.isBackdoorLocalHttpGuardEnabled();
    }

    public boolean isBackdoorPackCacheIsolationEnabled() {
        return security.isBackdoorPackCacheIsolationEnabled();
    }

    public boolean isBackdoorAllowLocalHttpWhenServerLocal() {
        return security.isBackdoorAllowLocalHttpWhenServerLocal();
    }

    public Set<String> getBackdoorAllowedTranslationPacks() {
        return security.getBackdoorAllowedTranslationPacks();
    }

    public Set<String> getBackdoorAllowedKeybinds() {
        return security.getBackdoorAllowedKeybinds();
    }
}
