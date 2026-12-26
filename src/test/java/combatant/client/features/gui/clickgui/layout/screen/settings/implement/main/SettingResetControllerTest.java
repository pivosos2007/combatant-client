/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import combatant.client.config.model.Reason;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.SetValue;
import combatant.client.config.values.StringValue;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SettingResetControllerTest {

    private enum Mode { ALPHA, BETA }

    @Test
    void resetsCoreValueTypesToTheirConstructionDefaults() {
        BooleanValue bool = new BooleanValue("bool", false);
        assertTrue(SettingResetController.isDefault(bool));
        bool.set(true);
        assertFalse(SettingResetController.isDefault(bool));
        assertEquals(SettingResetController.ResetOutcome.APPLIED, SettingResetController.resetValue(bool).outcome());
        assertFalse(bool.get());
        assertEquals(SettingResetController.ResetOutcome.ALREADY_DEFAULT, SettingResetController.resetValue(bool).outcome());

        NumberValue<Integer> integer = new NumberValue<>("int", 5, 0, 20);
        integer.set(12);
        assertEquals(SettingResetController.ResetOutcome.APPLIED, SettingResetController.resetValue(integer).outcome());
        assertEquals(5, integer.get());

        NumberValue<Double> decimal = new NumberValue<>("double", 0.5, 0.0, 1.0);
        decimal.set(0.9);
        assertEquals(SettingResetController.ResetOutcome.APPLIED, SettingResetController.resetValue(decimal).outcome());
        assertEquals(0.5, decimal.get(), 0.0001);

        ModeValue mode = new ModeValue("mode", "off", "off", "on");
        mode.set("on");
        assertEquals(SettingResetController.ResetOutcome.APPLIED, SettingResetController.resetValue(mode).outcome());
        assertEquals("off", mode.get());

        EnumValue<Mode> enumValue = new EnumValue<>("enum", Mode.ALPHA, Mode.class);
        enumValue.set(Mode.BETA);
        assertEquals(SettingResetController.ResetOutcome.APPLIED, SettingResetController.resetValue(enumValue).outcome());
        assertEquals(Mode.ALPHA, enumValue.get());

        StringValue string = new StringValue("string", "hello");
        string.set("bye");
        assertEquals(SettingResetController.ResetOutcome.APPLIED, SettingResetController.resetValue(string).outcome());
        assertEquals("hello", string.get());

        Set<String> defaults = new LinkedHashSet<>(List.of("a", "b"));
        SetValue set = new SetValue("set", defaults);
        assertTrue(SettingResetController.isDefault(set));
        set.set(new LinkedHashSet<>(List.of("b", "a")));
        assertTrue(SettingResetController.isDefault(set));
        assertEquals(SettingResetController.ResetOutcome.ALREADY_DEFAULT, SettingResetController.resetValue(set).outcome());
        set.set(new LinkedHashSet<>(List.of("b")));
        assertFalse(SettingResetController.isDefault(set));
        assertEquals(SettingResetController.ResetOutcome.APPLIED, SettingResetController.resetValue(set).outcome());
        assertEquals(List.of("a", "b"), new ArrayList<>(set.get()));
        assertTrue(SettingResetController.isDefault(set));

        Set<Object> nestedLeft = new LinkedHashSet<>(List.of(new int[]{1, 2}, java.util.Map.of("k", new String[]{"x"})));
        Set<Object> nestedRight = new LinkedHashSet<>(List.of(java.util.Map.of("k", new String[]{"x"}), new int[]{1, 2}));
        assertTrue(SettingResetController.valuesEqual(nestedLeft, nestedRight));
        assertFalse(SettingResetController.valuesEqual(
                new LinkedHashSet<>(List.of(new int[]{1, 2})),
                new LinkedHashSet<>(List.of(new int[]{1, 3}))));
    }

    @Test
    void blockedValueReportsTypedReasonWithoutMutating() {
        BooleanValue parent = new BooleanValue("parent", false);
        BooleanValue child = new BooleanValue("child", false)
                .editableWhen(parent::get, Reason.of("test.blocked", "child"));
        assertTrue(child.set(true).isApplied());
        assertTrue(parent.set(true).isApplied());

        SettingResetController.ResetResult result = SettingResetController.resetValue(child);
        assertEquals(SettingResetController.ResetOutcome.BLOCKED, result.outcome());
        assertNotNull(result.reason());
        assertEquals("test.blocked", result.reason().code());
        assertTrue(child.get());

        assertEquals(SettingResetController.ResetOutcome.UNSUPPORTED, SettingResetController.resetValue(null).outcome());
    }

    @Test
    void sectionResetRetriesDependentValuesAfterParentReset() {
        BooleanValue parent = new BooleanValue("parent", false);
        BooleanValue child = new BooleanValue("child", false)
                .editableWhen(parent::get, Reason.of("test.blocked", "child"));
        assertTrue(child.set(true).isApplied());
        assertTrue(parent.set(true).isApplied());
        assertFalse(SettingResetController.isDefault(parent));
        assertFalse(SettingResetController.isDefault(child));

        int[] saves = {0};
        SettingResetController.SectionResetSummary summary = SettingResetController.resetAll(
                List.of(child, parent), () -> saves[0]++);
        assertEquals(2, summary.reset());
        assertEquals(0, summary.blocked());
        assertEquals(0, summary.failed());
        assertTrue(summary.changed());
        assertFalse(parent.get());
        assertFalse(child.get());
        assertEquals(1, saves[0]);
    }

    @Test
    void sectionResetCountsDefaultsAndSkipsSaveWhenUnchanged() {
        BooleanValue first = new BooleanValue("first", false);
        BooleanValue second = new BooleanValue("second", true);
        int[] saves = {0};
        SettingResetController.SectionResetSummary summary = SettingResetController.resetAll(
                List.of(first, second), () -> saves[0]++);
        assertEquals(0, summary.reset());
        assertEquals(2, summary.alreadyDefault());
        assertFalse(summary.changed());
        assertEquals(0, saves[0]);
        assertTrue(SettingResetController.isDefault(first));
        assertTrue(SettingResetController.isDefault(second));
    }

    @Test
    void sectionResetReportsRemainingBlocksAndUnsupportedValues() {
        BooleanValue immovable = new BooleanValue("immovable", false);
        assertTrue(immovable.set(true).isApplied());
        immovable.editableWhen(() -> true, Reason.of("test.locked"));
        List<ConfigValue<?>> values = new ArrayList<>();
        values.add(immovable);
        values.add(null);
        int[] saves = {0};
        SettingResetController.SectionResetSummary summary = SettingResetController.resetAll(values, () -> saves[0]++);
        assertEquals(0, summary.reset());
        assertEquals(1, summary.blocked());
        assertEquals(1, summary.blockingReasons().size());
        assertEquals("test.locked", summary.blockingReasons().get(0).code());
        assertEquals(0, saves[0]);
        assertTrue(immovable.get());
    }
}
