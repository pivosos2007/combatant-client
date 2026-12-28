/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import net.minecraft.world.entity.LivingEntity;
import combatant.client.util.combat.ExplosionDamageRules;
import net.minecraft.world.phys.Vec3;

public enum AutoCrystalDamageRules {
    ;

    public static boolean shouldOverrideMinDamage(LivingEntity target, float damage, float faceplaceHealth) {
        return shouldOverrideMinDamage(ExplosionDamageRules.health(target), damage, faceplaceHealth);
    }

    static boolean shouldOverrideMinDamage(float health, float damage, float faceplaceHealth) {
        return Float.isFinite(health) && health > 0 && Float.isFinite(damage) && damage > 0
                && Float.isFinite(faceplaceHealth) && (damage >= health || health <= faceplaceHealth);
    }

    static boolean inBlastRange(Vec3 predicted, Vec3 explosion) {
        return predicted != null && explosion != null && predicted.distanceToSqr(explosion) <= 144.0;
    }

    static boolean validEstimate(float damage, float selfDamage) {
        return Float.isFinite(damage) && damage > 0 && Float.isFinite(selfDamage) && selfDamage >= 0;
    }
}
