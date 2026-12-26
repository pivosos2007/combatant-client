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
    /** Window/movement gated baseline; safer than the ungated fast path while still applying no inter-action delay. */
    private static final InventorySwapPolicy DEFAULT_POLICY = InventorySwapPolicy.VULCAN;
    public static final InventoryConfig INSTANCE = new InventoryConfig();

    @CommonSetting("inventory.swap_policy")
    private final EnumValue<InventorySwapPolicy> inventorySwapPolicy =
            enumValue("inventorySwapPolicy", DEFAULT_POLICY, InventorySwapPolicy.class);
    @CommonSetting("inventory.search_scope")
    private final EnumValue<InventorySearchScope> inventorySwapScope =
            enumValue("inventorySwapScope", InventorySearchScope.FULL, InventorySearchScope.class);
    @CommonSetting("inventory.swap_visibility")
    private final EnumValue<InventorySwapVisibility> inventorySwapVisibility =
            enumValue("inventorySwapVisibility", InventorySwapVisibility.SILENT, InventorySwapVisibility.class);
    @CommonSetting("inventory.restore_item")
    private final BooleanValue inventorySwapRestore = bool("inventorySwapRestore", true);
    @CommonSetting("inventory.prefer_hotbar")
    private final BooleanValue inventorySwapPreferHotbar = bool("inventorySwapPreferHotbar", true);
    @CommonSetting("inventory.legit_wait_ticks")
    private final NumberValue<Integer> inventorySwapLegitWaitTicks = number("inventorySwapLegitWaitTicks",
            InventorySwap.DEFAULT_LEGIT_WAIT_TICKS, InventorySwap.MIN_POLICY_TICKS, InventorySwap.MAX_POLICY_TICKS);
    @CommonSetting("inventory.strict_inventory_wait_ticks")
    private final NumberValue<Integer> inventorySwapStrictInventoryWaitTicks = number(
            "inventorySwapStrictInventoryWaitTicks", InventorySwap.DEFAULT_STRICT_INVENTORY_WAIT_TICKS,
            InventorySwap.MIN_POLICY_TICKS, InventorySwap.MAX_POLICY_TICKS);
    @CommonSetting("inventory.strict_movement_lock_ticks")
    private final NumberValue<Integer> inventorySwapStrictMovementLockTicks = number(
            "inventorySwapStrictMovementLockTicks", InventorySwap.DEFAULT_STRICT_MOVEMENT_LOCK_TICKS,
            InventorySwap.MIN_POLICY_TICKS, InventorySwap.MAX_POLICY_TICKS);
    @CommonSetting("inventory.queued_min_ticks")
    private final NumberValue<Integer> inventorySwapQueueMinTicks = number("inventorySwapQueueMinTicks",
            InventorySwap.DEFAULT_QUEUE_MIN_TICKS, InventorySwap.MIN_QUEUE_DELAY_TICKS,
            InventorySwap.MAX_QUEUE_DELAY_TICKS);
    @CommonSetting("inventory.queued_max_ticks")
    private final NumberValue<Integer> inventorySwapQueueMaxTicks = number("inventorySwapQueueMaxTicks",
            InventorySwap.DEFAULT_QUEUE_MAX_TICKS, InventorySwap.MIN_QUEUE_DELAY_TICKS,
            InventorySwap.MAX_QUEUE_DELAY_TICKS);
    @CommonSetting("inventory.multitask")
    private final BooleanValue multitask = bool("multitask", false);
    @CommonSetting("inventory.queue_max_pending")
    private final NumberValue<Integer> inventorySwapQueueMaxPending = number("inventorySwapQueueMaxPending",
            InventorySwap.DEFAULT_QUEUE_CAPACITY, InventorySwap.MIN_QUEUE_CAPACITY, InventorySwap.MAX_QUEUE_CAPACITY);
    @CommonSetting("inventory.action_timeout_ticks")
    private final NumberValue<Integer> inventorySwapActionTimeoutTicks = number("inventorySwapActionTimeoutTicks",
            InventorySwap.DEFAULT_ACTION_TIMEOUT_TICKS, InventorySwap.MIN_ACTION_TIMEOUT_TICKS,
            InventorySwap.MAX_ACTION_TIMEOUT_TICKS);

    private final List<SettingDef> definitions = createSettingDefs();
    private boolean normalizing;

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
        inventorySwapPolicy.set(value != null ? value : DEFAULT_POLICY);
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
        inventorySwapLegitWaitTicks.set(value);
        saveConfig();
    }

    public NumberValue<Integer> inventorySwapLegitWaitTicksValue() {
        return inventorySwapLegitWaitTicks;
    }

    public int getInventorySwapStrictInventoryWaitTicks() {
        return inventorySwapStrictInventoryWaitTicks.get();
    }

    public void setInventorySwapStrictInventoryWaitTicks(int value) {
        inventorySwapStrictInventoryWaitTicks.set(value);
        saveConfig();
    }

    public NumberValue<Integer> inventorySwapStrictInventoryWaitTicksValue() {
        return inventorySwapStrictInventoryWaitTicks;
    }

    public int getInventorySwapStrictMovementLockTicks() {
        return inventorySwapStrictMovementLockTicks.get();
    }

    public void setInventorySwapStrictMovementLockTicks(int value) {
        inventorySwapStrictMovementLockTicks.set(value);
        saveConfig();
    }

    public NumberValue<Integer> inventorySwapStrictMovementLockTicksValue() {
        return inventorySwapStrictMovementLockTicks;
    }

    public int getInventorySwapQueueMinTicks() {
        return inventorySwapQueueMinTicks.get();
    }

    public void setInventorySwapQueueMinTicks(int value) {
        inventorySwapQueueMinTicks.set(value);
        saveConfig();
    }

    public NumberValue<Integer> inventorySwapQueueMinTicksValue() {
        return inventorySwapQueueMinTicks;
    }

    public int getInventorySwapQueueMaxTicks() {
        return inventorySwapQueueMaxTicks.get();
    }

    public void setInventorySwapQueueMaxTicks(int value) {
        inventorySwapQueueMaxTicks.set(value);
        saveConfig();
    }

    public NumberValue<Integer> inventorySwapQueueMaxTicksValue() {
        return inventorySwapQueueMaxTicks;
    }

    public int getInventorySwapQueueMaxPending() {
        return inventorySwapQueueMaxPending.get();
    }

    public void setInventorySwapQueueMaxPending(int value) {
        inventorySwapQueueMaxPending.set(value);
        saveConfig();
    }

    public NumberValue<Integer> inventorySwapQueueMaxPendingValue() {
        return inventorySwapQueueMaxPending;
    }

    public int getInventorySwapActionTimeoutTicks() {
        return inventorySwapActionTimeoutTicks.get();
    }

    public void setInventorySwapActionTimeoutTicks(int value) {
        inventorySwapActionTimeoutTicks.set(value);
        saveConfig();
    }

    public NumberValue<Integer> inventorySwapActionTimeoutTicksValue() {
        return inventorySwapActionTimeoutTicks;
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
        return definitions;
    }

    private List<SettingDef> createSettingDefs() {
        return settings(
                SettingDef.mode(inventorySwapPolicy),
                SettingDef.mode(inventorySwapScope),
                SettingDef.bool(inventorySwapPreferHotbar)
                        .visibleWhen(() -> inventorySwapScope.get() == InventorySearchScope.FULL),
                SettingDef.bool(inventorySwapRestore),
                SettingDef.mode(inventorySwapVisibility)
                        .visibleWhen(() -> inventorySwapRestore.get()
                                && inventorySwapScope.get() != InventorySearchScope.INVENTORY),
                SettingDef.number(inventorySwapLegitWaitTicks)
                        .visibleWhen(() -> inventorySwapPolicy.get() == InventorySwapPolicy.LEGIT),
                SettingDef.number(inventorySwapStrictInventoryWaitTicks)
                        .visibleWhen(() -> inventorySwapPolicy.get() == InventorySwapPolicy.GRIM_STRICT),
                SettingDef.number(inventorySwapStrictMovementLockTicks)
                        .visibleWhen(() -> inventorySwapPolicy.get() != InventorySwapPolicy.NONE),
                SettingDef.bool(multitask)
                        .visibleWhen(() -> inventorySwapPolicy.get() != InventorySwapPolicy.NONE),
                SettingDef.number(inventorySwapQueueMaxPending),
                SettingDef.number(inventorySwapQueueMinTicks)
                        .visibleWhen(this::queueDelayApplies),
                SettingDef.number(inventorySwapQueueMaxTicks)
                        .visibleWhen(this::queueDelayApplies),
                SettingDef.number(inventorySwapActionTimeoutTicks)
                        .visibleWhen(this::queueDelayApplies)
        );
    }

    private boolean queueDelayApplies() {
        return inventorySwapQueueMaxPending.get() > 0;
    }

    @Override
    protected void afterLoad() {
        applyInventorySwapSettings();
    }

    @Override
    protected void beforeSave() {
        applyInventorySwapSettings();
    }

    /**
     * Pushes the persisted values into the runtime and self-corrects contradictory combinations:
     * queue delays are clamped into bounds, queue minimum never exceeds queue maximum (the maximum wins),
     * and every policy delay/lock stays inside its safe range.
     */
    public void applyInventorySwapSettings() {
        normalizeSettings();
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
        swap.setMultitask(multitask.get());
        swap.setMaxQueuedActions(inventorySwapQueueMaxPending.get());
        swap.setActionTimeoutTicks(inventorySwapActionTimeoutTicks.get());
    }

    private void normalizeSettings() {
        if (normalizing) return;
        normalizing = true;
        try {
            clamp(inventorySwapLegitWaitTicks, InventorySwap.MIN_POLICY_TICKS, InventorySwap.MAX_POLICY_TICKS);
            clamp(inventorySwapStrictInventoryWaitTicks, InventorySwap.MIN_POLICY_TICKS, InventorySwap.MAX_POLICY_TICKS);
            clamp(inventorySwapStrictMovementLockTicks, InventorySwap.MIN_POLICY_TICKS, InventorySwap.MAX_POLICY_TICKS);
            clamp(inventorySwapQueueMaxPending, InventorySwap.MIN_QUEUE_CAPACITY, InventorySwap.MAX_QUEUE_CAPACITY);
            clamp(inventorySwapActionTimeoutTicks, InventorySwap.MIN_ACTION_TIMEOUT_TICKS,
                    InventorySwap.MAX_ACTION_TIMEOUT_TICKS);
            int queueMin = clamp(inventorySwapQueueMinTicks, InventorySwap.MIN_QUEUE_DELAY_TICKS,
                    InventorySwap.MAX_QUEUE_DELAY_TICKS);
            int queueMax = clamp(inventorySwapQueueMaxTicks, InventorySwap.MIN_QUEUE_DELAY_TICKS,
                    InventorySwap.MAX_QUEUE_DELAY_TICKS);
            if (queueMin > queueMax) {
                inventorySwapQueueMinTicks.set(queueMax);
            }
        } finally {
            normalizing = false;
        }
    }

    private static int clamp(NumberValue<Integer> value, int min, int max) {
        int current = value.get();
        int clamped = Math.max(min, Math.min(max, current));
        if (clamped != current) value.set(clamped);
        return clamped;
    }
}
