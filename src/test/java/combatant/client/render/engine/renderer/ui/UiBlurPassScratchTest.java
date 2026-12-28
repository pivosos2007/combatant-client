/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import net.minecraft.client.renderer.Projection;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiBlurPassScratchTest {
    @Test
    void blurPassProjectionScratchReusesMatrixAndForwardsOrthoArguments() {
        var projection = new RecordingProjection();
        var scratch = new OrderedUiBatcher.BlurPassScratch(projection);
        Matrix4f first = scratch.orthoProjection(320f, 180f);
        assertEquals(-1000f, projection.zNear);
        assertEquals(1000f, projection.zFar);
        assertEquals(320f, projection.width);
        assertEquals(180f, projection.height);
        assertTrue(projection.invertY);
        assertEquals(1, projection.calls);
        assertEquals(320f, first.m00());

        Matrix4f second = scratch.orthoProjection(640f, 360f);
        assertSame(first, second);
        assertEquals(2, projection.calls);
        assertEquals(640f, projection.width);
        assertEquals(360f, projection.height);
        assertEquals(640f, second.m00());

        scratch.orthoProjection(0f, -10f);
        assertEquals(3, projection.calls);
        assertEquals(1f, projection.width);
        assertEquals(1f, projection.height);
        assertEquals(1f, second.m00());
    }

    private static final class RecordingProjection extends Projection {
        float zNear;
        float zFar;
        float width;
        float height;
        boolean invertY;
        int calls;

        @Override
        public void setupOrtho(float zNear, float zFar, float width, float height, boolean invertY) {
            this.zNear = zNear;
            this.zFar = zFar;
            this.width = width;
            this.height = height;
            this.invertY = invertY;
        }

        @Override
        public Matrix4f getMatrix(Matrix4f destination) {
            calls++;
            return destination.identity().m00(width);
        }
    }

    @Test
    void primitiveRegionOverloadMatchesRecordOverloadAndUsesScratchBuffer() {
        var region = new UiBlurRegion(10, 12, 30, 20);
        var scratch = new OrderedUiBatcher.BlurPassScratch();
        region.scaleInto(100, 80, 50, 40, scratch.region);
        var expectedRegion = region.scaleTo(100, 80, 50, 40);
        var fromArray = UiBlurResources.ensureBlurRegionMesh(50, 40, scratch.region);
        var fromRecord = UiBlurResources.ensureBlurRegionMesh(50, 40, expectedRegion);
        assertSame(fromRecord, fromArray);
        assertNull(UiBlurResources.ensureBlurRegionMesh(50, 40, (int[]) null));
        assertNull(UiBlurResources.ensureBlurRegionMesh(50, 40, new int[3]));
        assertNull(UiBlurResources.ensureBlurRegionMesh(0, 40, scratch.region));
    }

}
