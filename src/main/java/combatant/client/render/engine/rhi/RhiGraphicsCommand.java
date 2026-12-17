/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi;

/**
 * Mesh submission that can participate in an ordered command stream. The command borrows the
 * mesh; creating or replaying a command does not acquire an independent allocation or extend
 * the mesh lifetime. Ordering and actual submission are the responsibility of the executor.
 */
public interface RhiGraphicsCommand {
    /**
     * @return the borrowed geometry handle; its owner must keep it valid through submission
     */
    GpuMeshHandle mesh();
}
