/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.theme;

/** Twelve semantic click-GUI theme colors as straight ARGB values. */
public record ThemePalette(int windowBg, int windowHeader, int windowStroke, int surface, int surfaceHover,
                           int cardEnabled, int cardDisabled, int textPrimary, int textMuted,
                           int accent, int accentSoft, int strokeSoft) {
}
