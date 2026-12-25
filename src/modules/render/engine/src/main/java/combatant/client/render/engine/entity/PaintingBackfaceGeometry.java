/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * Painting box geometry that omits the back quad for wall-occluded cells while preserving
 * front, side and unoccluded back faces. Geometry adapted from MoreCulling's painting face
 * culling (GPL-3.0-only).
 */
public final class PaintingBackfaceGeometry {
    private PaintingBackfaceGeometry() {
    }

    public static void submit(PoseStack poseStack, SubmitNodeCollector collector, RenderType renderType,
                              int[] lightCoords, int width, int height,
                              TextureAtlasSprite frontSprite, TextureAtlasSprite backSprite,
                              boolean[] hiddenBackFaces) {
        collector.submitCustomGeometry(poseStack, renderType, (pose, consumer) -> {
            float negHalfX = (float) (-width) / 2.0f;
            float negHalfY = (float) (-height) / 2.0f;
            float u0 = backSprite.getU0();
            float u1 = backSprite.getU1();
            float v0 = backSprite.getV0();
            float v1 = backSprite.getV1();
            float vY = backSprite.getV(0.0625f);
            float uY = backSprite.getU(0.0625f);
            double d0 = 1.0 / width;
            double d1 = 1.0 / height;
            for (int x = 0; x < width; x++) {
                for (int y = 0; y < height; y++) {
                    float x1 = negHalfX + x;
                    float x2 = negHalfX + x + 1;
                    float y1 = negHalfY + y;
                    float y2 = negHalfY + y + 1;
                    int cell = x + y * width;
                    int light = lightCoords[cell];
                    float fU0 = frontSprite.getU((float) (d0 * (width - x)));
                    float fU1 = frontSprite.getU((float) (d0 * (width - (x + 1))));
                    float fV0 = frontSprite.getV((float) (d1 * (height - y)));
                    float fV1 = frontSprite.getV((float) (d1 * (height - (y + 1))));

                    vertex(pose, consumer, x2, y1, fU1, fV0, -0.03125f, 0, 0, -1, light);
                    vertex(pose, consumer, x1, y1, fU0, fV0, -0.03125f, 0, 0, -1, light);
                    vertex(pose, consumer, x1, y2, fU0, fV1, -0.03125f, 0, 0, -1, light);
                    vertex(pose, consumer, x2, y2, fU1, fV1, -0.03125f, 0, 0, -1, light);

                    if (!hiddenBackFaces[cell]) {
                        vertex(pose, consumer, x2, y2, u1, v0, 0.03125f, 0, 0, 1, light);
                        vertex(pose, consumer, x1, y2, u0, v0, 0.03125f, 0, 0, 1, light);
                        vertex(pose, consumer, x1, y1, u0, v1, 0.03125f, 0, 0, 1, light);
                        vertex(pose, consumer, x2, y1, u1, v1, 0.03125f, 0, 0, 1, light);
                    }

                    if (y == height - 1) {
                        vertex(pose, consumer, x2, y2, u0, v0, -0.03125f, 0, 1, 0, light);
                        vertex(pose, consumer, x1, y2, u1, v0, -0.03125f, 0, 1, 0, light);
                        vertex(pose, consumer, x1, y2, u1, vY, 0.03125f, 0, 1, 0, light);
                        vertex(pose, consumer, x2, y2, u0, vY, 0.03125f, 0, 1, 0, light);
                    }
                    if (y == 0) {
                        vertex(pose, consumer, x2, y1, u0, v0, 0.03125f, 0, -1, 0, light);
                        vertex(pose, consumer, x1, y1, u1, v0, 0.03125f, 0, -1, 0, light);
                        vertex(pose, consumer, x1, y1, u1, vY, -0.03125f, 0, -1, 0, light);
                        vertex(pose, consumer, x2, y1, u0, vY, -0.03125f, 0, -1, 0, light);
                    }
                    if (x == width - 1) {
                        vertex(pose, consumer, x2, y2, uY, v0, 0.03125f, -1, 0, 0, light);
                        vertex(pose, consumer, x2, y1, uY, v1, 0.03125f, -1, 0, 0, light);
                        vertex(pose, consumer, x2, y1, u0, v1, -0.03125f, -1, 0, 0, light);
                        vertex(pose, consumer, x2, y2, u0, v0, -0.03125f, -1, 0, 0, light);
                    }
                    if (x == 0) {
                        vertex(pose, consumer, x1, y2, uY, v0, -0.03125f, 1, 0, 0, light);
                        vertex(pose, consumer, x1, y1, uY, v1, -0.03125f, 1, 0, 0, light);
                        vertex(pose, consumer, x1, y1, u0, v1, 0.03125f, 1, 0, 0, light);
                        vertex(pose, consumer, x1, y2, u0, v0, 0.03125f, 1, 0, 0, light);
                    }
                }
            }
        });
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer consumer,
                               float x, float y, float u, float v, float z,
                               int nx, int ny, int nz, int light) {
        consumer.addVertex(pose, x, y, z)
                .setColor(-1)
                .setUv(u, v)
                .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, nx, ny, nz);
    }
}
