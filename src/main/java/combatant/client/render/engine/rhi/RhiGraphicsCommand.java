/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi;

/** A mesh submission in painter order. Mesh resources remain owned by the RHI or persistent owner. */
public interface RhiGraphicsCommand {
    GpuMeshHandle mesh();
}
