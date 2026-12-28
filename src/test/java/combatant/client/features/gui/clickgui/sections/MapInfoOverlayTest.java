/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.clickgui.sections;

import java.util.function.ToDoubleFunction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class MapInfoOverlayTest {

    @Test
    void cellChunksGrowInPowersOfTwoUntilProjectedAreaFits() {
        assertEquals(8, MapInfoOverlay.cellChunksFor(16.0, 80));
        assertEquals(4, MapInfoOverlay.cellChunksFor(10.0, 40));
        assertEquals(16, MapInfoOverlay.cellChunksFor(16.0, 129));
        assertEquals(2048, MapInfoOverlay.cellChunksFor(0.0, 1));
        assertEquals(1, MapInfoOverlay.cellChunksFor(16.0, 0));
    }

    @Test
    void panelMaxRowsReservesHeaderFooterAndScreenPadding() {
        assertEquals(16, MapInfoOverlay.panelMaxRows(400.0f, 20));
        assertEquals(2, MapInfoOverlay.panelMaxRows(100.0f, 20));
        assertEquals(1, MapInfoOverlay.panelMaxRows(50.0f, 20));
        assertEquals(3, MapInfoOverlay.panelMaxRows(400.0f, 3));
    }

    @Test
    void scrolledOffsetClampsDirectionAndBounds() {
        assertEquals(1, MapInfoOverlay.scrolledOffset(0, 10, 4, -1.0));
        assertEquals(0, MapInfoOverlay.scrolledOffset(1, 10, 4, 1.0));
        assertEquals(6, MapInfoOverlay.scrolledOffset(5, 10, 4, -3.0));
        assertEquals(0, MapInfoOverlay.scrolledOffset(2, 10, 4, 5.0));
        assertEquals(6, MapInfoOverlay.scrolledOffset(7, 10, 4, 0.0));
        assertEquals(0, MapInfoOverlay.scrolledOffset(3, 4, 4, -1.0));
        assertEquals(3, MapInfoOverlay.scrolledOffset(0, 10, 4, -2.6));
    }

    @Test
    void ellipsizeKeepsShortTextAndTruncatesAtNearestFit() {
        ToDoubleFunction<String> mono = value -> value.length() * 10.0;
        assertEquals("", MapInfoOverlay.ellipsize(null, 50.0f, mono));
        assertEquals("", MapInfoOverlay.ellipsize("", 50.0f, mono));
        assertEquals("hello", MapInfoOverlay.ellipsize("hello", 50.0f, mono));
        assertEquals("abcd…", MapInfoOverlay.ellipsize("abcdefghij", 55.0f, mono));
        assertEquals("", MapInfoOverlay.ellipsize("abcdefghij", 5.0f, mono));
        assertEquals("a…", MapInfoOverlay.ellipsize("a\uD83D\uDE00b", 35.0f, mono));
        assertEquals("a\uD83D\uDE00…", MapInfoOverlay.ellipsize("a\uD83D\uDE00bc", 45.0f, mono));
    }

    @Test
    void cardTitleMatchesChunkAndClusterLabels() {
        assertEquals("Chunk 4, -2", MapInfoOverlay.cardTitle(4, -2, 1, "Chunk", "chunks"));
        assertEquals("8×8 chunks", MapInfoOverlay.cardTitle(4, -2, 8, "Chunk", "chunks"));
    }
}
