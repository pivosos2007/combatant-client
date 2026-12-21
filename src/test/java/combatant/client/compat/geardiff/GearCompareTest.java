/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.geardiff;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.item.equipment.Equippable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GearCompareTest {
    private static final List<String> TOOLTIP_KEYS = List.of(
            "geardiff.tooltip.damage_melee",
            "geardiff.tooltip.damage_arrow",
            "geardiff.tooltip.damage_fall",
            "geardiff.tooltip.cooldown",
            "geardiff.tooltip.header",
            "geardiff.tooltip.empty_slot",
            "geardiff.tooltip.no_change",
            "geardiff.tooltip.dps",
            "geardiff.tooltip.durability",
            "geardiff.tooltip.hold_shift",
            "geardiff.tooltip.mining_speed",
            "geardiff.tooltip.harvest_gain",
            "geardiff.tooltip.harvest_loss"
    );

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static String resource(String path) throws Exception {
        try (InputStream stream = Objects.requireNonNull(GearCompareTest.class.getResourceAsStream(path))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static ItemStack stack(Item item, DataComponentMap components) {
        return new ItemStack(Holder.direct(item, components));
    }

    private static ItemStack equippable(Item item, EquipmentSlot slot) {
        Equippable equippable = new Equippable(slot, null, Optional.empty(), Optional.empty(),
                Optional.empty(), false, false, false, false, false, null);
        return stack(item, DataComponentMap.builder().set(DataComponents.EQUIPPABLE, equippable).build());
    }

    @Test
    void targetSlotSelectsArmorAndOffhandAndMainhandToolsOrWeapons() {
        assertEquals(EquipmentSlot.HEAD, GearCompare.targetSlot(equippable(Items.DIAMOND_HELMET, EquipmentSlot.HEAD)));
        assertEquals(EquipmentSlot.CHEST, GearCompare.targetSlot(equippable(Items.DIAMOND_CHESTPLATE, EquipmentSlot.CHEST)));
        assertEquals(EquipmentSlot.LEGS, GearCompare.targetSlot(equippable(Items.DIAMOND_LEGGINGS, EquipmentSlot.LEGS)));
        assertEquals(EquipmentSlot.FEET, GearCompare.targetSlot(equippable(Items.DIAMOND_BOOTS, EquipmentSlot.FEET)));
        assertEquals(EquipmentSlot.OFFHAND, GearCompare.targetSlot(equippable(Items.SHIELD, EquipmentSlot.OFFHAND)));
        assertEquals(EquipmentSlot.MAINHAND, GearCompare.targetSlot(stack(Items.DIAMOND_SWORD,
                DataComponentMap.builder().set(DataComponents.WEAPON, new Weapon(1)).build())));
        assertEquals(EquipmentSlot.MAINHAND, GearCompare.targetSlot(stack(Items.DIAMOND_PICKAXE,
                DataComponentMap.builder().set(DataComponents.TOOL, new Tool(List.of(), 1f, 1, true)).build())));
        assertNull(GearCompare.targetSlot(ItemStack.EMPTY));
        assertNull(GearCompare.targetSlot(stack(Items.APPLE, DataComponentMap.EMPTY)));
    }

    @Test
    void geardiffTooltipTranslationsExistInBothLanguages() throws Exception {
        for (String language : List.of("en_us", "ru_ru")) {
            JsonObject json = JsonParser.parseString(resource("/assets/combatant/lang/" + language + ".json"))
                    .getAsJsonObject();
            for (String key : TOOLTIP_KEYS) {
                assertTrue(json.has(key), language + " missing " + key);
                assertTrue(!json.get(key).getAsString().isBlank(), language + " blank " + key);
            }
        }
    }

    @Test
    void externalGeardiffRuntimeIsNotPresent() {
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.fnt.geardiff.AttributeMath"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("com.fnt.geardiff.GearDiffConfig"));
    }
}
