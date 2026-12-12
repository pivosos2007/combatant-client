/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

/**
 * Explicit authority policy for configuration writes.
 */
public enum MutationPolicy {
    /** User-initiated or external edit (GUI, command, addon, direct API). Enforces all edit restrictions and structural validation. */
    INTERACTIVE,
    /** Loading persisted user intent from disk or profile. Enforces structural invariants while preserving valid preferences that are temporarily inapplicable. */
    PERSISTENCE_LOAD,
    /** Internal model synchronization or reset. Enforces structural validation. */
    INTERNAL
}
