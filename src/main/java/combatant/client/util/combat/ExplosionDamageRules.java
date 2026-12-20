/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.combat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

/** Common safety and candidate ordering rules for bed/anchor-style explosions. */
public final class ExplosionDamageRules {
    private ExplosionDamageRules() {
    }

    public static boolean shouldOverrideMinDamage(LivingEntity target, float damage, float faceplaceHealth) {
        if (target == null || !Float.isFinite(damage) || !Float.isFinite(faceplaceHealth) || damage < 0.0f) {
            return false;
        }
        float health = health(target);
        return health <= faceplaceHealth || damage >= health - 0.5f;
    }

    public static boolean shouldOverrideMaxSelfDamage(Player player,
                                                      LivingEntity target,
                                                      float damage,
                                                      float selfDamage,
                                                      float maxSelfDamage) {
        if (player == null || target == null
                || !Float.isFinite(damage) || !Float.isFinite(selfDamage) || !Float.isFinite(maxSelfDamage)
                || damage < 0.0f || selfDamage <= maxSelfDamage) {
            return false;
        }

        boolean targetSafe = holdsTotem(target);
        boolean playerSafe = holdsTotem(player);
        float targetHp = health(target) - 1.0f;
        float playerHp = health(player) - 1.0f;
        boolean canPop = damage > targetHp && targetSafe;
        boolean canKill = damage > targetHp && !targetSafe;
        boolean canPopSelf = selfDamage > playerHp && playerSafe;
        boolean canKillSelf = selfDamage > playerHp && !playerSafe;

        if (canPopSelf && canKill) return true;
        return (canPop || canKill) && !canKillSelf && !canPopSelf;
    }

    public static boolean withinSelfDamageLimit(float health, float selfDamage, float limit) {
        return Float.isFinite(health) && Float.isFinite(selfDamage) && Float.isFinite(limit)
                && selfDamage >= 0.0f && selfDamage <= limit && selfDamage + 0.5f <= health;
    }

    public static boolean isSafe(Player player, float selfDamage, boolean overrideDamage) {
        if (player == null || !Float.isFinite(selfDamage) || selfDamage < 0.0f) {
            return false;
        }
        return overrideDamage || selfDamage + 0.5f <= health(player);
    }

    public static <T extends ExplosionDamageCandidate> T selectBest(Iterable<T> candidates,
                                                                    LivingEntity target,
                                                                    float minDamage,
                                                                    float faceplaceHealth) {
        if (candidates == null || !Float.isFinite(minDamage) || !Float.isFinite(faceplaceHealth)) {
            return null;
        }
        T best = null;
        float bestDamage = 0.0f;
        for (T data : candidates) {
            if (data == null
                    || !Float.isFinite(data.damage()) || !Float.isFinite(data.selfDamage())
                    || data.damage() <= 0.0f || data.selfDamage() < 0.0f) {
                continue;
            }
            if (!(shouldOverrideMinDamage(target, data.damage(), faceplaceHealth) || data.damage() > minDamage)) continue;

            if (best != null
                    && Math.abs(best.damage() - data.damage()) < 1.0f
                    && best.selfDamage() > data.selfDamage()) {
                best = data;
                bestDamage = data.damage();
                continue;
            }
            if (data.damage() > bestDamage) {
                best = data;
                bestDamage = data.damage();
            }
        }
        return best;
    }

    public static float health(LivingEntity entity) {
        if (entity == null) {
            return 0.0f;
        }
        return sanitizeHealth(entity.getHealth(), entity.getAbsorptionAmount());
    }

    /**
     * Non-finite health components yield {@code NaN} so every comparison against
     * the result fails closed instead of treating the entity as dead-or-harmed.
     */
    static float sanitizeHealth(float base, float absorption) {
        if (!Float.isFinite(base) || !Float.isFinite(absorption)) {
            return Float.NaN;
        }
        float total = base + absorption;
        return Float.isFinite(total) ? Math.max(total, 0.0f) : Float.MAX_VALUE;
    }

    public static boolean holdsTotem(LivingEntity entity) {
        return entity != null && (entity.getMainHandItem().is(Items.TOTEM_OF_UNDYING)
                || entity.getOffhandItem().is(Items.TOTEM_OF_UNDYING));
    }
}
