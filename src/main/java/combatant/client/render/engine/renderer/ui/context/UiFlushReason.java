/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.context;

public enum UiFlushReason {
    UNKNOWN,
    EXPLICIT,
    PROJECTION,
    SCISSOR,
    VANILLA_TEXT,
    UI_TEXTURE,
    TEXTURED_DIRECT,
    AUTO_BATCH,
    RENDER_END,
    DEFERRED_ACTION,
    LAYER
}
