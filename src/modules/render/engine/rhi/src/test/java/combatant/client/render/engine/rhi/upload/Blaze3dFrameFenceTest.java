/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.upload;

import com.mojang.renderpearl.api.commands.GpuFence;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class Blaze3dFrameFenceTest {
    @Test
    void exclusiveCloseCannotInvalidateSharedOwners() {
        var gpu = new TestFence();
        var fence = new Blaze3dFrameFence(gpu);
        assertSame(fence, fence.retain());
        assertThrows(IllegalStateException.class, fence::close);
        assertEquals(0, gpu.closeAttempts);
        assertFalse(fence.isCompleted());
        fence.release();
        gpu.completed = true;
        assertTrue(fence.isCompleted());
        assertTrue(fence.isCompleted());
        assertEquals(2, gpu.polls);
        fence.release();
        assertEquals(1, gpu.closeAttempts);
        assertThrows(IllegalStateException.class, fence::isCompleted);
        assertThrows(IllegalStateException.class, fence::retain);
    }

    @Test
    void closingWithoutCompletionDoesNotPublishCompletion() {
        var gpu = new TestFence();
        var fence = new Blaze3dFrameFence(gpu);
        fence.close();
        fence.close();
        fence.release();
        assertEquals(1, gpu.closeAttempts);
        assertEquals(0, gpu.polls);
        assertThrows(IllegalStateException.class, fence::isCompleted);
    }

    @Test
    void failedLastReleaseCanRetryButCannotReviveFence() {
        var gpu = new TestFence();
        gpu.failClose = true;
        var fence = new Blaze3dFrameFence(gpu);
        assertThrows(IllegalStateException.class, fence::release);
        assertThrows(IllegalStateException.class, fence::retain);
        assertThrows(IllegalStateException.class, fence::isCompleted);
        gpu.failClose = false;
        fence.release();
        fence.release();
        assertEquals(2, gpu.closeAttempts);
    }

    private static final class TestFence implements GpuFence {
        boolean completed;
        boolean failClose;
        int polls;
        int closeAttempts;

        @Override public boolean awaitCompletion(long timeout) {
            assertEquals(0L, timeout);
            polls++;
            return completed;
        }

        @Override public void close() {
            closeAttempts++;
            if (failClose) throw new IllegalStateException("injected close failure");
        }
    }
}
