/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.modules;

import combatant.client.features.gui.clickgui.settings.Setting;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModulesMenuScreenSettingsClipTest {

    private static final class MutableSetting extends Setting {
        private float height;
        private int renderCount;

        private MutableSetting(float height) {
            super("probe");
            this.height = height;
        }

        @Override
        public void render(float x, float y, float width, float mouseX, float mouseY) {
            renderCount++;
        }

        @Override
        public void mouseClicked(double mx, double my, int button) {
        }

        @Override
        public float getHeight() {
            return height;
        }
    }

    private record ScissorCall(float x, float y, float width, float height) {
    }

    private static final class RecordingScissor implements ModulesMenuScreen.SettingScissor {
        private final Deque<Boolean> results = new ArrayDeque<>();
        private final List<ScissorCall> pushes = new ArrayList<>();
        private int popCount;

        private RecordingScissor result(boolean accepted) {
            results.add(accepted);
            return this;
        }

        @Override
        public boolean push(float x, float y, float width, float height) {
            pushes.add(new ScissorCall(x, y, width, height));
            return results.isEmpty() ? true : results.removeFirst();
        }

        @Override
        public void pop() {
            popCount++;
        }
    }

    @Test
    void edgeContactSkipsChildGraphicsAndHitRegistrationAndClampsPartialRows() {
        MutableSetting edgeRow = new MutableSetting(5.0f);
        MutableSetting partialTop = new MutableSetting(10.0f);
        MutableSetting lowerNeighbor = new MutableSetting(10.0f);
        List<MutableSetting> rendered = new ArrayList<>();
        List<ModulesMenuPanel.SettingHit> hits = new ArrayList<>();
        RecordingScissor scissor = new RecordingScissor();

        float total = ModulesMenuScreen.renderSettingRows(
                List.of(edgeRow, partialTop, lowerNeighbor),
                hits,
                0.0f,
                100.0f,
                10.0f,
                12.0f,
                8.0f,
                0.0f,
                0.0f,
                (setting, x, y, width, mouseX, mouseY) -> rendered.add((MutableSetting) setting),
                scissor
        );

        assertEquals(25.0f, total);
        assertEquals(2, hits.size(), "edge-contact row must not register an off-screen hit");
        assertEquals(partialTop, hits.get(0).setting());
        assertEquals(10.0f, hits.get(0).y());
        assertEquals(7.0f, hits.get(0).h());
        assertEquals(lowerNeighbor, hits.get(1).setting());
        assertEquals(17.0f, hits.get(1).y());
        assertEquals(5.0f, hits.get(1).h());
        assertEquals(List.of(partialTop, lowerNeighbor), rendered);
        assertEquals(0, edgeRow.renderCount);
        assertFalse(ModulesMenuScreen.settingRowIntersectsViewport(2.0f, 5.0f, 10.0f, 12.0f));
        assertTrue(ModulesMenuScreen.settingRowIntersectsViewport(7.0f, 10.0f, 10.0f, 12.0f));
        assertFalse(ModulesMenuScreen.settingRowIntersectsViewport(10.0f, 0.0f, 10.0f, 12.0f));
        assertEquals(2, scissor.pushes.size());
        assertEquals(7.0f, scissor.pushes.get(0).y());
        assertEquals(17.0f, scissor.pushes.get(1).y());
        assertEquals(2, scissor.popCount);
    }

    @Test
    void emptyScissorIntersectionSkipsOnlyThatRowAndRestoresParent() {
        MutableSetting rejected = new MutableSetting(10.0f);
        MutableSetting accepted = new MutableSetting(10.0f);
        List<MutableSetting> rendered = new ArrayList<>();
        List<ModulesMenuPanel.SettingHit> hits = new ArrayList<>();
        RecordingScissor scissor = new RecordingScissor().result(false).result(true);

        float total = ModulesMenuScreen.renderSettingRows(
                List.of(rejected, accepted),
                hits,
                0.0f,
                100.0f,
                0.0f,
                20.0f,
                0.0f,
                0.0f,
                0.0f,
                (setting, x, y, width, mouseX, mouseY) -> {
                    rendered.add((MutableSetting) setting);
                    setting.render(x, y, width, mouseX, mouseY);
                },
                scissor
        );

        assertEquals(20.0f, total);
        assertEquals(2, hits.size());
        assertEquals(List.of(accepted), rendered);
        assertEquals(0, rejected.renderCount);
        assertEquals(1, accepted.renderCount);
        assertEquals(2, scissor.pushes.size());
        assertEquals(1, scissor.popCount, "a rejected push must not pop the parent scissor");
    }

    @Test
    void rendererExceptionRestoresChildScissor() {
        MutableSetting setting = new MutableSetting(10.0f);
        RecordingScissor scissor = new RecordingScissor();

        IllegalStateException failure = new IllegalStateException("render failed");
        IllegalStateException thrown = org.junit.jupiter.api.Assertions.assertThrows(
                IllegalStateException.class,
                () -> ModulesMenuScreen.renderSettingRows(
                        List.of(setting),
                        new ArrayList<>(),
                        0.0f,
                        100.0f,
                        0.0f,
                        20.0f,
                        0.0f,
                        0.0f,
                        0.0f,
                        (row, x, y, width, mouseX, mouseY) -> {
                            throw failure;
                        },
                        scissor
                )
        );

        assertEquals(failure, thrown);
        assertEquals(1, scissor.popCount);
    }

    @Test
    void changingSettingHeightMovesFollowingRowsAndUpdatesTotal() {
        MutableSetting resized = new MutableSetting(10.0f);
        MutableSetting following = new MutableSetting(10.0f);
        List<ModulesMenuPanel.SettingHit> hits = new ArrayList<>();

        float firstTotal = ModulesMenuScreen.renderSettingRows(
                List.of(resized, following),
                hits,
                0.0f,
                100.0f,
                0.0f,
                40.0f,
                0.0f,
                0.0f,
                0.0f,
                (setting, x, y, width, mouseX, mouseY) -> {
                },
                new RecordingScissor()
        );
        assertEquals(20.0f, firstTotal);
        assertEquals(10.0f, hits.get(1).y());

        resized.height = 30.0f;
        hits.clear();
        float resizedTotal = ModulesMenuScreen.renderSettingRows(
                List.of(resized, following),
                hits,
                0.0f,
                100.0f,
                0.0f,
                40.0f,
                0.0f,
                0.0f,
                0.0f,
                (setting, x, y, width, mouseX, mouseY) -> {
                },
                new RecordingScissor()
        );
        assertEquals(40.0f, resizedTotal);
        assertEquals(30.0f, hits.get(1).y());
    }

    @Test
    void topOffsetPlacesSettingsBelowPreviewActionsWithoutInflatingSettingTotal() {
        MutableSetting first = new MutableSetting(10.0f);
        List<ModulesMenuPanel.SettingHit> hits = new ArrayList<>();
        float total = ModulesMenuScreen.renderSettingRows(
                List.of(first),
                hits,
                0.0f,
                100.0f,
                5.0f,
                40.0f,
                0.0f,
                30.0f,
                0.0f,
                0.0f,
                (setting, x, y, width, mouseX, mouseY) -> {
                },
                new RecordingScissor()
        );
        assertEquals(10.0f, total);
        assertEquals(35.0f, hits.getFirst().y(), "settings must start below the preview action block");
    }
}
