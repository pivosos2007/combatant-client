/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.survival;

import combatant.client.compat.geardiff.GearAttributes;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Local-player HUD data. Health, attributes and hunger are in game points, not hearts or pixels. */
public record SurvivalHudSnapshot(Health health, Food food, Armor armor, Contextual contextual) {

    private static final List<EquipmentSlot> ARMOR_SLOTS = List.of(
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    public SurvivalHudSnapshot {
        Objects.requireNonNull(health);
        Objects.requireNonNull(food);
        Objects.requireNonNull(armor);
        Objects.requireNonNull(contextual);
    }

    static SurvivalHudSnapshot capture(LocalPlayer player, SurvivalHudSnapshot previous) {
        Health health = new Health(player.getHealth(), player.getMaxHealth(), player.getAbsorptionAmount());
        FoodData foodData = player.getFoodData();
        Food food = new Food(foodData.getFoodLevel(), foodData.getSaturationLevel());

        List<ArmorSlot> slots = new ArrayList<>(ARMOR_SLOTS.size());
        for (int i = 0; i < ARMOR_SLOTS.size(); i++) {
            EquipmentSlot slot = ARMOR_SLOTS.get(i);
            ItemStack stack = player.getItemBySlot(slot);
            ArmorSlot old = previous == null ? null : previous.armor.slots.get(i);
            slots.add(old != null && old.matches(slot, stack) ? old : new ArmorSlot(slot, stack));
        }
        double points = GearAttributes.current(player, Attributes.ARMOR);
        double toughness = GearAttributes.current(player, Attributes.ARMOR_TOUGHNESS);
        float remaining = CombatRules.getDamageAfterAbsorb(player, Armor.REFERENCE_DAMAGE,
                player.damageSources().generic(), (float) points, (float) toughness);
        Armor armor = new Armor(points, toughness, slots, 1f - remaining / Armor.REFERENCE_DAMAGE);
        var mount = player.jumpableVehicle();
        Contextual contextual = new Contextual(player.experienceLevel, player.experienceProgress,
                mount != null, mount == null ? 0f : player.getJumpRidingScale(),
                mount == null ? 0 : mount.getJumpCooldown());
        return new SurvivalHudSnapshot(health, food, armor, contextual);
    }

    /** Absorption is independent of the base maximum; neither value is sourced from the tab scoreboard. */
    public record Health(float base, float maxBase, float absorption) {
        public Health {
            maxBase = Float.isFinite(maxBase) ? Math.max(1f, maxBase) : 1f;
            base = Math.min(nonNegative(base), maxBase);
            absorption = nonNegative(absorption);
        }

        public float total() {
            return base + absorption;
        }

        public float baseRatio() {
            return base / maxBase;
        }

        public float absorptionRatio() {
            return absorption / maxBase;
        }
    }

    /** Client-observed values; saturation is not proof of server synchronization. */
    public record Food(int hunger, float saturation) {
        public Food {
            hunger = Math.max(0, hunger);
            saturation = nonNegative(saturation);
        }

        public float hungerRatio() {
            return unit(hunger / 20f);
        }

        public float saturationRatio() {
            return unit(saturation / 20f);
        }
    }

    /** Points and toughness are attributes; baseReduction is a fraction for REFERENCE_DAMAGE. */
    public record Armor(double points, double toughness, List<ArmorSlot> slots, float baseReduction) {
        public static final float REFERENCE_DAMAGE = 10f;

        public Armor {
            points = nonNegative(points);
            toughness = nonNegative(toughness);
            baseReduction = unit(baseReduction);
            slots = List.copyOf(slots);
            if (slots.size() != ARMOR_SLOTS.size()) throw new IllegalArgumentException("Expected four armor slots");
            for (int i = 0; i < slots.size(); i++) {
                if (slots.get(i).slot() != ARMOR_SLOTS.get(i)) {
                    throw new IllegalArgumentException("Armor slots must be ordered head, chest, legs, feet");
                }
            }
        }

        public int protectionLevel() {
            return slots.stream().mapToInt(ArmorSlot::protectionLevel).sum();
        }

        /** Estimated reduction for a generic ten-point hit, excluding resistance and attacker modifiers. */
        public float effectiveReduction() {
            return combinedReduction(baseReduction, protectionLevel());
        }

        static float combinedReduction(float baseReduction, int protectionLevel) {
            return unit(1f - CombatRules.getDamageAfterMagicAbsorb(1f - unit(baseReduction), protectionLevel));
        }

        /** Sum of equipped Thorns enchantment levels, not damage or proc probability. */
        public int thornsLevel() {
            return slots.stream().mapToInt(ArmorSlot::thornsLevel).sum();
        }

        /** Zero disables the persistent equipment panel; empty and non-damageable slots do not trigger it. */
        public boolean hasLowDurability(int thresholdPercent) {
            if (thresholdPercent <= 0) return false;
            for (ArmorSlot slot : slots) {
                if (!slot.empty() && belowDurabilityThreshold(slot.damage(), slot.maxDamage(), thresholdPercent)) return true;
            }
            return false;
        }

        static boolean belowDurabilityThreshold(int damage, int maxDamage, int thresholdPercent) {
            if (maxDamage <= 0 || thresholdPercent <= 0) return false;
            long remaining = Math.max(0L, (long) maxDamage - Math.max(0, damage));
            return remaining * 100L <= (long) maxDamage * Math.min(100, thresholdPercent);
        }

        public boolean sameEquipment(Armor other) {
            if (other == null) return false;
            for (int i = 0; i < slots.size(); i++) {
                ArmorSlot slot = slots.get(i);
                ArmorSlot candidate = other.slots.get(i);
                if (!slot.matches(candidate.slot, candidate.stack)) return false;
            }
            return true;
        }

        public ItemStack[] copyStacks() {
            ItemStack[] copies = new ItemStack[slots.size()];
            for (int i = 0; i < slots.size(); i++) copies[i] = slots.get(i).copyStack();
            return copies;
        }
    }

    /** Owns a detached stack; rendering consumers receive copies, never the live inventory stack. */
    public static final class ArmorSlot {
        private final EquipmentSlot slot;
        private final ItemStack stack;
        private final int thornsLevel;
        private final int protectionLevel;

        public ArmorSlot(EquipmentSlot slot, ItemStack stack) {
            this.slot = Objects.requireNonNull(slot);
            this.stack = Objects.requireNonNull(stack).copy();
            var enchantments = this.stack.getEnchantments();
            int thorns = 0;
            int protection = 0;
            for (var enchantment : enchantments.keySet()) {
                if (enchantment.is(Enchantments.THORNS)) thorns += enchantments.getLevel(enchantment);
                if (enchantment.is(Enchantments.PROTECTION)) protection += enchantments.getLevel(enchantment);
            }
            this.thornsLevel = thorns;
            this.protectionLevel = protection;
        }

        public EquipmentSlot slot() { return slot; }
        public ItemStack copyStack() { return stack.copy(); }
        public int thornsLevel() { return thornsLevel; }
        public int protectionLevel() { return protectionLevel; }
        public int damage() { return stack.getDamageValue(); }
        public int maxDamage() { return stack.isDamageableItem() ? stack.getMaxDamage() : 0; }
        public boolean empty() { return stack.isEmpty(); }

        private boolean matches(EquipmentSlot slot, ItemStack stack) {
            return this.slot == slot && ItemStack.matches(this.stack, stack);
        }
    }

    /** Jump charge is a fraction; cooldown is the mount's remaining game ticks. */
    public record Contextual(int experienceLevel, float experienceProgress, boolean jumpable,
                             float jumpCharge, int jumpCooldown) {
        public Contextual {
            experienceLevel = Math.max(0, experienceLevel);
            experienceProgress = unit(experienceProgress);
            jumpCharge = jumpable ? unit(jumpCharge) : 0f;
            jumpCooldown = jumpable ? Math.max(0, jumpCooldown) : 0;
        }

        public boolean jumpActive() {
            return jumpable && (jumpCharge > 0f || jumpCooldown > 0);
        }
    }

    private static float nonNegative(float value) {
        return Float.isFinite(value) ? Math.max(0f, value) : 0f;
    }

    private static double nonNegative(double value) {
        return Double.isFinite(value) ? Math.max(0d, value) : 0d;
    }

    private static float unit(float value) {
        return Math.min(1f, nonNegative(value));
    }
}
