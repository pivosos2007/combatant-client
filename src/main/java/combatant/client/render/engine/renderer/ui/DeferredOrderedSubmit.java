/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;

public record DeferredOrderedSubmit(UiLayer layer, ViewportContext viewport,
                                    UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot,
                                    OrderedUiBatcher batcher) implements Deferred2DSubmit {
    @Override
    public void submit() {
        if (batcher == null) return;
        batcher.flush(true);
        UiRenderDispatcher.flushLayer();
    }

    @Override
    public void release() {
        batcher.recycleAfterDeferred();
    }
}
