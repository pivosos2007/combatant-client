/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

/** Prepared text destination that accepts both atlas meshes and detached vanilla feature runs. */
public interface FeatureGlyphSink extends GlyphMeshSink {
    /**
     * Takes ownership of a run on normal return. Consume or close it on the render thread
     * in the same frame; on failure the producer closes the run.
     */
    void appendFeature(VanillaFeatureGlyphRun run);
}
