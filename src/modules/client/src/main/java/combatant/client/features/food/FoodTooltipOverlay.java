/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Portions adapted from AppleSkin 3.0.10 by squeek502 (Unlicense).
 * See THIRD_PARTY_NOTICES.md and THIRD_PARTY_LICENSES/AppleSkin-Unlicense.txt.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.food;

import combatant.client.config.subsystem.FoodConfig;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentContents;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.StringDecomposer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.TooltipDisplay;
import org.joml.Matrix3x2fStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class FoodTooltipOverlay implements ClientTooltipComponent, TooltipComponent {
    private final FoodProperties defaultFood;
    private final FoodProperties modifiedFood;
    private final Consumable consumableComponent;
    private final int biggestHunger;
    private final float biggestSaturationIncrement;
    private final int hungerBars;
    private final String hungerBarsText;
    private final int saturationBars;
    private final String saturationBarsText;
    private final ItemStack itemStack;

    public FoodTooltipOverlay(ItemStack itemStack, FoodProperties defaultFood, FoodProperties modifiedFood,
                              Consumable consumableComponent) {
        this.itemStack = itemStack;
        this.defaultFood = defaultFood;
        this.modifiedFood = modifiedFood;
        this.consumableComponent = consumableComponent;
        this.biggestHunger = Math.max(defaultFood.nutrition(), modifiedFood.nutrition());
        this.biggestSaturationIncrement = Math.max(defaultFood.saturation(), modifiedFood.saturation());
        int hunger = (int) Math.ceil(Math.abs(this.biggestHunger) / 2.0f);
        String hungerText = null;
        if (hunger > 10) {
            hungerText = "x" + (this.biggestHunger < 0 ? -1 : 1) * hunger;
            hunger = 1;
        }
        this.hungerBars = hunger;
        this.hungerBarsText = hungerText;
        int saturation = (int) Math.ceil(Math.abs(this.biggestSaturationIncrement) / 2.0f);
        String saturationText = null;
        if (saturation > 10 || saturation == 0) {
            saturationText = "x" + (this.biggestSaturationIncrement < 0.0f ? -1 : 1) * saturation;
            saturation = 1;
        }
        this.saturationBars = saturation;
        this.saturationBarsText = saturationText;
    }

    public static void appendToTooltip(ItemStack stack, @Nullable Player player, TooltipFlag type,
                                       List<Component> tooltip) {
        if (!FoodDisplay.isEnabled() || stack == null || stack.isEmpty() || tooltip == null || type == null) {
            return;
        }
        if (!type.isCreative()
                && stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT).hideTooltip()) {
            return;
        }
        FoodConfig config = FoodConfig.get();
        boolean show = shouldShowTooltipValues(
                config.showFoodValuesInTooltip(),
                config.showFoodValuesInTooltipAlways(),
                FoodKeys.isShiftKeyDown()
        );
        if (!show || !FoodHelper.isFood(stack)) return;
        FoodHelper.QueriedFoodResult result = FoodHelper.query(stack, player);
        if (result == null) return;
        FoodTooltipOverlay overlay = new FoodTooltipOverlay(result.itemStack(),
                result.defaultFoodComponent(), result.modifiedFoodComponent(), result.consumableComponent());
        if (!overlay.shouldRenderHungerBars()) return;
        try {
            tooltip.add(new FoodTooltipOverlay.TextComponent(overlay));
        } catch (UnsupportedOperationException ignored) {
        }
    }

    static boolean shouldShowTooltipValues(boolean showTooltipValues, boolean always, boolean shiftDown) {
        return showTooltipValues && (always || shiftDown);
    }

    public boolean shouldRenderHungerBars() {
        return this.hungerBars > 0;
    }

    public int hungerBars() {
        return this.hungerBars;
    }

    public int saturationBars() {
        return this.saturationBars;
    }

    public String hungerBarsText() {
        return this.hungerBarsText;
    }

    public String saturationBarsText() {
        return this.saturationBarsText;
    }

    @Override
    public int getHeight(Font textRenderer) {
        return 20;
    }

    @Override
    public int getWidth(Font textRenderer) {
        int hungerBarLength = this.hungerBars * 9;
        if (this.hungerBarsText != null) hungerBarLength += textRenderer.width(this.hungerBarsText);
        int saturationBarLength = this.saturationBars * 7;
        if (this.saturationBarsText != null) saturationBarLength += textRenderer.width(this.saturationBarsText);
        return Math.max(hungerBarLength, saturationBarLength);
    }

    @Override
    public void extractImage(Font textRenderer, int x, int y, int width, int height, GuiGraphicsExtractor context) {
        if (context == null) return;
        render(context, x, y, textRenderer);
    }

    private void render(GuiGraphicsExtractor context, int toolTipX, int toolTipY, Font textRenderer) {
        ItemStack stack = this.itemStack;
        FoodProperties defaultFood = this.defaultFood;
        FoodProperties modifiedFood = this.modifiedFood;
        Matrix3x2fStack matrixStack = context.pose();
        int defaultFoodHunger = defaultFood.nutrition();
        int modifiedFoodHunger = modifiedFood.nutrition();
        int x = toolTipX + (this.hungerBars - 1) * 9;
        int y = toolTipY;
        boolean rotten = FoodHelper.isRotten(this.consumableComponent);

        for (int i = 0; i < this.hungerBars * 2; i += 2) {
            context.blitSprite(RenderPipelines.GUI_TEXTURED, FoodTextures.FOOD_EMPTY_TEXTURE, x, y, 9, 9);
            FoodOutline outline = FoodOutline.get(modifiedFoodHunger, defaultFoodHunger, i);
            if (outline != FoodOutline.NORMAL) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, FoodTextures.HUNGER_OUTLINE_SPRITE, x, y, 9, 9, outline.argb());
            }
            boolean defaultHalf = defaultFoodHunger - 1 == i;
            Identifier defaultFoodIcon = FoodTextures.getFoodTexture(rotten,
                    defaultHalf ? FoodTextures.FoodType.HALF : FoodTextures.FoodType.FULL);
            context.blitSprite(RenderPipelines.GUI_TEXTURED, defaultFoodIcon, x, y, 9, 9,
                    FoodTextures.argbFromRGBA(1.0f, 1.0f, 1.0f, 0.25f));
            if (modifiedFoodHunger > i) {
                boolean modifiedHalf = modifiedFoodHunger - 1 == i;
                Identifier modifiedFoodIcon = FoodTextures.getFoodTexture(rotten,
                        modifiedHalf ? FoodTextures.FoodType.HALF : FoodTextures.FoodType.FULL);
                context.blitSprite(RenderPipelines.GUI_TEXTURED, modifiedFoodIcon, x, y, 9, 9);
            }
            x -= 9;
        }

        if (this.hungerBarsText != null) {
            x += 18;
            matrixStack.pushMatrix();
            matrixStack.translate(x, y);
            matrixStack.scale(0.75f, 0.75f);
            context.text(textRenderer, this.hungerBarsText, 2, 2, -5592406);
            matrixStack.popMatrix();
        }

        y += 10;
        float modifiedSaturationIncrement = modifiedFood.saturation();
        float absModifiedSaturationIncrement = Math.abs(modifiedSaturationIncrement);
        x = toolTipX + (this.saturationBars - 1) * 7;
        for (int i = 0; i < this.saturationBars * 2; i += 2) {
            float effectiveSaturationOfBar = (absModifiedSaturationIncrement - i) / 2.0f;
            boolean shouldBeFaded = absModifiedSaturationIncrement <= i;
            int color = shouldBeFaded
                    ? FoodTextures.argbFromRGBA(1.0f, 1.0f, 1.0f, 0.5f)
                    : FoodTextures.argbFromRGBA(1.0f, 1.0f, 1.0f, 1.0f);
            context.blit(RenderPipelines.GUI_TEXTURED, FoodTextures.MOD_ICONS, x, y,
                    effectiveSaturationOfBar >= 1.0f ? 21.0f
                            : (effectiveSaturationOfBar > 0.5f ? 14.0f
                            : (effectiveSaturationOfBar > 0.25f ? 7.0f
                            : (effectiveSaturationOfBar > 0.0f ? 0.0f : 28.0f))),
                    modifiedSaturationIncrement >= 0.0f ? 27.0f : 34.0f,
                    7, 7, 256, 256, color);
            x -= 7;
        }
        if (this.saturationBarsText != null) {
            x += 14;
            matrixStack.pushMatrix();
            matrixStack.translate(x, y);
            matrixStack.scale(0.75f, 0.75f);
            context.text(textRenderer, this.saturationBarsText, 2, 1, -5592406);
            matrixStack.popMatrix();
        }
        if (stack == null) return;
    }

    enum FoodOutline {
        NEGATIVE,
        EXTRA,
        NORMAL,
        PARTIAL,
        MISSING;

        public int argb() {
            return switch (this) {
                case NEGATIVE -> FoodTextures.argbFromRGBA(1.0f, 1.0f, 1.0f, 1.0f);
                case EXTRA -> FoodTextures.argbFromRGBA(0.06f, 0.32f, 0.02f, 1.0f);
                case NORMAL -> FoodTextures.argbFromRGBA(0.0f, 0.0f, 0.0f, 1.0f);
                case PARTIAL -> FoodTextures.argbFromRGBA(0.53f, 0.21f, 0.08f, 1.0f);
                case MISSING -> FoodTextures.argbFromRGBA(0.62f, 0.0f, 0.0f, 0.5f);
            };
        }

        public static FoodOutline get(int modifiedFoodHunger, int defaultFoodHunger, int i) {
            if (modifiedFoodHunger < 0) {
                return NEGATIVE;
            } else if (modifiedFoodHunger > defaultFoodHunger && defaultFoodHunger <= i) {
                return EXTRA;
            } else if (modifiedFoodHunger > i + 1 || defaultFoodHunger == modifiedFoodHunger) {
                return NORMAL;
            } else {
                return modifiedFoodHunger == i + 1 ? PARTIAL : MISSING;
            }
        }
    }

    public abstract static class EmptyText implements Component {
        static final List<Component> emptySiblings = new ArrayList<>();

        @Override
        public Style getStyle() {
            return Style.EMPTY;
        }

        @Override
        public ComponentContents getContents() {
            return PlainTextContents.EMPTY;
        }

        @Override
        public List<Component> getSiblings() {
            return emptySiblings;
        }
    }

    public static final class TextComponent extends EmptyText implements FormattedCharSequence {
        public final FoodTooltipOverlay foodOverlay;

        public TextComponent(FoodTooltipOverlay foodOverlay) {
            this.foodOverlay = foodOverlay;
        }

        @Override
        public FormattedCharSequence getVisualOrderText() {
            return this;
        }

        @Override
        public boolean accept(FormattedCharSink visitor) {
            return StringDecomposer.iterateFormatted(this, this.getStyle(), visitor);
        }
    }
}
