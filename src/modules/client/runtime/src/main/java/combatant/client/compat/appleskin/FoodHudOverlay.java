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

import combatant.client.config.subsystem.AppleSkinConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class FoodHudOverlay {
    public static final FoodHudOverlay INSTANCE = new FoodHudOverlay();

    private float unclampedFlashAlpha;
    private float flashAlpha;
    private byte alphaDir = 1;
    private final OffsetsCache barOffsets = new OffsetsCache();
    private final HeldFoodCache heldFood = new HeldFoodCache();

    private FoodHudOverlay() { }

    public void reset() {
        resetFlash();
        barOffsets.reset();
        heldFood.reset();
    }

    public void onClientTick() {
        AppleSkinConfig config = AppleSkinConfig.get();
        if (!AppleSkinIntegration.permitsDisplay(combatant.client.runtime.ClientRuntime.state())) {
            resetFlash();
            return;
        }
        unclampedFlashAlpha += alphaDir * 0.125f;
        if (unclampedFlashAlpha >= 1.5f) {
            alphaDir = -1;
        } else if (unclampedFlashAlpha <= -0.5f) {
            alphaDir = 1;
        }
        flashAlpha = Math.max(0.0f, Math.min(1.0f, unclampedFlashAlpha)) * config.maxHudOverlayFlashAlpha();
    }

    public void resetFlash() {
        unclampedFlashAlpha = 0.0f;
        flashAlpha = 0.0f;
        alphaDir = 1;
    }

    private static int guiTicks(Minecraft mc) {
        return mc.gui.hud.getGuiTicks();
    }

    public void onPreRenderFood(GuiGraphicsExtractor context, Player player, int top, int right) {
        if (player == null || context == null) return;
        if (!AppleSkinIntegration.showVanillaHud()) return;
        AppleSkinConfig config = AppleSkinConfig.get();
        if (!config.showFoodExhaustionHudUnderlay()) return;
        float exhaustion = FoodExhaustion.get(player);
        drawExhaustionOverlay(context, exhaustion, right, top, 1.0f);
    }

    public void onPostRenderFood(GuiGraphicsExtractor context, Player player, int top, int right) {
        if (player == null || context == null) return;
        if (!AppleSkinIntegration.showVanillaHud()) return;
        AppleSkinConfig config = AppleSkinConfig.get();
        if (!shouldRenderAnyOverlays(config)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gui == null || mc.gui.hud == null) return;

        FoodData stats = player.getFoodData();
        float saturationLevel = stats.getSaturationLevel();
        boolean drawSaturation = config.showSaturationHudOverlay();
        int ticks = guiTicks(mc);
        if (drawSaturation) {
            drawSaturationOverlay(context, player, 0.0f, saturationLevel, mc, right, top, 1.0f, ticks);
        }

        FoodHelper.QueriedFoodResult result = heldFood.result(ticks, player);
        if (result == null) {
            resetFlash();
            return;
        }
        if (!config.showFoodValuesHudOverlay()) return;
        int foodHunger = result.modifiedFoodComponent().nutrition();
        float foodSaturationIncrement = result.modifiedFoodComponent().saturation();
        drawHungerOverlay(context, player, foodHunger, stats.getFoodLevel(), mc, right, top,
                flashAlpha, FoodHelper.isRotten(result.consumableComponent()), ticks);
        int newFoodValue = stats.getFoodLevel() + foodHunger;
        float newSaturationValue = stats.getSaturationLevel() + foodSaturationIncrement;
        if (drawSaturation) {
            float saturationGained = newSaturationValue > newFoodValue
                    ? newFoodValue - stats.getSaturationLevel() : foodSaturationIncrement;
            drawSaturationOverlay(context, player, saturationGained, saturationLevel, mc, right, top,
                    flashAlpha, ticks);
        }
    }

    public void onPostRenderHealth(GuiGraphicsExtractor context, Player player, int left, int top, int lines,
                                   int regeneratingHeartIndex, float maxHealth, int lastHealth, int health,
                                   int absorption, boolean blinking) {
        if (player == null || context == null) return;
        if (!AppleSkinIntegration.showVanillaHud()) return;
        AppleSkinConfig config = AppleSkinConfig.get();
        if (!shouldRenderAnyOverlays(config)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gui == null || mc.gui.hud == null) return;
        int ticks = guiTicks(mc);
        FoodHelper.QueriedFoodResult result = heldFood.result(ticks, player);
        if (result == null) {
            resetFlash();
            return;
        }
        if (!shouldShowEstimatedHealth(player, config, ticks, mc)) return;
        float foodHealthIncrement = FoodHelper.getEstimatedHealthIncrement(player,
                new ConsumableFood(result.modifiedFoodComponent(), result.consumableComponent()));
        float currentHealth = player.getHealth();
        float modifiedHealth = Math.min(currentHealth + foodHealthIncrement, player.getMaxHealth());
        if (currentHealth < modifiedHealth) {
            drawHealthOverlay(context, player, currentHealth, modifiedHealth, mc, left, top, flashAlpha, ticks);
        }
    }

    public AppleSkinIntegration.HealthPreview healthPreview(@Nullable Player player) {
        if (player == null || !AppleSkinIntegration.showVanillaHud()) {
            return AppleSkinIntegration.HealthPreview.NONE;
        }
        AppleSkinConfig config = AppleSkinConfig.get();
        if (!shouldRenderAnyOverlays(config)) return AppleSkinIntegration.HealthPreview.NONE;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gui == null || mc.gui.hud == null) return AppleSkinIntegration.HealthPreview.NONE;
        int ticks = guiTicks(mc);
        FoodHelper.QueriedFoodResult result = heldFood.result(ticks, player);
        if (result == null) {
            resetFlash();
            return AppleSkinIntegration.HealthPreview.NONE;
        }
        if (!shouldShowEstimatedHealth(player, config, ticks, mc)) {
            return AppleSkinIntegration.HealthPreview.NONE;
        }
        float foodHealthIncrement = FoodHelper.getEstimatedHealthIncrement(player,
                new ConsumableFood(result.modifiedFoodComponent(), result.consumableComponent()));
        float currentHealth = player.getHealth();
        float modifiedHealth = Math.min(currentHealth + foodHealthIncrement, player.getMaxHealth());
        if (currentHealth >= modifiedHealth) return AppleSkinIntegration.HealthPreview.NONE;
        return new AppleSkinIntegration.HealthPreview(modifiedHealth, flashAlpha);
    }

    private static boolean shouldRenderAnyOverlays(AppleSkinConfig config) {
        return config.showFoodValuesHudOverlay() || config.showSaturationHudOverlay()
                || config.showFoodHealthHudOverlay();
    }

    private boolean shouldShowEstimatedHealth(Player player, AppleSkinConfig config, int guiTicks, Minecraft mc) {
        if (!config.showFoodHealthHudOverlay()) return false;
        if (barOffsets.healthBarOffsets(guiTicks, player).isEmpty()) return false;
        FoodData stats = player.getFoodData();
        if (player.level() == null || player.level().getDifficulty() == Difficulty.PEACEFUL) return false;
        if (stats.getFoodLevel() >= 18) return false;
        if (player.hasEffect(MobEffects.POISON)) return false;
        if (player.hasEffect(MobEffects.WITHER)) return false;
        return !player.hasEffect(MobEffects.REGENERATION);
    }

    private void drawSaturationOverlay(GuiGraphicsExtractor context, Player player, float saturationGained,
                                       float saturationLevel, Minecraft mc, int right, int top,
                                       float alpha, int guiTicks) {
        if (saturationLevel + saturationGained < 0.0f) return;
        int alphaColor = FoodTextures.argbFromRGBA(1.0f, 1.0f, 1.0f, alpha);
        float modifiedSaturation = Math.max(0.0f, Math.min(saturationLevel + saturationGained, 20.0f));
        int startSaturationBar = 0;
        int endSaturationBar = (int) Math.ceil(modifiedSaturation / 2.0f);
        if (saturationGained != 0.0f) {
            startSaturationBar = (int) Math.max(saturationLevel / 2.0f, 0.0f);
        }
        int iconSize = 9;
        List<Offset> foodBarOffsets = barOffsets.foodBarOffsets(guiTicks, player);
        for (int i = startSaturationBar; i < endSaturationBar; i++) {
            Offset offset = i < foodBarOffsets.size() ? foodBarOffsets.get(i) : new Offset();
            int x = right + offset.x;
            int y = top + offset.y;
            int v = 0;
            int u = 0;
            float effectiveSaturationOfBar = modifiedSaturation / 2.0f - i;
            if (effectiveSaturationOfBar >= 1.0f) {
                u = 3 * iconSize;
            } else if (effectiveSaturationOfBar > 0.5f) {
                u = 2 * iconSize;
            } else if (effectiveSaturationOfBar > 0.25f) {
                u = iconSize;
            }
            context.blit(RenderPipelines.GUI_TEXTURED, FoodTextures.MOD_ICONS, x, y, u, v,
                    iconSize, iconSize, 256, 256, alphaColor);
        }
    }

    private void drawHungerOverlay(GuiGraphicsExtractor context, Player player, int hungerRestored, int foodLevel,
                                   Minecraft mc, int right, int top, float alpha,
                                   boolean useRottenTextures, int guiTicks) {
        if (hungerRestored <= 0) return;
        int alphaColor = FoodTextures.argbFromRGBA(1.0f, 1.0f, 1.0f, alpha);
        int modifiedFood = Math.max(0, Math.min(20, foodLevel + hungerRestored));
        int startFoodBars = Math.max(0, foodLevel / 2);
        int endFoodBars = (int) Math.ceil(modifiedFood / 2.0f);
        int iconSize = 9;
        List<Offset> foodBarOffsets = barOffsets.foodBarOffsets(guiTicks, player);
        for (int i = startFoodBars; i < endFoodBars; i++) {
            Offset offset = i < foodBarOffsets.size() ? foodBarOffsets.get(i) : new Offset();
            int x = right + offset.x;
            int y = top + offset.y;
            Identifier backgroundSprite = FoodTextures.getFoodTexture(useRottenTextures, FoodTextures.FoodType.EMPTY);
            int backgroundColor = FoodTextures.argbFromRGBA(1.0f, 1.0f, 1.0f, alpha * 0.25f);
            context.blitSprite(RenderPipelines.GUI_TEXTURED, backgroundSprite, x, y, iconSize, iconSize, backgroundColor);
            boolean isHalf = i * 2 + 1 == modifiedFood;
            Identifier iconSprite = FoodTextures.getFoodTexture(useRottenTextures,
                    isHalf ? FoodTextures.FoodType.HALF : FoodTextures.FoodType.FULL);
            context.blitSprite(RenderPipelines.GUI_TEXTURED, iconSprite, x, y, iconSize, iconSize, alphaColor);
        }
    }

    private void drawHealthOverlay(GuiGraphicsExtractor context, Player player, float health, float modifiedHealth,
                                   Minecraft mc, int right, int top, float alpha, int guiTicks) {
        if (modifiedHealth <= health) return;
        int alphaColor = FoodTextures.argbFromRGBA(1.0f, 1.0f, 1.0f, alpha);
        int fixedModifiedHealth = (int) Math.ceil(modifiedHealth);
        boolean hardcore = player.level() != null && player.level().getLevelData().isHardcore();
        int startHealthBars = (int) Math.max(0.0, Math.ceil(health) / 2.0);
        int endHealthBars = (int) Math.max(0.0, Math.ceil(modifiedHealth / 2.0f));
        int iconSize = 9;
        List<Offset> healthBarOffsets = barOffsets.healthBarOffsets(guiTicks, player);
        for (int i = startHealthBars; i < endHealthBars; i++) {
            Offset offset = i < healthBarOffsets.size() ? healthBarOffsets.get(i) : new Offset();
            int x = right + offset.x;
            int y = top + offset.y;
            Identifier backgroundSprite = FoodTextures.getHeartTexture(hardcore, FoodTextures.HeartType.CONTAINER);
            int backgroundColor = FoodTextures.argbFromRGBA(1.0f, 1.0f, 1.0f, alpha * 0.25f);
            context.blitSprite(RenderPipelines.GUI_TEXTURED, backgroundSprite, x, y, iconSize, iconSize, backgroundColor);
            boolean isHalf = i * 2 + 1 == fixedModifiedHealth;
            Identifier iconSprite = FoodTextures.getHeartTexture(hardcore,
                    isHalf ? FoodTextures.HeartType.HALF : FoodTextures.HeartType.FULL);
            context.blitSprite(RenderPipelines.GUI_TEXTURED, iconSprite, x, y, iconSize, iconSize, alphaColor);
        }
    }

    private static void drawExhaustionOverlay(GuiGraphicsExtractor context, float exhaustion,
                                              int right, int top, float alpha) {
        float ratio = Math.min(1.0f, Math.max(0.0f, exhaustion / FoodHelper.MAX_EXHAUSTION));
        int width = (int) (ratio * 81.0f);
        if (width <= 0) return;
        int height = 9;
        int color = FoodTextures.argbFromRGBA(1.0f, 1.0f, 1.0f, 0.75f);
        context.blit(RenderPipelines.GUI_TEXTURED, FoodTextures.MOD_ICONS, right - width, top,
                81 - width, 18.0f, width, height, 256, 256, color);
    }

    private static final class Offset {
        int x;
        int y;
    }

    private static final class HeldFoodCache {
        private FoodHelper.QueriedFoodResult result;
        private int lastGuiTick;

        void reset() {
            result = null;
            lastGuiTick = 0;
        }

        private void query(Player player, AppleSkinConfig config) {
            ItemStack heldItem = player.getMainHandItem();
            FoodHelper.QueriedFoodResult heldFood = FoodHelper.query(heldItem, player);
            boolean canConsume = heldFood != null && FoodHelper.canConsume(player, heldFood.modifiedFoodComponent());
            if (config.showFoodValuesHudOverlayWhenOffhand() && !canConsume) {
                heldItem = player.getOffhandItem();
                heldFood = FoodHelper.query(heldItem, player);
                canConsume = heldFood != null && FoodHelper.canConsume(player, heldFood.modifiedFoodComponent());
            }
            boolean shouldRender = !heldItem.isEmpty() && canConsume;
            result = shouldRender ? heldFood : null;
        }

        FoodHelper.QueriedFoodResult result(int guiTick, Player player) {
            if (guiTick != lastGuiTick) {
                query(player, AppleSkinConfig.get());
                lastGuiTick = guiTick;
            }
            return result;
        }
    }

    private static final class OffsetsCache {
        private final List<Offset> foodBarOffsets = new ArrayList<>();
        private final List<Offset> healthBarOffsets = new ArrayList<>();
        private int lastGuiTick;
        private final Random random = new Random();

        void reset() {
            foodBarOffsets.clear();
            healthBarOffsets.clear();
            lastGuiTick = 0;
        }

        private void generate(int guiTicks, Player player) {
            float maxHealth = player.getMaxHealth();
            float absorptionHealth = (float) Math.ceil(player.getAbsorptionAmount());
            int healthBars = (int) Math.ceil((maxHealth + absorptionHealth) / 2.0f);
            if (healthBars < 0 || healthBars > 1000) healthBars = 0;
            int healthRows = (int) Math.ceil(healthBars / 10.0f);
            int healthRowHeight = Math.max(10 - (healthRows - 2), 3);
            boolean shouldAnimatedHealth = false;
            boolean shouldAnimatedFood = false;
            if (AppleSkinConfig.get().showVanillaAnimationsOverlay()) {
                FoodData hungerManager = player.getFoodData();
                float saturationLevel = hungerManager.getSaturationLevel();
                int foodLevel = hungerManager.getFoodLevel();
                shouldAnimatedFood = saturationLevel <= 0.0f && guiTicks % (foodLevel * 3 + 1) == 0;
                shouldAnimatedHealth = Math.ceil(player.getHealth()) <= 4.0;
            }
            random.setSeed(guiTicks * 312871);
            resize(healthBarOffsets, healthBars);
            resize(foodBarOffsets, 10);
            for (int i = healthBars - 1; i >= 0; i--) {
                int row = (int) Math.ceil((i + 1) / 10.0f) - 1;
                int x = i % 10 * 8;
                int y = -(row * healthRowHeight);
                if (shouldAnimatedHealth) y += random.nextInt(2);
                Offset point = healthBarOffsets.get(i);
                point.x = x;
                point.y = y;
            }
            for (int i = 0; i < 10; i++) {
                int x = -(i * 8) - 9;
                int y = 0;
                if (shouldAnimatedFood) y += random.nextInt(3) - 1;
                Offset point = foodBarOffsets.get(i);
                point.x = x;
                point.y = y;
            }
        }

        private static void resize(List<Offset> list, int size) {
            while (list.size() < size) list.add(new Offset());
            while (list.size() > size) list.remove(list.size() - 1);
        }

        List<Offset> healthBarOffsets(int guiTick, Player player) {
            if (guiTick != lastGuiTick) {
                generate(guiTick, player);
                lastGuiTick = guiTick;
            }
            return healthBarOffsets;
        }

        List<Offset> foodBarOffsets(int guiTicks, Player player) {
            if (guiTicks != lastGuiTick) {
                generate(guiTicks, player);
                lastGuiTick = guiTicks;
            }
            return foodBarOffsets;
        }
    }
}
