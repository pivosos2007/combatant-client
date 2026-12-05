/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

/** Internal bridge to the current vanilla client chunk-cache window. */
public interface ChunkWindowOwner {
    ChunkRegion combatant$chunkWindow();
}
