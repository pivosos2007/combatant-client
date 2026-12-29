/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.presentation;

import combatant.client.features.gui.application.GuiApplication;
import combatant.client.features.gui.application.port.HudEditPort;
import combatant.client.features.gui.application.port.HudQueryPort;
import combatant.client.features.gui.application.port.MainSettingsQueryPort;
import combatant.client.features.gui.application.port.ProfileCommandPort;
import combatant.client.features.gui.application.port.ProfileQueryPort;
import combatant.client.features.gui.application.port.SettingEditPort;
import combatant.client.features.gui.application.port.SettingQueryPort;
import combatant.client.features.gui.application.port.ThemeCommandPort;
import combatant.client.features.gui.application.port.ThemeQueryPort;
import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.GuiOwner;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.MainSectionDescriptor;
import combatant.client.features.gui.domain.ModuleDescriptor;
import combatant.client.features.gui.domain.ModuleSnapshot;
import combatant.client.features.gui.domain.SettingKey;
import combatant.client.features.gui.domain.hud.HudEdit;
import combatant.client.features.gui.domain.hud.HudElementSnapshot;
import combatant.client.features.gui.domain.profile.ProfileApplyResult;
import combatant.client.features.gui.domain.profile.ProfileCategory;
import combatant.client.features.gui.domain.profile.ProfileDescriptor;
import combatant.client.features.gui.domain.profile.ProfileDiffResult;
import combatant.client.features.gui.domain.setting.BooleanSetting;
import combatant.client.features.gui.domain.setting.ChoiceSetting;
import combatant.client.features.gui.domain.setting.NumberSetting;
import combatant.client.features.gui.domain.setting.NumericRange;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingEdit;
import combatant.client.features.gui.domain.setting.SettingOption;
import combatant.client.features.gui.domain.setting.SettingOptionState;
import combatant.client.features.gui.domain.setting.OptionGroupSetting;
import combatant.client.features.gui.domain.theme.ThemeCatalog;
import combatant.client.features.gui.domain.theme.ThemeDescriptor;
import combatant.client.features.gui.domain.theme.ThemeDraft;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GuiWorkspaceControllerTest {

    private static final class FakeModel implements SettingQueryPort, SettingEditPort, MainSettingsQueryPort {
        final Map<String, Boolean> enabled = new LinkedHashMap<>();
        final Map<String, Boolean> flag = new LinkedHashMap<>();
        final List<String> persistedModules = new ArrayList<>();
        final List<SettingKey> persistedSettings = new ArrayList<>();
        final List<SettingEdit> edits = new ArrayList<>();
        EditReceipt nextToggle = EditReceipt.applied();

        FakeModel() {
            enabled.put("alpha", true);
            enabled.put("beta", false);
            flag.put("alpha", true);
            flag.put("beta", false);
        }

        @Override public List<MainSectionDescriptor> mainSections() {
            throw new AssertionError("Modules cannot request global settings");
        }

        private ModuleSnapshot module(String id, String displayName, boolean listed, boolean available, String category) {
            ModuleDescriptor descriptor = new ModuleDescriptor(id, category, "basic", "basic",
                    List.of(id + "-alias"), listed, "module." + id + ".description", displayName);
            return new ModuleSnapshot(descriptor, enabled.getOrDefault(id, false), available,
                    available ? null : GuiProblem.of("module.unavailable.environment", id));
        }

        @Override public long revision() { return 1L; }
        @Override public List<ModuleSnapshot> modules() {
            return List.of(
                    module("alpha", "Alpha Module", true, true, "combat"),
                    module("beta", "Beta Module", true, false, "movement"),
                    module("gamma", "Gamma Hidden", false, true, "visuals"));
        }
        @Override public Optional<ModuleSnapshot> module(String id) {
            return modules().stream().filter(m -> m.id().equals(id)).findFirst();
        }
        @Override public List<Setting> settings(GuiOwner owner) {
            if (owner.kind() != GuiOwner.Kind.MODULE) return List.of();
            String id = owner.id();
            if (!enabled.containsKey(id)) return List.of();
            List<Setting> out = new ArrayList<>();
            SettingKey flagKey = new SettingKey(owner, "flag");
            out.add(new BooleanSetting(flagKey, id + "_flag", flag.getOrDefault(id, false),
                    combatant.client.features.gui.domain.setting.SettingAvailability.operational()));
            SettingKey groupKey = new SettingKey(owner, "group");
            out.add(new OptionGroupSetting(groupKey, id + "_group", "group",
                    List.of(new SettingOptionState("one", true, true, true, true, null),
                            new SettingOptionState("two", false, false, true, true, null)),
                    combatant.client.features.gui.domain.setting.SettingAvailability.operational()));
            if ("alpha".equals(id)) {
                out.add(new NumberSetting(new SettingKey(owner, "range"), "alpha_range", 3.5,
                        new NumericRange(0, 10), false,
                        combatant.client.features.gui.domain.setting.SettingAvailability.operational()));
                out.add(new BooleanSetting(new SettingKey(owner, "hidden"), "alpha_hidden", true,
                        new combatant.client.features.gui.domain.setting.SettingAvailability(
                                false, GuiProblem.of("value.hidden"), true, null, true, null, true, null)));
            }
            return out;
        }
        @Override public Optional<Setting> setting(SettingKey key) {
            return settings(key.owner()).stream().filter(s -> s.key().equals(key)).findFirst();
        }
        @Override public EditReceipt apply(SettingEdit edit) {
            edits.add(edit);
            if (edit instanceof BooleanSetting.Toggle toggle) {
                flag.put(toggle.key().owner().id(), toggle.value());
                return EditReceipt.applied();
            }
            return EditReceipt.prohibited(GuiProblem.of("value.read_only"));
        }
        @Override public EditReceipt setModuleEnabled(String moduleId, boolean value) {
            if (!enabled.containsKey(moduleId)) return EditReceipt.invalid(GuiProblem.of("gui.module.missing", moduleId));
            if (!"alpha".equals(moduleId)) {
                return EditReceipt.prohibited(GuiProblem.of("module.unavailable.environment", moduleId));
            }
            if (enabled.get(moduleId) == value) return EditReceipt.unchanged();
            enabled.put(moduleId, value);
            return nextToggle;
        }
        @Override public void persistSetting(SettingKey key) { persistedSettings.add(key); }
        @Override public void persistModule(String moduleId) { persistedModules.add(moduleId); }
    }

    private static GuiApplication application(FakeModel model) {
        MainSettingsQueryPort main = model;
        HudQueryPort hudQuery = new HudQueryPort() {
            @Override public long revision() { return 1L; }
            @Override public List<HudElementSnapshot> elements() { return List.of(); }
            @Override public Optional<HudElementSnapshot> element(String id) { return Optional.empty(); }
        };
        HudEditPort hudEdit = new HudEditPort() {
            @Override public EditReceipt apply(HudEdit edit) { return EditReceipt.invalid(GuiProblem.of("gui.hud.unknown")); }
            @Override public void persist(String elementId) { }
        };
        ProfileQueryPort profileQuery = new ProfileQueryPort() {
            @Override public List<ProfileDescriptor> profiles(ProfileCategory category) { return List.of(); }
            @Override public Optional<ProfileDescriptor> profile(ProfileCategory category, String id) { return Optional.empty(); }
            @Override public ProfileDiffResult diff(ProfileCategory category, String id) {
                return ProfileDiffResult.ok(combatant.client.features.gui.domain.profile.ProfileDiff.empty(category));
            }
        };
        ProfileCommandPort profileCommands = new ProfileCommandPort() {
            @Override public ProfileDescriptor saveCurrent(ProfileCategory category, String name) { return null; }
            @Override public ProfileDescriptor overwrite(ProfileCategory category, String id) { return null; }
            @Override public ProfileApplyResult apply(ProfileCategory category, String id) { return null; }
            @Override public ProfileDescriptor rename(ProfileCategory category, String id, String newName) { return null; }
            @Override public boolean delete(ProfileCategory category, String id) { return false; }
            @Override public ProfileDescriptor importFile(String sourcePath, boolean moveSource) { return null; }
        };
        ThemeQueryPort themeQuery = () -> new ThemeCatalog(List.of(), null);
        ThemeCommandPort themeCommands = new ThemeCommandPort() {
            @Override public ThemeDescriptor saveDraft(ThemeDraft draft, boolean select) { return null; }
            @Override public boolean deleteCustom(String id) { return false; }
            @Override public void activate(String id) { }
        };
        return new GuiApplication(model, model, main, hudQuery, hudEdit,
                profileQuery, profileCommands, themeQuery, themeCommands);
    }

    @Test
    void panelsNavigateIndependentlyAndSearchRevealsAllMatchingGroups() {
        var controller = new GuiWorkspaceController(application(new FakeModel()));
        assertNull(controller.snapshot(false).detail());
        assertTrue(controller.handleAction("workspace:filter:combat:combatant:attack"));
        assertTrue(controller.handleAction("workspace:module:select:alpha"));
        assertTrue(controller.handleAction("workspace:module:select:beta"));
        assertEquals("alpha", controller.openedDetail("combat").id());
        assertEquals("beta", controller.openedDetail("movement").id());
        assertTrue(controller.backFromSettings("movement"));
        assertNull(controller.openedDetail("movement"));
        assertNotNull(controller.openedDetail("combat"));
        assertFalse(controller.handleAction("workspace:module:select:gamma"));
        controller.setSearch("Alpha Module");
        assertNull(controller.openedDetail("combat"));
        assertEquals("", controller.filter("combat"));
        assertEquals("alpha", controller.snapshot(false).modules().getFirst().id());
        controller.setSearch("");
        assertEquals("combatant:attack", controller.filter("combat"));
        assertFalse(controller.handleAction("workspace:section:combatant:configs"));
    }

    @Test
    void modulesSectionListsListedModulesFiltersSearchAndBuildsTypedDetail() {
        FakeModel model = new FakeModel();
        GuiWorkspaceController controller = new GuiWorkspaceController(application(model));

        GuiWorkspaceController.Snapshot initial = controller.snapshot();
        assertEquals("alpha", initial.selectedModuleId());
        assertEquals(List.of("alpha", "beta"), initial.modules().stream().map(GuiWorkspaceController.ModuleView::id).toList());
        assertTrue(initial.modules().get(0).enabled());
        assertFalse(initial.modules().get(1).available());
        assertEquals("Alpha Module", initial.modules().get(0).displayName());
        assertEquals("module.alpha", initial.modules().get(0).labelKey());
        assertEquals("module.alpha.description", initial.modules().get(0).descriptionKey());

        GuiWorkspaceController.ModuleDetail detail = initial.detail();
        assertEquals("alpha", detail.id());
        assertEquals(3, detail.settings().size());
        GuiWorkspaceController.SettingView flag = detail.settings().get(0);
        assertEquals("boolean", flag.kind());
        assertEquals("Flag", flag.label());
        assertEquals("on", flag.value());
        assertTrue(flag.editable());
        assertTrue(flag.selected());
        assertEquals("workspace:setting:toggle:module:alpha/flag", flag.action());
        GuiWorkspaceController.SettingView group = detail.settings().get(1);
        assertEquals("option_group", group.kind());
        assertEquals("1/2", group.value());
        assertTrue(group.editable());
        assertNull(group.action());
        assertEquals("number", detail.settings().get(2).kind());
        assertEquals("3.50", detail.settings().get(2).value());

        assertTrue(controller.handleAction("workspace:search:focus"));
        assertTrue(controller.searchFocused());
        controller.appendSearch("be");
        GuiWorkspaceController.Snapshot filtered = controller.snapshot();
        assertTrue(filtered.searchFocused());
        assertEquals("be", filtered.search());
        assertEquals(List.of("beta"), filtered.modules().stream().map(GuiWorkspaceController.ModuleView::id).toList());
        assertEquals("beta", filtered.selectedModuleId());
        assertEquals("beta", filtered.detail().id());

        controller.appendSearch("zzz");
        GuiWorkspaceController.Snapshot empty = controller.snapshot();
        assertTrue(empty.modules().isEmpty());
        assertNull(empty.detail());
        assertTrue(controller.handleAction("workspace:search:clear"));
        assertEquals("", controller.searchQuery());
        assertTrue(controller.searchFocused());
        controller.backspaceSearch();
        assertEquals("", controller.searchQuery());
    }

    @Test
    void navigationSelectionAndKeyboardMovementStayOnActionUseCases() {
        FakeModel model = new FakeModel();
        GuiWorkspaceController controller = new GuiWorkspaceController(application(model));

        assertTrue(controller.moveSelection(1));
        assertEquals("beta", controller.selectedModuleId());
        assertFalse(controller.moveSelection(1), "selection clamps at the end");
        assertTrue(controller.handleAction("workspace:module:select:alpha"));
        assertEquals("alpha", controller.selectedModuleId());
        assertFalse(controller.moveSelection(-1), "selection clamps at the start");
        assertFalse(controller.handleAction("workspace:module:select:missing"));
        assertEquals(GuiWorkspaceController.STATUS_REJECTED, controller.snapshot().statusKey());
    }

    @Test
    void moduleAndSettingActionsDelegateToAuthoritativeUseCasesWithReceipts() {
        FakeModel model = new FakeModel();
        GuiWorkspaceController controller = new GuiWorkspaceController(application(model));

        assertTrue(controller.handleAction("workspace:module:toggle:alpha"));
        assertFalse(model.enabled.get("alpha"));
        assertEquals(List.of("alpha"), model.persistedModules);
        GuiWorkspaceController.Snapshot toggled = controller.snapshot();
        assertFalse(toggled.modules().get(0).enabled());
        assertEquals(GuiWorkspaceController.STATUS_MODULE_CHANGED, toggled.statusKey());
        assertEquals("alpha", toggled.statusDetail());

        assertTrue(controller.handleAction("workspace:module:toggle:beta"));
        GuiWorkspaceController.Snapshot refused = controller.snapshot();
        assertEquals(GuiWorkspaceController.STATUS_REJECTED, refused.statusKey());
        assertEquals("module.unavailable.environment", refused.statusDetail());
        assertEquals(1, model.persistedModules.size());

        SettingKey flagKey = new SettingKey(GuiOwner.module("alpha"), "flag");
        assertTrue(controller.handleAction("workspace:setting:toggle:module:alpha/flag"));
        assertFalse(model.flag.get("alpha"));
        assertEquals(List.of(flagKey), model.persistedSettings);
        assertEquals(1, model.edits.size());
        assertTrue(model.edits.getFirst() instanceof BooleanSetting.Toggle toggle && !toggle.value());
        GuiWorkspaceController.Snapshot changed = controller.snapshot();
        assertEquals(GuiWorkspaceController.STATUS_SETTING_CHANGED, changed.statusKey());
        assertEquals("flag", changed.statusDetail());
        assertFalse(changed.detail().settings().getFirst().selected());

        assertFalse(controller.handleAction("workspace:setting:toggle:module:gamma/flag"));
        assertFalse(controller.handleAction("workspace:setting:toggle:bad"));
        assertFalse(controller.handleAction("workspace:unknown"));
        assertFalse(controller.handleAction(" "));
        assertFalse(controller.handleAction(null));
        assertEquals(1, model.edits.size());
    }
    @Test
    void rejectsOtherSectionsAndGlobalSettings() {
        var model = new FakeModel();
        var controller = new GuiWorkspaceController(application(model));
        assertFalse(controller.handleAction("workspace:section:combatant:settings"));
        assertFalse(controller.handleAction("workspace:main:section:visual"));
        assertFalse(controller.handleAction("workspace:setting:toggle:main:visual/mainBool"));
        assertTrue(model.edits.isEmpty());
        controller.setSearch("alpha-alias");
        assertEquals("alpha-alias", controller.snapshot(false).modules().getFirst().alias());
    }
}
