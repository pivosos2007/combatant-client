/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.subsystem;

import combatant.client.config.ConfigSingleton;
import combatant.client.config.CommonSetting;
import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.util.player.inventory.InventorySwap;
import combatant.client.util.player.inventory.InventorySwapPolicy;
import combatant.client.util.player.inventory.InventorySearchScope;
import combatant.client.util.player.inventory.InventorySwapVisibility;

import java.util.List;

@ConfigSubsystem(value = "inventory", legacyNames = "mainconfig", settingOwner = "main_config")
@ConfigSingleton
public final class InventoryConfig extends SubsystemConfig {
    public static final InventoryConfig INSTANCE = new InventoryConfig();

    @CommonSetting("inventory.swap_policy")
    private final EnumValue<InventorySwapPolicy> inventorySwapPolicy = enumValue("inventorySwapPolicy", InventorySwapPolicy.NONE, InventorySwapPolicy.class);
    @CommonSetting("inventory.search_scope")
    private final EnumValue<InventorySearchScope> inventorySwapScope = enumValue("inventorySwapScope", InventorySearchScope.FULL, InventorySearchScope.class);
    @CommonSetting("inventory.swap_visibility")
    private final EnumValue<InventorySwapVisibility> inventorySwapVisibility = enumValue("inventorySwapVisibility", InventorySwapVisibility.SILENT, InventorySwapVisibility.class);
    @CommonSetting("inventory.restore_item")
    private final BooleanValue inventorySwapRestore = bool("inventorySwapRestore", true);
    @CommonSetting("inventory.prefer_hotbar")
    private final BooleanValue inventorySwapPreferHotbar = bool("inventorySwapPreferHotbar", true);
    @CommonSetting("inventory.legit_wait_ticks")
    private final NumberValue<Integer> inventorySwapLegitWaitTicks = number("inventorySwapLegitWaitTicks", 2, 0, 20);
    @CommonSetting("inventory.strict_inventory_wait_ticks")
    private final NumberValue<Integer> inventorySwapStrictInventoryWaitTicks = number("inventorySwapStrictInventoryWaitTicks", 1, 0, 20);
    @CommonSetting("inventory.strict_movement_lock_ticks")
    private final NumberValue<Integer> inventorySwapStrictMovementLockTicks = number("inventorySwapStrictMovementLockTicks", 2, 0, 20);
    @CommonSetting("inventory.queued_min_ticks")
    private final NumberValue<Integer> inventorySwapQueueMinTicks = number("inventorySwapQueueMinTicks", 1, 0, 20);
    @CommonSetting("inventory.queued_max_ticks")
    private final NumberValue<Integer> inventorySwapQueueMaxTicks = number("inventorySwapQueueMaxTicks", 4, 0, 20);
    @CommonSetting("inventory.multitask")
    private final BooleanValue multitask = bool("multitask", false);

    private InventoryConfig() {
        loadConfig();
    }

    public static InventoryConfig get() {
        return INSTANCE;
    }

    public InventorySwapPolicy getInventorySwapPolicy() {
        return inventorySwapPolicy.get();
    }

    public void setInventorySwapPolicy(InventorySwapPolicy value) {
        inventorySwapPolicy.set(value != null ? value : InventorySwapPolicy.NONE);
        saveConfig();
    }

    public EnumValue<InventorySwapPolicy> inventorySwapPolicyValue() {
        return inventorySwapPolicy;
    }

    public InventorySearchScope getInventorySwapScope() {
        return inventorySwapScope.get();
    }

    public void setInventorySwapScope(InventorySearchScope value) {
        inventorySwapScope.set(value != null ? value : InventorySearchScope.FULL);
        saveConfig();
    }

    public EnumValue<InventorySearchScope> inventorySwapScopeValue() {
        return inventorySwapScope;
    }

    public InventorySwapVisibility getInventorySwapVisibility() {
        return inventorySwapVisibility.get();
    }

    public void setInventorySwapVisibility(InventorySwapVisibility value) {
        inventorySwapVisibility.set(value != null ? value : InventorySwapVisibility.SILENT);
        saveConfig();
    }

    public EnumValue<InventorySwapVisibility> inventorySwapVisibilityValue() {
        return inventorySwapVisibility;
    }

    public boolean isInventorySwapRestore() {
        return inventorySwapRestore.get();
    }

    public void setInventorySwapRestore(boolean value) {
        inventorySwapRestore.set(value);
        saveConfig();
    }

    public BooleanValue inventorySwapRestoreValue() {
        return inventorySwapRestore;
    }

    public boolean isInventorySwapPreferHotbar() {
        return inventorySwapPreferHotbar.get();
    }

    public void setInventorySwapPreferHotbar(boolean value) {
        inventorySwapPreferHotbar.set(value);
        saveConfig();
    }

    public BooleanValue inventorySwapPreferHotbarValue() {
        return inventorySwapPreferHotbar;
    }

    public int getInventorySwapLegitWaitTicks() {
        return inventorySwapLegitWaitTicks.get();
    }

    public void setInventorySwapLegitWaitTicks(int value) {
        inventorySwapLegitWaitTicks.fromJson(value);
        saveConfig();
    }

    public NumberValue<Integer> inventorySwapLegitWaitTicksValue() {
        return inventorySwapLegitWaitTicks;
    }

    public int getInventorySwapStrictInventoryWaitTicks() {
        return inventorySwapStrictInventoryWaitTicks.get();
    }

    public void setInventorySwapStrictInventoryWaitTicks(int value) {
        inventorySwapStrictInventoryWaitTicks.fromJson(value);
        saveConfig();
    }

    public NumberValue<Integer> inventorySwapStrictInventoryWaitTicksValue() {
        return inventorySwapStrictInventoryWaitTicks;
    }

    public int getInventorySwapStrictMovementLockTicks() {
        return inventorySwapStrictMovementLockTicks.get();
    }

    public void setInventorySwapStrictMovementLockTicks(int value) {
        inventorySwapStrictMovementLockTicks.fromJson(value);
        saveConfig();
    }

    public NumberValue<Integer> inventorySwapStrictMovementLockTicksValue() {
        return inventorySwapStrictMovementLockTicks;
    }

    public boolean isMultitask() {
        return multitask.get();
    }

    public void setMultitask(boolean enabled) {
        multitask.set(enabled);
        saveConfig();
    }

    public BooleanValue multitaskValue() {
        return multitask;
    }

    @Override
    public List<SettingDef> getSettingDefs() {
        return settings(
                SettingDef.bool(multitask),
                SettingDef.mode(inventorySwapPolicy),
                SettingDef.mode(inventorySwapScope),
                SettingDef.mode(inventorySwapVisibility),
                SettingDef.bool(inventorySwapRestore),
                SettingDef.bool(inventorySwapPreferHotbar),
                SettingDef.number(inventorySwapLegitWaitTicks),
                SettingDef.number(inventorySwapStrictInventoryWaitTicks),
                SettingDef.number(inventorySwapStrictMovementLockTicks),
                SettingDef.number(inventorySwapQueueMinTicks),
                SettingDef.number(inventorySwapQueueMaxTicks)
        );
    }

    @Override
    protected void afterLoad() {
        applyInventorySwapSettings();
    }

    @Override
    protected void beforeSave() {
        applyInventorySwapSettings();
    }

    public void applyInventorySwapSettings() {
        InventorySwap swap = InventorySwap.INSTANCE;
        swap.setDefaultPolicy(inventorySwapPolicy.get());
        swap.setDefaultScope(inventorySwapScope.get());
        swap.setDefaultVisibility(inventorySwapVisibility.get());
        swap.setRestoreByDefault(inventorySwapRestore.get());
        swap.setPreferHotbar(inventorySwapPreferHotbar.get());
        swap.setLegitWaitTicks(inventorySwapLegitWaitTicks.get());
        swap.setStrictInventoryWaitTicks(inventorySwapStrictInventoryWaitTicks.get());
        swap.setStrictMovementLockTicks(inventorySwapStrictMovementLockTicks.get());
        swap.setQueuedDelayRange(inventorySwapQueueMinTicks.get(), inventorySwapQueueMaxTicks.get());
    }
}
