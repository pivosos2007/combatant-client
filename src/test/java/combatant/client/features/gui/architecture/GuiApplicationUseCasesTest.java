/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.architecture;

import combatant.client.features.gui.application.ChangeSettingUseCase;
import combatant.client.features.gui.application.GuiCatalogUseCase;
import combatant.client.features.gui.application.SearchModulesUseCase;
import combatant.client.features.gui.application.ToggleModuleUseCase;
import combatant.client.features.gui.application.port.SettingEditPort;
import combatant.client.features.gui.application.port.SettingQueryPort;
import combatant.client.features.gui.domain.DataValue;
import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.GuiOwner;
import combatant.client.features.gui.domain.GuiProblem;
import combatant.client.features.gui.domain.ModuleDescriptor;
import combatant.client.features.gui.domain.ModuleSnapshot;
import combatant.client.features.gui.domain.SettingKey;
import combatant.client.features.gui.domain.setting.BooleanSetting;
import combatant.client.features.gui.domain.setting.NumberSetting;
import combatant.client.features.gui.domain.setting.NumericRange;
import combatant.client.features.gui.domain.setting.Setting;
import combatant.client.features.gui.domain.setting.SettingAvailability;
import combatant.client.features.gui.domain.setting.SettingEdit;
import combatant.client.features.gui.domain.setting.SettingOption;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GuiApplicationUseCasesTest {

    private static final class FakeModel implements SettingQueryPort, SettingEditPort {
        final List<ModuleSnapshot> modules = new ArrayList<>();
        final List<Setting> settings = new ArrayList<>();
        final List<SettingKey> persistedSettings = new ArrayList<>();
        final List<String> persistedModules = new ArrayList<>();
        final List<SettingEdit> edits = new ArrayList<>();
        final List<String> toggles = new ArrayList<>();
        EditReceipt nextSettingResult = EditReceipt.applied();
        EditReceipt nextToggleResult = EditReceipt.applied();
        RuntimeException applyFailure;
        RuntimeException toggleFailure;
        RuntimeException persistFailure;
        boolean nullResult;

        @Override public long revision() { return 7L; }
        @Override public List<ModuleSnapshot> modules() { return List.copyOf(modules); }
        @Override public Optional<ModuleSnapshot> module(String id) {
            return modules.stream().filter(m -> m.id().equals(id)).findFirst();
        }
        @Override public List<Setting> settings(GuiOwner owner) {
            return settings.stream().filter(s -> s.key().owner().equals(owner)).toList();
        }
        @Override public Optional<Setting> setting(SettingKey key) {
            return settings.stream().filter(s -> s.key().equals(key)).findFirst();
        }
        @Override public EditReceipt apply(SettingEdit edit) {
            edits.add(edit);
            if (applyFailure != null) throw applyFailure;
            if (nullResult) return null;
            return nextSettingResult;
        }
        @Override public EditReceipt setModuleEnabled(String moduleId, boolean enabled) {
            toggles.add(moduleId + "=" + enabled);
            if (toggleFailure != null) throw toggleFailure;
            if (nullResult) return null;
            return nextToggleResult;
        }
        @Override public void persistSetting(SettingKey key) {
            if (persistFailure != null) throw persistFailure;
            persistedSettings.add(key);
        }
        @Override public void persistModule(String moduleId) {
            if (persistFailure != null) throw persistFailure;
            persistedModules.add(moduleId);
        }
    }

    private static NumberSetting numberSetting(GuiOwner owner, String id, double value) {
        return new NumberSetting(new SettingKey(owner, id), "cfg_" + id, value,
                new NumericRange(0, 10), false, SettingAvailability.operational());
    }

    private static ModuleSnapshot module(String id, String alias, boolean enabled, boolean available) {
        ModuleDescriptor descriptor = new ModuleDescriptor(id, "combat", "attack", "attack",
                alias == null ? List.of() : List.of(alias), true, "module." + id + ".description");
        return new ModuleSnapshot(descriptor, enabled, available,
                available ? null : GuiProblem.of("module.unavailable", id));
    }

    @Test
    void concreteSettingTypesValidateAndStayIndependent() {
        GuiOwner owner = GuiOwner.module("clickgui");
        SettingKey key = new SettingKey(owner, "gui_sounds");
        assertEquals(key, SettingKey.parse(key.canonical()));
        assertEquals("module:clickgui/gui_sounds", key.canonical());
        assertThrows(IllegalArgumentException.class, () -> new SettingKey(owner, " "));
        assertThrows(IllegalArgumentException.class, () -> SettingKey.parse("bad"));
        assertThrows(IllegalArgumentException.class, () -> new NumericRange(5, 1));
        assertEquals(4.0, new NumericRange(0, 4).clamp(9));
        assertEquals(0.0, new NumericRange(0, 4).clamp(Double.NaN));

        BooleanSetting bool = new BooleanSetting(key, "cfg", true, SettingAvailability.operational());
        assertEquals(true, bool.value());
        NumberSetting number = new NumberSetting(key, "cfg", 99, new NumericRange(0, 10), false,
                SettingAvailability.operational());
        assertEquals(10.0, number.value());
        assertThrows(IllegalArgumentException.class, () -> new NumberSetting(key, "cfg", Double.NaN,
                new NumericRange(0, 10), false, SettingAvailability.operational()));
        assertThrows(IllegalArgumentException.class, () -> new BooleanSetting.Toggle(null, true));
        assertThrows(IllegalArgumentException.class, () -> new NumberSetting.Set(key, Double.NaN));
        BooleanSetting.Toggle toggle = new BooleanSetting.Toggle(key, false);
        assertEquals(key, toggle.key());

        DataValue.ObjectValue object = (DataValue.ObjectValue) DataValue.fromJava(
                java.util.Map.of("a", List.of(true, 2, "x")));
        assertEquals(true, ((DataValue.ListValue) object.fields().get("a")).values().getFirst().toJava());
        assertEquals(java.util.Map.of("a", List.of(true, 2.0, "x")), object.toJava());
        assertThrows(IllegalArgumentException.class, () -> DataValue.fromJava(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new SettingOption("x", null, false, false, null));
        SettingOption disabled = SettingOption.disabled("x", null, GuiProblem.of("nope"));
        assertFalse(disabled.editable());
        assertEquals("nope", disabled.refusal().code());
        EditReceipt applied = EditReceipt.applied();
        assertTrue(applied.isApplied());
        assertFalse(applied.isRejected());
        assertThrows(IllegalArgumentException.class,
                () -> new EditReceipt(EditOutcome.APPLIED, null, null, false));
        EditReceipt failed = EditReceipt.failedAfterChange(GuiProblem.of("x"), "F1");
        assertTrue(failed.stateChanged());
        assertTrue(failed.isRejected());
        assertNull(EditReceipt.unchanged().problem());
        assertThrows(IllegalArgumentException.class, () -> new SettingAvailability(true, null, true,
                GuiProblem.of("blocked"), true, null, true, null));
    }

    @Test
    void catalogDelegatesTypedSettingsAndReturnsImmutableCopies() {
        FakeModel model = new FakeModel();
        GuiOwner owner = GuiOwner.module("clickgui");
        model.modules.add(module("clickgui", "menu", true, true));
        model.settings.add(numberSetting(owner, "volume", 0.75));
        GuiCatalogUseCase catalog = new GuiCatalogUseCase(model);
        assertEquals(7L, catalog.revision());
        assertEquals(1, catalog.modules().size());
        assertEquals("clickgui", catalog.module(" clickgui ").orElseThrow().id());
        assertTrue(catalog.module("").isEmpty());
        Setting loaded = catalog.moduleSettings("clickgui").getFirst();
        assertTrue(loaded instanceof NumberSetting);
        assertEquals(0.75, ((NumberSetting) loaded).value());
        assertEquals(1, catalog.settings(owner).size());
        assertTrue(model.setting(loaded.key()).isPresent());
        assertThrows(UnsupportedOperationException.class, () -> catalog.modules().add(module("x", null, false, true)));
        assertThrows(UnsupportedOperationException.class, () -> catalog.moduleSettings("clickgui").clear());
    }

    @Test
    void changeSettingPersistsOnlyAppliedWritesAndReportsFailures() {
        FakeModel model = new FakeModel();
        ChangeSettingUseCase useCase = new ChangeSettingUseCase(model);
        SettingKey key = new SettingKey(GuiOwner.module("clickgui"), "volume");
        SettingEdit edit = new NumberSetting.Set(key, 0.5);

        EditReceipt applied = useCase.change(edit);
        assertTrue(applied.isApplied());
        assertEquals(List.of(edit), model.edits);
        assertEquals(List.of(key), model.persistedSettings);

        model.edits.clear();
        model.persistedSettings.clear();
        model.nextSettingResult = EditReceipt.unchanged();
        assertEquals(EditOutcome.UNCHANGED, useCase.change(edit).outcome());
        assertEquals(1, model.edits.size());
        assertTrue(model.persistedSettings.isEmpty());

        model.nextSettingResult = EditReceipt.prohibited(GuiProblem.of("value.restricted"));
        EditReceipt refused = useCase.change(edit);
        assertEquals(EditOutcome.PROHIBITED, refused.outcome());
        assertEquals("value.restricted", refused.problem().code());
        assertTrue(model.persistedSettings.isEmpty());

        model.applyFailure = new IllegalStateException("boom");
        EditReceipt failed = useCase.change(edit);
        assertEquals(EditOutcome.FAILED, failed.outcome());
        assertEquals("gui.edit.exception", failed.problem().code());
        assertFalse(failed.stateChanged());
        model.applyFailure = null;

        model.nextSettingResult = EditReceipt.applied();
        model.persistFailure = new IllegalStateException("disk");
        EditReceipt persistFailed = useCase.change(edit);
        assertEquals("gui.edit.persist_failed", persistFailed.problem().code());
        assertTrue(persistFailed.stateChanged());
        model.persistFailure = null;

        model.nullResult = true;
        assertEquals("gui.edit.null_receipt", useCase.change(edit).problem().code());
        model.nullResult = false;

        assertEquals("gui.edit.invalid_request", useCase.change(null).problem().code());
    }

    @Test
    void toggleModuleHonoursStateAvailabilityAndPersistence() {
        FakeModel model = new FakeModel();
        model.modules.add(module("timer", "speed", false, true));
        model.modules.add(module("blocked", null, false, false));
        ToggleModuleUseCase useCase = new ToggleModuleUseCase(model, model);

        EditReceipt enabled = useCase.setEnabled("timer", true);
        assertTrue(enabled.isApplied());
        assertEquals(List.of("timer=true"), model.toggles);
        assertEquals(List.of("timer"), model.persistedModules);

        model.toggles.clear();
        model.persistedModules.clear();
        assertEquals(EditOutcome.UNCHANGED, useCase.setEnabled("timer", false).outcome());
        assertTrue(model.toggles.isEmpty());

        EditReceipt blocked = useCase.setEnabled("blocked", true);
        assertEquals(EditOutcome.PROHIBITED, blocked.outcome());
        assertEquals("module.unavailable", blocked.problem().code());
        assertEquals(EditOutcome.INVALID, useCase.setEnabled("missing", true).outcome());
        assertEquals("gui.module.id_invalid", useCase.setEnabled(" ", true).problem().code());

        model.nextToggleResult = EditReceipt.applied();
        model.toggleFailure = new IllegalStateException("x");
        assertEquals("gui.module.edit_exception", useCase.setEnabled("timer", true).problem().code());
        model.toggleFailure = null;

        model.persistFailure = new IllegalStateException("disk");
        EditReceipt persistFailed = useCase.setEnabled("timer", true);
        assertEquals("gui.module.persist_failed", persistFailed.problem().code());
        assertTrue(persistFailed.stateChanged());
        model.persistFailure = null;

        model.nullResult = true;
        assertEquals("gui.module.null_receipt", useCase.setEnabled("timer", true).problem().code());
    }

    @Test
    void searchModulesMatchesIdsAliasesAndGroupingTokens() {
        List<ModuleSnapshot> modules = List.of(
                module("killaura", "aura", true, true),
                module("inventorymove", "inv walk", false, true),
                module("speed", null, false, true));
        SearchModulesUseCase search = new SearchModulesUseCase();
        assertEquals(modules, search.search(" ", modules));
        assertEquals(List.of("killaura"), search.search("AURA", modules).stream().map(ModuleSnapshot::id).toList());
        assertEquals(List.of("inventorymove"),
                search.search("inv_walk", modules).stream().map(ModuleSnapshot::id).toList());
        assertEquals(List.of("inventorymove"),
                search.search("invwalk", modules).stream().map(ModuleSnapshot::id).toList());
        assertTrue(search.search("nope", modules).isEmpty());
    }
}
