/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

/**
 * Semantic catalog domain for string-list and item-list settings.
 * Owned by the configuration model so declarations remain independent of GUI widgets.
 */
public enum ListPickerMode {
    ALL,
    ITEMS,
    POTIONS,
    EQUIPPABLE_ARMOR,
    ENCHANTMENTS,
    BLOCKS,
    SOUNDS,
    LIVING_ENTITIES,
    ENTITIES,
    PARTICLES,
    SCREENS,
    SCREENS_WITHOUT_CLICK_GUI,
    TEXT
}
