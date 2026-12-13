/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

/** Render-thread revision stamps for the four independent blur storage domains. */
final class UiBlurRevisions {
    private final long[] revisions = new long[UiEffectTargets.Domain.values().length];
    private long serial;

    UiBlurRevisions() {
        advanceAll();
    }

    long current(UiEffectTargets.Domain domain) {
        return revisions[domain.ordinal()];
    }

    long advance(UiEffectTargets.Domain domain) {
        return revisions[domain.ordinal()] = ++serial;
    }

    /** Invalidate previous frame/backend results without recycling revision identities. */
    void advanceAll() {
        for (int i = 0; i < revisions.length; i++) revisions[i] = ++serial;
    }
}
