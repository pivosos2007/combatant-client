/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RhiNativeTextureCopyTest {
    @Test void sourceRangeIsRelativeToViewAndBoundedByTexture() {
        assertTrue(RhiNativeTextureCopy.validRange(2, 3, 5, 3));
        assertTrue(RhiNativeTextureCopy.validRange(4, 1, 5, 1));
        assertTrue(RhiNativeTextureCopy.validRange(0, 3, 5, 2));
        assertFalse(RhiNativeTextureCopy.validRange(2, 3, 5, 4));
        assertFalse(RhiNativeTextureCopy.validRange(2, 4, 5, 1));
        assertFalse(RhiNativeTextureCopy.validRange(5, 1, 5, 1));
        assertFalse(RhiNativeTextureCopy.validRange(-1, 1, 5, 1));
        assertFalse(RhiNativeTextureCopy.validRange(0, 0, 5, 1));
        assertFalse(RhiNativeTextureCopy.validRange(0, 3, 5, 0));
        assertFalse(RhiNativeTextureCopy.validRange(Integer.MAX_VALUE - 1, 3, Integer.MAX_VALUE, 1));
    }

    @Test void missingCopyImageUsesNativeFramebufferFallback() {
        assertEquals(RhiNativeTextureCopy.GlPath.COPY_IMAGE, RhiNativeTextureCopy.glPath(true, false, 1L));
        assertEquals(RhiNativeTextureCopy.GlPath.COPY_IMAGE, RhiNativeTextureCopy.glPath(false, true, 1L));
        assertEquals(RhiNativeTextureCopy.GlPath.FRAMEBUFFER, RhiNativeTextureCopy.glPath(false, false, 0L));
        assertEquals(RhiNativeTextureCopy.GlPath.FRAMEBUFFER, RhiNativeTextureCopy.glPath(true, true, 0L));
        assertEquals(RhiNativeTextureCopy.GlPath.FRAMEBUFFER, RhiNativeTextureCopy.glPath(false, false, 1L));
    }
}
