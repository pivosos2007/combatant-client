/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.model.MutationResult;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.OptionGroupValue;
import combatant.client.config.values.OptionGroupValue.OptionChange;
import combatant.client.config.values.OptionGroupValue.OptionHandle;
import combatant.client.config.values.OptionGroupValue.OptionSection;
import combatant.client.config.values.Selection;
import combatant.client.render.engine.text.Fonts;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.ToDoubleFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UnifiedSettingRendererCacheTest {

    @Test
    void modeLayoutCacheMatchesInPlaceMissHitAndOptionChange() {
        ModeValue mode = new ModeValue("mode_cache", "a", "a", "b", "c");
        ModeSetting setting = new ModeSetting("Mode", mode);
        ModeSetting.UiState ui = setting.ui();
        List<Selection.Option<String>> options = mode.options();

        assertFalse(UnifiedSettingRenderer.modeLayoutCacheValid(ui, 120f, 7L, 3L, options),
                "initial layout state is a miss");
        ui.lastLayoutW = 120f;
        ui.layoutFontGeneration = 7L;
        ui.layoutLanguageGeneration = 3L;
        ui.layoutOptionIds = List.of("a", "b", "c");
        ui.layoutOptionCount = 3;

        assertTrue(UnifiedSettingRenderer.modeLayoutCacheValid(ui, 120f, 7L, 3L, options));
        assertTrue(UnifiedSettingRenderer.modeLayoutCacheValid(ui, 120.4f, 7L, 3L, options),
                "widths within the existing 0.5px tolerance still hit");
        assertFalse(UnifiedSettingRenderer.modeLayoutCacheValid(ui, 120.6f, 7L, 3L, options));
        assertFalse(UnifiedSettingRenderer.modeLayoutCacheValid(ui, 120f, 8L, 3L, options));
        assertFalse(UnifiedSettingRenderer.modeLayoutCacheValid(ui, 120f, 7L, 4L, options));

        AtomicBoolean showB = new AtomicBoolean(false);
        mode.optionVisibleWhen("b", showB::get);
        List<Selection.Option<String>> hiddenB = mode.options();
        assertEquals(List.of("a", "c"), hiddenB.stream()
                .filter(Selection.Option::visible).map(Selection.Option::id).toList());
        assertFalse(UnifiedSettingRenderer.modeLayoutCacheValid(ui, 120f, 7L, 3L, hiddenB),
                "a visibility change invalidates cached ids");

        ui.layoutOptionIds = List.of("a", "c");
        ui.layoutOptionCount = 2;
        assertTrue(UnifiedSettingRenderer.modeLayoutCacheValid(ui, 120f, 7L, 3L, hiddenB));

        ui.layoutOptionIds = List.of("a", "b", "c");
        assertFalse(UnifiedSettingRenderer.modeLayoutCacheValid(ui, 120f, 7L, 3L, hiddenB),
                "cached ids longer than visible options miss");
        ui.layoutOptionIds = List.of("a");
        assertFalse(UnifiedSettingRenderer.modeLayoutCacheValid(ui, 120f, 7L, 3L, hiddenB));
    }

    @Test
    void modeHeightUsesCacheHitWithoutTouchingFonts() {
        ModeValue mode = new ModeValue("mode_height", "a", "a", "b");
        ModeSetting setting = new ModeSetting("Mode", mode);
        ModeSetting.UiState ui = setting.ui();
        ui.baseW = 120f;
        ui.lastLayoutW = 120f;
        ui.layoutFontGeneration = Fonts.generation();
        ui.layoutLanguageGeneration = SettingI18n.languageGeneration();
        ui.layoutOptionIds = List.of("a", "b");
        ui.layoutOptionCount = 2;
        ui.cachedHeight = 77f;

        assertEquals(77f, UnifiedSettingRenderer.getHeight(setting), 0f);
    }

    @Test
    void groupSummaryMatchesLegacyTruncationLadder() {
        assertEquals("None", UnifiedSettingRenderer.formatGroupSummary(
                List.of(), () -> "None", 100f, text -> 0f));

        List<String> one = List.of("Alpha");
        assertEquals("Alpha", UnifiedSettingRenderer.formatGroupSummary(
                one, () -> "None", 10f, text -> 10f));
        assertEquals("+1", UnifiedSettingRenderer.formatGroupSummary(
                one, () -> "None", 9.9f, text -> 10f));

        List<String> many = List.of("Alpha", "Beta", "Gamma", "Delta");
        ToDoubleFunction<String> width = text -> switch (text) {
            case "Alpha, Beta, Gamma, Delta" -> 100f;
            case "Alpha, Beta, Gamma +1" -> 70f;
            case "Alpha, Beta +2" -> 50f;
            case "Alpha +3" -> 30f;
            default -> 200f;
        };
        assertEquals("Alpha, Beta, Gamma, Delta", UnifiedSettingRenderer.formatGroupSummary(
                many, () -> "None", 100f, width));
        assertEquals("Alpha, Beta, Gamma +1", UnifiedSettingRenderer.formatGroupSummary(
                many, () -> "None", 70f, width));
        assertEquals("Alpha, Beta +2", UnifiedSettingRenderer.formatGroupSummary(
                many, () -> "None", 60f, width));
        assertEquals("Alpha +3", UnifiedSettingRenderer.formatGroupSummary(
                many, () -> "None", 30f, width));
        assertEquals("+4", UnifiedSettingRenderer.formatGroupSummary(
                many, () -> "None", 29f, width));
    }

    @Test
    void groupSummaryCachesBySelectionAndMatchesUncachedOutput() {
        FakeOption alpha = new FakeOption("Alpha", false);
        FakeOption beta = new FakeOption("Beta", true);
        FakeOption gamma = new FakeOption("Gamma", false);
        FakeGroup group = new FakeGroup(List.of(alpha, beta, gamma));
        GroupSetting setting = new GroupSetting("group_cache", group, group.sections().get(0));
        setting.text().setI18nEnabled(false, false);

        String one = UnifiedSettingRenderer.groupSummary(setting, null, 10f, 1000f);
        assertEquals("Beta", one);
        assertSame(one, UnifiedSettingRenderer.groupSummary(setting, null, 10f, 1000f),
                "unchanged selection reuses the cached summary");

        alpha.selected = true;
        String many = UnifiedSettingRenderer.groupSummary(setting, null, 10f, 1000f);
        assertEquals("Alpha, Beta", many);
        assertNotSame(one, many);
        assertSame(many, UnifiedSettingRenderer.groupSummary(setting, null, 10f, 1000f));

        beta.selected = false;
        String singleAgain = UnifiedSettingRenderer.groupSummary(setting, null, 10f, 1000f);
        assertEquals("Alpha", singleAgain);
        assertSame(singleAgain, UnifiedSettingRenderer.groupSummary(setting, null, 10f, 1000f));

        gamma.selected = true;
        String two = UnifiedSettingRenderer.groupSummary(setting, null, 10f, 1000f);
        assertEquals("Alpha, Gamma", two);
        assertSame(two, UnifiedSettingRenderer.groupSummary(setting, null, 10f, 1000f));
    }

    private static final class FakeOption implements OptionGroupValue.OptionHandle {
        private final String id;
        private boolean selected;

        private FakeOption(String id, boolean selected) {
            this.id = id;
            this.selected = selected;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public boolean selected() {
            return selected;
        }

        @Override
        public boolean configured() {
            return selected;
        }

        @Override
        public MutationResult set(boolean selected) {
            this.selected = selected;
            return null;
        }
    }

    private static final class FakeGroup implements OptionGroupValue {
        private final BooleanValue revision = new BooleanValue("group_cache_probe", false);
        private final List<OptionHandle> options;
        private final OptionSection section;

        private FakeGroup(List<OptionHandle> options) {
            this.options = List.copyOf(options);
            this.section = new OptionSection("main", "main", () -> true, this.options);
        }

        @Override
        public ConfigValue<?> configValue() {
            return revision;
        }

        @Override
        public List<OptionSection> sections() {
            return List.of(section);
        }

        @Override
        public List<OptionHandle> options() {
            return options;
        }

        @Override
        public MutationResult applySelection(List<OptionChange> changes) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean supportsAtomicUiEdits() {
            return false;
        }
    }

    @Test
    void formatHexMatchesStringFormatForAllEdgeValues() {
        int[] samples = {0x00000000, 0xFF0011AA, 0x00ABCDEF, 0x8050A0FF, 0xFFFFFFFF, 0x12345678};
        for (int argb : samples) {
            int rgb = argb & 0x00FFFFFF;
            assertEquals(String.format("#%08X", argb), UnifiedSettingRenderer.formatHex(argb, true, true));
            assertEquals(String.format("#%06X", rgb), UnifiedSettingRenderer.formatHex(argb, false, true));
            assertEquals(String.format("%08X", argb), UnifiedSettingRenderer.formatHex(argb, true, false));
            assertEquals(String.format("%06X", rgb), UnifiedSettingRenderer.formatHex(argb, false, false));
        }
    }
}
