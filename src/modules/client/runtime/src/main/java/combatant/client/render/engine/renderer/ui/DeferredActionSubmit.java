/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.ScissorFunction;

public record DeferredActionSubmit(UiLayer layer, ViewportContext viewport,
                                   UiScissorSnapshot scissorSnapshot, UiClipSnapshot clipSnapshot,
                                   Runnable action) implements Deferred2DSubmit {
    @Override
    public void submit() {
        if (action != null) {
            ScissorFunction.withReplayScope(() ->
                    ClipFunction.withCapturedSnapshot(clipSnapshot, this::submitCaptured));
        }
    }

    private void submitCaptured() {
        try {
            action.run();
            UiRenderDispatcher.flushBatch();
        } catch (RuntimeException | Error failure) {
            // Cancel unsubmitted work before the borrowed clipping scopes are restored.
            // GPU-owned handles and transferred pins retain their normal fence lifetime.
            try {
                CombatantRenderSystem.ui().discardPending();
            } catch (RuntimeException | Error cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }
}
