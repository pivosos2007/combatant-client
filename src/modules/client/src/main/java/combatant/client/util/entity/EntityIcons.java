/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Cell lookup for the bundled 16x16 entity-face sheet, shared by HUD and GUI
 * consumers. Unknown entity types resolve to {@code null} so callers can keep
 * their own placeholder instead of borrowing another mod's atlas.
 */
public final class EntityIcons {

    public static final Identifier ATLAS =
            Identifier.fromNamespaceAndPath("combatant", "textures/hud/entities/mob_icons.png");
    public static final int SHEET_WIDTH = 208;
    public static final int SHEET_HEIGHT = 240;
    public static final int CELL_SIZE = 16;

    public record Uv(double u0, double v0, double u1, double v1) {
    }

    private static final Map<String, Uv> BY_ENTITY_ID = new HashMap<>();
    private static final Map<EntityType<?>, Optional<Uv>> BY_TYPE = new IdentityHashMap<>();

    static {
        icon("minecraft:allay", 12, 10);
        icon("minecraft:armadillo", 3, 12);
        icon("minecraft:axolotl", 8, 2);
        icon("minecraft:bat", 12, 6);
        icon("minecraft:bee", 12, 5);
        icon("minecraft:blaze", 12, 0);
        icon("minecraft:bogged", 4, 12);
        icon("minecraft:breeze", 2, 12);
        icon("minecraft:camel", 0, 12);
        icon("minecraft:camel_husk", 0, 12);
        icon("minecraft:cat", 5, 5);
        icon("minecraft:cave_spider", 11, 8);
        icon("minecraft:chicken", 11, 6);
        icon("minecraft:cod", 11, 5);
        icon("minecraft:copper_golem", 0, 9);
        icon("minecraft:cow", 11, 3);
        icon("minecraft:creeper", 11, 0);
        icon("minecraft:dolphin", 7, 10);
        icon("minecraft:donkey", 6, 10);
        icon("minecraft:drowned", 5, 10);
        icon("minecraft:elder_guardian", 4, 10);
        icon("minecraft:ender_dragon", 3, 10);
        icon("minecraft:enderman", 2, 10);
        icon("minecraft:endermite", 1, 10);
        icon("minecraft:evoker", 0, 10);
        icon("minecraft:fox", 10, 9);
        icon("minecraft:frog", 2, 5);
        icon("minecraft:frostbite", 6, 1);
        icon("minecraft:ghast", 10, 8);
        icon("minecraft:giant", 2, 0);
        icon("minecraft:glow_squid", 10, 7);
        icon("minecraft:goat", 10, 6);
        icon("minecraft:guardian", 5, 9);
        icon("minecraft:happy_ghast", 10, 8);
        icon("minecraft:hoglin", 4, 9);
        icon("minecraft:horse", 3, 9);
        icon("minecraft:husk", 2, 9);
        icon("minecraft:illusioner", 1, 9);
        icon("minecraft:iron_golem", 0, 9);
        icon("minecraft:llama", 11, 2);
        icon("minecraft:magma_cube", 7, 8);
        icon("minecraft:mooshroom", 6, 8);
        icon("minecraft:mule", 5, 8);
        icon("minecraft:ocelot", 4, 8);
        icon("minecraft:panda", 1, 8);
        icon("minecraft:parched", 2, 6);
        icon("minecraft:parrot", 7, 5);
        icon("minecraft:phantom", 8, 7);
        icon("minecraft:pig", 8, 6);
        icon("minecraft:piglin", 8, 5);
        icon("minecraft:piglin_brute", 8, 4);
        icon("minecraft:pillager", 8, 3);
        icon("minecraft:polar_bear", 5, 7);
        icon("minecraft:pufferfish", 4, 7);
        icon("minecraft:rabbit", 3, 11);
        icon("minecraft:ravager", 7, 6);
        icon("minecraft:salmon", 7, 1);
        icon("minecraft:sheep", 4, 2);
        icon("minecraft:shulker", 5, 6);
        icon("minecraft:silverfish", 3, 6);
        icon("minecraft:skeleton", 2, 6);
        icon("minecraft:skeleton_horse", 1, 6);
        icon("minecraft:slime", 6, 5);
        icon("minecraft:sniffer", 1, 12);
        icon("minecraft:snow_golem", 3, 7);
        icon("minecraft:spider", 6, 3);
        icon("minecraft:squid", 6, 2);
        icon("minecraft:stray", 6, 1);
        icon("minecraft:strider", 3, 4);
        icon("minecraft:sulfur_cube", 6, 5);
        icon("minecraft:tadpole", 4, 5);
        icon("minecraft:trader_llama", 11, 1);
        icon("minecraft:tropical_fish", 0, 5);
        icon("minecraft:turtle", 5, 4);
        icon("minecraft:vex", 5, 3);
        icon("minecraft:villager", 7, 7);
        icon("minecraft:vindicator", 5, 2);
        icon("minecraft:wandering_trader", 5, 1);
        icon("minecraft:warden", 5, 0);
        icon("minecraft:witch", 1, 3);
        icon("minecraft:wither", 0, 3);
        icon("minecraft:wither_skeleton", 3, 2);
        icon("minecraft:wither_skull", 3, 1);
        icon("minecraft:wolf", 3, 0);
        icon("minecraft:zoglin", 1, 0);
        icon("minecraft:zombie", 2, 0);
        icon("minecraft:zombie_horse", 1, 1);
        icon("minecraft:zombie_villager", 0, 1);
        icon("minecraft:zombified_piglin", 0, 0);
    }

    private EntityIcons() {
    }

    private static void icon(String entityId, int column, int row) {
        double u0 = column * CELL_SIZE / (double) SHEET_WIDTH;
        double v0 = row * CELL_SIZE / (double) SHEET_HEIGHT;
        double u1 = (column + 1) * CELL_SIZE / (double) SHEET_WIDTH;
        double v1 = (row + 1) * CELL_SIZE / (double) SHEET_HEIGHT;
        BY_ENTITY_ID.put(entityId, new Uv(u0, v0, u1, v1));
    }

    public static Uv find(LivingEntity entity) {
        return entity == null ? null : find(entity.getType());
    }

    public static Uv find(EntityType<?> type) {
        if (type == null) return null;
        return BY_TYPE.computeIfAbsent(type, key -> {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(key);
            return Optional.ofNullable(id == null ? null : BY_ENTITY_ID.get(id.toString()));
        }).orElse(null);
    }
}
