/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public enum AutoCrystalDamageRules {
    ;

    public static boolean shouldOverrideMinDamage(LivingEntity target, float damage, float faceplaceHealth) {
        if (target == null) {
            return false;
        }

        float targetHealth = target.getHealth();
        if (target instanceof Player playerTarget) {
            targetHealth += playerTarget.getAbsorptionAmount();
        }

        if (targetHealth - damage <= 0.0f) {
            return true;
        }

        return targetHealth <= faceplaceHealth;
    }
}
