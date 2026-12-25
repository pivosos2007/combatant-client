/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player.offhand;

import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Every Offhand setting the helper components read; the module declares them, the components only read. */
public record OffhandSettings(
        NumberValue<Float> healthThreshold,
        NumberValue<Float> elytraHealth,
        NumberValue<Float> crystalDistance,
        BooleanValue fallCheck,
        BooleanValue saveTaliks,
        BooleanGroupValue threats,
        BooleanGroupValue fallbacks,
        NumberValue<Integer> shieldFallbackPriority,
        NumberValue<Integer> crystalFallbackPriority,
        NumberValue<Integer> enchantedFallbackPriority,
        NumberValue<Integer> gappleFallbackPriority,
        NumberValue<Integer> foodFallbackPriority,
        BooleanValue passiveSwaps,
        BooleanValue crystalWhenSafe,
        NumberValue<Float> crystalSafeHealth,
        BooleanGroupValue itemProfiles,
        EnumValue<SafeOffhand> safeOffhand,
        EnumValue<ConsumeHand> consumeHand,
        EnumValue<CombatConsume> consumeCombat,
        NumberValue<Integer> consumeCooldown,
        BooleanValue autoConsume,
        EnumValue<ConsumeControl> consumeControl,
        BooleanValue useGapples,
        NumberValue<Float> gappleHealth,
        BooleanValue useFood,
        NumberValue<Integer> hungerThreshold,
        NumberValue<Float> foodEmergencyHealth,
        EnumValue<EatMode> eatMode,
        BooleanValue returnSlot,
        BooleanValue inventoryRefill,
        BooleanValue refillOpenInventory,
        NumberValue<Integer> refillMinDelay,
        NumberValue<Integer> refillMaxDelay,
        NumberValue<Integer> refillHotbarSlot,
        BooleanValue refillSaveEnchanted,
        BooleanValue refillPreferHotbar,
        BooleanValue refillCloseAfter) {

    public static final BooleanGroupValue.Member THREAT_BROKEN_ARMOR =
            BooleanGroupValue.Member.of("broken_armor", true);
    public static final BooleanGroupValue.Member THREAT_MACE =
            BooleanGroupValue.Member.of("mace", true);
    public static final BooleanGroupValue.Member THREAT_PROJECTILES =
            BooleanGroupValue.Member.of("projectiles", true);
    public static final BooleanGroupValue.Member FALLBACK_SHIELD =
            BooleanGroupValue.Member.of("shield", true);
    public static final BooleanGroupValue.Member FALLBACK_CRYSTAL =
            BooleanGroupValue.Member.of("crystal", false);
    public static final BooleanGroupValue.Member FALLBACK_ENCHANTED =
            BooleanGroupValue.Member.of("enchanted_golden_apple", false);
    public static final BooleanGroupValue.Member FALLBACK_GAPPLE =
            BooleanGroupValue.Member.of("golden_apple", false);
    public static final BooleanGroupValue.Member FALLBACK_FOOD =
            BooleanGroupValue.Member.of("food", false);
    public static final BooleanGroupValue.Member PROFILE_TOTEM =
            BooleanGroupValue.Member.of("totem", true);
    public static final BooleanGroupValue.Member PROFILE_SHIELD =
            BooleanGroupValue.Member.of("shield", true);
    public static final BooleanGroupValue.Member PROFILE_CRYSTAL =
            BooleanGroupValue.Member.of("crystal", true);
    public static final BooleanGroupValue.Member PROFILE_GAPPLE =
            BooleanGroupValue.Member.of("golden_apple", true);
    public static final BooleanGroupValue.Member PROFILE_ENCHANTED =
            BooleanGroupValue.Member.of("enchanted_golden_apple", true);
    public static final BooleanGroupValue.Member PROFILE_FOOD =
            BooleanGroupValue.Member.of("food", true);

    public enum SafeOffhand implements EnumValue.IdProvider {
        KEEP("keep"), TOTEM("totem"), CONTEXTUAL("contextual"), SHIELD("shield"),
        CRYSTAL("crystal"), GAPPLE("gapple"), FOOD("food");
        private final String id;
        SafeOffhand(String id) { this.id = id; }
        @Override public String id() { return id; }
    }

    public enum ConsumeControl implements EnumValue.IdProvider {
        AUTO("auto"), SEMI("semi"), DISABLED("disabled");
        private final String id;
        ConsumeControl(String id) { this.id = id; }
        @Override public String id() { return id; }
    }

    public enum ConsumeHand implements EnumValue.IdProvider {
        MAIN_HAND("main_hand"), OFF_HAND("off_hand"), AUTO("auto");
        private final String id;
        ConsumeHand(String id) { this.id = id; }
        @Override public String id() { return id; }
    }

    public enum CombatConsume implements EnumValue.IdProvider {
        OUT_OF_COMBAT("out_of_combat"), EMERGENCY_ONLY("emergency_only"), ALLOW("allow");
        private final String id;
        CombatConsume(String id) { this.id = id; }
        @Override public String id() { return id; }
    }

    @Getter
    @RequiredArgsConstructor
    public enum EatMode implements EnumValue.IdProvider {
        INSTANT("instant"),
        EXACT("exact");

        private final String id;
    @Override
    public String id() {
        return id;
    }
    }
}
