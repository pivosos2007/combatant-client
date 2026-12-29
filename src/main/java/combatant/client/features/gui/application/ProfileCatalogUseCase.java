/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.application.port.ProfileQueryPort;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.profile.ProfileCategory;
import combatant.client.features.gui.domain.profile.ProfileDescriptor;
import combatant.client.features.gui.domain.profile.ProfileDiffResult;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ProfileCatalogUseCase {
    private final ProfileQueryPort port;
    public ProfileCatalogUseCase(ProfileQueryPort port) { this.port = Objects.requireNonNull(port, "port"); }
    public List<ProfileDescriptor> profiles(ProfileCategory category) {
        return List.copyOf(port.profiles(Objects.requireNonNullElse(category, ProfileCategory.MODULES)));
    }
    public Optional<ProfileDescriptor> profile(ProfileCategory category, String id) {
        if (category == null || id == null || id.isBlank()) return Optional.empty();
        return port.profile(category, id.trim());
    }
    public ProfileDiffResult diff(ProfileCategory category, String id) {
        if (category == null || id == null || id.isBlank()) {
            return ProfileDiffResult.failed(Objects.requireNonNullElse(category, ProfileCategory.MODULES),
                    GuiProblem.of("gui.profile.id_required"));
        }
        try {
            ProfileDiffResult result = port.diff(category, id.trim());
            return result != null ? result
                    : ProfileDiffResult.failed(category, GuiProblem.of("gui.profile.diff_failed", id));
        } catch (RuntimeException failure) {
            return ProfileDiffResult.failed(category, GuiProblem.of("gui.profile.diff_failed", id));
        }
    }
}
