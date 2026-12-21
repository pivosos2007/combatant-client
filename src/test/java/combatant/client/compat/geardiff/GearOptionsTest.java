/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.geardiff;

import com.mojang.serialization.Lifecycle;
import combatant.client.config.ConfigTestSupport;
import combatant.client.config.SettingDef;
import combatant.client.config.subsystem.GearDiffSettings;
import combatant.client.config.values.ConfigValue;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.util.item.GearAttributeMath;
import combatant.client.util.item.GearAttributes;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GearOptionsTest {
    @TempDir
    Path directory;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void settingsMapEveryOptionIntoComparisonSnapshot() throws Exception {
        ClientRuntime.markActive("GearOptionsTest setup");
        FailureIsolation.clearSession();
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            GearDiffSettings settings = GearDiffSettings.get();
            List<SettingDef> defs = settings.getSettingDefs();
            Map<String, Object> original = snapshot(defs);
            try {
                List<OptionCase> cases = List.of(
                        new OptionCase("enabled", true, GearDiffOptions::enabled),
                        new OptionCase("requireShift", false, GearDiffOptions::requireShift),
                        new OptionCase("compareWithEmptySlot", true, GearDiffOptions::compareWithEmptySlot),
                        new OptionCase("showTotals", true, GearDiffOptions::showTotals),
                        new OptionCase("showDamagePerSecond", true, GearDiffOptions::showDamagePerSecond),
                        new OptionCase("showAttackCooldown", true, GearDiffOptions::showAttackCooldown),
                        new OptionCase("showMiningProfile", true, GearDiffOptions::showMiningProfile),
                        new OptionCase("showDefenseProfile", true, GearDiffOptions::showDefenseProfile),
                        new OptionCase("showDurability", true, GearDiffOptions::showDurability),
                        new OptionCase("showEnchantments", true, GearDiffOptions::showEnchantments),
                        new OptionCase("hideUnchanged", false, GearDiffOptions::hideUnchanged)
                );
                for (OptionCase option : cases) {
                    assertEquals(option.defaultValue, option.getter.apply(settings.options()), option.id);
                    set(defs, option.id, !option.defaultValue);
                    assertEquals(!option.defaultValue, option.getter.apply(settings.options()), option.id);
                    set(defs, option.id, option.defaultValue);
                }
                set(defs, "enabled", false);
                assertTrue(defs.stream().filter(def -> "enabled".equals(def.id()))
                        .allMatch(def -> def.value().isVisible()));
                assertTrue(defs.stream().filter(def -> !"enabled".equals(def.id()))
                        .noneMatch(def -> def.value().isVisible()));
                set(defs, "enabled", true);
                assertTrue(defs.stream().allMatch(def -> def.value().isVisible()));
            } finally {
                restore(defs, original);
                ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
                FailureIsolation.clearSession();
            }
        }
    }

    @Test
    void comparisonGateHonorsEnabledShiftAndEmptySlotOptions() {
        GearDiffOptions defaults = defaults();
        assertEquals(GearCompare.Gate.SHOW,
                GearCompare.gate(defaults, true, true, true, false, false, true));

        GearDiffOptions disabled = toggle(defaults, "enabled");
        assertEquals(GearCompare.Gate.SKIP,
                GearCompare.gate(disabled, true, true, true, false, false, true));
        assertEquals(GearCompare.Gate.SKIP,
                GearCompare.gate(defaults, false, true, true, false, false, true));
        assertEquals(GearCompare.Gate.SKIP,
                GearCompare.gate(defaults, true, false, true, false, false, true));
        assertEquals(GearCompare.Gate.SKIP,
                GearCompare.gate(defaults, true, true, false, false, false, true));
        assertEquals(GearCompare.Gate.SKIP,
                GearCompare.gate(defaults, true, true, true, true, false, true));

        GearDiffOptions shiftRequired = toggle(defaults, "requireShift");
        assertEquals(GearCompare.Gate.HOLD_SHIFT,
                GearCompare.gate(shiftRequired, true, true, true, false, false, false));
        assertEquals(GearCompare.Gate.SHOW,
                GearCompare.gate(shiftRequired, true, true, true, false, false, true));

        GearDiffOptions emptySlotDisabled = toggle(defaults, "compareWithEmptySlot");
        assertEquals(GearCompare.Gate.SKIP,
                GearCompare.gate(emptySlotDisabled, true, true, true, false, true, true));
        assertEquals(GearCompare.Gate.SHOW,
                GearCompare.gate(emptySlotDisabled, true, true, true, false, false, true));

        List<Component> hint = GearCompare.shiftHint();
        assertEquals(2, hint.size());
        assertEquals("", text(hint.get(0)));
        assertTrue(text(hint.get(1)).contains("geardiff.tooltip.hold_shift"));
        assertEquals(TextColor.DARK_GRAY.getValue(), hint.get(1).getStyle().getColor().getValue());
    }

    @Test
    void totalsOptionChangesAttributeAndChangeLineOutput() {
        Component change = GearCompare.changeLine(Component.literal("stat"), 4.0, 6.0, true, false, false);
        assertEquals(" +2 stat", text(change));
        assertEquals(TextColor.GREEN.getValue(), change.getStyle().getColor().getValue());
        Component changeTotals = GearCompare.changeLine(Component.literal("stat"), 4.0, 6.0, true, false, true);
        assertTrue(text(changeTotals).contains("(4 → 6)"));

        Component percent = GearCompare.changeLine(Component.literal("rate"), 1.0, 1.5, true, true, true);
        assertTrue(text(percent).contains("+0.5% rate"));
        assertTrue(text(percent).contains("(1 → 1.5)"));

        String armorName = Attributes.ARMOR.value().getDescriptionId();
        Component attribute = GearCompare.attributeLine(Attributes.ARMOR, 5.0, 8.0, false);
        assertTrue(text(attribute).contains("+3 " + armorName));
        assertFalse(text(attribute).contains("→"));
        assertEquals(TextColor.GREEN.getValue(), attribute.getStyle().getColor().getValue());
        Component attributeTotals = GearCompare.attributeLine(Attributes.ARMOR, 5.0, 8.0, true);
        assertTrue(text(attributeTotals).contains("(5 → 8)"));
        Component worse = GearCompare.attributeLine(Attributes.ARMOR, 8.0, 5.0, false);
        assertEquals(TextColor.RED.getValue(), worse.getStyle().getColor().getValue());

        Component fractional = GearCompare.attributeLine(Attributes.MOVEMENT_SPEED, 0.1, 0.15, true);
        assertTrue(text(fractional).contains("+50%"));
        assertFalse(text(fractional).contains("→"), "percent attribute lines do not append raw totals");
    }

    @Test
    void weaponOptionsEmitDpsAndCooldownLines() {
        GearDiffOptions defaults = defaults();
        List<Component> both = GearCompare.weaponProfileLines(
                new double[]{1.6, 1.2}, new double[]{7.0, 10.0}, defaults);
        assertEquals(2, both.size());
        assertTrue(text(both.get(0)).contains("geardiff.tooltip.dps"));
        assertTrue(text(both.get(0)).contains("+0.8"));
        assertTrue(text(both.get(0)).contains("(11.2 → 12)"));
        assertEquals(TextColor.GREEN.getValue(), both.get(0).getStyle().getColor().getValue());
        assertTrue(text(both.get(1)).contains("geardiff.tooltip.cooldown"));
        assertTrue(text(both.get(1)).contains("+0.21"));
        assertEquals(TextColor.RED.getValue(), both.get(1).getStyle().getColor().getValue());

        List<Component> noDps = GearCompare.weaponProfileLines(
                new double[]{1.6, 1.2}, new double[]{7.0, 10.0}, toggle(defaults, "showDamagePerSecond"));
        assertEquals(1, noDps.size());
        assertTrue(text(noDps.get(0)).contains("geardiff.tooltip.cooldown"));
        List<Component> noCooldown = GearCompare.weaponProfileLines(
                new double[]{1.6, 1.2}, new double[]{7.0, 10.0}, toggle(defaults, "showAttackCooldown"));
        assertEquals(1, noCooldown.size());
        assertTrue(text(noCooldown.get(0)).contains("geardiff.tooltip.dps"));
        assertTrue(GearCompare.weaponProfileLines(new double[]{1.6, 1.6}, new double[]{7.0, 7.0},
                defaults).isEmpty());
        assertTrue(GearCompare.weaponProfileLines(new double[]{0.0, 0.0}, new double[]{0.0, 0.0},
                defaults).isEmpty());
    }

    @Test
    void defenseOptionEmitsAllScenariosAndHonorsSwitch() {
        GearDiffOptions defaults = defaults();
        double[] armor = {10.0, 14.0};
        double[] toughness = {0.0, 0.0};
        int[] before = {0, 0, 0};
        int[] after = {4, 4, 4};
        List<Component> lines = GearCompare.defenseProfileLines(armor, toughness, before, after, defaults);
        assertEquals(3, lines.size());
        assertTrue(lines.stream().anyMatch(line -> text(line).contains("geardiff.tooltip.damage_melee")));
        assertTrue(lines.stream().anyMatch(line -> text(line).contains("geardiff.tooltip.damage_arrow")));
        assertTrue(lines.stream().anyMatch(line -> text(line).contains("geardiff.tooltip.damage_fall")));
        assertTrue(lines.stream().allMatch(line -> line.getStyle().getColor().getValue()
                == TextColor.GREEN.getValue()));
        assertTrue(lines.stream().allMatch(line -> text(line).contains("→")));
        assertTrue(GearCompare.defenseProfileLines(armor, toughness, before, after,
                toggle(defaults, "showDefenseProfile")).isEmpty());
        assertTrue(GearCompare.defenseProfileLines(new double[]{10.0, 10.0}, toughness, before, before,
                defaults).isEmpty());
        GearDiffOptions noTotals = toggle(defaults, "showTotals");
        assertTrue(GearCompare.defenseProfileLines(armor, toughness, before, after, noTotals)
                .stream().noneMatch(line -> text(line).contains("→")));
    }

    @Test
    void miningOptionEmitsSpeedAndHarvestLinesAndHonorsSwitch() {
        GearDiffOptions defaults = defaults();
        HolderSet<Block> obsidian = HolderSet.direct(Blocks.OBSIDIAN.builtInRegistryHolder());
        ItemStack diamondPickaxe = stack(Items.DIAMOND_PICKAXE,
                DataComponentMap.builder()
                        .set(DataComponents.TOOL, new Tool(
                                List.of(Tool.Rule.minesAndDrops(obsidian, 8.0f)), 8.0f, 1, true))
                        .build());
        ItemStack woodenPickaxe = stack(Items.WOODEN_PICKAXE,
                DataComponentMap.builder()
                        .set(DataComponents.TOOL, new Tool(List.of(), 2.0f, 1, true))
                        .build());
        List<Component> lines = GearCompare.miningProfileLines(diamondPickaxe, woodenPickaxe, defaults);
        assertFalse(lines.isEmpty());
        assertTrue(lines.stream().anyMatch(line -> text(line).contains("geardiff.tooltip.mining_speed")));
        assertTrue(lines.stream().anyMatch(line -> text(line).contains("geardiff.tooltip.harvest_gain")));
        assertTrue(GearCompare.miningProfileLines(diamondPickaxe, woodenPickaxe,
                toggle(defaults, "showMiningProfile")).isEmpty());
        assertTrue(GearCompare.miningProfileLines(
                stack(Items.APPLE, DataComponentMap.EMPTY),
                stack(Items.BREAD, DataComponentMap.EMPTY),
                defaults).isEmpty());
        assertTrue(GearCompare.miningProfileLines(diamondPickaxe, woodenPickaxe,
                toggle(defaults, "showTotals")).stream().noneMatch(line -> text(line).contains("→")));
    }

    @Test
    void durabilityOptionComparesRemainingDurabilityAndHonorsSwitch() {
        GearDiffOptions defaults = defaults();
        ItemStack hovered = stack(Items.DIAMOND_SWORD, DataComponentMap.builder()
                .set(DataComponents.MAX_DAMAGE, 100)
                .set(DataComponents.DAMAGE, 10)
                .build());
        ItemStack equipped = stack(Items.DIAMOND_SWORD, DataComponentMap.builder()
                .set(DataComponents.MAX_DAMAGE, 100)
                .set(DataComponents.DAMAGE, 30)
                .build());
        List<Component> lines = GearCompare.durabilityLines(hovered, equipped, defaults);
        assertEquals(1, lines.size());
        assertTrue(text(lines.get(0)).contains("geardiff.tooltip.durability"));
        assertTrue(text(lines.get(0)).contains("70 → 90"));
        assertEquals(TextColor.GREEN.getValue(), lines.get(0).getStyle().getColor().getValue());
        assertTrue(GearCompare.durabilityLines(hovered, equipped,
                toggle(defaults, "showDurability")).isEmpty());
        ItemStack sameDamage = stack(Items.DIAMOND_SWORD, DataComponentMap.builder()
                .set(DataComponents.MAX_DAMAGE, 100)
                .set(DataComponents.DAMAGE, 10)
                .build());
        assertTrue(GearCompare.durabilityLines(hovered, sameDamage, defaults).isEmpty());
        assertTrue(GearCompare.durabilityLines(
                stack(Items.APPLE, DataComponentMap.EMPTY),
                stack(Items.BREAD, DataComponentMap.EMPTY),
                defaults).isEmpty());
    }

    @Test
    void enchantmentOptionEmitsGainLossAndLevelChangeLines() {
        GearDiffOptions defaults = defaults();
        Holder<Enchantment> shared = directEnchantment("Shared");
        Holder<Enchantment> gained = directEnchantment("Gained");
        Holder<Enchantment> lost = directEnchantment("Lost");
        ItemEnchantments.Mutable hovered = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        hovered.set(shared, 2);
        hovered.set(gained, 1);
        ItemEnchantments.Mutable equipped = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        equipped.set(shared, 1);
        equipped.set(lost, 2);
        List<Component> lines = GearCompare.enchantmentProfileLines(
                hovered.toImmutable(), equipped.toImmutable(), defaults);
        assertEquals(3, lines.size());
        assertTrue(lines.stream().anyMatch(line -> text(line).contains("Shared")));
        assertTrue(lines.stream().anyMatch(line -> text(line).contains(" + Gained")));
        assertTrue(lines.stream().anyMatch(line -> text(line).contains(" - Lost")));
        assertTrue(lines.stream().anyMatch(line -> text(line).contains("→")));
        assertTrue(lines.stream().anyMatch(line -> line.getStyle().getColor().getValue()
                == TextColor.GREEN.getValue()));
        assertTrue(lines.stream().anyMatch(line -> line.getStyle().getColor().getValue()
                == TextColor.RED.getValue()));
        assertTrue(GearCompare.enchantmentProfileLines(hovered.toImmutable(), equipped.toImmutable(),
                toggle(defaults, "showEnchantments")).isEmpty());
        assertTrue(GearCompare.enchantmentProfileLines(ItemEnchantments.EMPTY, ItemEnchantments.EMPTY,
                defaults).isEmpty());
    }

    @Test
    void hideUnchangedControlsEmptySectionAndKeepsHeaderForChangedBody() {
        GearDiffOptions defaults = defaults();
        GearDiffOptions hidden = toggle(defaults, "hideUnchanged");
        assertTrue(GearCompare.assembleSection(List.of(), hidden, ItemStack.EMPTY).isEmpty());
        List<Component> unchanged = GearCompare.assembleSection(List.of(), defaults, ItemStack.EMPTY);
        assertEquals(3, unchanged.size());
        assertEquals("", text(unchanged.get(0)));
        assertTrue(text(unchanged.get(1)).contains("geardiff.tooltip.header"));
        assertTrue(text(unchanged.get(1)).contains("geardiff.tooltip.empty_slot"));
        assertTrue(text(unchanged.get(2)).contains("geardiff.tooltip.no_change"));
        assertEquals(TextColor.DARK_GRAY.getValue(), unchanged.get(2).getStyle().getColor().getValue());

        List<Component> changed = GearCompare.assembleSection(List.of(Component.literal(" changed")),
                hidden, ItemStack.EMPTY);
        assertEquals(3, changed.size());
        assertEquals(" changed", text(changed.get(2)));
    }

    @Test
    void sharedAttributeUtilitiesLiveOutsideTheStandaloneTooltipComparison() {
        assertEquals("combatant.client.util.item.GearAttributes", GearAttributes.class.getName());
        assertEquals("combatant.client.util.item.GearAttributeMath", GearAttributeMath.class.getName());
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("combatant.client.compat.geardiff.GearAttributes"));
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("combatant.client.compat.geardiff.GearAttributeMath"));
    }

    private record OptionCase(String id, boolean defaultValue, Function<GearDiffOptions, Boolean> getter) {
    }

    private static GearDiffOptions defaults() {
        return new GearDiffOptions(true, false, true, true, true, true, true, true, true, true, false);
    }

    private static ItemStack stack(Item item, DataComponentMap components) {
        return new ItemStack(Holder.direct(item, components));
    }

    private static GearDiffOptions toggle(GearDiffOptions o, String field) {
        return switch (field) {
            case "enabled" -> new GearDiffOptions(!o.enabled(), o.requireShift(), o.compareWithEmptySlot(),
                    o.showTotals(), o.showDamagePerSecond(), o.showAttackCooldown(), o.showMiningProfile(),
                    o.showDefenseProfile(), o.showDurability(), o.showEnchantments(), o.hideUnchanged());
            case "requireShift" -> new GearDiffOptions(o.enabled(), !o.requireShift(), o.compareWithEmptySlot(),
                    o.showTotals(), o.showDamagePerSecond(), o.showAttackCooldown(), o.showMiningProfile(),
                    o.showDefenseProfile(), o.showDurability(), o.showEnchantments(), o.hideUnchanged());
            case "compareWithEmptySlot" -> new GearDiffOptions(o.enabled(), o.requireShift(), !o.compareWithEmptySlot(),
                    o.showTotals(), o.showDamagePerSecond(), o.showAttackCooldown(), o.showMiningProfile(),
                    o.showDefenseProfile(), o.showDurability(), o.showEnchantments(), o.hideUnchanged());
            case "showTotals" -> new GearDiffOptions(o.enabled(), o.requireShift(), o.compareWithEmptySlot(),
                    !o.showTotals(), o.showDamagePerSecond(), o.showAttackCooldown(), o.showMiningProfile(),
                    o.showDefenseProfile(), o.showDurability(), o.showEnchantments(), o.hideUnchanged());
            case "showDamagePerSecond" -> new GearDiffOptions(o.enabled(), o.requireShift(), o.compareWithEmptySlot(),
                    o.showTotals(), !o.showDamagePerSecond(), o.showAttackCooldown(), o.showMiningProfile(),
                    o.showDefenseProfile(), o.showDurability(), o.showEnchantments(), o.hideUnchanged());
            case "showAttackCooldown" -> new GearDiffOptions(o.enabled(), o.requireShift(), o.compareWithEmptySlot(),
                    o.showTotals(), o.showDamagePerSecond(), !o.showAttackCooldown(), o.showMiningProfile(),
                    o.showDefenseProfile(), o.showDurability(), o.showEnchantments(), o.hideUnchanged());
            case "showMiningProfile" -> new GearDiffOptions(o.enabled(), o.requireShift(), o.compareWithEmptySlot(),
                    o.showTotals(), o.showDamagePerSecond(), o.showAttackCooldown(), !o.showMiningProfile(),
                    o.showDefenseProfile(), o.showDurability(), o.showEnchantments(), o.hideUnchanged());
            case "showDefenseProfile" -> new GearDiffOptions(o.enabled(), o.requireShift(), o.compareWithEmptySlot(),
                    o.showTotals(), o.showDamagePerSecond(), o.showAttackCooldown(), o.showMiningProfile(),
                    !o.showDefenseProfile(), o.showDurability(), o.showEnchantments(), o.hideUnchanged());
            case "showDurability" -> new GearDiffOptions(o.enabled(), o.requireShift(), o.compareWithEmptySlot(),
                    o.showTotals(), o.showDamagePerSecond(), o.showAttackCooldown(), o.showMiningProfile(),
                    o.showDefenseProfile(), !o.showDurability(), o.showEnchantments(), o.hideUnchanged());
            case "showEnchantments" -> new GearDiffOptions(o.enabled(), o.requireShift(), o.compareWithEmptySlot(),
                    o.showTotals(), o.showDamagePerSecond(), o.showAttackCooldown(), o.showMiningProfile(),
                    o.showDefenseProfile(), o.showDurability(), !o.showEnchantments(), o.hideUnchanged());
            case "hideUnchanged" -> new GearDiffOptions(o.enabled(), o.requireShift(), o.compareWithEmptySlot(),
                    o.showTotals(), o.showDamagePerSecond(), o.showAttackCooldown(), o.showMiningProfile(),
                    o.showDefenseProfile(), o.showDurability(), o.showEnchantments(), !o.hideUnchanged());
            default -> throw new IllegalArgumentException(field);
        };
    }

    private static Holder<Enchantment> directEnchantment(String name) {
        Enchantment.EnchantmentDefinition definition = Enchantment.definition(
                HolderSet.empty(),
                1,
                5,
                Enchantment.constantCost(1),
                Enchantment.constantCost(1),
                1,
                EquipmentSlotGroup.ANY
        );
        return Holder.direct(new Enchantment(
                Component.literal(name), definition, HolderSet.empty(), DataComponentMap.EMPTY));
    }

    private static String text(Component component) {
        if (component == null) return "";
        StringBuilder out = new StringBuilder();
        if (component.getContents() instanceof PlainTextContents plain) {
            out.append(plain.text());
        } else if (component.getContents() instanceof TranslatableContents translatable) {
            out.append(translatable.getKey());
            Object[] args = translatable.getArgs();
            if (args != null && args.length > 0) {
                out.append('[');
                for (int i = 0; i < args.length; i++) {
                    if (i > 0) out.append(',');
                    Object arg = args[i];
                    if (arg instanceof Component child) out.append(text(child));
                    else out.append(arg);
                }
                out.append(']');
            }
        }
        for (Component sibling : component.getSiblings()) {
            out.append(text(sibling));
        }
        return out.toString();
    }

    private static Map<String, Object> snapshot(List<SettingDef> defs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (SettingDef def : defs) {
            if (def.value() != null) out.put(def.id(), def.value().get());
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static void set(List<SettingDef> defs, String id, Object value) {
        SettingDef def = defs.stream().filter(candidate -> id.equals(candidate.id())).findFirst().orElseThrow();
        ConfigValue<Object> configValue = (ConfigValue<Object>) def.value();
        assertTrue(configValue.set(value).isApplied(), id);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void restore(List<SettingDef> defs, Map<String, Object> originals) {
        for (SettingDef def : defs) {
            if (def.value() == null || !originals.containsKey(def.id())) continue;
            ConfigValue value = def.value();
            value.set(originals.get(def.id()));
        }
    }
}
