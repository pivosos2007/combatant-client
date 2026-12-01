/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;

/**
 * Per-render script inputs. width/height are logical UI units in the same coordinate space used by
 * node width/height/padding/fontSize; they are not raw framebuffer pixels.
 */
// TODO: Expose safe scoped component context and environment to scripts; keep GPU and Minecraft domain operations behind existing host contracts.
public record UiScriptRenderContext(
        long frame,
        double time,
        double delta,
        float width,
        float height,
        UiProps props
) {
    public UiScriptRenderContext {
        props = props != null ? props : UiProps.EMPTY;
    }
}
