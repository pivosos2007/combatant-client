/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

/** Supplies the directory of this config object's JSON file relative to the configuration root. */
public interface ConfigPathProvider {
    String configSubdirectory();
}
