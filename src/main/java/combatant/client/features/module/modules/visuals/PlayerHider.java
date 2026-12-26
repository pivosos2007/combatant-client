/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.Modules;
import combatant.client.features.relations.CategoryService;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.function.Predicate;

@ModuleInfo(
        id = "playerhider",
        displayName = "PlayerHider",
        category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.COSMETIC,
        description = "module.playerhider.description")
public final class PlayerHider extends Module {
    @SettingId("radius") private final NumberValue<Integer> radius = new NumberValue<>("playerHiderRadius", 16, 1, 128);
    @SettingId("show_friends") private final BooleanValue showFriends = new BooleanValue("playerHiderShowFriends", true);

    public static boolean shouldHide(Player player) {
        PlayerHider hider = Modules.get(PlayerHider.class);
        if (hider == null || !hider.isEnabled()) return false;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || player == mc.player || player == mc.getCameraEntity()) return false;
        return shouldCull(player, mc.player.distanceToSqr(player), hider.radius.get(),
                hider.showFriends.get(), CategoryService::isFriend);
    }

    static <T> boolean shouldCull(T player, double distanceSquared, int radius, boolean showFriends, Predicate<T> isFriend) {
        return distanceSquared <= radius * radius && (!showFriends || !isFriend.test(player));
    }
}
