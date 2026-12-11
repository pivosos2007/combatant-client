/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;

/** Frame-scoped table at a numbered native resource slot. The pipeline declares the slice's transport. */
public record ReadOnlyTableBinding(int binding, ReadOnlyTableArena.Slice slice) {
    public ReadOnlyTableBinding {
        if (binding < 0 || slice == null) throw new IllegalArgumentException("Table binding/slice");
    }
}
