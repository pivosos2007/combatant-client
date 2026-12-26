/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;

/**
 * Writes a camera-rotated quad particle without allocating a quaternion or per-vertex vectors.
 * Vertex order, UV pairing, color and light match the vanilla extraction path.
 */
public final class QuadParticleTransform {
    private QuadParticleTransform() { }

    public static void writeRotatedQuad(VertexConsumer consumer,
                                        float x, float y, float z,
                                        float qx, float qy, float qz, float qw,
                                        float scale,
                                        float u0, float u1, float v0, float v1,
                                        int color, int light) {
        if (consumer == null) throw new IllegalArgumentException("consumer is required");
        float xx = qx * qx;
        float yy = qy * qy;
        float zz = qz * qz;
        float ww = qw * qw;
        float norm = 1.0f / (xx + yy + zz + ww);
        float xy = qx * qy;
        float xz = qx * qz;
        float yz = qy * qz;
        float wx = qw * qx;
        float wy = qw * qy;
        float wz = qw * qz;
        float m00 = (xx - yy - zz + ww) * norm * scale;
        float m01 = (2.0f * (xy - wz)) * norm * scale;
        float m10 = (2.0f * (xy + wz)) * norm * scale;
        float m11 = (yy - xx - zz + ww) * norm * scale;
        float m20 = (2.0f * (xz - wy)) * norm * scale;
        float m21 = (2.0f * (yz + wx)) * norm * scale;
        write(consumer, x + (m00 - m01), y + (m10 - m11), z + (m20 - m21), u1, v1, color, light);
        write(consumer, x + (m00 + m01), y + (m10 + m11), z + (m20 + m21), u1, v0, color, light);
        write(consumer, x + (-m00 + m01), y + (-m10 + m11), z + (-m20 + m21), u0, v0, color, light);
        write(consumer, x + (-m00 - m01), y + (-m10 - m11), z + (-m20 - m21), u0, v1, color, light);
    }

    private static void write(VertexConsumer consumer, float x, float y, float z,
                              float u, float v, int color, int light) {
        consumer.addVertex(x, y, z).setUv(u, v).setColor(color).setLight(light);
    }
}
