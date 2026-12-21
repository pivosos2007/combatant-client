/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.geardiff;

/** Immutable snapshot of the gear comparison settings for one tooltip pass. */
public record GearDiffOptions(
        boolean enabled,
        boolean requireShift,
        boolean compareWithEmptySlot,
        boolean showTotals,
        boolean showDamagePerSecond,
        boolean showAttackCooldown,
        boolean showMiningProfile,
        boolean showDefenseProfile,
        boolean showDurability,
        boolean showEnchantments,
        boolean hideUnchanged
) {
    public static final GearDiffOptions DISABLED = new GearDiffOptions(
            false, false, true, true, true, true, true, true, true, true, false);
}
