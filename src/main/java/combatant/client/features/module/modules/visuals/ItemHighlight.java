/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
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
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

@ModuleInfo(id = "itemhighlight", displayName = "ItemHighlight", category = ModuleCategory.VISUALS,
        subcategory = ModuleSubcategory.COSMETIC, description = "module.itemhighlight.description")
public final class ItemHighlight extends Module {
    public enum Surface { HOTBAR, EQUIPMENT, CONTAINERS }

    private static final Map<Rarity, BooleanGroupValue.Member> RARITY_MEMBERS = rarityMembers();
    private static final Map<Surface, BooleanGroupValue.Member> SURFACE_MEMBERS = surfaceMembers();
    @SettingId private final BooleanGroupValue rarities = new BooleanGroupValue("rarities", rarityDefaults());
    @SettingId private final BooleanGroupValue surfaces = new BooleanGroupValue("surfaces", surfaceDefaults());
    @SettingId private final NumberValue<Integer> opacity = new NumberValue<Integer>("opacity", 35, 0, 100);
    @SettingId private final NumberValue<Float> radius = new NumberValue<Float>("radius", 2f, 0f, 8f);

    private static Map<Rarity, BooleanGroupValue.Member> rarityMembers() {
        EnumMap<Rarity, BooleanGroupValue.Member> result = new EnumMap<>(Rarity.class);
        for (Rarity rarity : Rarity.values()) {
            result.put(rarity, BooleanGroupValue.Member.of(key(rarity), rarity != Rarity.COMMON));
        }
        return result;
    }

    private static Map<Surface, BooleanGroupValue.Member> surfaceMembers() {
        EnumMap<Surface, BooleanGroupValue.Member> result = new EnumMap<>(Surface.class);
        for (Surface surface : Surface.values()) {
            result.put(surface, BooleanGroupValue.Member.of(key(surface), true));
        }
        return result;
    }

    private static List<BooleanGroupValue.Member> rarityDefaults() {
        return List.copyOf(RARITY_MEMBERS.values());
    }

    private static List<BooleanGroupValue.Member> surfaceDefaults() {
        return List.copyOf(SURFACE_MEMBERS.values());
    }

    private static String key(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }

    public static int color(ItemStack stack, Surface surface) {
        ItemHighlight module = Modules.get(ItemHighlight.class);
        if (module == null || !module.isEnabled() || stack == null || stack.isEmpty()
                || !module.surfaces.get(SURFACE_MEMBERS.get(surface))) return 0;
        var rarity = RarityColorUtil.INSTANCE;
        if (!module.rarities.get(RARITY_MEMBERS.get(rarity.effectiveRarity(stack)))) return 0;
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
