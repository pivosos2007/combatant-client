/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.depth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class WorldSceneDepthCaptureStampTest {
    @Test
    void onlyCurrentFrameAndExtentCanReusePublishedDepth() {
        var capture = new WorldSceneDepth.CaptureStamp(120, 1920, 1080);
        assertTrue(capture.matches(120, 1920, 1080));
        assertFalse(capture.matches(121, 1920, 1080));
        assertFalse(capture.matches(119, 1920, 1080));
        assertFalse(capture.matches(120, 1920, 1200));
        assertFalse(capture.matches(120, 1280, 1080));
        assertFalse(capture.matches(Long.MIN_VALUE, 1920, 1080));
    }

    @Test
    void invalidPublicationCannotBeReused() {
        assertFalse(new WorldSceneDepth.CaptureStamp(Long.MIN_VALUE, 1920, 1080)
                .matches(Long.MIN_VALUE, 1920, 1080));
        assertFalse(new WorldSceneDepth.CaptureStamp(120, 0, 1080).matches(120, 0, 1080));
        assertFalse(new WorldSceneDepth.CaptureStamp(120, 1920, -1).matches(120, 1920, -1));
    }
}
