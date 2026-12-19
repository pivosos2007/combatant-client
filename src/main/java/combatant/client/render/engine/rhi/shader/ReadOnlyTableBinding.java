/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import combatant.client.render.engine.rhi.resource.ReadOnlyTableArena;

/**
 * Frame-scoped read-only table bound at a numbered native shader resource slot. The pipeline
 * declares whether the slice is transported as an SSBO or sampled texture; this record only checks
 * the slot number and non-null slice. The slice lease belongs to the arena until the frame epoch
 * changes; backend submission separately verifies that the slice still belongs to the executing
 * RHI generation (see {@code RhiDrawCommand.requireLiveTables}).
 *
 * @param binding nonnegative native resource binding index
 * @param slice borrowed table range whose transport is declared by the consuming pipeline
 */
public record ReadOnlyTableBinding(int binding, ReadOnlyTableArena.Slice slice) {
    /** @throws IllegalArgumentException if the binding index is negative or the slice is null */
    public ReadOnlyTableBinding {
        if (binding < 0 || slice == null) throw new IllegalArgumentException("Table binding/slice");
    }
}
