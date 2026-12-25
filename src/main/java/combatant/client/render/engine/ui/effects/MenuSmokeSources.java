/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.effects;

public interface MenuSmokeSources {
    int MAX_SOURCES = 64;

    int sourceCount();

    Source source(int index);

    interface Source {
        float x();
        float y();
        float vx();
        float vy();
        float intensity();
        float tint();
        float age();
        float momentum();
    }
}
