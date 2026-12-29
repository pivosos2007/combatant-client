/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter;

import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleManager;
import combatant.client.features.module.ModuleSubcategoryRegistry;

import java.util.List;
import java.util.Map;

public final class ModulePanelAdapter {
    public record Category(String id, String label, String icon, ModuleCategory source) {}

    public static final List<Category> CATEGORIES = List.of(
            new Category("combat", "Combat", "swords", ModuleCategory.COMBAT),
            new Category("movement", "Movement", "accessibility", ModuleCategory.MOVEMENT),
            new Category("player", "Player", "user", ModuleCategory.PLAYER),
            new Category("visuals", "Visuals", "tree-pine", ModuleCategory.VISUALS),
            new Category("misc", "Other", "ellipsis", ModuleCategory.MISC));

    private ModulePanelAdapter() {}

    public static List<Map<String, String>> groups(Category category) {
        return ModuleSubcategoryRegistry.forCategory(category.source()).stream()
                .map(group -> Map.of("id", group.key(), "label", group.displayName())).toList();
    }

    public static List<String> commonKeys(String owner, String localId) {
        var module = ModuleManager.get(owner);
        if (module == null) return List.of();
        var value = module.getConfigValue(localId);
        if (value == null) return List.of();
        var metadata = module.settingOwner().textMetadata(value);
        return metadata == null ? List.of() : metadata.commonKeys();
    }
}
