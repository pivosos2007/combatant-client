/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

final class UiMaterialAdmissionTest {
    @Test void rejectedCombinationCannotRecordAnyCommand() {
        var target = new UiMaterialLoweringTarget<List<String>, Integer, String, String>();
        var log = new ArrayList<String>();
        target.register(new Object(), String.class,
                (vertices, paint, material) -> vertices > 8 ? "Coverage capacity" : null,
                (out, vertices, paint, material) -> out.add(material));
        assertEquals("Coverage capacity", target.rejection(9, "paint", "material"));
        assertThrows(IllegalArgumentException.class, () -> target.lower(log, 9, "paint", "material"));
        assertTrue(log.isEmpty());
        assertNull(target.rejection(8, "paint", "material"));
        target.lower(log, 8, "paint", "material");
        assertEquals(List.of("material"), log);
    }
}
