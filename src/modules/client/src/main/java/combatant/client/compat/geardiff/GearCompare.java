/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Portions adapted from GearDiff 1.3.0 by FNT_1 (MIT License).
 * See THIRD_PARTY_NOTICES.md and THIRD_PARTY_LICENSES/GearDiff-MIT.txt.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.geardiff;

import combatant.client.config.subsystem.GearDiffSettings;
import combatant.client.util.item.GearAttributeMath;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlot.Type;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public final class GearCompare {
    private static final AtomicBoolean TOOLTIP_REGISTERED = new AtomicBoolean();
    private static final List<Holder<Attribute>> PRIORITY = List.of(
            Attributes.ARMOR,
            Attributes.ARMOR_TOUGHNESS,
            Attributes.KNOCKBACK_RESISTANCE,
            Attributes.ATTACK_DAMAGE,
            Attributes.ATTACK_SPEED,
            Attributes.MAX_HEALTH,
            Attributes.MOVEMENT_SPEED
    );
    private static final double EPSILON = 1.0E-6;
    private static final List<EquipmentSlot> ARMOR_SLOTS = List.of(
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

    private GearCompare() { }

    public static void registerTooltip() {
        if (!TOOLTIP_REGISTERED.compareAndSet(false, true)) return;
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            Minecraft minecraft = Minecraft.getInstance();
            appendTooltip(stack, minecraft == null ? null : minecraft.player, lines);
        });
    }

    enum Gate {
        SKIP,
        HOLD_SHIFT,
        SHOW
    }

    static Gate gate(GearDiffOptions config, boolean hasPlayer, boolean hoveredValid, boolean hasTargetSlot,
                     boolean sameObject, boolean equippedEmpty, boolean shiftDown) {
        if (!config.enabled() || !hasPlayer || !hoveredValid || !hasTargetSlot) return Gate.SKIP;
        if (sameObject) return Gate.SKIP;
        if (equippedEmpty && !config.compareWithEmptySlot()) return Gate.SKIP;
        if (config.requireShift() && !shiftDown) return Gate.HOLD_SHIFT;
        return Gate.SHOW;
    }

    static List<Component> shiftHint() {
        return List.of(
                CommonComponents.EMPTY,
                Component.translatable("geardiff.tooltip.hold_shift").withStyle(ChatFormatting.DARK_GRAY)
        );
    }

    public static void appendTooltip(ItemStack hovered, @Nullable Player player, List<Component> lines) {
        GearDiffOptions config = GearDiffSettings.get().options();
        if (!config.enabled() || player == null || hovered == null || hovered.isEmpty()) return;
        EquipmentSlot slot = targetSlot(hovered);
        if (slot == null) return;
        ItemStack equipped = player.getItemBySlot(slot);
        if (equipped == hovered) return;
        if (equipped.isEmpty() && !config.compareWithEmptySlot()) return;
        Minecraft minecraft = Minecraft.getInstance();
        boolean shiftDown = minecraft != null && minecraft.hasShiftDown();
        Gate decision = gate(config, true, true, true, false, false, shiftDown);
        if (decision == Gate.HOLD_SHIFT) {
            lines.addAll(shiftHint());
            return;
        }
        if (decision != Gate.SHOW) return;
        lines.addAll(buildSection(player, slot, hovered, equipped, config));
    }

    @Nullable
    public static EquipmentSlot targetSlot(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable != null) {
            EquipmentSlot slot = equippable.slot();
            return slot.getType() != Type.HUMANOID_ARMOR && slot != EquipmentSlot.OFFHAND ? null : slot;
        }
        return !stack.has(DataComponents.WEAPON) && !stack.has(DataComponents.TOOL)
                && !hasModifiers(stack, EquipmentSlot.MAINHAND)
                ? null : EquipmentSlot.MAINHAND;
    }

    private static boolean hasModifiers(ItemStack stack, EquipmentSlot slot) {
        boolean[] found = new boolean[]{false};
        stack.forEachModifier(slot, (attribute, modifier) -> found[0] = true);
        return found[0];
    }

    public static List<Component> buildSection(Player player, EquipmentSlot slot, ItemStack hovered,
                                               ItemStack equipped, GearDiffOptions config) {
        List<Component> body = new ArrayList<>();
        Map<Holder<Attribute>, List<AttributeModifier>> newMods = collect(hovered, slot);
        Map<Holder<Attribute>, List<AttributeModifier>> oldMods = collect(equipped, slot);
        Set<Holder<Attribute>> attributes = new LinkedHashSet<>();

        for (Holder<Attribute> attribute : PRIORITY) {
            if (newMods.containsKey(attribute) || oldMods.containsKey(attribute)) {
                attributes.add(attribute);
            }
        }

        List<Holder<Attribute>> rest = new ArrayList<>();
        newMods.keySet().forEach(attribute -> {
            if (!attributes.contains(attribute)) rest.add(attribute);
        });
        oldMods.keySet().forEach(attribute -> {
            if (!attributes.contains(attribute) && !rest.contains(attribute)) rest.add(attribute);
        });
        rest.sort(Comparator.comparing(Holder::getRegisteredName));
        attributes.addAll(rest);

        for (Holder<Attribute> attribute : attributes) {
            double[] values = values(player, attribute, oldMods, newMods);
            double delta = values[1] - values[0];
            if (Math.abs(delta) > EPSILON) {
                body.add(attributeLine(attribute, values[0], values[1], config.showTotals()));
            }
        }

        if (config.showDefenseProfile() && ARMOR_SLOTS.contains(slot)) {
            double[] armor = values(player, Attributes.ARMOR, oldMods, newMods);
            double[] toughness = values(player, Attributes.ARMOR_TOUGHNESS, oldMods, newMods);
            int[] before = new int[3];
            int[] after = new int[3];

            for (EquipmentSlot part : ARMOR_SLOTS) {
                ItemStack worn = part == slot ? equipped : player.getItemBySlot(part);
                addProtection(worn, part, before);
                addProtection(part == slot ? hovered : worn, part, after);
            }
            body.addAll(defenseProfileLines(armor, toughness, before, after, config));
        }

        if ((config.showDamagePerSecond() || config.showAttackCooldown()) && slot == EquipmentSlot.MAINHAND) {
            double[] speed = values(player, Attributes.ATTACK_SPEED, oldMods, newMods);
            double[] damage = config.showDamagePerSecond()
                    ? values(player, Attributes.ATTACK_DAMAGE, oldMods, newMods) : new double[]{0.0, 0.0};
            body.addAll(weaponProfileLines(speed, damage, config));
        }

        body.addAll(durabilityLines(hovered, equipped, config));

        if (slot == EquipmentSlot.MAINHAND) {
            body.addAll(miningProfileLines(hovered, equipped, config));
        }

        body.addAll(enchantmentProfileLines(hovered.getEnchantments(), equipped.getEnchantments(), config));

        return assembleSection(body, config, equipped);
    }

    static List<Component> durabilityLines(ItemStack hovered, ItemStack equipped, GearDiffOptions config) {
        if (!config.showDurability()) return List.of();
        if (!hovered.isDamageableItem() && !equipped.isDamageableItem()) return List.of();
        Component line = durabilityLine(hovered, equipped);
        return line == null ? List.of() : List.of(line);
    }

    static List<Component> enchantmentProfileLines(ItemEnchantments hovered, ItemEnchantments equipped,
                                                   GearDiffOptions config) {
        if (!config.showEnchantments()) return List.of();
        List<Component> lines = new ArrayList<>();
        enchantmentLines(hovered, equipped, lines);
        return lines;
    }

    static List<Component> defenseProfileLines(double[] armor, double[] toughness, int[] before, int[] after,
                                               GearDiffOptions config) {
        if (!config.showDefenseProfile()) return List.of();
        List<Component> lines = new ArrayList<>();
        String[] scenarios = new String[]{"melee", "arrow", "fall"};
        for (int i = 0; i < scenarios.length; i++) {
            double oldDamage = GearAttributeMath.referenceDamage(armor[0], toughness[0], before[i], i == 2);
            double newDamage = GearAttributeMath.referenceDamage(armor[1], toughness[1], after[i], i == 2);
            if (Math.abs(oldDamage - newDamage) > 0.005) {
                lines.add(changeLine(
                        Component.translatable("geardiff.tooltip.damage_" + scenarios[i]),
                        oldDamage,
                        newDamage,
                        newDamage < oldDamage,
                        false,
                        config.showTotals()
                ));
            }
        }
        return lines;
    }

    static List<Component> weaponProfileLines(double[] speed, double[] damage, GearDiffOptions config) {
        List<Component> lines = new ArrayList<>();
        if (config.showDamagePerSecond()) {
            double oldDps = damage[0] * speed[0];
            double newDps = damage[1] * speed[1];
            if (Math.abs(newDps - oldDps) > 0.005) {
                lines.add(changeLine(Component.translatable("geardiff.tooltip.dps"),
                        oldDps, newDps, newDps > oldDps, false, config.showTotals()));
            }
        }
        if (config.showAttackCooldown() && speed[0] > EPSILON && speed[1] > EPSILON) {
            double before = 1.0 / speed[0];
            double after = 1.0 / speed[1];
            if (Math.abs(after - before) > 0.005) {
                lines.add(changeLine(Component.translatable("geardiff.tooltip.cooldown"),
                        before, after, after < before, false, config.showTotals()));
            }
        }
        return lines;
    }

    static List<Component> miningProfileLines(ItemStack hovered, ItemStack equipped, GearDiffOptions config) {
        if (!config.showMiningProfile()
                || !(hovered.has(DataComponents.TOOL) || equipped.has(DataComponents.TOOL))) {
            return List.of();
        }
        List<Component> lines = new ArrayList<>();
        for (Block sample : List.of(Blocks.STONE, Blocks.OBSIDIAN, Blocks.OAK_LOG, Blocks.DIRT, Blocks.COBWEB)) {
            BlockState state = sample.defaultBlockState();
            double before = equipped.getDestroySpeed(state);
            double after = hovered.getDestroySpeed(state);
            if (Math.abs(after - before) > EPSILON) {
                lines.add(changeLine(
                        Component.translatable("geardiff.tooltip.mining_speed", sample.getName()),
                        before, after, after > before, false, config.showTotals()));
            }
            if (state.requiresCorrectToolForDrops()
                    && hovered.isCorrectToolForDrops(state) != equipped.isCorrectToolForDrops(state)) {
                boolean gainsDrops = hovered.isCorrectToolForDrops(state);
                lines.add(Component.literal(" ")
                        .append(Component.translatable(
                                gainsDrops ? "geardiff.tooltip.harvest_gain" : "geardiff.tooltip.harvest_loss",
                                sample.getName()))
                        .withStyle(gainsDrops ? ChatFormatting.GREEN : ChatFormatting.RED));
            }
        }
        return lines;
    }

    static List<Component> assembleSection(List<Component> body, GearDiffOptions config, ItemStack equipped) {
        if (body.isEmpty() && config.hideUnchanged()) return List.of();

        List<Component> section = new ArrayList<>();
        section.add(CommonComponents.EMPTY);
        Component target = equipped.isEmpty()
                ? Component.translatable("geardiff.tooltip.empty_slot") : equipped.getHoverName();
        section.add(Component.translatable("geardiff.tooltip.header", target).withStyle(ChatFormatting.GRAY));
        if (body.isEmpty()) {
            section.add(Component.literal(" ")
                    .append(Component.translatable("geardiff.tooltip.no_change"))
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else {
            section.addAll(body);
        }
        return section;
    }

    private static Map<Holder<Attribute>, List<AttributeModifier>> collect(ItemStack stack, EquipmentSlot slot) {
        Map<Holder<Attribute>, List<AttributeModifier>> map = new LinkedHashMap<>();
        if (!stack.isEmpty()) {
            stack.forEachModifier(slot, (attribute, modifier) ->
                    map.computeIfAbsent(attribute, ignored -> new ArrayList<>()).add(modifier));
        }
        return map;
    }

    private static double[] values(Player player, Holder<Attribute> attribute,
                                   Map<Holder<Attribute>, List<AttributeModifier>> oldMods,
                                   Map<Holder<Attribute>, List<AttributeModifier>> newMods) {
        List<AttributeModifier> oldList = oldMods.getOrDefault(attribute, List.of());
        List<AttributeModifier> newList = newMods.getOrDefault(attribute, List.of());
        Set<Identifier> swapped = new HashSet<>();
        oldList.forEach(modifier -> swapped.add(modifier.id()));
        newList.forEach(modifier -> swapped.add(modifier.id()));
        AttributeInstance instance = player.getAttribute(attribute);
        double base = instance != null ? instance.getBaseValue() : attribute.value().getDefaultValue();
        List<GearAttributeMath.Mod> others = new ArrayList<>();
        if (instance != null) {
            for (AttributeModifier modifier : instance.getModifiers()) {
                if (!swapped.contains(modifier.id())) others.add(toMod(modifier));
            }
        }
        List<GearAttributeMath.Mod> current = new ArrayList<>(others);
        oldList.forEach(modifier -> current.add(toMod(modifier)));
        List<GearAttributeMath.Mod> next = new ArrayList<>(others);
        newList.forEach(modifier -> next.add(toMod(modifier)));
        Attribute value = attribute.value();
        return new double[]{
                value.sanitizeValue(GearAttributeMath.compute(base, current)),
                value.sanitizeValue(GearAttributeMath.compute(base, next))
        };
    }

    private static GearAttributeMath.Mod toMod(AttributeModifier modifier) {
        return new GearAttributeMath.Mod(modifier.operation().id(), modifier.amount());
    }

    static Component attributeLine(Holder<Attribute> attribute, double current, double next, boolean totals) {
        ChatFormatting style = attribute.value().getStyle(next > current);
        boolean better = style == ChatFormatting.BLUE;
        boolean neutral = style != ChatFormatting.BLUE && style != ChatFormatting.RED;
        double scale = !attribute.is(Attributes.KNOCKBACK_RESISTANCE)
                && !attribute.is(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE) ? 1.0 : 10.0;
        Component name = Component.translatable(attribute.value().getDescriptionId());
        boolean percent = scale == 1.0 && Math.abs(current) > EPSILON && Math.abs(current) < 1.0;
        MutableComponent line;
        if (percent) {
            double change = (next / current - 1.0) * 100.0;
            line = Component.literal(" " + GearAttributeMath.signed(change, true) + " ").append(name);
        } else {
            line = Component.literal(" " + GearAttributeMath.signed((next - current) * scale, false) + " ").append(name);
        }
        line.withStyle(neutral ? ChatFormatting.GRAY : (better ? ChatFormatting.GREEN : ChatFormatting.RED));
        if (totals && !percent) {
            line.append(Component.literal(" (" + GearAttributeMath.format(current * scale) + " → "
                            + GearAttributeMath.format(next * scale) + ")")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        return line;
    }

    static Component changeLine(Component name, double current, double next,
                                boolean better, boolean percent, boolean totals) {
        MutableComponent line = Component.literal(" " + GearAttributeMath.signed(next - current, percent) + " ")
                .append(name)
                .withStyle(better ? ChatFormatting.GREEN : ChatFormatting.RED);
        if (totals) {
            line.append(Component.literal(" (" + GearAttributeMath.format(current) + " → "
                            + GearAttributeMath.format(next) + ")")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        return line;
    }

    @Nullable
    static Component durabilityLine(ItemStack hovered, ItemStack equipped) {
        int newLeft = hovered.isDamageableItem() ? hovered.getMaxDamage() - hovered.getDamageValue() : -1;
        int oldLeft = equipped.isDamageableItem() ? equipped.getMaxDamage() - equipped.getDamageValue() : -1;
        if (newLeft == oldLeft) return null;
        String oldText = oldLeft < 0 ? "-" : Integer.toString(oldLeft);
        String newText = newLeft < 0 ? "-" : Integer.toString(newLeft);
        ChatFormatting color = newLeft > oldLeft ? ChatFormatting.GREEN : ChatFormatting.RED;
        return Component.literal(" ")
                .append(Component.translatable("geardiff.tooltip.durability"))
                .append(Component.literal(": " + oldText + " → " + newText))
                .withStyle(color);
    }

    private static void addProtection(ItemStack stack, EquipmentSlot slot, int[] amounts) {
        if (stack == null || stack.isEmpty()) return;
        ItemEnchantments enchantments = stack.getEnchantments();
        for (Holder<Enchantment> enchantment : enchantments.keySet()) {
            int level = enchantments.getLevel(enchantment);
            if (enchantment.is(Enchantments.PROTECTION)) {
                for (int i = 0; i < amounts.length; i++) amounts[i] += level;
            } else if (enchantment.is(Enchantments.PROJECTILE_PROTECTION)) {
                amounts[1] += 2 * level;
            } else if (slot == EquipmentSlot.FEET && enchantment.is(Enchantments.FEATHER_FALLING)) {
                amounts[2] += 3 * level;
            }
        }
    }

    static void enchantmentLines(ItemEnchantments hovered, ItemEnchantments equipped, List<Component> out) {
        Set<Holder<Enchantment>> all = new LinkedHashSet<>(hovered.keySet());
        all.addAll(equipped.keySet());
        for (Holder<Enchantment> enchantment : all) {
            int newLevel = hovered.getLevel(enchantment);
            int oldLevel = equipped.getLevel(enchantment);
            if (newLevel == oldLevel) continue;
            boolean curse = enchantment.is(EnchantmentTags.CURSE);
            boolean gained = newLevel > oldLevel;
            ChatFormatting color = gained != curse ? ChatFormatting.GREEN : ChatFormatting.RED;
            MutableComponent line;
            if (newLevel == 0) {
                line = Component.literal(" - ").append(enchantmentName(enchantment, oldLevel, color));
            } else if (oldLevel == 0) {
                line = Component.literal(" + ").append(enchantmentName(enchantment, newLevel, color));
            } else {
                line = Component.literal(" ")
                        .append(enchantmentName(enchantment, oldLevel, color))
                        .append(Component.literal(" → "))
                        .append(enchantmentName(enchantment, newLevel, color));
            }
            out.add(line.withStyle(color));
        }
    }

    private static Component enchantmentName(Holder<Enchantment> enchantment, int level, ChatFormatting color) {
        return Enchantment.getFullname(enchantment, level).copy().withStyle(color);
    }
}
