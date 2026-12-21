/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FoodTooltipTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static int pngWidth(String path) throws Exception {
        try (InputStream in = FoodTooltipTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path);
            byte[] header = in.readNBytes(24);
            assertEquals(24, header.length, path);
            return ((header[16] & 0xFF) << 24) | ((header[17] & 0xFF) << 16)
                    | ((header[18] & 0xFF) << 8) | (header[19] & 0xFF);
        }
    }

    private static int pngHeight(String path) throws Exception {
        try (InputStream in = FoodTooltipTest.class.getResourceAsStream(path)) {
            assertNotNull(in, path);
            byte[] header = in.readNBytes(24);
            assertEquals(24, header.length, path);
            return ((header[20] & 0xFF) << 24) | ((header[21] & 0xFF) << 16)
                    | ((header[22] & 0xFF) << 8) | (header[23] & 0xFF);
        }
    }

    @Test
    void saturationAndOutlineTexturesExistAtExpectedSizes() throws Exception {
        assertEquals(256, pngWidth("/assets/combatant/textures/icons.png"));
        assertEquals(256, pngHeight("/assets/combatant/textures/icons.png"));
        assertEquals(9, pngWidth("/assets/combatant/textures/gui/sprites/tooltip_hunger_outline.png"));
        assertEquals(9, pngHeight("/assets/combatant/textures/gui/sprites/tooltip_hunger_outline.png"));
        assertEquals("combatant:textures/icons.png", FoodTextures.MOD_ICONS.toString());
        assertEquals("combatant:tooltip_hunger_outline", FoodTextures.HUNGER_OUTLINE_SPRITE.toString());
    }

    @Test
    void foodAndHeartTextureIdentifiersStayInTheirReferences() {
        assertEquals("minecraft:hud/food_empty", FoodTextures.getFoodTexture(false, FoodTextures.FoodType.EMPTY).toString());
        assertEquals("minecraft:hud/food_full_hunger", FoodTextures.getFoodTexture(true, FoodTextures.FoodType.FULL).toString());
        assertEquals("minecraft:hud/food_half", FoodTextures.getFoodTexture(false, FoodTextures.FoodType.HALF).toString());
        assertEquals("minecraft:hud/heart/container_hardcore",
                FoodTextures.getHeartTexture(true, FoodTextures.HeartType.CONTAINER).toString());
        assertEquals("minecraft:hud/heart/full", FoodTextures.getHeartTexture(false, FoodTextures.HeartType.FULL).toString());
    }

    @Test
    void colorHelperMatchesAppleSkinPacking() {
        assertEquals(0xFFFFFFFF, FoodTextures.argbFromRGBA(1f, 1f, 1f, 1f));
        assertEquals(0x7FFFFFFF, FoodTextures.argbFromRGBA(1f, 1f, 1f, 0.5f));
        assertEquals(0xFF102030, FoodTextures.argbFromRGBA(16 / 255f, 32 / 255f, 48 / 255f, 1f));
    }

    @Test
    void tooltipMetricsKeepMultiplierFallbacksAndOverflowText() {
        FoodTooltipOverlay normal = new FoodTooltipOverlay(ItemStack.EMPTY,
                new net.minecraft.world.food.FoodProperties(4, 0.6f, false),
                new net.minecraft.world.food.FoodProperties(8, 1.2f, false), null);
        assertEquals(4, normal.hungerBars());
        assertNull(normal.hungerBarsText());
        assertEquals(1, normal.saturationBars());
        assertNull(normal.saturationBarsText());
        assertTrue(normal.shouldRenderHungerBars());

        FoodTooltipOverlay overflow = new FoodTooltipOverlay(ItemStack.EMPTY,
                new net.minecraft.world.food.FoodProperties(0, 0f, false),
                new net.minecraft.world.food.FoodProperties(30, 0f, false), null);
        assertEquals(1, overflow.hungerBars());
        assertEquals("x15", overflow.hungerBarsText());
        assertEquals(1, overflow.saturationBars());
        assertEquals("x0", overflow.saturationBarsText());

        FoodTooltipOverlay empty = new FoodTooltipOverlay(ItemStack.EMPTY,
                new net.minecraft.world.food.FoodProperties(0, 0f, false),
                new net.minecraft.world.food.FoodProperties(0, 0f, false), null);
        assertFalse(empty.shouldRenderHungerBars());
    }

    @Test
    void foodOutlineRulesMatchReferenceThresholds() {
        assertEquals(FoodTooltipOverlay.FoodOutline.NORMAL,
                FoodTooltipOverlay.FoodOutline.get(8, 8, 0));
        assertEquals(FoodTooltipOverlay.FoodOutline.NORMAL,
                FoodTooltipOverlay.FoodOutline.get(8, 4, 2));
        assertEquals(FoodTooltipOverlay.FoodOutline.EXTRA,
                FoodTooltipOverlay.FoodOutline.get(8, 4, 5));
        assertEquals(FoodTooltipOverlay.FoodOutline.PARTIAL,
                FoodTooltipOverlay.FoodOutline.get(5, 8, 4));
        assertEquals(FoodTooltipOverlay.FoodOutline.MISSING,
                FoodTooltipOverlay.FoodOutline.get(4, 8, 5));
        assertEquals(FoodTooltipOverlay.FoodOutline.NEGATIVE,
                FoodTooltipOverlay.FoodOutline.get(-1, 8, 0));
    }

    @Test
    void ret03AppleSkinResourcesAreOwnedUnderCombatantNamespace() throws Exception {
        try (InputStream in = FoodTooltipTest.class.getResourceAsStream("/assets/combatant/lang/en_us.json")) {
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertFalse(json.contains("use AppleSkin"));
        }
    }
}
