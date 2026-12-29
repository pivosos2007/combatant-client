/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RhiTextureCopyTest {
    @Test void sourceRangeIsRelativeToViewAndBoundedByTexture() {
        assertTrue(RhiTextureCopy.validRange(2, 3, 5, 3));
        assertTrue(RhiTextureCopy.validRange(4, 1, 5, 1));
        assertTrue(RhiTextureCopy.validRange(0, 3, 5, 2));
        assertFalse(RhiTextureCopy.validRange(2, 3, 5, 4));
        assertFalse(RhiTextureCopy.validRange(2, 4, 5, 1));
        assertFalse(RhiTextureCopy.validRange(5, 1, 5, 1));
        assertFalse(RhiTextureCopy.validRange(-1, 1, 5, 1));
        assertFalse(RhiTextureCopy.validRange(0, 0, 5, 1));
        assertFalse(RhiTextureCopy.validRange(0, 3, 5, 0));
        assertFalse(RhiTextureCopy.validRange(Integer.MAX_VALUE - 1, 3, Integer.MAX_VALUE, 1));
    }

    @Test void missingCopyImageUsesNativeFramebufferFallback() {
        assertEquals(RhiTextureCopy.GlPath.COPY_IMAGE, RhiTextureCopy.glPath(true, false, 1L));
        assertEquals(RhiTextureCopy.GlPath.COPY_IMAGE, RhiTextureCopy.glPath(false, true, 1L));
        assertEquals(RhiTextureCopy.GlPath.FRAMEBUFFER, RhiTextureCopy.glPath(false, false, 0L));
        assertEquals(RhiTextureCopy.GlPath.FRAMEBUFFER, RhiTextureCopy.glPath(true, true, 0L));
        assertEquals(RhiTextureCopy.GlPath.FRAMEBUFFER, RhiTextureCopy.glPath(false, false, 1L));
    }
}
