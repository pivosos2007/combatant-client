/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autobed;

import combatant.client.util.combat.ExplosionDamageCandidate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Evaluated bed candidate, not a reservation or server acknowledgement.
 * @param footPos ordered bed foot
 * @param headPos ordered bed head
 * @param facing horizontal direction from foot to head
 * @param interactPos selected detonation cell, either half
 * @param placeHitResult clicked support for placement; null for an existing bed
 * @param explodeHitResult proposed hit on interactPos
 * @param explosionVec center of the head, independently of the hit
 * @param damage modeled target damage in health points
 * @param selfDamage modeled local-player damage in health points
 * @param overrideDamage whether current safety policy overrides the max self-damage threshold
 * @param existingBed true for a validated local existing pair, false for prospective placement
 */
public record AutoBedData(
        BlockPos footPos,
        BlockPos headPos,
        Direction facing,
        BlockPos interactPos,
        BlockHitResult placeHitResult,
        BlockHitResult explodeHitResult,
        Vec3 explosionVec,
        float damage,
        float selfDamage,
        boolean overrideDamage,
        boolean existingBed
) implements ExplosionDamageCandidate {
    public BlockPos pos() {
        return footPos;
    }
}
