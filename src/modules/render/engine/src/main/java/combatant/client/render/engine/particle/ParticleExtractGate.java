/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.particle;

import java.util.Map;

/** Admission check for particle-state extraction when no render groups exist. */
public final class ParticleExtractGate {
    private ParticleExtractGate() {
    }

    public static boolean shouldExtract(Map<?, ?> groups) {
        return groups != null && !groups.isEmpty();
    }
}
