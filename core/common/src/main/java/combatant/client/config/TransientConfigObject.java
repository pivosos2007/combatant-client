/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

/** Marker for code-only config objects that the serializer must neither load nor write. */
public interface TransientConfigObject extends ConfigObject {
}
