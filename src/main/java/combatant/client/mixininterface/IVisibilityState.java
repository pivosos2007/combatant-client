/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixininterface;

/**
 * Per-entity/block-entity state for the primary camera view only. Shadow, reflection, probe
 * and overlay passes use their own visibility-view caches and must not consult this flag.
 */
public interface IVisibilityState {
    boolean combatant$isPrimaryViewCulled();

    void combatant$setPrimaryViewCulled(boolean culled);

    boolean combatant$isPrimaryViewOutOfCamera();

    void combatant$setPrimaryViewOutOfCamera(boolean outOfCamera);

    void combatant$forceVisibleFor(long durationMillis);

    boolean combatant$isForcedVisible();

    long combatant$getCullRevision();

    void combatant$setCullRevision(long revision);
}
