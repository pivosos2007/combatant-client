/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.clip;

import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import java.util.List;

/**
 * Immutable renderer-visible shape-clip state.
 *
 * <p>The primitive list describes the ordered intersection from outermost to innermost. Bounds are
 * culling/resource metadata only and never imply active GPU scissor state.</p>
 */
public record UiClipSnapshot(long id, UiRect logicalBounds, List<UiShape> primitives) {
    public static final UiClipSnapshot NONE = new UiClipSnapshot(
            0L, new UiRect(0f, 0f, 0f, 0f), List.of());

    public UiClipSnapshot {
        logicalBounds = logicalBounds != null ? logicalBounds : new UiRect(0f, 0f, 0f, 0f);
        if (!(primitives instanceof UiClipPrimitiveList)) {
            primitives = primitives == null ? List.of() : List.copyOf(primitives);
        }
    }

    public boolean active() {
        return id != 0L && !primitives.isEmpty();
    }

    public boolean usesAnalyticPipeline() {
        return active();
    }
}
