/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.model.MutationResult;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.Selection;
import combatant.client.runtime.error.ErrorHandler;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ModeSettingVisibilityTest {

    @Test
    void presenterConsumesVisibleTypedOptionsWithoutDisablingHiddenSelection() {
        ModeValue mode = new ModeValue("presenter_visibility", "a", "a", "b");
        AtomicBoolean showB = new AtomicBoolean(false);
        mode.optionVisibleWhen("b", showB::get);
        try {
            ModeSetting setting = new ModeSetting("Mode", mode);
            List<Selection.Option<?>> options = setting.visibleOptions();
            assertEquals(List.of("a"), options.stream().map(Selection.Option::id).toList());
            assertTrue(options.get(0).visible());
            assertTrue(options.get(0).editable());
            assertEquals("a", options.get(0).value());

            showB.set(true);
            assertEquals(List.of("a", "b"),
                    setting.visibleOptions().stream().map(Selection.Option::id).toList());
            assertEquals(MutationResult.Outcome.APPLIED, setting.selectId("b").outcome());
            assertEquals("b", setting.selectedId());
        } finally {
            ErrorHandler.unregister(mode);
        }
    }
}
