/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.config.SettingPicker;
import combatant.client.config.SettingId;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.EntityGlowDecisionEvent;
import combatant.client.events.impl.ItemUseBlockEvent;
import combatant.client.events.impl.ItemUseAcceptedEvent;
import combatant.client.events.impl.TotemActivationEvent;

import combatant.client.config.values.*;
import combatant.client.features.relations.PlayerRelations;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import combatant.client.config.SettingDef;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.util.pvp.CooldownRegistry;
import combatant.client.util.pvp.ItemCooldownRuleProvider;
import combatant.client.util.pvp.ItemCooldownSnapshot;
import combatant.client.util.pvp.ItemUseCooldowns;
import combatant.client.util.pvp.PvpChatParser;
import combatant.client.util.pvp.PvpOverlayParser;
import combatant.client.util.pvp.PvpState;
import combatant.client.util.pvp.client.CooldownsState;

import java.util.*;

@ModuleInfo(
        id = "pvpcooldowns",
        displayName = "PvpCooldowns",
        category = ModuleCategory.MISC, subcategory = ModuleSubcategory.UTILITY,
        description = "module.pvpcooldowns.description")
public class PvpCooldowns extends Module implements ItemCooldownRuleProvider {
    private static final BooleanGroupValue.Member SOURCE_CHAT = BooleanGroupValue.Member.of("chat", true);
    private static final BooleanGroupValue.Member SOURCE_GAME_MESSAGE = BooleanGroupValue.Member.of("game_message", true);
    private static final BooleanGroupValue.Member SOURCE_OVERLAY = BooleanGroupValue.Member.of("overlay", true);
    private static final BooleanGroupValue.Member SOURCE_TAB = BooleanGroupValue.Member.of("tab", true);

    private static final long LOCAL_RULE_GRACE_MS = 10_000L;

    private volatile TrackedItemsSnapshot trackedItemsCache;

    private record TrackedItemsSnapshot(boolean enabled, boolean localRules, long rulesRevision, Set<Item> items) {
    }

    @SettingId("render_slots") private final BooleanValue renderSlots = new BooleanValue("pvpcd_render_slots", true);
    @SettingId("show_in_hud") private final BooleanValue renderWidget = new BooleanValue("pvpcd_widget", true);
    @SettingId("target_glow_ttl_ms") private final NumberValue<Integer> targetGlowTtlMs =
            new NumberValue<Integer>("pvpcd_target_glow_ttl_ms", 1500, 0, 10000);
    @SettingId("hide_target_glow") private final BooleanValue hideTargetGlow = new BooleanValue("pvpcd_hide_target_glow", false);
    @SettingId("dynamic_enemy") private final BooleanValue dynamicEnemyEnabled = new BooleanValue("pvpcd_dynamic_enemy", false);
    @SettingId("dynamic_enemy_time") private final NumberValue<Integer> dynamicEnemyTime = new NumberValue<Integer>("pvpcd_dynamic_enemy_time", 60, 0, 600).visibleWhen(dynamicEnemyEnabled::get);
    @SettingId("block_disconnect") private final BooleanValue blockDisconnect = new BooleanValue("pvpcd_block_disconnect", true);

    @SettingId("state_sources") private final BooleanGroupValue stateSources = new BooleanGroupValue("pvpcd_state_sources", defaultStateSources());

    @SettingId("chat_give_patterns") @SettingPicker(PickerMode.TEXT) private final SetValue chatGivePatterns = new SetValue("pvpcd_chat_give_patterns", PvpChatParser.defaultGivePatterns()).visibleWhen(() -> sourceEnabled(SOURCE_CHAT) || sourceEnabled(SOURCE_GAME_MESSAGE));

    @SettingId("chat_receive_patterns") @SettingPicker(PickerMode.TEXT) private final SetValue chatReceivePatterns = new SetValue("pvpcd_chat_receive_patterns", PvpChatParser.defaultReceivePatterns()).visibleWhen(() -> sourceEnabled(SOURCE_CHAT) || sourceEnabled(SOURCE_GAME_MESSAGE));

    @SettingId("chat_active_patterns") @SettingPicker(PickerMode.TEXT) private final SetValue chatActivePatterns = new SetValue("pvpcd_chat_active_patterns", PvpChatParser.defaultActivePatterns()).visibleWhen(() -> sourceEnabled(SOURCE_CHAT) || sourceEnabled(SOURCE_GAME_MESSAGE));

    @SettingId("chat_exit_patterns") @SettingPicker(PickerMode.TEXT) private final SetValue chatExitPatterns = new SetValue("pvpcd_chat_exit_patterns", PvpChatParser.defaultExitPatterns()).visibleWhen(() -> sourceEnabled(SOURCE_CHAT) || sourceEnabled(SOURCE_GAME_MESSAGE));

    @SettingId("overlay_active_patterns") @SettingPicker(PickerMode.TEXT) private final SetValue overlayActivePatterns = new SetValue("pvpcd_overlay_active_patterns", PvpOverlayParser.defaultActivePatterns()).visibleWhen(() -> sourceEnabled(SOURCE_OVERLAY));

    @SettingId("overlay_exit_patterns") @SettingPicker(PickerMode.TEXT) private final SetValue overlayExitPatterns = new SetValue("pvpcd_overlay_exit_patterns", PvpOverlayParser.defaultExitPatterns()).visibleWhen(() -> sourceEnabled(SOURCE_OVERLAY));

    @SettingId("tab_active_patterns") @SettingPicker(PickerMode.TEXT) private final SetValue tabActivePatterns = new SetValue("pvpcd_tab_active_patterns", PvpOverlayParser.defaultActivePatterns()).visibleWhen(() -> sourceEnabled(SOURCE_TAB));

    @SettingId("tab_exit_patterns") @SettingPicker(PickerMode.TEXT) private final SetValue tabExitPatterns = new SetValue("pvpcd_tab_exit_patterns", PvpOverlayParser.defaultExitPatterns()).visibleWhen(() -> sourceEnabled(SOURCE_TAB));

    /**
     * Off by default. Server-provided vanilla item cooldown packets must remain the primary flow.
     * Enable only for servers that lock items without sending cooldown data.
     */
    @SettingId("local_rules") private final BooleanValue localRulesEnabled = new BooleanValue("pvpcd_local_rules", false);

    /**
     * Object-shaped per-item local cooldown rules. Rendered by CooldownRulesSetting.
     */
    @SettingId("cooldown_rules") private final ItemCooldownRulesValue itemRules = new ItemCooldownRulesValue(
            "pvpcd_item_rules",
            defaultItemRules()
    ).visibleWhen(localRulesEnabled::get);

    private static List<BooleanGroupValue.Member> defaultStateSources() {
        return List.of(SOURCE_CHAT, SOURCE_GAME_MESSAGE, SOURCE_OVERLAY, SOURCE_TAB);
    }

    private static Map<String, ItemCooldownRulesValue.Rule> defaultItemRules() {
        Map<String, ItemCooldownRulesValue.Rule> rules = new LinkedHashMap<>();
        rules.put("minecraft:golden_apple", new ItemCooldownRulesValue.Rule(
                false,
                30,
                2,
                10,
                ItemCooldownRulesValue.Scope.PVP_GRACE,
                ItemCooldownRulesValue.Trigger.CONSUME_FINISH,
                false
        ));
        rules.put("minecraft:enchanted_golden_apple", new ItemCooldownRulesValue.Rule(
                false,
                60,
                2,
                10,
                ItemCooldownRulesValue.Scope.PVP_GRACE,
                ItemCooldownRulesValue.Trigger.CONSUME_FINISH,
                false
        ));
        rules.put("minecraft:totem_of_undying", new ItemCooldownRulesValue.Rule(
                false,
                0,
                1,
                0,
                ItemCooldownRulesValue.Scope.PVP_GRACE,
                ItemCooldownRulesValue.Trigger.TOTEM_POP,
                false
        ));
        return rules;
    }

    @Override
    public void onTick() {
        if (!isEnabled()) {
            CooldownsState.MANAGER.clear();
        }
        ItemUseCooldowns.tick();
        syncDynamicEnemySettings();
    }

    @Override
    public void onDisable() {
        CooldownRegistry.clearProvider(this);
        PvpState.reset();
        syncDynamicEnemySettings();
    }

    @Override
    public void onEnable() {
        syncDynamicEnemySettings();
        CooldownRegistry.setProvider(this);
    }

    public boolean isSystemEnabled() {
        return isEnabled();
    }

    public boolean shouldRenderSlots() {
        return renderSlots.get();
    }

    /** Compatibility API for callers compiled against the previous signature. */
    public boolean shouldBlockUsage() {
        return false;
    }

    public boolean shouldRenderWidget() {
        return renderWidget.get();
    }

    public int getTargetGlowTtlMs() {
        return targetGlowTtlMs.get();
    }

    public boolean shouldHideTargetGlow() {
        return isEnabled() && hideTargetGlow.get();
    }

    public boolean isDynamicEnemyEnabled() {
        return dynamicEnemyEnabled.get();
    }

    public int getDynamicEnemySeconds() {
        return dynamicEnemyTime.get();
    }

    public boolean shouldBlockDisconnect() {
        return isEnabled() && blockDisconnect.get() && CooldownsState.MANAGER.isInPvp();
    }

    public long getDisconnectBlockRemainingMs() {
        if (!shouldBlockDisconnect()) {
            return 0L;
        }
        return PvpState.getPredictedRemainingMs();
    }

    public Component getDisconnectBlockTooltip() {
        long remainingMs = getDisconnectBlockRemainingMs();
        if (remainingMs <= 0L) {
            return Component.literal("PvP cooldown active");
        }
        double seconds = Math.ceil(remainingMs / 100.0) / 10.0;
        return Component.literal(String.format(Locale.ROOT, "PvP cooldown: %.1fs", seconds));
    }

    @EventHandler
    private void onEntityGlowDecision(EntityGlowDecisionEvent event) {
        if (shouldHideTargetGlow()) event.cancel();
    }

    @EventHandler
    private void onItemUseBlock(ItemUseBlockEvent event) {
        if (shouldBlockItemUse(event.getItem())) event.cancel();
    }

    @EventHandler
    private void onItemUseAccepted(ItemUseAcceptedEvent event) {
        tryStartLocalCooldown(event.getItem(), ItemCooldownRulesValue.Trigger.INTERACT_ACCEPT);
    }

    @EventHandler(priority = 100)
    private void onTotemActivation(TotemActivationEvent event) {
        if (event.isLocal()) {
            tryStartLocalCooldown(Items.TOTEM_OF_UNDYING, ItemCooldownRulesValue.Trigger.TOTEM_POP);
        }
    }

    public boolean shouldBlockItemUse(Item item) {
        if (!isEnabled()) return false;
        if (item == null || item == Items.AIR) return false;

        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        if (id == null) return false;

        if (!localRulesEnabled.get()) return false;

        ItemCooldownRulesValue.Rule rule = itemRules.getRule(id.toString());
        if (rule == null || !rule.enabled() || !scopeAllows(rule.scope())) return false;

        ItemCooldownRulesValue.UseBlockMode blockMode = rule.blockMode() != null
                ? rule.blockMode()
                : ItemCooldownRulesValue.UseBlockMode.NONE;
        if (blockMode == ItemCooldownRulesValue.UseBlockMode.NONE) return false;

        ItemCooldownSnapshot snapshot = CooldownsState.MANAGER.snapshot(item);
        return switch (blockMode) {
            case NONE -> false;
            case COOLDOWN -> snapshot.cooling();
            case WINDOW -> snapshot.useWindowActive();
            case ANY -> snapshot.visible();
        };
    }

    public boolean shouldReadChatMessages() {
        return isEnabled() && sourceEnabled(SOURCE_CHAT);
    }

    public boolean shouldReadGameMessages() {
        return isEnabled() && sourceEnabled(SOURCE_GAME_MESSAGE);
    }

    public boolean shouldReadOverlayMessages() {
        return isEnabled() && sourceEnabled(SOURCE_OVERLAY);
    }

    public boolean shouldReadTabText() {
        return isEnabled() && sourceEnabled(SOURCE_TAB);
    }

    public Set<String> getChatGivePatterns() {
        return chatGivePatterns.get();
    }

    public Set<String> getChatReceivePatterns() {
        return chatReceivePatterns.get();
    }

    public Set<String> getChatActivePatterns() {
        return chatActivePatterns.get();
    }

    public Set<String> getChatExitPatterns() {
        return chatExitPatterns.get();
    }

    public Set<String> getOverlayActivePatterns() {
        return overlayActivePatterns.get();
    }

    public Set<String> getOverlayExitPatterns() {
        return overlayExitPatterns.get();
    }

    public Set<String> getTabActivePatterns() {
        return tabActivePatterns.get();
    }

    public Set<String> getTabExitPatterns() {
        return tabExitPatterns.get();
    }

    public int getLocalCooldownSeconds(Item item) {
        ItemCooldownRulesValue.Rule rule = configuredRuleFor(item);
        return rule != null ? rule.seconds() : 0;
    }

    public int getLocalRuleUses(Item item) {
        ItemCooldownRulesValue.Rule rule = configuredRuleFor(item);
        return rule != null ? rule.uses() : 1;
    }

    public int getLocalRuleWindowSeconds(Item item) {
        ItemCooldownRulesValue.Rule rule = configuredRuleFor(item);
        return rule != null ? rule.windowSeconds() : 0;
    }

    public ItemCooldownRulesValue.Rule getLocalRule(Item item) {
        return configuredRuleFor(item);
    }

    @Override
    public boolean isItemCooldownRulesEnabled() {
        return isEnabled() && localRulesEnabled.get();
    }

    @Override
    public ItemCooldownRulesValue.Rule getCooldownRule(Item item) {
        return configuredRuleFor(item);
    }

    @Override
    public Set<Item> getTrackedCooldownItems() {
        return getLocalCooldownItems();
    }

    public Set<Item> getLocalCooldownItems() {
        boolean enabled = isEnabled();
        boolean localRules = localRulesEnabled.get();
        long revision = itemRules.revision();
        TrackedItemsSnapshot cached = trackedItemsCache;
        if (cached != null
                && cached.enabled() == enabled
                && cached.localRules() == localRules
                && cached.rulesRevision() == revision) {
            return cached.items();
        }

        Set<Item> out = new LinkedHashSet<>();
        if (enabled && localRules) {
            for (var entry : itemRules.getRules().entrySet()) {
                ItemCooldownRulesValue.Rule rule = entry.getValue();
                if (rule == null || !rule.enabled()) continue;
                if (rule.seconds() <= 0 && rule.uses() <= 1) continue;
                try {
                    Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(entry.getKey()));
                    if (item != null && item != Items.AIR) {
                        out.add(item);
                    }
                } catch (RuntimeException ignored) {
                }
            }
        }

        Set<Item> snapshot = Collections.unmodifiableSet(out);
        trackedItemsCache = new TrackedItemsSnapshot(enabled, localRules, revision, snapshot);
        return snapshot;
    }

    public boolean tryStartLocalCooldown(Item item, ItemCooldownRulesValue.Trigger trigger) {
        ItemCooldownRulesValue.Rule rule = configuredRuleFor(item);
        if (rule == null || rule.trigger() != trigger) return false;
        if (!scopeAllows(rule.scope())) return false;
        CooldownsState.MANAGER.recordRuleUse(item, rule);
        return true;
    }

    private ItemCooldownRulesValue.Rule configuredRuleFor(Item item) {
        if (!isEnabled() || !localRulesEnabled.get()) return null;
        if (item == null || item == Items.AIR) return null;

        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        if (id == null) return null;

        ItemCooldownRulesValue.Rule rule = itemRules.getRule(id.toString());
        if (rule == null || !rule.enabled()) return null;
        if (rule.seconds() <= 0 && rule.uses() <= 1) return null;
        return rule;
    }

    private boolean scopeAllows(ItemCooldownRulesValue.Scope scope) {
        return switch (scope != null ? scope : ItemCooldownRulesValue.Scope.PVP_GRACE) {
            case ALWAYS -> true;
            case PVP_ONLY -> CooldownsState.MANAGER.isInPvp();
            case PVP_GRACE -> CooldownsState.MANAGER.isPvpGraceActive(LOCAL_RULE_GRACE_MS);
        };
    }

    private void syncDynamicEnemySettings() {
        PlayerRelations.setDynamicEnemyEnabled(
                isEnabled() && dynamicEnemyEnabled.get()
        );
        PlayerRelations.setDynamicEnemyDurationSeconds(
                dynamicEnemyTime.get()
        );
    }

    private boolean sourceEnabled(BooleanGroupValue.Member key) {
        return stateSources.get(key);
    }
}
