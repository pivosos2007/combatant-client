/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application.port;

import combatant.client.features.gui.domain.profile.ProfileApplyResult;
import combatant.client.features.gui.domain.profile.ProfileCategory;
import combatant.client.features.gui.domain.profile.ProfileDescriptor;

public interface ProfileCommandPort {
    ProfileDescriptor saveCurrent(ProfileCategory category, String name) throws Exception;
    ProfileDescriptor overwrite(ProfileCategory category, String id) throws Exception;
    ProfileApplyResult apply(ProfileCategory category, String id) throws Exception;
    ProfileDescriptor rename(ProfileCategory category, String id, String newName) throws Exception;
    boolean delete(ProfileCategory category, String id) throws Exception;
    ProfileDescriptor importFile(String sourcePath, boolean moveSource) throws Exception;
}
