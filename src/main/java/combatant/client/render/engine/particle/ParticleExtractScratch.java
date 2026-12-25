/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.particle;

import org.joml.Quaternionf;

/**
 * Per-thread scratch rotation for quad particle extraction. Callers receive the same instance
 * reset to identity and must finish consuming it before starting another extraction on the thread.
 */
public final class ParticleExtractScratch {
    private static final ThreadLocal<Quaternionf> ROTATION = ThreadLocal.withInitial(Quaternionf::new);

    private ParticleExtractScratch() { }

    public static Quaternionf rotation() {
        Quaternionf rotation = ROTATION.get();
        rotation.identity();
        return rotation;
    }
}
