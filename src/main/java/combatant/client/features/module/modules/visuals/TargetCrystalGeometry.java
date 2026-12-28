/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.values.EnumValue;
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
    static final int EDGES_PER_CRYSTAL = SIDES * 5;
    static final int EDGE_VERTICES_PER_CRYSTAL = EDGES_PER_CRYSTAL * 4;
    static final int EDGE_INDICES_PER_CRYSTAL = EDGES_PER_CRYSTAL * 6;
    static final int HALO_VERTICES_PER_CRYSTAL = 4;
    static final int HALO_INDICES_PER_CRYSTAL = 6;
    static final float HALO_AXIS_FACTOR = 4.7f;
    static final float HALO_CROSS_FACTOR = 3.0f;
    static final float HALO_PEAK_OPACITY = 0.55f;
    static final float HALO_MAX_OPACITY = 0.85f;
    static final float FACE_KIND_SIDE = 0.0f;
    static final float FACE_KIND_CAP = 1.0f;
    private static final float TAU = 6.2831855f;

    private TargetCrystalGeometry() {
    }

    enum Finish implements EnumValue.AliasProvider {
        FRESNEL(0.0f, List.of("FACETED")),
        EMISSIVE(1.0f, List.of());

        final float id;
        private final List<String> aliases;

        Finish(float id, List<String> aliases) {
            this.id = id;
            this.aliases = aliases;
        }

        @Override
        public List<String> aliases() {
            return aliases;
        }

        float resolveIntensity(float configured) {
            if (!Float.isFinite(configured)) return 0.0f;
            return Math.max(0.0f, Math.min(2.0f, configured));
        }
    }

    record Placement(Vec3 position, Vec3 rotation, float sizeScale, float phase) {
    }

    record Layers(boolean faces, boolean edges, boolean halo) {
    }

    static Layers layers(Finish finish, float intensity) {
        if (finish == null) return new Layers(true, false, false);
        float resolved = finish.resolveIntensity(intensity);
        boolean light = resolved > 0.0001f;
        return new Layers(true, light && finish == Finish.FRESNEL, light && finish == Finish.EMISSIVE);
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

    static float haloOpacity(float intensity) {
        if (!Float.isFinite(intensity) || intensity <= 0.0f) return 0.0f;
        return Math.min(HALO_MAX_OPACITY, HALO_PEAK_OPACITY * Math.min(2.0f, intensity));
    }

    private static final float DEFAULT_PROJECTION_Y = 1.428f;
    private static final int DEFAULT_VIEWPORT_HEIGHT = 1080;

    static float edgeHalfWidth(float crystalScale, float cameraDistance) {
        return edgeHalfWidth(crystalScale, cameraDistance, DEFAULT_PROJECTION_Y, DEFAULT_VIEWPORT_HEIGHT);
    }

    static float edgeHalfWidth(float crystalScale, float cameraDistance,
                               float projectionYScale, int viewportHeight) {
        float size = Math.max(0.0f, crystalScale);
        float distance = Math.max(0.0f, cameraDistance);
        float halfWidthPixels = 3.2f + 18.0f * size;
        float focal = Float.isFinite(projectionYScale) && projectionYScale > 1.0e-4f
                ? projectionYScale : DEFAULT_PROJECTION_Y;
        float height = viewportHeight > 0 ? viewportHeight : DEFAULT_VIEWPORT_HEIGHT;
        return halfWidthPixels * distance * 2.0f / (focal * height);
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
            return targetPos.add(center.x, center.y, center.z);
        }

        Vec3 worldAxis(float orbitYawRad, float renderTime) {
            Vector3f axis = transformOffset(new Vector3f(0.0f, 1.0f, 0.0f), orbitYawRad, renderTime).normalize();
            return new Vec3(axis.x, axis.y, axis.z);
        }

        float haloAxisHalfExtent(float visualScale, float renderTime) {
            return BASE_SIZE * HALO_AXIS_FACTOR * sizeScale * visualScale * pulsation(renderTime);
        }

        float haloCrossHalfExtent(float visualScale, float renderTime) {
            return BASE_SIZE * HALO_CROSS_FACTOR * sizeScale * visualScale * pulsation(renderTime);
        }

        private Vector3f transformOffset(Vector3f vertex, float orbitYawRad, float renderTime) {
            Vector3f transformed = new Vector3f(vertex).mul(pulsation(renderTime));
            transformed.rotateX((float) Math.toRadians(rotation.x));
            transformed.rotateY((float) Math.toRadians(rotation.y + selfRotationDeg(renderTime)));
            transformed.rotateZ((float) Math.toRadians(rotation.z));
            return transformed.rotateY(orbitYawRad);
        }
    }

    // Facets and edge ribbons stay local until MeshBuilder subtracts the camera in double precision.
    private record Shape(Vector3f[] top,
                         Vector3f[] bottom,
                         Vector3f topPeak,
                         Vector3f bottomPeak,
                         Vec3 center,
                         float scale) {
    }

    private static Shape buildShape(Instance crystal,
                                    Vec3 targetPos,
                                    float orbitYawRad,
                                    float time,
                                    float visualScale) {
        float s = BASE_SIZE * crystal.sizeScale * visualScale;
        float hPrism = s * 0.92f;
        float hPyramid = s * 1.72f;
        Vector3f[] top = new Vector3f[SIDES];
        Vector3f[] bottom = new Vector3f[SIDES];
        for (int i = 0; i < SIDES; i++) {
            float angle = (float) (Math.PI * 2.0 * i / SIDES);
            float localRadius = s * (0.94f + 0.08f * (float) Math.sin(angle * 3.0 + crystal.phase * TAU));
            top[i] = crystal.transformOffset(
                    new Vector3f((float) Math.cos(angle) * localRadius, hPrism * 0.5f,
                            (float) Math.sin(angle) * localRadius),
                    orbitYawRad, time);
            bottom[i] = crystal.transformOffset(
                    new Vector3f((float) Math.cos(angle) * localRadius, -hPrism * 0.5f,
                            (float) Math.sin(angle) * localRadius),
                    orbitYawRad, time);
        }
        Vector3f topPeak = crystal.transformOffset(
                new Vector3f(0.0f, hPrism * 0.5f + hPyramid, 0.0f),
                orbitYawRad, time);
        Vector3f bottomPeak = crystal.transformOffset(
                new Vector3f(0.0f, -hPrism * 0.5f - hPyramid * 0.86f, 0.0f),
                orbitYawRad, time);
        return new Shape(top, bottom, topPeak, bottomPeak, crystal.worldCenter(targetPos, orbitYawRad), s);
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
        if (mesh == null || targetPos == null || crystal == null || finish == null) return;
        mesh.ensureCapacity(VERTICES_PER_CRYSTAL, INDICES_PER_CRYSTAL);
        Shape shape = buildShape(crystal, targetPos, orbitYawRad, time, visualScale);
        Vector3f[] top = shape.top;
        Vector3f[] bottom = shape.bottom;

        int facet = 0;
        for (int i = 0; i < SIDES; i++) {
            int next = (i + 1) % SIDES;
            appendFacetTriangle(mesh, shape.center, bottom[i], 0.0f, 0.0f,
                    bottom[next], 1.0f, 0.0f, top[next], 1.0f, 1.0f,
                    argb, time, crystalIndex, crystal.phase, facet++, hit, finish, finishIntensity,
                    FACE_KIND_SIDE);
            appendFacetTriangle(mesh, shape.center, bottom[i], 0.0f, 0.0f,
                    top[next], 1.0f, 1.0f, top[i], 0.0f, 1.0f,
                    argb, time, crystalIndex, crystal.phase, facet++, hit, finish, finishIntensity,
                    FACE_KIND_SIDE);
        }
        for (int i = 0; i < SIDES; i++) {
            int next = (i + 1) % SIDES;
            appendFacetTriangle(mesh, shape.center, shape.topPeak, 0.5f, 1.0f,
                    top[i], 0.0f, 0.0f, top[next], 1.0f, 0.0f,
                    argb, time, crystalIndex, crystal.phase, facet++, hit, finish, finishIntensity,
                    FACE_KIND_CAP);
            appendFacetTriangle(mesh, shape.center, shape.bottomPeak, 0.5f, 1.0f,
                    bottom[next], 0.0f, 0.0f, bottom[i], 1.0f, 0.0f,
                    argb, time, crystalIndex, crystal.phase, facet++, hit, finish, finishIntensity,
                    FACE_KIND_CAP);
        }
    }

    private static void appendFacetTriangle(MeshBuilder mesh,
                                            Vec3 center,
                                            Vector3f a, float au, float av,
                                            Vector3f b, float bu, float bv,
                                            Vector3f c, float cu, float cv,
                                            int argb,
                                            float time,
                                            int crystalIndex,
                                            float phase,
                                            int facetIndex,
                                            float hit,
                                            Finish finish,
                                            float finishIntensity,
                                            float faceKind) {
        float abx = b.x - a.x, aby = b.y - a.y, abz = b.z - a.z;
        float acx = c.x - a.x, acy = c.y - a.y, acz = c.z - a.z;
        float nx = aby * acz - abz * acy;
        float ny = abz * acx - abx * acz;
        float nz = abx * acy - aby * acx;
        float n2 = nx * nx + ny * ny + nz * nz;
        if (n2 <= 1.0e-8f) return;
        float mx = (a.x + b.x + c.x) / 3.0f;
        float my = (a.y + b.y + c.y) / 3.0f;
        float mz = (a.z + b.z + c.z) / 3.0f;
        if (nx * mx + ny * my + nz * mz < 0.0f) {
            Vector3f swapVertex = b;
            b = c;
            c = swapVertex;
            float swapU = bu;
            bu = cu;
            cu = swapU;
            float swapV = bv;
            bv = cv;
            cv = swapV;
            nx = -nx;
            ny = -ny;
            nz = -nz;
        }
        float invLen = (float) (1.0 / Math.sqrt(n2));
        nx *= invLen;
        ny *= invLen;
        nz *= invLen;
        float facetPhase = fraction(phase + crystalIndex * 0.173f + facetIndex * 0.071f);
        int ia = addMaterialVertex(mesh, center, a, au, av, argb, time, hit, nx, ny, nz,
                facetPhase + faceKind, finish, finishIntensity);
        int ib = addMaterialVertex(mesh, center, b, bu, bv, argb, time, hit, nx, ny, nz,
                facetPhase + faceKind, finish, finishIntensity);
        int ic = addMaterialVertex(mesh, center, c, cu, cv, argb, time, hit, nx, ny, nz,
                facetPhase + faceKind, finish, finishIntensity);
        mesh.triangle(ia, ib, ic);
    }

    private static int addMaterialVertex(MeshBuilder mesh,
                                         Vec3 center,
                                         Vector3f position,
                                         float u,
                                         float v,
                                         int argb,
                                         float time,
                                         float hit,
                                         float nx,
                                         float ny,
                                         float nz,
                                         float facetPhaseAndKind,
                                         Finish finish,
                                         float finishIntensity) {
        mesh.vec3(center.x + position.x, center.y + position.y, center.z + position.z)
                .vec2(u, v)
                .colorArgb(argb)
                .vec4(time, finish.id, hit, finishIntensity)
                .vec4(nx, ny, nz, facetPhaseAndKind);
        return mesh.next();
    }

    static void appendEdgeRibbons(MeshBuilder mesh,
                                  Vec3 targetPos,
                                  Instance crystal,
                                  float orbitYawRad,
                                  float time,
                                  float visualScale,
                                  Vec3 cameraPos,
                                  int argb,
                                  float hit,
                                  Finish finish,
                                  float finishIntensity) {
        appendEdgeRibbons(mesh, targetPos, crystal, orbitYawRad, time, visualScale, cameraPos, argb, hit,
                finish, finishIntensity, DEFAULT_PROJECTION_Y, DEFAULT_VIEWPORT_HEIGHT);
    }

    static void appendEdgeRibbons(MeshBuilder mesh,
                                  Vec3 targetPos,
                                  Instance crystal,
                                  float orbitYawRad,
                                  float time,
                                  float visualScale,
                                  Vec3 cameraPos,
                                  int argb,
                                  float hit,
                                  Finish finish,
                                  float finishIntensity,
                                  float projectionYScale,
                                  int viewportHeight) {
        if (mesh == null || targetPos == null || crystal == null || cameraPos == null || finish == null) return;
        mesh.ensureCapacity(EDGE_VERTICES_PER_CRYSTAL, EDGE_INDICES_PER_CRYSTAL);
        Shape shape = buildShape(crystal, targetPos, orbitYawRad, time, visualScale);
        for (int i = 0; i < SIDES; i++) {
            int next = (i + 1) % SIDES;
            appendEdgeQuad(mesh, shape, shape.top[i], shape.top[next], crystal.phase, argb, time, hit,
                    cameraPos, finish, finishIntensity, projectionYScale, viewportHeight);
            appendEdgeQuad(mesh, shape, shape.bottom[i], shape.bottom[next], crystal.phase, argb, time, hit,
                    cameraPos, finish, finishIntensity, projectionYScale, viewportHeight);
            appendEdgeQuad(mesh, shape, shape.bottom[i], shape.top[i], crystal.phase, argb, time, hit,
                    cameraPos, finish, finishIntensity, projectionYScale, viewportHeight);
            appendEdgeQuad(mesh, shape, shape.topPeak, shape.top[i], crystal.phase, argb, time, hit,
                    cameraPos, finish, finishIntensity, projectionYScale, viewportHeight);
            appendEdgeQuad(mesh, shape, shape.bottomPeak, shape.bottom[i], crystal.phase, argb, time, hit,
                    cameraPos, finish, finishIntensity, projectionYScale, viewportHeight);
        }
    }

    private static void appendEdgeQuad(MeshBuilder mesh,
                                       Shape shape,
                                       Vector3f start,
                                       Vector3f end,
                                       float phase,
                                       int argb,
                                       float time,
                                       float hit,
                                       Vec3 cameraPos,
                                       Finish finish,
                                       float finishIntensity,
                                       float projectionYScale,
                                       int viewportHeight) {
        Vector3f tangent = new Vector3f(end).sub(start);
        Vector3f midpoint = new Vector3f(start).add(end).mul(0.5f);
        Vector3f view = new Vector3f(
                (float) (cameraPos.x - shape.center.x - midpoint.x),
                (float) (cameraPos.y - shape.center.y - midpoint.y),
                (float) (cameraPos.z - shape.center.z - midpoint.z)
        );
        float distance = view.length();
        if (distance < 1.0e-5f || !Float.isFinite(distance)) {
            view.set(0.0f, 0.0f, 1.0f);
            distance = 1.0f;
        } else {
            view.div(distance);
        }
        Vector3f side = new Vector3f(tangent).cross(view);
        if (side.lengthSquared() < 1.0e-12f) {
            side.set(0.0f, 1.0f, 0.0f).cross(view);
            if (side.lengthSquared() < 1.0e-12f) side.set(1.0f, 0.0f, 0.0f).cross(view);
        }
        if (side.lengthSquared() < 1.0e-12f) side.set(0.0f, 1.0f, 0.0f);
        side.normalize();
        float halfWidth = edgeHalfWidth(shape.scale, distance, projectionYScale, viewportHeight);
        Vector3f offset = new Vector3f(side).mul(halfWidth);
        Vector3f radial = midpoint;
        if (radial.lengthSquared() < 1.0e-10f) radial.set(0.0f, 1.0f, 0.0f);
        else radial.normalize();
        Vector3f a0 = new Vector3f(start).sub(offset);
        Vector3f a1 = new Vector3f(start).add(offset);
        Vector3f b1 = new Vector3f(end).add(offset);
        Vector3f b0 = new Vector3f(end).sub(offset);
        int i0 = addMaterialVertex(mesh, shape.center, a0, 0.0f, 0.0f, argb, time, hit,
                radial.x, radial.y, radial.z, phase, finish, finishIntensity);
        int i1 = addMaterialVertex(mesh, shape.center, a1, 0.0f, 1.0f, argb, time, hit,
                radial.x, radial.y, radial.z, phase, finish, finishIntensity);
        int i2 = addMaterialVertex(mesh, shape.center, b1, 1.0f, 1.0f, argb, time, hit,
                radial.x, radial.y, radial.z, phase, finish, finishIntensity);
        int i3 = addMaterialVertex(mesh, shape.center, b0, 1.0f, 0.0f, argb, time, hit,
                radial.x, radial.y, radial.z, phase, finish, finishIntensity);
        mesh.quad(i0, i1, i2, i3);
    }

    static void appendHaloBillboard(MeshBuilder mesh,
                                    Vec3 center,
                                    Vec3 axisWorld,
                                    float axisHalfExtent,
                                    float crossHalfExtent,
                                    Vec3 cameraPos,
                                    int argb) {
        if (mesh == null || center == null || cameraPos == null) return;
        if (!(axisHalfExtent > 0.0f) || !(crossHalfExtent > 0.0f)
                || !Float.isFinite(axisHalfExtent) || !Float.isFinite(crossHalfExtent)) return;
        Vector3f view = new Vector3f(
                (float) (cameraPos.x - center.x),
                (float) (cameraPos.y - center.y),
                (float) (cameraPos.z - center.z)
        );
        if (view.lengthSquared() < 1.0e-10f) view.set(0.0f, 0.0f, 1.0f);
        else view.normalize();
        Vector3f major = axisWorld == null
                ? new Vector3f(0.0f, 1.0f, 0.0f)
                : new Vector3f((float) axisWorld.x, (float) axisWorld.y, (float) axisWorld.z);
        major.fma(-major.dot(view), view);
        if (major.lengthSquared() < 1.0e-8f) {
            major.set(0.0f, 1.0f, 0.0f).fma(-view.y, view);
            if (major.lengthSquared() < 1.0e-8f) major.set(0.0f, 0.0f, 1.0f).fma(-view.z, view);
        }
        major.normalize();
        Vector3f minor = new Vector3f(view).cross(major);
        if (minor.lengthSquared() < 1.0e-8f) {
            minor.set(0.0f, 1.0f, 0.0f).cross(view);
            if (minor.lengthSquared() < 1.0e-8f) minor.set(1.0f, 0.0f, 0.0f);
        }
        minor.normalize();
        Vector3f majorOffset = new Vector3f(major).mul(axisHalfExtent);
        Vector3f minorOffset = new Vector3f(minor).mul(crossHalfExtent);
        double p1x = center.x - minorOffset.x - majorOffset.x;
        double p1y = center.y - minorOffset.y - majorOffset.y;
        double p1z = center.z - minorOffset.z - majorOffset.z;
        double p2x = center.x + minorOffset.x - majorOffset.x;
        double p2y = center.y + minorOffset.y - majorOffset.y;
        double p2z = center.z + minorOffset.z - majorOffset.z;
        double p3x = center.x + minorOffset.x + majorOffset.x;
        double p3y = center.y + minorOffset.y + majorOffset.y;
        double p3z = center.z + minorOffset.z + majorOffset.z;
        double p4x = center.x - minorOffset.x + majorOffset.x;
        double p4y = center.y - minorOffset.y + majorOffset.y;
        double p4z = center.z - minorOffset.z + majorOffset.z;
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
