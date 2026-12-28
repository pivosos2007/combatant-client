/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.layout.screen.settings.implement.main;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SettingsUiStateTest {

    @Test
    void pinToggleAndOrderingAreDeterministic() {
        SettingsUiState state = new SettingsUiState();
        assertFalse(state.isPinned("visual"));
        assertEquals(List.of("visual", "security", "inventory", "food", "runtime", "geardiff"),
                state.orderSections(List.of("visual", "security", "inventory", "food", "runtime", "geardiff")));

        assertTrue(state.togglePin("inventory"));
        assertTrue(state.togglePin("visual"));
        assertEquals(List.of("inventory", "visual"), state.pinnedSectionIds());
        assertEquals(List.of("inventory", "visual", "security", "food", "runtime", "geardiff"),
                state.orderSections(List.of("visual", "security", "inventory", "food", "runtime", "geardiff")));

        assertFalse(state.togglePin("INVENTORY"));
        assertFalse(state.isPinned("inventory"));
        assertEquals(List.of("visual"), state.pinnedSectionIds());
        assertFalse(state.togglePin("  "));
        assertFalse(state.togglePin(null));
    }

    @Test
    void pinnedSectionsReorderAndUnknownPinsAreIgnored() {
        SettingsUiState state = new SettingsUiState();
        state.setPinned("visual", true);
        state.setPinned("security", true);
        state.setPinned("food", true);
        assertTrue(state.movePinned("food", -1));
        assertEquals(List.of("visual", "food", "security"), state.pinnedSectionIds());
        assertTrue(state.movePinned("food", -1));
        assertEquals(List.of("food", "visual", "security"), state.pinnedSectionIds());
        assertFalse(state.movePinned("food", -1));
        assertFalse(state.movePinned("security", 1));
        assertFalse(state.movePinned("missing", 1));

        state.setPinned("ghost", true);
        assertEquals(List.of("food", "visual", "security", "inventory", "runtime", "geardiff"),
                state.orderSections(List.of("visual", "security", "inventory", "runtime", "food", "geardiff")));
    }

    @Test
    void storeRoundTripsPinsAndPreviewFlag(@TempDir Path dir) {
        Path file = dir.resolve("main_settings_ui.json");
        SettingsUiStateStore store = new SettingsUiStateStore(file);
        SettingsUiState state = new SettingsUiState();
        state.setPinned("visual", true);
        state.setPinned("security", true);
        state.movePinned("security", -1);
        state.setPreviewCollapsed(true);

        assertTrue(store.save(state));
        assertTrue(Files.isRegularFile(file));
        SettingsUiState loaded = store.load();
        assertEquals(List.of("security", "visual"), loaded.pinnedSectionIds());
        assertTrue(loaded.previewCollapsed());
        assertEquals(List.of("security", "visual", "inventory", "runtime"),
                loaded.orderSections(List.of("visual", "security", "inventory", "runtime")));
    }

    @Test
    void missingOrCorruptDocumentFallsBackToDefaults(@TempDir Path dir) throws Exception {
        Path missing = dir.resolve("missing.json");
        SettingsUiState defaults = new SettingsUiStateStore(missing).load();
        assertTrue(defaults.pinnedSectionIds().isEmpty());
        assertFalse(defaults.previewCollapsed());

        Path corrupt = dir.resolve("corrupt.json");
        Files.writeString(corrupt, "{not-json", StandardCharsets.UTF_8);
        SettingsUiState recovered = new SettingsUiStateStore(corrupt).load();
        assertTrue(recovered.pinnedSectionIds().isEmpty());
        assertFalse(recovered.previewCollapsed());

        Path wrongTypes = dir.resolve("wrong.json");
        Files.writeString(wrongTypes,
                "{\"pinned\":[\" Visual \",\"\",\"visual\",7,null],\"previewCollapsed\":\"yes\"}",
                StandardCharsets.UTF_8);
        SettingsUiState filtered = new SettingsUiStateStore(wrongTypes).load();
        assertEquals(List.of("visual"), filtered.pinnedSectionIds());
        assertFalse(filtered.previewCollapsed());
    }

    @Test
    void saveFailureIsReportedWithoutThrowing(@TempDir Path dir) throws Exception {
        Path blocker = dir.resolve("blocker");
        Files.writeString(blocker, "not a directory", StandardCharsets.UTF_8);
        SettingsUiStateStore store = new SettingsUiStateStore(blocker.resolve("state.json"));
        SettingsUiState state = new SettingsUiState();
        state.togglePin("visual");
        assertFalse(store.save(state));
        assertFalse(new SettingsUiStateStore(null).save(state));
    }
}
