/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;
import combatant.client.config.SettingId;
import java.util.List;
import combatant.client.config.values.BooleanGroupValue;

import combatant.client.config.values.BooleanValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.runtime.RuntimeGate;

import java.util.LinkedHashMap;
import java.util.Map;

@ModuleInfo(
        id = "betterminecraft",
        displayName = "BetterMinecraft",
        category = ModuleCategory.MISC, subcategory = ModuleSubcategory.UTILITY,
        description = "module.betterminecraft.description")
public final class BetterMinecraft extends Module {
    private static final BooleanGroupValue.Member OPTION_TAB = BooleanGroupValue.Member.of("tab", true);
    private static final BooleanGroupValue.Member OPTION_CHAT = BooleanGroupValue.Member.of("chat", true);
    private static final BooleanGroupValue.Member OPTION_INVENTORY = BooleanGroupValue.Member.of("inventory", true);

    @SettingId private final BooleanValue hideRecipeBook = new BooleanValue("hide_recipe_book", true);
    @SettingId private final BooleanValue tablistRelations = new BooleanValue("tablist_relations", true);

    @SettingId private final BooleanGroupValue animations = new BooleanGroupValue("animations", animationDefaults());

    private static List<BooleanGroupValue.Member> animationDefaults() {
        return List.of(OPTION_TAB, OPTION_CHAT, OPTION_INVENTORY);
    }

    public boolean isInventoryAnimationEnabled() {
        return !RuntimeGate.isPanic() && isEnabled() && animations.get(OPTION_INVENTORY);
    }

    public boolean isChatAnimationEnabled() {
        return !RuntimeGate.isPanic() && isEnabled() && animations.get(OPTION_CHAT);
    }

    public boolean isTabAnimationEnabled() {
        return !RuntimeGate.isPanic() && isEnabled() && animations.get(OPTION_TAB);
    }

    public boolean isHideRecipeBookEnabled() {
        return !RuntimeGate.isPanic() && isEnabled() && hideRecipeBook.get();
    }

    public boolean isTablistRelationsEnabled() {
        return !RuntimeGate.isPanic() && isEnabled() && tablistRelations.get();
    }
}
