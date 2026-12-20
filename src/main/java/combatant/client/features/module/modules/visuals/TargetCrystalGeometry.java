/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.render.engine.uniform.MeshBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Geometry and layout contract for TargetESP crystals; independent of GL and module state. */
final class TargetCrystalGeometry {
    static final float BASE_SIZE = 0.155f;
    static final int SIDES = 8;
    static final int TRIANGLES_PER_CRYSTAL = SIDES * 4;
    static final int VERTICES_PER_CRYSTAL = TRIANGLES_PER_CRYSTAL * 3;
    static final int INDICES_PER_CRYSTAL = TRIANGLES_PER_CRYSTAL * 3;
    static final int HALO_VERTICES_PER_CRYSTAL = 4;
    static final int HALO_INDICES_PER_CRYSTAL = 6;
    static final float HALO_HALF_EXTENT_FACTOR = 3.6f;
    static final float HALO_OPACITY = 0.20f;
    static final float FACETED_BASELINE_INTENSITY = 1.0f;
    private static final float TAU = 6.2831855f;

    private TargetCrystalGeometry() {
    }

    enum Finish {
        FACETED(0.0f),
        FRESNEL(1.0f),
        EMISSIVE(2.0f);

        final float id;

        Finish(float id) {
            this.id = id;
        }

        float resolveIntensity(float configured) {
            if (this == FACETED) return FACETED_BASELINE_INTENSITY;
            if (!Float.isFinite(configured)) return 0.0f;
            return Math.max(0.0f, Math.min(2.0f, configured));
        }
    }

    record Placement(Vec3 position, Vec3 rotation, float sizeScale, float phase) {
    }

    static List<Placement> layout(int count, float orbitRadiusScale, float targetWidth, float targetHeight) {
        if (count <= 0) return List.of();
        double radius = Math.max(targetWidth * 1.48, targetWidth + 0.30) * orbitRadiusScale;
        List<Placement> placements = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            double angle = i * (360.0 / count);
            double radians = Math.toRadians(angle);
            double radialScale = 0.92 + 0.16 * Math.sin(radians * 3.0 + 0.6);
            double x = Math.sin(radians) * radius * radialScale;
            double z = Math.cos(radians) * radius * radialScale;
            double yBand = 0.5 + 0.5 * Math.sin(radians * 2.0 + 0.55);
            double y = 0.20 + targetHeight * (0.12 + 0.64 * yBand);
            double tilt = 46.0 + 24.0 * Math.sin(radians * 2.0 + 0.8);
            float sizeScale = 1.18f + 0.34f * (float) (0.5 + 0.5 * Math.sin(radians * 3.0 + 0.4));
            placements.add(new Placement(
                    new Vec3(x, y, z),
                    new Vec3(tilt, angle + 90.0, angle * 0.31),
                    sizeScale,
                    i / (float) count
            ));
        }
        return List.copyOf(placements);
    }

    static boolean layoutChanged(Object lastTarget,
                                 Object target,
                                 int lastCount,
                                 int count,
                                 float lastRadius,
                                 float radius) {
        return target != lastTarget
                || lastCount != count
                || !Float.isFinite(lastRadius)
                || Math.abs(lastRadius - radius) > 1.0e-4f;
    }

    static final class Instance {
        final Vec3 position;
        final Vec3 rotation;
        final float sizeScale;
        final float phase;
        private final float rotationSpeed;

        Instance(Vec3 position, Vec3 rotation, float sizeScale, float phase) {
            this.position = position;
            this.rotation = rotation;
            this.sizeScale = sizeScale;
            this.phase = phase;
            this.rotationSpeed = 0.62f + phase * 0.78f;
        }

        float selfRotationDeg(float renderTime) {
            return renderTime * 36.0f * rotationSpeed;
        }

        float pulsation(float renderTime) {
            return 1.0f + (float) Math.sin(renderTime * 2.0f + phase * TAU) * 0.075f;
        }

        Vec3 worldCenter(Vec3 targetPos, float orbitYawRad) {
            Vector3f center = new Vector3f((float) position.x, (float) position.y, (float) position.z);
            center.rotateY(orbitYawRad);
            center.add((float) targetPos.x, (float) targetPos.y, (float) targetPos.z);
            return new Vec3(center.x, center.y, center.z);
        }

        float haloHalfExtent(float visualScale, float renderTime) {
            return BASE_SIZE * HALO_HALF_EXTENT_FACTOR * sizeScale * visualScale * pulsation(renderTime);
        }

        Vector3f transformVertex(Vector3f vertex, float orbitYawRad, Vec3 targetPos, float renderTime) {
            Vector3f transformed = new Vector3f(vertex).mul(pulsation(renderTime));
            transformed.rotateX((float) Math.toRadians(rotation.x));
            transformed.rotateY((float) Math.toRadians(rotation.y + selfRotationDeg(renderTime)));
            transformed.rotateZ((float) Math.toRadians(rotation.z));
            transformed.add((float) position.x, (float) position.y, (float) position.z);
            transformed.rotateY(orbitYawRad);
            transformed.add((float) targetPos.x, (float) targetPos.y, (float) targetPos.z);
            return transformed;
        }
    }

    static void appendMaterialGeometry(MeshBuilder mesh,
                                       Vec3 targetPos,
                                       Instance crystal,
                                       float orbitYawRad,
                                       int argb,
                                       float time,
                                       int crystalIndex,
                                       float hit,
                                       float visualScale,
                                       Finish finish,
                                       float finishIntensity) {
        if (mesh == null || targetPos == null || crystal == null) return;
        mesh.ensureCapacity(VERTICES_PER_CRYSTAL, INDICES_PER_CRYSTAL);

        float s = BASE_SIZE * crystal.sizeScale * visualScale;
        float hPrism = s * 0.92f;
        float hPyramid = s * 1.72f;
        Vector3f[] top = new Vector3f[SIDES];
        Vector3f[] bottom = new Vector3f[SIDES];
        for (int i = 0; i < SIDES; i++) {
            float angle = (float) (Math.PI * 2.0 * i / SIDES);
            float localRadius = s * (0.94f + 0.08f * (float) Math.sin(angle * 3.0 + crystal.phase * TAU));
            top[i] = crystal.transformVertex(
                    new Vector3f((float) Math.cos(angle) * localRadius, hPrism * 0.5f,
                            (float) Math.sin(angle) * localRadius),
                    orbitYawRad, targetPos, time);
            bottom[i] = crystal.transformVertex(
                    new Vector3f((float) Math.cos(angle) * localRadius, -hPrism * 0.5f,
                            (float) Math.sin(angle) * localRadius),
                    orbitYawRad, targetPos, time);
        }
        Vector3f topPeak = crystal.transformVertex(
                new Vector3f(0.0f, hPrism * 0.5f + hPyramid, 0.0f),
                orbitYawRad, targetPos, time);
        Vector3f bottomPeak = crystal.transformVertex(
                new Vector3f(0.0f, -hPrism * 0.5f - hPyramid * 0.86f, 0.0f),
                orbitYawRad, targetPos, time);
        Vector3f center = new Vector3f((float) crystal.position.x, (float) crystal.position.y,
                (float) crystal.position.z);
        center.rotateY(orbitYawRad);
        center.add((float) targetPos.x, (float) targetPos.y, (float) targetPos.z);

        int facet = 0;
        for (int i = 0; i < SIDES; i++) {
            int next = (i + 1) % SIDES;
            appendMaterialTriangle(mesh, center, bottom[i], bottom[next], top[next], argb, time,
                    crystalIndex, hit, crystal.phase, facet++, finish, finishIntensity);
            appendMaterialTriangle(mesh, center, bottom[i], top[next], top[i], argb, time,
                    crystalIndex, hit, crystal.phase, facet++, finish, finishIntensity);
        }
        for (int i = 0; i < SIDES; i++) {
            int next = (i + 1) % SIDES;
            appendMaterialTriangle(mesh, center, topPeak, top[i], top[next], argb, time,
                    crystalIndex, hit, crystal.phase, facet++, finish, finishIntensity);
            appendMaterialTriangle(mesh, center, bottomPeak, bottom[next], bottom[i], argb, time,
                    crystalIndex, hit, crystal.phase, facet++, finish, finishIntensity);
        }
    }

    private static void appendMaterialTriangle(MeshBuilder mesh,
                                               Vector3f center,
                                               Vector3f a,
                                               Vector3f b,
                                               Vector3f c,
                                               int argb,
                                               float time,
                                               int crystalIndex,
                                               float hit,
                                               float phase,
                                               int facetIndex,
                                               Finish finish,
                                               float finishIntensity) {
        float abx = b.x - a.x, aby = b.y - a.y, abz = b.z - a.z;
        float acx = c.x - a.x, acy = c.y - a.y, acz = c.z - a.z;
        float nx = aby * acz - abz * acy;
        float ny = abz * acx - abx * acz;
        float nz = abx * acy - aby * acx;
        float n2 = nx * nx + ny * ny + nz * nz;
        if (n2 <= 1.0e-8f) return;
        float cx = (a.x + b.x + c.x) / 3.0f - center.x;
        float cy = (a.y + b.y + c.y) / 3.0f - center.y;
        float cz = (a.z + b.z + c.z) / 3.0f - center.z;
        if (nx * cx + ny * cy + nz * cz < 0.0f) {
            Vector3f swap = b;
            b = c;
            c = swap;
            nx = -nx;
            ny = -ny;
            nz = -nz;
        }
        float invLen = (float) (1.0 / Math.sqrt(n2));
        nx *= invLen;
        ny *= invLen;
        nz *= invLen;
        float facetPhase = fraction(phase + crystalIndex * 0.173f + facetIndex * 0.071f);
        int ia = addMaterialVertex(mesh, a, 0.0f, 0.0f, argb, time, hit, nx, ny, nz,
                facetPhase, finish, finishIntensity);
        int ib = addMaterialVertex(mesh, b, 1.0f, 0.0f, argb, time, hit, nx, ny, nz,
                facetPhase, finish, finishIntensity);
        int ic = addMaterialVertex(mesh, c, 0.5f, 1.0f, argb, time, hit, nx, ny, nz,
                facetPhase, finish, finishIntensity);
        mesh.triangle(ia, ib, ic);
    }

    private static int addMaterialVertex(MeshBuilder mesh,
                                         Vector3f position,
                                         float u,
                                         float v,
                                         int argb,
                                         float time,
                                         float hit,
                                         float nx,
                                         float ny,
                                         float nz,
                                         float facetPhase,
                                         Finish finish,
                                         float finishIntensity) {
        mesh.vec3(position.x, position.y, position.z)
                .vec2(u, v)
                .colorArgb(argb)
                .vec4(time, finish.id, hit, finishIntensity)
                .vec4(nx, ny, nz, facetPhase);
        return mesh.next();
    }

    static void appendHaloBillboard(MeshBuilder mesh,
                                    Vec3 center,
                                    float halfExtent,
                                    Vector3f cameraRight,
                                    Vector3f cameraUp,
                                    int argb) {
        if (mesh == null || center == null || cameraRight == null || cameraUp == null) return;
        if (!(halfExtent > 0.0f) || !Float.isFinite(halfExtent)) return;
        Vector3f right = new Vector3f(cameraRight).mul(halfExtent);
        Vector3f up = new Vector3f(cameraUp).mul(halfExtent);
        double p1x = center.x - right.x - up.x;
        double p1y = center.y - right.y - up.y;
        double p1z = center.z - right.z - up.z;
        double p2x = center.x + right.x - up.x;
        double p2y = center.y + right.y - up.y;
        double p2z = center.z + right.z - up.z;
        double p3x = center.x + right.x + up.x;
        double p3y = center.y + right.y + up.y;
        double p3z = center.z + right.z + up.z;
        double p4x = center.x - right.x + up.x;
        double p4y = center.y - right.y + up.y;
        double p4z = center.z - right.z + up.z;
        mesh.ensureQuadCapacity();
        int i1 = mesh.vec3(p1x, p1y, p1z).vec2(0.0f, 1.0f).colorArgb(argb).next();
        int i2 = mesh.vec3(p2x, p2y, p2z).vec2(1.0f, 1.0f).colorArgb(argb).next();
        int i3 = mesh.vec3(p3x, p3y, p3z).vec2(1.0f, 0.0f).colorArgb(argb).next();
        int i4 = mesh.vec3(p4x, p4y, p4z).vec2(0.0f, 0.0f).colorArgb(argb).next();
        mesh.quad(i1, i2, i3, i4);
    }

    private static float fraction(float value) {
        return value - (float) Math.floor(value);
    }
}
