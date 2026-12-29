/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application.port;

import combatant.client.features.gui.domain.profile.ProfileCategory;
import combatant.client.features.gui.domain.profile.ProfileDescriptor;
import combatant.client.features.gui.domain.profile.ProfileDiffResult;

import java.util.List;
import java.util.Optional;

public interface ProfileQueryPort {
    List<ProfileDescriptor> profiles(ProfileCategory category);
    Optional<ProfileDescriptor> profile(ProfileCategory category, String id);
    ProfileDiffResult diff(ProfileCategory category, String id);
}
