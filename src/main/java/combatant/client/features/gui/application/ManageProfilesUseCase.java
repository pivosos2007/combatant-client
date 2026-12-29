/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.application.port.ProfileCommandPort;
import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.profile.ProfileApplyReceipt;
import combatant.client.features.gui.domain.profile.ProfileApplyResult;
import combatant.client.features.gui.domain.profile.ProfileCategory;
import combatant.client.features.gui.domain.profile.ProfileDescriptor;
import combatant.client.features.gui.domain.profile.ProfileMutationReceipt;

import java.util.Objects;

/** Typed profile commands converting storage/service failures into explicit receipts. */
public final class ManageProfilesUseCase {
    private final ProfileCommandPort port;
    public ManageProfilesUseCase(ProfileCommandPort port) { this.port = Objects.requireNonNull(port, "port"); }

    public ProfileMutationReceipt saveCurrent(ProfileCategory category, String name) {
        if (category == null) return invalid("gui.profile.category_required");
        if (name == null || name.isBlank()) return invalid("gui.profile.name_required");
        try {
            ProfileDescriptor saved = port.saveCurrent(category, name.trim());
            return saved == null ? failed("gui.profile.save_failed") : ProfileMutationReceipt.applied(saved);
        } catch (Exception failure) {
            return failed("gui.profile.save_failed");
        }
    }

    public ProfileMutationReceipt overwrite(ProfileCategory category, String id) {
        if (category == null) return invalid("gui.profile.category_required");
        if (id == null || id.isBlank()) return invalid("gui.profile.id_required");
        try {
            ProfileDescriptor saved = port.overwrite(category, id.trim());
            return saved == null ? failed("gui.profile.save_failed") : ProfileMutationReceipt.applied(saved);
        } catch (Exception failure) {
            return failed("gui.profile.save_failed");
        }
    }

    public ProfileApplyReceipt apply(ProfileCategory category, String id) {
        if (category == null || id == null || id.isBlank()) {
            return ProfileApplyReceipt.failed(GuiProblem.of("gui.profile.id_required"), null);
        }
        try {
            ProfileApplyResult result = port.apply(category, id.trim());
            return result == null
                    ? ProfileApplyReceipt.failed(GuiProblem.of("gui.profile.apply_failed", id), null)
                    : ProfileApplyReceipt.applied(result);
        } catch (Exception failure) {
            return ProfileApplyReceipt.failed(GuiProblem.of("gui.profile.apply_failed", id), null);
        }
    }

    public ProfileMutationReceipt rename(ProfileCategory category, String id, String newName) {
        if (category == null) return invalid("gui.profile.category_required");
        if (id == null || id.isBlank()) return invalid("gui.profile.id_required");
        if (newName == null || newName.isBlank()) return invalid("gui.profile.name_required");
        try {
            ProfileDescriptor renamed = port.rename(category, id.trim(), newName.trim());
            return renamed == null ? failed("gui.profile.rename_failed")
                    : ProfileMutationReceipt.applied(renamed);
        } catch (Exception failure) {
            return failed("gui.profile.rename_failed");
        }
    }

    public ProfileMutationReceipt delete(ProfileCategory category, String id) {
        if (category == null) return invalid("gui.profile.category_required");
        if (id == null || id.isBlank()) return invalid("gui.profile.id_required");
        try {
            boolean removed = port.delete(category, id.trim());
            return removed
                    ? new ProfileMutationReceipt(EditOutcome.APPLIED, null, null, null)
                    : new ProfileMutationReceipt(EditOutcome.UNCHANGED, null, null, null);
        } catch (Exception failure) {
            return failed("gui.profile.delete_failed");
        }
    }

    public ProfileMutationReceipt importFile(String sourcePath, boolean moveSource) {
        if (sourcePath == null || sourcePath.isBlank()) return invalid("gui.profile.path_required");
        try {
            ProfileDescriptor imported = port.importFile(sourcePath.trim(), moveSource);
            return imported == null ? failed("gui.profile.import_failed")
                    : ProfileMutationReceipt.applied(imported);
        } catch (Exception failure) {
            return failed("gui.profile.import_failed");
        }
    }

    private static ProfileMutationReceipt invalid(String code) {
        return new ProfileMutationReceipt(EditOutcome.INVALID, GuiProblem.of(code), null, null);
    }

    private static ProfileMutationReceipt failed(String code) {
        return ProfileMutationReceipt.failed(GuiProblem.of(code), null);
    }
}
