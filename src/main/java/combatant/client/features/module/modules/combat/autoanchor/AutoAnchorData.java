/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autoanchor;

import combatant.client.util.combat.ExplosionDamageCandidate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Candidate snapshot for one intended anchor cell. This is neither a reservation
 * nor a server-confirmed placement, charge, or explosion. Re-evaluate the cell
 * before interaction because the world, target and damage may change.
 *
 * @param pos intended anchor cell
 * @param hitResult click geometry, possibly on an adjacent support block
 * @param damage modeled target damage in health points
 * @param selfDamage modeled local-player damage in health points
 * @param overrideDamage whether the self-damage limit exception applies
 * @param existingAnchor whether the observed cell contains an anchor
 * @param charges observed anchor charge count (0 for a placement candidate)
 */
public record AutoAnchorData(
        BlockPos pos,
        BlockHitResult hitResult,
        float damage,
        float selfDamage,
        boolean overrideDamage,
        boolean existingAnchor,
        int charges
) implements ExplosionDamageCandidate {
    /** @return whether the observed cell contains an anchor with at least one charge */
    public boolean charged() {
        return existingAnchor && charges > 0;
    }
}
