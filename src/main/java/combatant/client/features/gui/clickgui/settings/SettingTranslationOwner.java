/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

/**
 * Presentation contract for owners that override the default {@code setting.<owner>}
 * translation-key prefix. Model ownership stays on {@code SettingOwner}.
 */
public interface SettingTranslationOwner {
    String getTranslationKeyPrefix();
}
