/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.session;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SessionStatisticsSnapshotTest {

    /** Direct construction must have the same ownership boundary as a tracker-produced snapshot. */
    @Test
    void capturesHistoryIndependentlyOfSourceMutations() {
        List<Float> source = new ArrayList<>(List.of(2.0f, 4.0f, 2.0f));
        var snapshot = snapshot(source);

        source.set(0, 9.0f);
        source.clear();

        assertEquals(List.of(2.0f, 4.0f, 2.0f), snapshot.speedSamples());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.speedSamples().add(7.0f));
        assertEquals(2.5f, snapshot.averageBps());
    }

    @Test
    void acceptsEmptyHistoryAndRejectsNullHistoryOrSamples() {
        assertEquals(List.of(), snapshot(List.of()).speedSamples());
        assertThrows(NullPointerException.class, () -> snapshot(null));
        assertThrows(NullPointerException.class, () -> snapshot(Arrays.asList(1.0f, null)));
    }

    private static SessionStatisticsTracker.Snapshot snapshot(List<Float> samples) {
        return new SessionStatisticsTracker.Snapshot(1000L, 1, 2, 0, 2.0, 2.5f, samples);
    }
}
