/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Portions adapted from AppleSkin 3.0.10 by squeek502 (Unlicense).
 * See THIRD_PARTY_NOTICES.md and THIRD_PARTY_LICENSES/AppleSkin-Unlicense.txt.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

public final class FoodTextures {
    public static final Identifier MOD_ICONS = Identifier.fromNamespaceAndPath("combatant", "textures/icons.png");
    public static final Identifier HUNGER_OUTLINE_SPRITE = Identifier.fromNamespaceAndPath("combatant", "tooltip_hunger_outline");
    public static final Identifier FOOD_EMPTY_HUNGER_TEXTURE = Identifier.withDefaultNamespace("hud/food_empty_hunger");
    public static final Identifier FOOD_HALF_HUNGER_TEXTURE = Identifier.withDefaultNamespace("hud/food_half_hunger");
    public static final Identifier FOOD_FULL_HUNGER_TEXTURE = Identifier.withDefaultNamespace("hud/food_full_hunger");
    public static final Identifier FOOD_EMPTY_TEXTURE = Identifier.withDefaultNamespace("hud/food_empty");
    public static final Identifier FOOD_HALF_TEXTURE = Identifier.withDefaultNamespace("hud/food_half");
    public static final Identifier FOOD_FULL_TEXTURE = Identifier.withDefaultNamespace("hud/food_full");
    public static final Identifier HEART_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container");
    public static final Identifier HEART_HARDCORE_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container_hardcore");
    public static final Identifier HEART_FULL = Identifier.withDefaultNamespace("hud/heart/full");
    public static final Identifier HEART_HARDCORE_FULL = Identifier.withDefaultNamespace("hud/heart/hardcore_full");
    public static final Identifier HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
    public static final Identifier HEART_HARDCORE_HALF = Identifier.withDefaultNamespace("hud/heart/hardcore_half");

    private FoodTextures() { }

    public enum FoodType { EMPTY, HALF, FULL }
    public enum HeartType { CONTAINER, FULL, HALF }

    public static Identifier getFoodTexture(boolean rotten, FoodType type) {
        return switch (type) {
            case EMPTY -> rotten ? FOOD_EMPTY_HUNGER_TEXTURE : FOOD_EMPTY_TEXTURE;
            case HALF -> rotten ? FOOD_HALF_HUNGER_TEXTURE : FOOD_HALF_TEXTURE;
            case FULL -> rotten ? FOOD_FULL_HUNGER_TEXTURE : FOOD_FULL_TEXTURE;
        };
    }

    public static Identifier getHeartTexture(boolean hardcore, HeartType type) {
        return switch (type) {
            case CONTAINER -> hardcore ? HEART_HARDCORE_CONTAINER : HEART_CONTAINER;
            case FULL -> hardcore ? HEART_HARDCORE_FULL : HEART_FULL;
            case HALF -> hardcore ? HEART_HARDCORE_HALF : HEART_HALF;
        };
    }

    public static int argbFromRGBA(float red, float green, float blue, float alpha) {
        return Mth.floor(alpha * 255.0f) << 24
                | Mth.floor(red * 255.0f) << 16
                | Mth.floor(green * 255.0f) << 8
                | Mth.floor(blue * 255.0f);
    }
}
