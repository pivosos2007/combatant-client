/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.context;

public enum UiLayer {
    
    BEFORE_VANILLA_GUI,

    HUD_FIRST,
    HUD_BEFORE_MISC_OVERLAYS,
    HUD_AFTER_MISC_OVERLAYS,
    HUD_AFTER_BOSS_BAR,
    HUD_BEFORE_DEMO_TIMER,
    HUD_BEFORE_CHAT,
    HUD_AFTER_SUBTITLES,
    HUD_LAST,

    AFTER_VANILLA_GUI,

    SCREEN_ABSOLUTE_TOP
}
