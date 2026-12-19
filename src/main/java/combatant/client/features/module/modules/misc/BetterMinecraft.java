/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;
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

    private final BooleanValue hideRecipeBook = bool("hide_recipe_book", true);
    private final BooleanValue tablistRelations = bool("tablist_relations", true);

    private final BooleanGroupValue animations = group("animations", animationDefaults());

    private static List<BooleanGroupValue.Member> animationDefaults() {
        return List.of(BooleanGroupValue.Member.of("tab", true), BooleanGroupValue.Member.of("chat", true), BooleanGroupValue.Member.of("inventory", true));
    }

    public boolean isInventoryAnimationEnabled() {
        return !RuntimeGate.isPanic() && isEnabled() && animations.get("inventory");
    }

    public boolean isChatAnimationEnabled() {
        return !RuntimeGate.isPanic() && isEnabled() && animations.get("chat");
    }

    public boolean isTabAnimationEnabled() {
        return !RuntimeGate.isPanic() && isEnabled() && animations.get("tab");
    }

    public boolean isHideRecipeBookEnabled() {
        return !RuntimeGate.isPanic() && isEnabled() && hideRecipeBook.get();
    }

    public boolean isTablistRelationsEnabled() {
        return !RuntimeGate.isPanic() && isEnabled() && tablistRelations.get();
    }
}
