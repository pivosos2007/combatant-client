/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import combatant.client.util.combat.ExplosionDamageCandidate;
import combatant.client.util.combat.ExplosionDamageRules;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.function.Predicate;

public final class AutoCrystalSelectionUtil {
    private AutoCrystalSelectionUtil() {
    }

    public static <T extends ExplosionDamageCandidate> T selectBest(
            List<T> candidates,
            LivingEntity target,
            float minDamage,
            float faceplaceHealth
    ) {
        if (candidates == null || !Float.isFinite(minDamage) || !Float.isFinite(faceplaceHealth)) return null;
        float targetHealth = ExplosionDamageRules.health(target);
        return rank(candidates, data -> data.damage() > minDamage
                || AutoCrystalDamageRules.shouldOverrideMinDamage(targetHealth, data.damage(), faceplaceHealth),
                1f, targetHealth);
    }

    static <T extends ExplosionDamageCandidate> T rank(
            List<T> candidates, Predicate<T> eligible, float minimumSaving, float targetHealth
    ) {
        T peak = null;
        for (T data : candidates) {
            if (data == null || !AutoCrystalDamageRules.validEstimate(data.damage(), data.selfDamage())
                    || !eligible.test(data)) continue;
            if (peak == null || data.damage() > peak.damage()
                    || data.damage() == peak.damage() && data.selfDamage() < peak.selfDamage()) {
                peak = data;
            }
        }
        if (peak == null) return null;
        // Anchor both tradeoffs to the peak so successive near-ties cannot compound.
        boolean canDepleteHealth = Float.isFinite(targetHealth) && targetHealth > 0f && peak.damage() >= targetHealth;
        T best = peak;
        for (T data : candidates) {
            if (data == null || !AutoCrystalDamageRules.validEstimate(data.damage(), data.selfDamage())
                    || peak.damage() - data.damage() >= 1f || peak.selfDamage() - data.selfDamage() <= minimumSaving
                    || (canDepleteHealth && data.damage() < targetHealth)
                    || !eligible.test(data)) continue;
            if (data.selfDamage() < best.selfDamage()
                    || data.selfDamage() == best.selfDamage() && data.damage() > best.damage()) best = data;
        }
        return best;
    }

}
