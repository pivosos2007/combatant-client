/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.features.module.modules.visuals;

import combatant.client.events.impl.BlockPlacedEvent;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PlaceAnimationTest {
    @Test
    void placementKeepsTheResolvedPositionWhenTheCallerReusesIt() {
        var cursor = new BlockPos.MutableBlockPos(1, 20, -5);
        var event = new BlockPlacedEvent(cursor);
        cursor.set(9, 19, 2);
        assertEquals(new BlockPos(1, 20, -5), event.getPos());
    }

    @Test
    void pulseStartsBrightAndFadesQuadraticallyWithinItsLifetime() {
        assertEquals(0f, PlaceAnimation.opacity(-1, 420));
        assertEquals(1f, PlaceAnimation.opacity(0, 420));
        assertEquals(0.25f, PlaceAnimation.opacity(210, 420));
        assertEquals(0f, PlaceAnimation.opacity(420, 420));
        assertEquals(0f, PlaceAnimation.opacity(700, 420));
        assertEquals(0.25f, PlaceAnimation.opacity(700, 1400));
    }
}
