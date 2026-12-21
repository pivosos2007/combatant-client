/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

/**
 * Model owner of settings and their persistence lifetime. Presentation concerns such as
 * translation-key prefixes and field annotations are resolved by the presentation layer.
 */
public interface SettingOwner {
    /** Stable owner identity used for failure records, declarations and lookup. */
    String name();

    void saveConfig();
}
