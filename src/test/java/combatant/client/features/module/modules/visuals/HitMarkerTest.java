/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class HitMarkerTest {
    @Test
    void fadesOnlyWithinTheConfiguredWindow() {
        assertEquals(0f, HitMarker.remaining(-1, 240));
        assertEquals(1f, HitMarker.remaining(0, 240));
        assertEquals(0.5f, HitMarker.remaining(120, 240));
        assertEquals(0f, HitMarker.remaining(240, 240));
        assertEquals(0f, HitMarker.remaining(500, 240));
    }
}
