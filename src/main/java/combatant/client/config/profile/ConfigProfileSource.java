/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import combatant.client.config.ConfigObject;

import java.util.List;
import java.util.Objects;

/** Extension point for profile-owned configuration types outside the module registry. */
public interface ConfigProfileSource {
    record Owner(String ownerId, String displayName, ConfigObject owner) {
        public Owner {
            Objects.requireNonNull(ownerId, "ownerId");
            Objects.requireNonNull(owner, "owner");
        }
    }

    default List<Owner> owners(ConfigProfileType type) {
        return List.of();
    }

    default ConfigObject resolveOwner(String ownerId) {
        return null;
    }
}
