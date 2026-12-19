/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.util.item.RarityColorUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

@ModuleInfo(id = "itemhighlight", displayName = "ItemHighlight", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC, description = "module.itemhighlight.description")
public final class ItemHighlight extends Module {
    private final BooleanGroupValue rarities = group("rarities", rarityDefaults());
    private final BooleanGroupValue surfaces = group("surfaces", surfaceDefaults());
    private final NumberValue<Integer> opacity = num("opacity", 35, 0, 100);
    private final NumberValue<Float> radius = num("radius", 2f, 0f, 8f);

    public enum Surface { HOTBAR, EQUIPMENT, CONTAINERS }

    private static List<BooleanGroupValue.Member> rarityDefaults() {
        List<BooleanGroupValue.Member> result = new ArrayList<>();
        for (Rarity rarity : Rarity.values()) result.add(BooleanGroupValue.Member.of(key(rarity), rarity != Rarity.COMMON));
        return result;
    }

    private static List<BooleanGroupValue.Member> surfaceDefaults() {
        List<BooleanGroupValue.Member> result = new ArrayList<>();
        for (Surface surface : Surface.values()) result.add(BooleanGroupValue.Member.of(key(surface), true));
        return result;
    }

    private static String key(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }

    public static int color(ItemStack stack, Surface surface) {
        ItemHighlight module = Modules.get(ItemHighlight.class);
        if (module == null || !module.isEnabled() || stack == null || stack.isEmpty()
                || !module.surfaces.get(key(surface))) return 0;
        var rarity = RarityColorUtil.INSTANCE;
        if (!module.rarities.get(key(rarity.effectiveRarity(stack)))) return 0;
        int a = Math.round(255f * module.opacity.get() / 100f);
        if (a == 0) return 0;
        float[] rgb = rarity.getRarityColor(stack);
        return a << 24 | Math.round(rgb[0] * 255f) << 16 | Math.round(rgb[1] * 255f) << 8 | Math.round(rgb[2] * 255f);
    }

    public static void draw(UiDrawContext ctx, ItemStack stack, Surface surface,
                            double x, double y, float size, float unitsPerGuiPixel) {
        int argb = color(stack, surface);
        if (argb == 0 || size <= 0f) return;
        ItemHighlight module = Modules.get(ItemHighlight.class);
        if (module == null) return;
        float corner = Math.min(size * 0.5f, module.radius.get() * unitsPerGuiPixel);
        ctx.submit(UiBoxComponent.roundedRect(x, y, size, size, corner, argb));
    }
}
