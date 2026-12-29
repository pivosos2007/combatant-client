/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.trail;

import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.helpers.PlayerPoseCapture;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class EnergyTrail {
    public static final int SAMPLE_COUNT = 20;
    private static final int MAX_POINTS = 1000;
    private static final double MAX_GAP = 0.25;
    private static final double TELEPORT_SQ = 3.25 * 3.25;
    private static final float WIDTH = 0.15625f;

    public record Options(float lifetime, float scale, float shrink, float spread, float rise, float fxSpeed) {}

    private record Point(PlayerPoseCapture.PartId part, float x, float y, float z,
                         float nx, float ny, float nz, float life, float width, float brightness) {}

    private static final class Sample {
        final float[] data;
        double originX, originY, originZ;
        double time;
        float power;

        Sample(int points) { data = new float[points * 6]; }

        void setOrigin(Vec3 origin) {
            originX = origin.x;
            originY = origin.y;
            originZ = origin.z;
        }

        double originDistanceSquared(Vec3 other) {
            double dx = originX - other.x;
            double dy = originY - other.y;
            double dz = originZ - other.z;
            return dx * dx + dy * dy + dz * dz;
        }
    }

    private List<Point> points = List.of();
    private float[] bounds = new float[0];
    private Sample[] history = new Sample[0];
    private Sample live, previous;
    private int head = -1, count;
    private double nextPush, lastTime = Double.NaN;
    private long lastCapture;
    private float power;
    private final Vector3f position = new Vector3f(), normal = new Vector3f();
    private final float[] px = new float[SAMPLE_COUNT + 1], py = px.clone(), pz = px.clone();
    private final float[] sx = px.clone(), sy = px.clone(), sz = px.clone(), width = px.clone();
    private final int[] colors = new int[SAMPLE_COUNT + 1];

    public void clear() {
        head = -1;
        count = 0;
        power = 0;
        lastTime = Double.NaN;
        lastCapture = 0;
        nextPush = 0;
    }

    private boolean layoutMatches(PlayerPoseCapture.Pose pose) {
        if (bounds.length != pose.parts().length * 6) return false;
        int i = 0;
        for (var part : pose.parts()) {
            if (part == null || bounds[i++] != part.minX() || bounds[i++] != part.minY()
                    || bounds[i++] != part.minZ() || bounds[i++] != part.maxX()
                    || bounds[i++] != part.maxY() || bounds[i++] != part.maxZ()) return false;
        }
        return true;
    }

    private void buildLayout(PlayerPoseCapture.Pose pose) {
        clear();
        ArrayList<Point> grid = new ArrayList<>();
        bounds = new float[pose.parts().length * 6];
        int i = 0;
        for (var part : pose.parts()) {
            if (part == null) { i += 6; continue; }
            float[] min = {part.minX(), part.minY(), part.minZ()};
            float[] max = {part.maxX(), part.maxY(), part.maxZ()};
            System.arraycopy(min, 0, bounds, i, 3);
            System.arraycopy(max, 0, bounds, i + 3, 3);
            i += 6;
            if (!(max[0] > min[0] && max[1] > min[1] && max[2] > min[2])) continue;
            for (int axis = 0; axis < 3; axis++) {
                int u = (axis + 1) % 3, v = (axis + 2) % 3;
                int nu = Math.max(1, Math.min(24, Math.round((max[u] - min[u]) * 12.8f)));
                int nv = Math.max(1, Math.min(24, Math.round((max[v] - min[v]) * 12.8f)));
                for (int side = 0; side < 2; side++) {
                    float[] p = new float[3], n = new float[3];
                    n[axis] = side == 0 ? -1 : 1;
                    p[axis] = side == 0 ? min[axis] : max[axis];
                    for (int a = 0; a < nu; a++) for (int b = 0; b < nv; b++) {
                        p[u] = min[u] + (max[u] - min[u]) * (a + 0.5f) / nu;
                        p[v] = min[v] + (max[v] - min[v]) * (b + 0.5f) / nv;
                        int key = grid.size();
                        grid.add(new Point(part.id(), p[0], p[1], p[2], n[0], n[1], n[2],
                                0.55f + 0.45f * EnergyTrailMath.hash(key, 1),
                                0.55f + 0.9f * EnergyTrailMath.hash(key, 2),
                                0.6f + 0.4f * EnergyTrailMath.hash(key, 3)));
                    }
                }
            }
        }
        if (grid.size() <= MAX_POINTS) points = grid;
        else {
            ArrayList<Point> reduced = new ArrayList<>(MAX_POINTS);
            for (int p = 0; p < MAX_POINTS; p++) reduced.add(grid.get(p * grid.size() / MAX_POINTS));
            points = reduced;
        }
        history = new Sample[SAMPLE_COUNT];
        Arrays.setAll(history, unused -> new Sample(points.size()));
        live = new Sample(points.size());
        previous = new Sample(points.size());
    }

    public void update(PlayerPoseCapture.Pose pose, double now, float speed, Options options) {
        if (pose == null || pose.captureNanos() == lastCapture || !Double.isFinite(now)) return;
        if (!layoutMatches(pose)) buildLayout(pose);
        if (points.isEmpty()) return;
        double dt = now - lastTime;
        if (!Double.isFinite(lastTime) || dt < 0 || dt > MAX_GAP
                || live.originDistanceSquared(pose.origin()) > TELEPORT_SQ) {
            clear();
            dt = 0;
        }
        lastCapture = pose.captureNanos();
        power = EnergyTrailMath.power(power, speed, dt);
        Sample swap = previous;
        previous = live;
        live = swap;
        live.time = now;
        live.setOrigin(pose.origin());
        live.power = power;
        for (int p = 0; p < points.size(); p++) {
            Point point = points.get(p);
            var frame = pose.part(point.part()).frame();
            frame.transformPosition(point.x(), point.y(), point.z(), position);
            frame.transformDirection(point.nx(), point.ny(), point.nz(), normal);
            if (normal.lengthSquared() > 1e-8f) normal.normalize();
            position.fma(0.02f, normal);
            int offset = p * 6;
            live.data[offset] = position.x;
            live.data[offset + 1] = position.y;
            live.data[offset + 2] = position.z;
            live.data[offset + 3] = normal.x;
            live.data[offset + 4] = normal.y;
            live.data[offset + 5] = normal.z;
        }
        double interval = Math.max(0.008, options.lifetime() / SAMPLE_COUNT);
        if (!Double.isFinite(lastTime)) nextPush = now;
        if (power > 0.01f) {
            if (nextPush < now - MAX_GAP) nextPush = now;
            for (int emitted = 0; nextPush <= now + 1e-7 && emitted < SAMPLE_COUNT; emitted++, nextPush += interval) {
                float blend = dt > 1e-7 ? EnergyTrailMath.clamp((float) ((nextPush - lastTime) / dt)) : 1;
                push(nextPush, blend);
            }
        } else nextPush = now + interval;
        lastTime = now;
    }

    private void push(double time, float blend) {
        head = (head + 1) % SAMPLE_COUNT;
        count = Math.min(count + 1, SAMPLE_COUNT);
        Sample out = history[head];
        out.originX = previous.originX + (live.originX - previous.originX) * blend;
        out.originY = previous.originY + (live.originY - previous.originY) * blend;
        out.originZ = previous.originZ + (live.originZ - previous.originZ) * blend;
        out.time = time;
        out.power = previous.power + (live.power - previous.power) * blend;
        for (int i = 0; i < out.data.length; i += 6) {
            for (int k = 0; k < 3; k++) out.data[i + k] = previous.data[i + k] + (live.data[i + k] - previous.data[i + k]) * blend;
            double x = (out.originX + out.data[i]) * 0.85;
            double y = (out.originY + out.data[i + 1]) * 0.85;
            double z = (out.originZ + out.data[i + 2]) * 0.85;
            position.set((float) (Math.sin(y * 1.7 + z * 0.9) + 0.5 * Math.cos(z * 2.3 - x * 1.1)),
                    (float) (Math.sin(z * 1.3 + x * 1.9) + 0.5 * Math.cos(x * 2.1 - y * 0.7)),
                    (float) (Math.sin(x * 1.1 + y * 2.1) + 0.5 * Math.cos(y * 1.9 - z * 1.3)));
            if (position.lengthSquared() > 1e-8f) position.normalize();
            normal.set(live.data[i + 3], live.data[i + 4], live.data[i + 5]);
            position.mul(0.9f).fma(0.65f, normal);
            if (position.lengthSquared() > 1e-8f) position.normalize();
            out.data[i + 3] = position.x;
            out.data[i + 4] = position.y;
            out.data[i + 5] = position.z;
        }
    }

    private Sample sample(int index) { return history[(head - index + SAMPLE_COUNT) % SAMPLE_COUNT]; }

    public boolean hasHistory(double now, float lifetime) {
        while (count > 0 && now - sample(count - 1).time >= lifetime) count--;
        return count > 0;
    }

    public AABB bounds(float padding) {
        Sample first = sample(0);
        double x0 = first.originX, y0 = first.originY, z0 = first.originZ, x1 = x0, y1 = y0, z1 = z0;
        for (int i = 1; i < count; i++) {
            Sample p = sample(i);
            x0 = Math.min(x0, p.originX); y0 = Math.min(y0, p.originY); z0 = Math.min(z0, p.originZ);
            x1 = Math.max(x1, p.originX); y1 = Math.max(y1, p.originY); z1 = Math.max(z1, p.originZ);
        }
        return new AABB(x0, y0, z0, x1, y1 + 2.5, z1).inflate(padding);
    }

    public int render(MeshBuilder mesh, Vec3 camera, double now, Options options, int headColor, int tailColor, int budget) {
        if (budget < 16 || !hasHistory(now, options.lifetime())) return 0;
        float interval = Math.max(0.008f, options.lifetime() / SAMPLE_COUNT);
        boolean fresh = now - lastTime <= 0.08 && power > 0.01f;
        int used = 0;
        // Uniformly subsample the entire surface rather than cutting off the last body parts.
        int maxStrands = Math.max(1, budget / (16 * SAMPLE_COUNT));
        int strands = Math.min(points.size(), maxStrands);
        for (int strand = 0; strand < strands && used + 16 <= budget; strand++) {
            int p = strand * points.size() / strands;
            Point point = points.get(p);
            int offset = p * 6;
            int n = 0;
            float baseWidth = WIDTH * options.scale() * point.width();
            if (fresh) {
                setPosition(n, live, offset, camera, 0, 0);
                colors[n] = headColor & 0xffffff;
                width[n++] = baseWidth;
            }
            for (int i = 0; i < count; i++) {
                Sample s = sample(i);
                float seconds = (float) (now - s.time);
                float age = seconds / (options.lifetime() * point.life());
                if (age >= 1) break;
                if (age < 0) continue;
                float movementAge = EnergyTrailMath.clamp(age * options.fxSpeed());
                setPosition(n, s, offset, camera, options.spread() * EnergyTrailMath.drift(movementAge), options.rise() * movementAge);
                if (n > 0) {
                    float dx = px[n] - px[n - 1], dy = py[n] - py[n - 1], dz = pz[n] - pz[n - 1];
                    if (dx * dx + dy * dy + dz * dz < 1e-8f) continue;
                }
                int color = AnimatedRenderColors.mixArgb(headColor, tailColor, age / 0.4f);
                colors[n] = AnimatedRenderColors.scaleAlpha(color, EnergyTrailMath.opacity(age, seconds, interval, s.power, point.brightness()));
                width[n++] = baseWidth * EnergyTrailMath.width(age, options.shrink());
            }
            if (n < 2) continue;
            // An absent live anchor must not leave a hard cap at the youngest sample.
            if (!fresh) colors[0] &= 0xffffff;
            colors[n - 1] &= 0xffffff;
            for (int i = 0; i < n; i++) side(i, n);
            for (int i = 0; i + 1 < n && used + 16 <= budget; i++) {
                if ((colors[i] | colors[i + 1]) >>> 24 == 0) continue;
                span(mesh, camera, i, 1.25f, 0.45f);
                span(mesh, camera, i, 0.5f, 1f);
                used += 16;
            }
        }
        return used;
    }

    private void setPosition(int i, Sample sample, int offset, Vec3 camera, float drift, float rise) {
        px[i] = (float) (sample.originX - camera.x) + sample.data[offset] + sample.data[offset + 3] * drift;
        py[i] = (float) (sample.originY - camera.y) + sample.data[offset + 1] + sample.data[offset + 4] * drift + rise;
        pz[i] = (float) (sample.originZ - camera.z) + sample.data[offset + 2] + sample.data[offset + 5] * drift;
    }

    private void side(int i, int count) {
        int a = Math.max(0, i - 1), b = Math.min(count - 1, i + 1);
        normal.set(px[b] - px[a], py[b] - py[a], pz[b] - pz[a]);
        float tx = normal.x, ty = normal.y;
        position.set(px[i], py[i], pz[i]);
        normal.cross(position);
        if (normal.lengthSquared() < 1e-10f) normal.set(ty, -tx, 0);
        if (normal.lengthSquared() < 1e-10f) normal.set(1, 0, 0);
        else normal.normalize();
        if (i > 0 && normal.x * sx[i - 1] + normal.y * sy[i - 1] + normal.z * sz[i - 1] < 0) normal.negate();
        sx[i] = normal.x; sy[i] = normal.y; sz[i] = normal.z;
    }

    private void span(MeshBuilder mesh, Vec3 camera, int a, float halfWidth, float alpha) {
        int b = a + 1;
        int ca = AnimatedRenderColors.scaleAlpha(colors[a], alpha), cb = AnimatedRenderColors.scaleAlpha(colors[b], alpha);
        mesh.ensureCapacity(6, 12);
        int l0 = vertex(mesh, camera, a, -halfWidth, ca & 0xffffff);
        int c0 = vertex(mesh, camera, a, 0, ca);
        int c1 = vertex(mesh, camera, b, 0, cb);
        int l1 = vertex(mesh, camera, b, -halfWidth, cb & 0xffffff);
        mesh.quad(l0, c0, c1, l1);
        int r0 = vertex(mesh, camera, a, halfWidth, ca & 0xffffff);
        int r1 = vertex(mesh, camera, b, halfWidth, cb & 0xffffff);
        mesh.quad(c0, r0, r1, c1);
    }

    private int vertex(MeshBuilder mesh, Vec3 camera, int i, float factor, int color) {
        float w = width[i] * factor;
        return mesh.vec3(camera.x + px[i] + sx[i] * w, camera.y + py[i] + sy[i] * w,
                camera.z + pz[i] + sz[i] * w).colorArgb(color).next();
    }
}
