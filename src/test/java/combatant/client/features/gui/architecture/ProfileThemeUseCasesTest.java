/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.architecture;

import combatant.client.features.gui.application.ManageProfilesUseCase;
import combatant.client.features.gui.application.ProfileCatalogUseCase;
import combatant.client.features.gui.application.ThemeCatalogUseCase;
import combatant.client.features.gui.application.ThemeEditorUseCase;
import combatant.client.features.gui.application.port.ProfileCommandPort;
import combatant.client.features.gui.application.port.ProfileQueryPort;
import combatant.client.features.gui.application.port.ThemeCommandPort;
import combatant.client.features.gui.application.port.ThemeQueryPort;
import combatant.client.features.gui.domain.DataValue;
import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.profile.ProfileApplyResult;
import combatant.client.features.gui.domain.profile.ProfileCategory;
import combatant.client.features.gui.domain.profile.ProfileChange;
import combatant.client.features.gui.domain.profile.ProfileChangeKind;
import combatant.client.features.gui.domain.profile.ProfileDescriptor;
import combatant.client.features.gui.domain.profile.ProfileDiff;
import combatant.client.features.gui.domain.profile.ProfileDiffEntry;
import combatant.client.features.gui.domain.profile.ProfileDiffResult;
import combatant.client.features.gui.domain.theme.ThemeCatalog;
import combatant.client.features.gui.domain.theme.ThemeDescriptor;
import combatant.client.features.gui.domain.theme.ThemeDraft;
import combatant.client.features.gui.domain.theme.ThemeGradient;
import combatant.client.features.gui.domain.theme.ThemePalette;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ProfileThemeUseCasesTest {

    private static ProfileDescriptor profile(String id) {
        return new ProfileDescriptor(id, id + " name", ProfileCategory.MODULES, "tester", 1, 2, 1, "0.4.2");
    }

    private static final class FakeProfiles implements ProfileQueryPort, ProfileCommandPort {
        final List<ProfileDescriptor> profiles = new ArrayList<>();
        ProfileDiffResult diffResult = ProfileDiffResult.ok(ProfileDiff.empty(ProfileCategory.MODULES));
        RuntimeException diffFailure;
        Exception commandFailure;
        boolean deleteResult = true;
        int applyResult = 1;

        @Override public List<ProfileDescriptor> profiles(ProfileCategory category) {
            return profiles.stream().filter(p -> p.category() == category).toList();
        }
        @Override public Optional<ProfileDescriptor> profile(ProfileCategory category, String id) {
            return profiles.stream().filter(p -> p.category() == category && p.id().equals(id)).findFirst();
        }
        @Override public ProfileDiffResult diff(ProfileCategory category, String id) {
            if (diffFailure != null) throw diffFailure;
            return diffResult;
        }
        @Override public ProfileDescriptor saveCurrent(ProfileCategory category, String name) throws Exception {
            if (commandFailure != null) throw commandFailure;
            return new ProfileDescriptor("saved-" + name, name, category, "tester", 1, 2, 1, "");
        }
        @Override public ProfileDescriptor overwrite(ProfileCategory category, String id) throws Exception {
            if (commandFailure != null) throw commandFailure;
            return ProfileThemeUseCasesTest.profile(id);
        }
        @Override public ProfileApplyResult apply(ProfileCategory category, String id) throws Exception {
            if (commandFailure != null) throw commandFailure;
            return new ProfileApplyResult(applyResult, 0, 0, 0, 0);
        }
        @Override public ProfileDescriptor rename(ProfileCategory category, String id, String newName) throws Exception {
            if (commandFailure != null) throw commandFailure;
            return new ProfileDescriptor(id, newName, category, "tester", 1, 2, 1, "");
        }
        @Override public boolean delete(ProfileCategory category, String id) throws Exception {
            if (commandFailure != null) throw commandFailure;
            return deleteResult;
        }
        @Override public ProfileDescriptor importFile(String sourcePath, boolean moveSource) throws Exception {
            if (commandFailure != null) throw commandFailure;
            return ProfileThemeUseCasesTest.profile("imported");
        }
    }

    private static ThemeDescriptor theme(String id, boolean builtin) {
        ThemePalette palette = new ThemePalette(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
        ThemeGradient gradient = new ThemeGradient(false, 1, 1, 90f);
        return new ThemeDescriptor(id, id + " name", builtin, palette, gradient, gradient, gradient, gradient, gradient);
    }

    private static final class FakeThemes implements ThemeQueryPort, ThemeCommandPort {
        ThemeCatalog catalog = new ThemeCatalog(List.of(theme("classic", true), theme("custom", false)), "classic");
        Exception failure;
        boolean deleteResult = true;
        ThemeDescriptor saved;
        String activated;

        @Override public ThemeCatalog catalog() { return catalog; }
        @Override public ThemeDescriptor saveDraft(ThemeDraft draft, boolean select) throws Exception {
            if (failure != null) throw failure;
            return saved != null ? saved : theme(draft.id() == null ? "new-id" : draft.id(), false);
        }
        @Override public boolean deleteCustom(String id) throws Exception {
            if (failure != null) throw failure;
            return deleteResult;
        }
        @Override public void activate(String id) throws Exception {
            if (failure != null) throw failure;
            activated = id;
        }
    }

    @Test
    void profileDomainModelsValidateAndCountDifferences() {
        ProfileDescriptor descriptor = profile("main");
        assertEquals("main name", descriptor.name());
        assertThrows(IllegalArgumentException.class, () -> new ProfileDescriptor(" ", "x",
                ProfileCategory.HUD, "a", 1, 1, 1, ""));
        assertThrows(IllegalArgumentException.class, () -> new ProfileApplyResult(-1, 0, 0, 0, 0));
        ProfileChange added = new ProfileChange("key", null, new DataValue.Bool(true), ProfileChangeKind.ADDED);
        ProfileDiff diff = new ProfileDiff(ProfileCategory.HUD,
                List.of(new ProfileDiffEntry("owner", "Owner", List.of(added))));
        assertEquals(1, diff.changeCount());
        assertFalse(diff.isEmpty());
        assertTrue(new ProfileApplyResult(1, 0, 0, 0, 0).hasLosses() == false);
        assertTrue(new ProfileApplyResult(1, 0, 1, 0, 0).hasLosses());
        assertTrue(ProfileCategory.fromKey("HUD") == ProfileCategory.HUD);
        assertFalse(ProfileDiffResult.ok(diff).problem() != null);
    }

    @Test
    void profileUseCasesValidateAndReturnReceipts() {
        FakeProfiles fake = new FakeProfiles();
        fake.profiles.add(profile("p1"));
        ProfileCatalogUseCase catalog = new ProfileCatalogUseCase(fake);
        ManageProfilesUseCase manage = new ManageProfilesUseCase(fake);

        assertEquals(1, catalog.profiles(ProfileCategory.MODULES).size());
        assertEquals("p1", catalog.profile(ProfileCategory.MODULES, " p1 ").orElseThrow().id());
        assertTrue(catalog.profile(null, "p1").isEmpty());
        assertEquals("gui.profile.id_required",
                catalog.diff(ProfileCategory.MODULES, " ").problem().code());
        fake.diffFailure = new IllegalStateException("boom");
        assertEquals("gui.profile.diff_failed",
                catalog.diff(ProfileCategory.MODULES, "p1").problem().code());
        fake.diffFailure = null;

        assertTrue(manage.saveCurrent(ProfileCategory.HUD, " Setup ").isApplied());
        assertEquals("saved-Setup", manage.saveCurrent(ProfileCategory.HUD, "Setup").profile().id());
        assertEquals("gui.profile.name_required",
                manage.saveCurrent(ProfileCategory.HUD, " ").problem().code());
        assertEquals("gui.profile.category_required",
                manage.saveCurrent(null, "x").problem().code());
        assertTrue(manage.overwrite(ProfileCategory.MODULES, "p1").isApplied());
        assertEquals("gui.profile.id_required",
                manage.overwrite(ProfileCategory.MODULES, "").problem().code());
        assertEquals(1, manage.apply(ProfileCategory.MODULES, "p1").result().appliedOwners());
        assertEquals("gui.profile.id_required",
                manage.apply(ProfileCategory.MODULES, null).problem().code());
        assertEquals("Renamed", manage.rename(ProfileCategory.MODULES, "p1", " Renamed ").profile().name());
        assertEquals("gui.profile.name_required",
                manage.rename(ProfileCategory.MODULES, "p1", " ").problem().code());
        assertEquals(EditOutcome.APPLIED, manage.delete(ProfileCategory.MODULES, "p1").outcome());
        fake.deleteResult = false;
        assertEquals(EditOutcome.UNCHANGED, manage.delete(ProfileCategory.MODULES, "p1").outcome());
        assertEquals(EditOutcome.APPLIED, manage.importFile("a.cbcfg", false).outcome());
        assertEquals("gui.profile.path_required", manage.importFile(" ", false).problem().code());

        fake.commandFailure = new Exception("io");
        assertEquals(EditOutcome.FAILED, manage.saveCurrent(ProfileCategory.HUD, "x").outcome());
        assertEquals("gui.profile.apply_failed", manage.apply(ProfileCategory.MODULES, "p1").problem().code());
        assertEquals("gui.profile.rename_failed",
                manage.rename(ProfileCategory.MODULES, "p1", "n").problem().code());
        assertEquals("gui.profile.delete_failed",
                manage.delete(ProfileCategory.MODULES, "p1").problem().code());
        assertEquals("gui.profile.import_failed", manage.importFile("a.cbcfg", false).problem().code());
    }

    @Test
    void themeDraftAndEditorUseCasesStayPureAndReceipted() {
        FakeThemes fake = new FakeThemes();
        ThemeCatalogUseCase catalog = new ThemeCatalogUseCase(fake);
        ThemeEditorUseCase editor = new ThemeEditorUseCase(fake, fake);

        ThemeDraft draft = catalog.draftFrom(null, "Fresh");
        assertNotNull(draft);
        assertNull(draft.id());
        assertEquals("classic", draft.sourceId());
        assertEquals("Fresh", draft.name());
        ThemeDraft edited = draft.withName("Renamed")
                .withPalette(new ThemePalette(9, 8, 7, 6, 5, 4, 3, 2, 1, 0, 1, 2))
                .withWindowGradient(new ThemeGradient(true, 1, 2, 45f));
        assertEquals("Renamed", edited.name());
        assertTrue(edited.windowGradient().enabled());
        assertThrows(IllegalArgumentException.class, () -> draft.withName(" "));
        assertNull(catalog.draftForEdit("classic"));
        assertEquals("custom", catalog.draftForEdit("custom").id());

        assertTrue(editor.save(edited, true).isApplied());
        assertFalse(editor.save(null, true).isApplied());
        assertEquals("gui.theme.name_required", editor.save(null, true).problem().code());

        assertEquals(EditOutcome.APPLIED, editor.activate("custom").outcome());
        assertEquals("custom", fake.activated);
        fake.activated = null;
        assertEquals(EditOutcome.UNCHANGED, editor.activate("classic").outcome());
        assertNull(fake.activated);
        assertEquals("gui.theme.missing", editor.activate("missing").problem().code());
        assertEquals("gui.theme.id_required", editor.activate(" ").problem().code());
        assertEquals(EditOutcome.APPLIED, editor.delete("custom").outcome());
        fake.deleteResult = false;
        assertEquals(EditOutcome.UNCHANGED, editor.delete("custom").outcome());
        fake.failure = new Exception("disk");
        assertEquals("gui.theme.save_failed", editor.save(edited, false).problem().code());
        assertEquals("gui.theme.activate_failed", editor.activate("custom").problem().code());
        assertEquals("gui.theme.delete_failed", editor.delete("custom").problem().code());
    }
}
