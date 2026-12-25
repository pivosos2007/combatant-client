/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class QuadParticleTransformTest {
    @Test
    void rotatedQuadMatchesQuaternionVectorReference() {
        Random random = new Random(0x51A7D4L);
        for (int i = 0; i < 200; i++) {
            float qx = random.nextFloat() * 2f - 1f;
            float qy = random.nextFloat() * 2f - 1f;
            float qz = random.nextFloat() * 2f - 1f;
            float qw = random.nextFloat() * 2f - 1f;
            if ((i & 1) == 0) {
                Quaternionf normalized = new Quaternionf(qx, qy, qz, qw).normalize();
                qx = normalized.x;
                qy = normalized.y;
                qz = normalized.z;
                qw = normalized.w;
            }
            float x = random.nextFloat() * 400f - 200f;
            float y = random.nextFloat() * 400f - 200f;
            float z = random.nextFloat() * 400f - 200f;
            float scale = 0.01f + random.nextFloat() * 3f;
            float u0 = random.nextFloat();
            float u1 = random.nextFloat();
            float v0 = random.nextFloat();
            float v1 = random.nextFloat();
            int color = random.nextInt();
            int light = random.nextInt();

            RecordingConsumer consumer = new RecordingConsumer();
            QuadParticleTransform.writeRotatedQuad(consumer, x, y, z, qx, qy, qz, qw,
                    scale, u0, u1, v0, v1, color, light);

            Quaternionf quaternion = new Quaternionf(qx, qy, qz, qw);
            assertEquals(4, consumer.vertices.size());
            assertVertex(consumer.vertices.get(0), reference(quaternion, 1f, -1f, scale, x, y, z),
                    u1, v1, color, light);
            assertVertex(consumer.vertices.get(1), reference(quaternion, 1f, 1f, scale, x, y, z),
                    u1, v0, color, light);
            assertVertex(consumer.vertices.get(2), reference(quaternion, -1f, 1f, scale, x, y, z),
                    u0, v0, color, light);
            assertVertex(consumer.vertices.get(3), reference(quaternion, -1f, -1f, scale, x, y, z),
                    u0, v1, color, light);
        }
    }

    @Test
    void identityRotationPreservesQuadPlaneAndOrder() {
        RecordingConsumer consumer = new RecordingConsumer();
        QuadParticleTransform.writeRotatedQuad(consumer, 10f, 20f, 30f,
                0f, 0f, 0f, 1f, 2f,
                0.1f, 0.9f, 0.2f, 0.8f, 0x80AABBCC, 0x00112233);
        assertEquals(4, consumer.vertices.size());
        assertVertex(consumer.vertices.get(0), new Vector3f(12f, 18f, 30f),
                0.9f, 0.8f, 0x80AABBCC, 0x00112233);
        assertVertex(consumer.vertices.get(1), new Vector3f(12f, 22f, 30f),
                0.9f, 0.2f, 0x80AABBCC, 0x00112233);
        assertVertex(consumer.vertices.get(2), new Vector3f(8f, 22f, 30f),
                0.1f, 0.2f, 0x80AABBCC, 0x00112233);
        assertVertex(consumer.vertices.get(3), new Vector3f(8f, 18f, 30f),
                0.1f, 0.8f, 0x80AABBCC, 0x00112233);
    }

    @Test
    void writeRotatedQuadRejectsMissingConsumer() {
        assertThrows(IllegalArgumentException.class, () -> QuadParticleTransform.writeRotatedQuad(
                null, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 0f, 1f, 0f, 1f, 0, 0));
    }

    @Test
    void extractScratchIsReusedPerThreadAndResetToIdentity() {
        Quaternionf first = ParticleExtractScratch.rotation();
        first.set(0.25f, 0.5f, 0.75f, 0.125f);
        Quaternionf second = ParticleExtractScratch.rotation();
        assertSame(first, second);
        assertEquals(0f, second.x);
        assertEquals(0f, second.y);
        assertEquals(0f, second.z);
        assertEquals(1f, second.w);
        second.set(1f, 2f, 3f, 4f);

        AtomicReference<Quaternionf> otherThread = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            Quaternionf rotation = ParticleExtractScratch.rotation();
            assertEquals(0f, rotation.x);
            assertEquals(0f, rotation.y);
            assertEquals(0f, rotation.z);
            assertEquals(1f, rotation.w);
            otherThread.set(rotation);
        }, "particle-extract-scratch-test");
        thread.start();
        try {
            thread.join();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
        assertNotSame(first, otherThread.get());
        assertTrue(otherThread.get().w == 1f);
    }

    private static Vector3f reference(Quaternionf quaternion, float cornerX, float cornerY,
                                      float scale, float x, float y, float z) {
        return new Vector3f(cornerX, cornerY, 0f).rotate(quaternion).mul(scale).add(x, y, z);
    }

    private static void assertVertex(RecordedVertex actual, Vector3f expectedPosition,
                                     float u, float v, int color, int light) {
        assertEquals(expectedPosition.x, actual.x, 2e-4f);
        assertEquals(expectedPosition.y, actual.y, 2e-4f);
        assertEquals(expectedPosition.z, actual.z, 2e-4f);
        assertEquals(u, actual.u);
        assertEquals(v, actual.v);
        assertEquals(color, actual.color);
        assertEquals(light, actual.light);
    }

    private record RecordedVertex(float x, float y, float z, float u, float v,
                                  int color, int light) { }

    private static final class RecordingConsumer implements VertexConsumer {
        private final List<RecordedVertex> vertices = new ArrayList<>();
        private float pendingX;
        private float pendingY;
        private float pendingZ;
        private float pendingU;
        private float pendingV;
        private int pendingColor;
        private int pendingLight;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            pendingX = x;
            pendingY = y;
            pendingZ = z;
            pendingU = 0f;
            pendingV = 0f;
            pendingColor = 0;
            pendingLight = 0;
            vertices.add(new RecordedVertex(x, y, z, 0f, 0f, 0, 0));
            return this;
        }

        private void updateLast() {
            vertices.set(vertices.size() - 1,
                    new RecordedVertex(pendingX, pendingY, pendingZ, pendingU, pendingV,
                            pendingColor, pendingLight));
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            pendingU = u;
            pendingV = v;
            updateLast();
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            pendingColor = color;
            updateLast();
            return this;
        }

        @Override
        public VertexConsumer setLight(int light) {
            pendingLight = light;
            updateLast();
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
