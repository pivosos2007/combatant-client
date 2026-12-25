/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

/** Semantic picker category for list-valued settings. Presentation maps this to a catalog. */
public enum PickerMode {
    TEXT,
    SCREENS,
    SCREENS_WITHOUT_CLICK_GUI,
    BLOCKS,
    ITEMS,
    POTIONS,
    EQUIPPABLE_ARMOR,
    ENCHANTMENTS,
    ALL,
    SOUNDS,
    LIVING_ENTITIES,
    ENTITIES,
    PARTICLES
}
