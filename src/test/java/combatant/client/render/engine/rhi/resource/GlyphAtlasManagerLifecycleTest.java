/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.GpuFence;
import com.mojang.renderpearl.api.textures.GpuTexture;
import combatant.client.render.engine.Texture;
import combatant.client.render.engine.rhi.upload.Blaze3dFrameFence;
import combatant.client.render.engine.rhi.upload.ReadOnlyTableFenceFixture;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

final class GlyphAtlasManagerLifecycleTest {
    @Test
    void registersUniquePagesAndReportsPayloadEstimates() {
        var manager = new GlyphAtlasManager();
        var bitmap = new TestTexture(4, 4);
        var msdf = new TestTexture(4, 4);
        assertThrows(IllegalArgumentException.class, () -> manager.registerPage(null, false));
        GlyphAtlasPage bitmapPage = manager.registerPage(bitmap.texture, false);
        assertThrows(IllegalArgumentException.class, () -> manager.registerPage(bitmap.texture, true));
        GlyphAtlasPage msdfPage = manager.registerPage(msdf.texture, true);
        assertSame(bitmap.texture, bitmapPage.texture());
        assertEquals(4, bitmapPage.width());
        assertEquals(4, bitmapPage.height());
        assertFalse(bitmapPage.msdf());
        assertTrue(msdfPage.msdf());

        GlyphAtlasManager.GlyphAtlasStats stats = manager.stats();
        assertEquals(2, stats.pageCount());
        assertEquals(80, stats.registeredTextureBytes());
        assertEquals(0, stats.retiredTextureBytes());
        assertEquals(80, stats.physicalTextureBytes());
        assertEquals(0, stats.pinnedTextureBytes());
        assertTrue(bitmapPage.belongsTo(manager));
        assertTrue(bitmapPage.isLive());
        assertFalse(bitmapPage.isPinned());
    }

    @Test
    void pinsDeferRetirementUntilReleaseAndCompletedFence() {
        var manager = new GlyphAtlasManager();
        var firstTexture = new TestTexture(4, 4);
        var secondTexture = new TestTexture(8, 8);
        GlyphAtlasPage first = manager.registerPage(firstTexture.texture, false);
        GlyphAtlasPage second = manager.registerPage(secondTexture.texture, true);
        assertEquals(16 + 256, manager.stats().physicalTextureBytes());

        assertSame(first, manager.retainPage(first));
        assertSame(first, manager.retainPage(first));
        assertEquals(16, manager.stats().pinnedTextureBytes());
        assertTrue(first.isPinned());

        first.retire();
        assertFalse(first.isLive());
        assertTrue(first.belongsTo(manager));
        assertNull(manager.retainPage(first));
        assertFalse(manager.hasPendingRetirements());
        assertEquals(1, manager.stats().pageCount());
        assertEquals(1, manager.stats().retiredPages());
        assertEquals(16, manager.stats().retiredTextureBytes());
        assertEquals(256, manager.stats().registeredTextureBytes());
        assertEquals(272, manager.stats().physicalTextureBytes());

        first.release();
        assertEquals(16, manager.stats().pinnedTextureBytes());
        assertFalse(manager.hasPendingRetirements());
        first.release();
        assertEquals(0, manager.stats().pinnedTextureBytes());
        assertFalse(first.isPinned());
        assertTrue(manager.hasPendingRetirements());
        assertThrows(NullPointerException.class, () -> manager.sealRetirements(null));
        assertTrue(manager.hasPendingRetirements());

        var gpu = new TestFence();
        Blaze3dFrameFence fence = gpu.wrap();
        manager.sealRetirements(fence);
        assertFalse(manager.hasPendingRetirements());
        manager.drainRetirements(0);
        manager.drainRetirements(1);
        assertEquals(1, gpu.polls);
        assertEquals(0, firstTexture.gpu.closeAttempts);
        assertEquals(1, manager.stats().retiredPages());

        gpu.completed = true;
        manager.drainRetirements(-1);
        assertEquals(1, gpu.polls);
        manager.drainRetirements(1);
        assertEquals(2, gpu.polls);
        assertEquals(1, firstTexture.gpu.closeAttempts);
        assertTrue(firstTexture.gpu.closed);
        assertEquals(0, secondTexture.gpu.closeAttempts);
        assertTrue(second.isLive());
        assertEquals(0, gpu.closes);
        fence.release();
        assertEquals(1, gpu.closes);

        GlyphAtlasManager.GlyphAtlasStats stats = manager.stats();
        assertEquals(1, stats.pageCount());
        assertEquals(0, stats.retiredPages());
        assertEquals(256, stats.registeredTextureBytes());
        assertEquals(0, stats.retiredTextureBytes());
        assertEquals(256, stats.physicalTextureBytes());
    }

    @Test
    void drainContinuesPastTextureCloseFailureWithoutRetryingIt() {
        var manager = new GlyphAtlasManager();
        var failingTexture = new TestTexture(4, 4);
        failingTexture.gpu.failClose = new IllegalStateException("injected atlas close failure");
        var goodTexture = new TestTexture(4, 4);
        GlyphAtlasPage failing = manager.registerPage(failingTexture.texture, false);
        GlyphAtlasPage good = manager.registerPage(goodTexture.texture, false);
        failing.retire();
        good.retire();
        var gpu = new TestFence();
        gpu.completed = true;
        Blaze3dFrameFence fence = gpu.wrap();
        manager.sealRetirements(fence);
        fence.release();

        assertDoesNotThrow(() -> manager.drainRetirements(1));
        assertEquals(1, failingTexture.gpu.closeAttempts);
        assertFalse(failingTexture.gpu.closed);
        assertEquals(0, goodTexture.gpu.closeAttempts);
        assertEquals(1, manager.stats().retiredPages());
        assertEquals(16, manager.stats().retiredTextureBytes());
        assertEquals(0, gpu.closes);

        manager.drainRetirements(1);
        assertEquals(1, failingTexture.gpu.closeAttempts);
        assertEquals(1, goodTexture.gpu.closeAttempts);
        assertTrue(goodTexture.gpu.closed);
        assertEquals(0, manager.stats().retiredPages());
        assertEquals(0, manager.stats().retiredTextureBytes());
        assertEquals(0, manager.stats().registeredTextureBytes());
        assertEquals(1, gpu.closes);
    }

    @Test
    void clearAttemptsAllPagesAndFenceCleanupThenReportsResourceFailure() {
        var manager = new GlyphAtlasManager();
        var goodTexture = new TestTexture(4, 4);
        var badTexture = new TestTexture(4, 4);
        var retiredTexture = new TestTexture(4, 4);
        var closeFailure = new IllegalStateException("injected texture close failure");
        badTexture.gpu.failClose = closeFailure;
        GlyphAtlasPage good = manager.registerPage(goodTexture.texture, false);
        manager.registerPage(badTexture.texture, false);
        GlyphAtlasPage retired = manager.registerPage(retiredTexture.texture, false);
        retired.retire();
        var gpu = new TestFence();
        gpu.failClose = new IllegalStateException("injected fence close failure");
        Blaze3dFrameFence fence = gpu.wrap();
        manager.sealRetirements(fence);
        fence.release();

        IllegalStateException reported = assertThrows(IllegalStateException.class, manager::clear);
        assertSame(closeFailure, reported);
        assertArrayEquals(new Throwable[]{gpu.failClose}, reported.getSuppressed());
        assertEquals(1, goodTexture.gpu.closeAttempts);
        assertEquals(1, badTexture.gpu.closeAttempts);
        assertEquals(1, retiredTexture.gpu.closeAttempts);
        assertEquals(1, gpu.closes);
        assertTrue(manager.isClosed());
        assertEquals(0, manager.stats().physicalTextureBytes());
        assertEquals(0, manager.stats().pageCount());
        assertEquals(0, manager.stats().retiredPages());
        assertThrows(IllegalStateException.class, () -> manager.registerPage(new TestTexture(4, 4).texture, false));
        assertDoesNotThrow(manager::clear);
        assertDoesNotThrow(good::release);
        assertEquals(1, goodTexture.gpu.closeAttempts);
    }

    @Test
    void clearPreservesErrorPrimaryFailureAndClearsBookkeeping() {
        var manager = new GlyphAtlasManager();
        var goodTexture = new TestTexture(4, 4);
        var fatalTexture = new TestTexture(4, 4);
        var error = new AssertionError("injected fatal close failure");
        fatalTexture.gpu.failClose = error;
        manager.registerPage(goodTexture.texture, false);
        manager.registerPage(fatalTexture.texture, false);

        Error reported = assertThrows(AssertionError.class, manager::clear);
        assertSame(error, reported);
        assertEquals(1, goodTexture.gpu.closeAttempts);
        assertEquals(1, fatalTexture.gpu.closeAttempts);
        assertTrue(manager.isClosed());
        assertEquals(0, manager.stats().physicalTextureBytes());
    }

    @Test
    void unregisterDetachesOnlyLivePagesAndDoesNotCloseTexture() {
        var manager = new GlyphAtlasManager();
        var texture = new TestTexture(4, 4);
        GlyphAtlasPage page = manager.registerPage(texture.texture, false);
        manager.unregisterPage(texture.texture);
        assertEquals(0, texture.gpu.closeAttempts);
        assertEquals(0, manager.stats().pageCount());
        assertEquals(0, manager.stats().physicalTextureBytes());
        assertNull(manager.retainPage(page));
        assertDoesNotThrow(page::release);
        manager.unregisterPage(texture.texture);

        GlyphAtlasPage replacement = manager.registerPage(texture.texture, false);
        assertNotSame(page, replacement);
        replacement.retire();
        manager.unregisterPage(texture.texture);
        assertTrue(manager.hasPendingRetirements());
        assertEquals(1, manager.stats().retiredPages());
        var gpu = new TestFence();
        gpu.completed = true;
        Blaze3dFrameFence fence = gpu.wrap();
        manager.sealRetirements(fence);
        fence.release();
        manager.drainRetirements(1);
        assertEquals(1, texture.gpu.closeAttempts);
    }

    @Test
    void pagesDoNotMigrateAcrossRegistryGenerations() {
        var oldManager = new GlyphAtlasManager();
        var oldTexture = new TestTexture(4, 4);
        GlyphAtlasPage oldPage = oldManager.registerPage(oldTexture.texture, false);
        var nextManager = new GlyphAtlasManager();
        var nextTexture = new TestTexture(4, 4);
        GlyphAtlasPage nextPage = nextManager.registerPage(nextTexture.texture, false);

        assertFalse(oldPage.belongsTo(nextManager));
        assertNull(nextManager.retainPage(oldPage));
        assertTrue(nextPage.belongsTo(nextManager));
        assertSame(nextPage, nextManager.retainPage(nextPage));

        oldManager.clear();
        assertFalse(oldPage.isLive());
        assertFalse(oldPage.belongsTo(oldManager));
        assertNull(oldManager.retainPage(oldPage));
        assertEquals(1, oldTexture.gpu.closeAttempts);
        assertFalse(nextManager.isClosed());
        assertTrue(nextPage.isLive());
        assertTrue(nextPage.isPinned());
        assertDoesNotThrow(nextPage::release);
        nextPage.retire();
        nextManager.clear();
        assertEquals(1, nextTexture.gpu.closeAttempts);
    }

    private static final Unsafe UNSAFE;
    private static final Field TEXTURE_FIELD;

    static {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            UNSAFE = (Unsafe) unsafeField.get(null);
            TEXTURE_FIELD = AbstractTexture.class.getDeclaredField("texture");
            TEXTURE_FIELD.setAccessible(true);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    private static final class TestTexture {
        final FakeGpuTexture gpu;
        final Texture texture;

        TestTexture(int width, int height) {
            gpu = new FakeGpuTexture(width, height);
            try {
                texture = (Texture) UNSAFE.allocateInstance(Texture.class);
                TEXTURE_FIELD.set(texture, gpu);
            } catch (ReflectiveOperationException failure) {
                throw new ExceptionInInitializerError(failure);
            }
        }
    }

    private static final class FakeGpuTexture implements GpuTexture {
        private final int width;
        private final int height;
        private boolean closed;
        private int closeAttempts;
        Throwable failClose;

        FakeGpuTexture(int width, int height) {
            this.width = width;
            this.height = height;
        }

        @Override public int getWidth(int mip) { return width; }
        @Override public int getHeight(int mip) { return height; }
        @Override public int getDepthOrLayers() { return 1; }
        @Override public int getMipLevels() { return 1; }
        @Override public GpuFormat getFormat() { return GpuFormat.RGBA8_UNORM; }
        @Override public int usage() { return 0; }
        @Override public String getLabel() { return "test glyph atlas"; }
        @Override public boolean isClosed() { return closed; }

        @Override
        public void close() {
            closeAttempts++;
            if (failClose instanceof RuntimeException runtime) throw runtime;
            if (failClose instanceof Error error) throw error;
            closed = true;
        }
    }

    private static final class TestFence {
        boolean completed;
        int polls;
        int closes;
        RuntimeException failClose;

        Blaze3dFrameFence wrap() {
            GpuFence proxy = (GpuFence) Proxy.newProxyInstance(GpuFence.class.getClassLoader(),
                    new Class<?>[]{GpuFence.class}, (ignored, method, args) -> switch (method.getName()) {
                        case "awaitCompletion" -> {
                            assertEquals(0L, ((Number) args[0]).longValue());
                            polls++;
                            yield completed;
                        }
                        case "close" -> {
                            closes++;
                            if (failClose != null) throw failClose;
                            yield null;
                        }
                        default -> throw new AssertionError(method);
                    });
            return ReadOnlyTableFenceFixture.wrap(proxy);
        }
    }
}
