/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.engine.text.backend.TextPlacementMode;
import combatant.client.render.engine.uniform.MeshBuilder;

/**
 * Caller-owned destination for ordinary, already-shaped glyph runs.
 * Geometry is borrowed only until append returns; a deferred sink must copy it
 * and retain the associated atlas before returning. No renderer-global scope is installed.
 */
@FunctionalInterface
public interface GlyphMeshSink {
    void append(String label, GlyphFont font, MeshBuilder mesh,
                RenderPipeline pipeline, TextPlacementMode placement);
}
