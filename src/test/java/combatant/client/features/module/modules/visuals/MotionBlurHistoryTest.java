/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.module.modules.visuals;

import com.mojang.renderpearl.api.GpuFormat;
import combatant.client.render.engine.core.CombatantWorldMatrices;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class MotionBlurHistoryTest {
    private final MotionBlurHistory history = new MotionBlurHistory();
    private final Object world = new Object();
    private final Object camera = new Object();
    private final Object perspective = new Object();
    private final Object backend = new Object();
    private final Object target = new Object();

    @AfterEach
    void clearMatrices() {
        CombatantWorldMatrices.reset();
    }

    @Test
    void consecutiveFramesUseTheExactImmutableGraphCaptureAndRejectDuplicateAttempts() {
        var first = frame(10, Vec3.ZERO);
        assertTrue(history.beginFrame(10));
        assertNull(history.previousFor(first));
        history.capture(first);
        assertFalse(history.beginFrame(10));
        var second = frame(11, new Vec3(1, 0, 0));
        assertTrue(history.beginFrame(11));
        assertSame(first, history.previousFor(second));
        assertEquals(Vec3.ZERO, first.matrices().cameraPosition());
        history.capture(second);
        assertFalse(history.beginFrame(11));
        assertSame(second, history.previousFor(frame(12, new Vec3(2, 0, 0))));
    }

    @Test
    void gapAndMissingInputsRequireANewBaseline() {
        var first = frame(10, Vec3.ZERO);
        assertTrue(history.beginFrame(10));
        history.capture(first);
        assertTrue(history.beginFrame(12));
        assertNull(history.previousFor(frame(12, Vec3.ZERO)));
        history.invalidate();
        assertFalse(history.beginFrame(12));
        var recovered = frame(13, Vec3.ZERO);
        assertTrue(history.beginFrame(13));
        assertNull(history.previousFor(recovered));
        history.capture(recovered);
        assertSame(recovered, history.previousFor(frame(14, Vec3.ZERO)));
        history.reset();
        assertTrue(history.beginFrame(13));
        assertNull(history.previousFor(frame(14, Vec3.ZERO)));
    }

    @Test
    void incompatibleSceneIdentityDimensionsAndCameraCutRejectHistory() {
        history.capture(frame(10, Vec3.ZERO));
        var next = frame(11, Vec3.ZERO);
        var m = next.matrices();
        assertNull(history.previousFor(new MotionBlurHistory.Frame(11, new Object(), camera, perspective, backend, target, GpuFormat.RGBA8_UNORM, 1920, 1080, m)));
        assertNull(history.previousFor(new MotionBlurHistory.Frame(11, world, new Object(), perspective, backend, target, GpuFormat.RGBA8_UNORM, 1920, 1080, m)));
        assertNull(history.previousFor(new MotionBlurHistory.Frame(11, world, camera, new Object(), backend, target, GpuFormat.RGBA8_UNORM, 1920, 1080, m)));
        assertNull(history.previousFor(new MotionBlurHistory.Frame(11, world, camera, perspective, new Object(), target, GpuFormat.RGBA8_UNORM, 1920, 1080, m)));
        assertNull(history.previousFor(new MotionBlurHistory.Frame(11, world, camera, perspective, backend, new Object(), GpuFormat.RGBA8_UNORM, 1920, 1080, m)));
        assertNull(history.previousFor(new MotionBlurHistory.Frame(11, world, camera, perspective, backend, target, GpuFormat.RGBA16_FLOAT, 1920, 1080, m)));
        assertNull(history.previousFor(new MotionBlurHistory.Frame(11, world, camera, perspective, backend, target, GpuFormat.RGBA8_UNORM, 1280, 720, m)));
        assertNull(history.previousFor(frame(11, new Vec3(64, 0, 0))));
        assertNotNull(history.previousFor(next));
    }

    @Test
    void frameTransientHdrAllocationRotationDoesNotInvalidateHistory() {
        var first = hdrFrame(10, new Object());
        var second = hdrFrame(11, new Object());
        history.capture(first);
        assertSame(first, history.previousFor(second));
        assertNotSame(first.sceneTarget(), frame(11, Vec3.ZERO).sceneTarget());
        assertNull(history.previousFor(frame(11, Vec3.ZERO)));
    }

    private MotionBlurHistory.Frame frame(long frameId, Vec3 origin) {
        CombatantWorldMatrices.capture(new Matrix4f(), new Matrix4f(), new Matrix4f(), origin);
        return new MotionBlurHistory.Frame(frameId, world, camera, perspective, backend,
                MotionBlurHistory.sceneIdentity(target, false), GpuFormat.RGBA8_UNORM, 1920, 1080,
                CombatantWorldMatrices.snapshot());
    }

    private MotionBlurHistory.Frame hdrFrame(long frameId, Object texture) {
        var frame = frame(frameId, Vec3.ZERO);
        return new MotionBlurHistory.Frame(frameId, world, camera, perspective, backend,
                MotionBlurHistory.sceneIdentity(texture, true), GpuFormat.RGBA16_FLOAT, 1920, 1080, frame.matrices());
    }
}
