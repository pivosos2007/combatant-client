/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

/** Optional module-owned migration for legacy map-shaped settings payloads. */
public interface LegacyConfigMigration {
    void migrateLegacyConfig(Object legacyJson);
}
