/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.primitive;

import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.encoder.impl.UiItemEncoder;
import combatant.client.render.engine.ui.geometry.UiShape;
import java.util.Objects;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public record UiItemComponent(
        @Nullable LocalPlayer player,
        ItemStack stack,
        double x,
        double y,
        float scaleX,
        float scaleY,
        float pivotX,
        float pivotY,
        boolean pivoted,
        int seed,
        boolean drawItem,
        int overlayFlags,
        @Nullable String countText,
        int durabilityThreshold,
        int durabilityColorThreshold,
        double opacity,
        RenderWarp transform,
        @Nullable UiShape clip) implements UiRenderComponent {
    public static final int ITEM_OVERLAY_NONE = 0;
    public static final int ITEM_OVERLAY_COUNT = 1;
    public static final int ITEM_OVERLAY_DURABILITY = 1 << 1;
    public static final int ITEM_OVERLAY_COOLDOWN = 1 << 2;
    public static final int ITEM_OVERLAY_DURABILITY_TEXT = 1 << 3;
    public static final int ITEM_OVERLAY_ALL = ITEM_OVERLAY_COUNT | ITEM_OVERLAY_DURABILITY | ITEM_OVERLAY_COOLDOWN;

    public UiItemComponent {
        Objects.requireNonNull(stack, "stack");
        Objects.requireNonNull(transform, "transform");
        opacity = Double.isFinite(opacity) ? Math.clamp(opacity, 0.0, 1.0) : 0.0;
    }

    public static UiItemComponent at(ItemStack stack, double x, double y, float scale,
                                     int seed, int overlayFlags, @Nullable String countText) {
        return at(stack, x, y, scale, seed, overlayFlags, countText, 100, 70);
    }

    public static UiItemComponent at(ItemStack stack, double x, double y, float scale,
                                     int seed, int overlayFlags, @Nullable String countText,
                                     int durabilityThreshold, int durabilityColorThreshold) {
        return new UiItemComponent(null, stack, x, y, scale, scale, 0, 0, false, seed,
                true, overlayFlags, countText, durabilityThreshold, durabilityColorThreshold,
                1.0, RenderWarp.IDENTITY, null);
    }

    public static UiItemComponent pivot(ItemStack stack, double x, double y, float scaleX,
                                        float scaleY, float pivotX, float pivotY, int seed,
                                        int overlayFlags, @Nullable String countText) {
        return new UiItemComponent(null, stack, x, y, scaleX, scaleY, pivotX, pivotY, true,
                seed, true, overlayFlags, countText, 100, 70, 1.0, RenderWarp.IDENTITY, null);
    }

    public static UiItemComponent overlay(ItemStack stack, double x, double y, float scale,
                                          int overlayFlags, @Nullable String countText) {
        return new UiItemComponent(null, stack, x, y, scale, scale, 0, 0, false,
                0, false, overlayFlags, countText, 100, 70, 1.0, RenderWarp.IDENTITY, null);
    }

    public UiItemComponent opacity(double value) {
        return new UiItemComponent(player, stack, x, y, scaleX, scaleY, pivotX, pivotY,
                pivoted, seed, drawItem, overlayFlags, countText, durabilityThreshold,
                durabilityColorThreshold, value, transform, clip);
    }

    public UiItemComponent transform(RenderWarp value) {
        return new UiItemComponent(player, stack, x, y, scaleX, scaleY, pivotX, pivotY,
                pivoted, seed, drawItem, overlayFlags, countText, durabilityThreshold,
                durabilityColorThreshold, opacity, value, clip);
    }

    public UiItemComponent clip(UiShape value) {
        return new UiItemComponent(player, stack, x, y, scaleX, scaleY, pivotX, pivotY,
                pivoted, seed, drawItem, overlayFlags, countText, durabilityThreshold,
                durabilityColorThreshold, opacity, transform, value);
    }

    @Override
    public void encode(UiDrawContext context) {
        UiItemEncoder.encode(context, this);
    }
}
