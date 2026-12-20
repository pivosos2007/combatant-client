/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.config.values.ConfigValue;

/**
 * Optional owner contract for dynamically created setting values whose text
 * metadata cannot be expressed by field annotations.
 */
@FunctionalInterface
public interface SettingTextMetadataProvider {
    /** Returns explicit metadata for the value, or null to fall back to annotations/defaults. */
    SettingTextMetadata textMetadata(ConfigValue<?> value);
}
