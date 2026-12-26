/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class UiCaptureDrawStreamTest {
    @Test
    void nativeRangesKeepPainterOrderAndDoNotCrossCaptureBoundaries() {
        var a = new DrawToken("first-primary");
        var b = new DrawToken("first-replay");
        var c = new DrawToken("second-primary");
        var d = new DrawToken("second-replay");
        var next = new DrawToken("after-capture");
        var submitted = new ArrayList<List<?>>();
        CombatantRhi backend = recordingBackend(submitted, false);
        try (var stream = new UiCaptureDrawStream(4)) {
            stream.prepareNative();
            stream.primary().add(a);
            stream.replays().add(b);
            stream.prepareNative();
            stream.primary().add(c);
            stream.replays().add(d);
            assertTrue(submitted.isEmpty());
            stream.flushMixed(backend);
            assertEquals(List.of(List.of(a, c, b, d)), submitted);
            assertTrue(stream.primary().isEmpty());
            assertTrue(stream.replays().isEmpty());
            stream.prepareNative();
            stream.primary().add(next);
            stream.flushMixed(backend);
            assertEquals(List.of(List.of(a, c, b, d), List.of(next)), submitted);
            stream.flushMixed(backend);
            assertEquals(2, submitted.size());
        }
    }

    @Test
    void openReusesClosedStreamsAndClearsRetainedCommandLists() throws Exception {
        var failure = new AtomicReference<Throwable>();
        Thread worker = new Thread(() -> {
            try {
                UiCaptureDrawStream first = UiCaptureDrawStream.open(2);
                assertTrue(first.ordinary().isEmpty());
                first.prepareNative();
                first.primary().add(new DrawToken("primary"));
                first.replays().add(new DrawToken("replay"));
                first.close();

                UiCaptureDrawStream second = UiCaptureDrawStream.open(2);
                assertSame(first, second);
                assertTrue(second.ordinary().isEmpty());
                assertTrue(second.primary().isEmpty());
                assertTrue(second.replays().isEmpty());
                second.close();
                second.close();

                UiCaptureDrawStream third = UiCaptureDrawStream.open(0);
                assertSame(second, third);
                assertTrue(third.ordinary().isEmpty());
                third.close();
            } catch (Throwable error) {
                failure.set(error);
            }
        }, "ui-capture-stream-pool-test");
        worker.start();
        worker.join(10_000L);
        if (failure.get() != null) throw new AssertionError(failure.get());
    }

    @Test
    void failedSubmissionCannotReplayTransferredCommands() {
        var submitted = new ArrayList<List<?>>();
        var primary = new DrawToken("primary");
        var replay = new DrawToken("replay");
        try (var stream = new UiCaptureDrawStream(2)) {
            stream.prepareNative();
            stream.primary().add(primary);
            stream.replays().add(replay);
            assertThrows(IllegalStateException.class, () -> stream.flushMixed(recordingBackend(submitted, true)));
            assertEquals(List.of(List.of(primary, replay)), submitted);
            assertTrue(stream.primary().isEmpty());
            assertTrue(stream.replays().isEmpty());
            stream.flushMixed(recordingBackend(submitted, false));
            assertEquals(1, submitted.size());
        }
    }

    @Test
    void captureReuseRequiresExactViewOwnerRevisionAndLiveStorage() {
        try (var first = new UiCaptureDrawStream(0); var second = new UiCaptureDrawStream(0)) {
            var sourceTexture = texture(GpuFormat.RGBA8_UNORM);
            var source = view(sourceTexture, 0, 320, 180, false);
            var alias = view(sourceTexture, 0, 320, 180, false);
            var snapshotTexture = texture(GpuFormat.RGBA8_UNORM);
            var snapshot = view(snapshotTexture, 0, 320, 180, false);
            var capture = new UiSceneResources.Capture(first, source, snapshot, 9);
            assertTrue(capture.matches(first, source, snapshot, 9));
            assertFalse(capture.matches(second, source, snapshot, 9));
            assertFalse(capture.matches(first, alias, snapshot, 9));
            assertFalse(capture.matches(first, source, snapshot, 10));
            assertTrue(capture.touches(alias));
            assertTrue(capture.touches(view(snapshotTexture, 0, 320, 180, false)));
            assertFalse(capture.touches(view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false)));
            var closed = view(snapshotTexture, 0, 320, 180, true);
            assertFalse(new UiSceneResources.Capture(first, source, closed, 9).matches(first, source, closed, 9));
        }
    }

    @Test
    void captureDescriptorUsesAttachmentExtentAndDistinctLogicalSlots() {
        var source = view(texture(GpuFormat.RGBA8_UNORM), 0, 320, 180, false);
        var primary = UiSceneResources.captureDescriptor(UiSceneResources.CaptureSlot.PRIMARY, source);
        var auxiliary = UiSceneResources.captureDescriptor(UiSceneResources.CaptureSlot.AUXILIARY, source);
        assertNotNull(primary);
        assertNotNull(auxiliary);
        assertEquals(320, primary.width());
        assertEquals(180, primary.height());
        assertEquals(primary.compatibilityKey(), auxiliary.compatibilityKey());
        assertNotEquals(primary.logicalKey(), auxiliary.logicalKey());
        assertNull(UiSceneResources.captureDescriptor(UiSceneResources.CaptureSlot.PRIMARY,
                view(source.texture(), 1, 160, 90, false)));
        assertNull(UiSceneResources.captureDescriptor(UiSceneResources.CaptureSlot.PRIMARY,
                view(source.texture(), 0, 320, 180, true)));
        assertNull(UiSceneResources.captureDescriptor(UiSceneResources.CaptureSlot.PRIMARY,
                view(source.texture(), 0, 0, 180, false)));
    }

    private static GpuTexture texture(GpuFormat format) {
        return (GpuTexture) Proxy.newProxyInstance(GpuTexture.class.getClassLoader(),
                new Class<?>[]{GpuTexture.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getFormat" -> format;
                    case "isClosed" -> false;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static GpuTextureView view(GpuTexture texture, int mip, int width, int height, boolean closed) {
        return (GpuTextureView) Proxy.newProxyInstance(GpuTextureView.class.getClassLoader(),
                new Class<?>[]{GpuTextureView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "texture" -> texture;
                    case "isClosed" -> closed;
                    case "baseMipLevel" -> mip;
                    case "getWidth" -> width;
                    case "getHeight" -> height;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static CombatantRhi recordingBackend(List<List<?>> submitted, boolean fail) {
        return (CombatantRhi) Proxy.newProxyInstance(CombatantRhi.class.getClassLoader(),
                new Class<?>[]{CombatantRhi.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("drawMeshes")) throw new UnsupportedOperationException(method.getName());
                    submitted.add(List.copyOf((List<?>) args[0]));
                    if (fail) throw new IllegalStateException("test submission failure");
                    return null;
                });
    }

    private record DrawToken(String name) implements RhiGraphicsCommand {
        @Override public GpuMeshHandle mesh() { return null; }
    }
}
