/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.input.InputKeys;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.input.UiControlEvent;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiKeyboardActivationProjectionTest {
    @Test void activationProjectsSemanticIdentityWithoutInventingPointerCoordinates() {
        var viewport = new UiBounds(0, 0, 100, 100);
        var target = new UiBounds(10, 20, 40, 50);
        var event = new UiControlEvent.Activate(InputKeys.SPACE, InputKeys.SPACE, 0);
        var context = UiScriptSettingInput.projectEvent("a", 1L, 1, 0, 0,
                viewport, target, "@mounted.settingEdit:increment", event, null);
        assertNotNull(context);
        assertEquals(Map.of("type", "activate", "action", "@mounted.settingEdit:increment",
                "physicalKey", InputKeys.SPACE, "shortcutKey", InputKeys.SPACE, "modifiers", 0,
                "width", 40.0f, "height", 50.0f), context.props().get("event"));
    }
}
