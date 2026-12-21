/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.geardiff;

import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class GearAttributes {
    private GearAttributes() { }

    public static double current(LivingEntity entity, Holder<Attribute> attribute) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) return attribute.value().getDefaultValue();
        Map<Identifier, GearAttributeMath.Mod> active = new LinkedHashMap<>();
        for (AttributeModifier modifier : instance.getModifiers()) active.put(modifier.id(), toMod(modifier));
        return attribute.value().sanitizeValue(GearAttributeMath.afterSwap(instance.getBaseValue(), active,
                Set.of(), Map.of()));
    }

    public static double afterSwap(LivingEntity entity, EquipmentSlot slot, ItemStack replacement,
                                   Holder<Attribute> attribute) {
        AttributeInstance instance = entity.getAttribute(attribute);
        double base = instance == null ? attribute.value().getDefaultValue() : instance.getBaseValue();
        Map<Identifier, GearAttributeMath.Mod> active = new LinkedHashMap<>();
        if (instance != null) {
            for (AttributeModifier modifier : instance.getModifiers()) active.put(modifier.id(), toMod(modifier));
        }
        Map<Identifier, GearAttributeMath.Mod> removed = collect(entity.getItemBySlot(slot), slot, attribute);
        Map<Identifier, GearAttributeMath.Mod> added = collect(replacement, slot, attribute);
        return attribute.value().sanitizeValue(GearAttributeMath.afterSwap(base, active, removed.keySet(), added));
    }

    private static Map<Identifier, GearAttributeMath.Mod> collect(ItemStack stack, EquipmentSlot slot,
                                                                  Holder<Attribute> attribute) {
        Map<Identifier, GearAttributeMath.Mod> modifiers = new LinkedHashMap<>();
        if (stack != null && !stack.isEmpty()) {
            stack.forEachModifier(slot, (candidate, modifier) -> {
                if (candidate.is(attribute)) modifiers.put(modifier.id(), toMod(modifier));
            });
        }
        return modifiers;
    }

    private static GearAttributeMath.Mod toMod(AttributeModifier modifier) {
        return new GearAttributeMath.Mod(modifier.operation().id(), modifier.amount());
    }
}
