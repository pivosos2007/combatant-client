/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.features.module.modules.misc;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class KillSoundTest {
    @Test
    void immediateDeathConsumesCreditBeforeRemovalAndNeverPlaysTwice() {
        var credits = new KillSound.Credits<Object>();
        Object target = new Object();
        credits.record(target, true, 10);
        assertEquals(true, credits.take(target, 11));
        assertEquals(false, credits.take(target, 12));
        assertEquals(0, credits.consume(13, ignored -> true, ignored -> true));
        credits.record(target, true, 20);
        assertEquals(false, credits.take(target, 30_021));
    }

    @Test
    void creditsOnlyTheLastAttackerAndConsumesDeathOnce() {
        var credits = new KillSound.Credits<Object>();
        var first = new Object();
        var second = new Object();
        credits.record(first, true, 0);
        credits.record(second, true, 0);
        assertEquals(0, credits.consume(1, target -> true, target -> false));
        credits.record(second, false, 2);
        assertEquals(1, credits.consume(3, target -> true, target -> true));
        assertEquals(0, credits.consume(4, target -> true, target -> true));
    }

    @Test
    void dropsExpiredUnloadedAndPreviousWorldTargets() {
        var credits = new KillSound.Credits<Object>();
        credits.record(new Object(), true, 0);
        assertEquals(0, credits.consume(30_001, target -> true, target -> true));
        credits.record(new Object(), true, 40_000);
        assertEquals(0, credits.consume(40_001, target -> false, target -> true));
        assertEquals(0, credits.consume(40_002, target -> true, target -> true));
        credits.record(new Object(), true, 50_000);
        credits.clear();
        assertEquals(0, credits.consume(50_001, target -> true, target -> true));
    }
}
