/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud;

import combatant.client.config.SettingDef;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.NumberValue;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

final class HudElementSettingsTest {
    @Test
    void declarationsPreserveOrderExposureAndLookup() {
        AtomicBoolean gate = new AtomicBoolean(true);
        HudElementSettings settings = new HudElementSettings("probe", false, gate::get);
        BooleanValue flag = settings.bool("probe_flag", true);
        NumberValue<Integer> count = settings.num("probe_count", 2, 0, 5);
        settings.visibleWhen(flag, () -> count.get() > 0);
        settings.exposeEnabledSetting();

        List<SettingDef> defs = settings.definitionsCopy();
        assertEquals(3, defs.size());
        assertEquals("enabled", defs.get(0).id());
        assertEquals("probe_flag", defs.get(1).id());
        assertEquals("probe_count", defs.get(2).id());
        assertSame(flag, defs.get(1).value());
        assertSame(flag, settings.settingDef(flag).value());
        assertFalse(settings.enabledValue().get());
        assertEquals(3, settings.definitionsCopy().size());

        defs.clear();
        assertEquals(3, settings.definitionsCopy().size());
    }
}
