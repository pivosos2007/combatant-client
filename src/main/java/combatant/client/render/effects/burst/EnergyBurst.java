/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.burst;

import combatant.client.render.effects.shockwave.WorldScanWaves;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.uniform.MeshBuilder;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Publishes immutable snapshots of burst state for render preparation and submission.
 * Mutation is synchronized; all timestamps and durations use the same millisecond clock.
 */
public final class EnergyBurst {
    private static final int MAX_BURSTS = 8;
    private static final int MAX_DISSOLVES = 6;
    private static final int MAX_POINTS = 2400;
    private final ArrayList<Burst> bursts = new ArrayList<>();
    private final ArrayList<Dissolve> dissolves = new ArrayList<>();
    private final Vector3f rightRotation = new Vector3f(), upRotation = new Vector3f();
    private final double[] spriteScratch = new double[12];
    private final double[] sparkScratch = new double[5];
    private volatile Frame frame = new Frame(List.of(), List.of());

    public record Style(float radius, long life, float scale, int density, int primary, int secondary,
                        boolean depth, float distortion, boolean spikes, boolean desaturate, boolean local) {}
    public record DissolveStyle(long hold, long fade, float size, float rise, float chaos,
                                int count, int primary, int secondary, boolean depth) {}
    private record Spark(Vec3 direction, float speed, float size, float phase, float life) {}
    private record Burst(Vec3 origin, long start, Style style, Spark[] sparks) {}
    private record Point(Vec3 anchor, Vec3 drift, float size, float phase, float spin) {}
    private record Dissolve(Vec3 origin, long start, DissolveStyle style, Point[] points) {}
    private record Frame(List<Burst> bursts, List<Dissolve> dissolves) {}

    public synchronized void clear() { bursts.clear(); dissolves.clear(); publish(); }
    public synchronized void tick(long now) {
        bursts.removeIf(b -> now < b.start || now - b.start >= b.style.life);
        dissolves.removeIf(d -> now < d.start || now - d.start >= d.style.hold + d.style.fade);
        publish();
    }
    private void publish() { frame = new Frame(List.copyOf(bursts), List.copyOf(dissolves)); }

    public synchronized void spawn(Vec3 origin, long now, long seed, Style style) {
        if (bursts.size() >= MAX_BURSTS) bursts.removeFirst();
        SplittableRandom random = new SplittableRandom(seed);
        Spark[] sparks = new Spark[Math.clamp(style.density, 0, 128)];
        for (int i = 0; i < sparks.length; i++) {
            double y = random.nextDouble(-0.65, 1.0), angle = random.nextDouble(Math.TAU);
            double horizontal = Math.sqrt(1 - y * y);
            Vec3 direction = new Vec3(Math.cos(angle) * horizontal, y, Math.sin(angle) * horizontal);
            sparks[i] = new Spark(direction, (float) random.nextDouble(0.7, 2.1),
                    (float) random.nextDouble(0.045, 0.13), (float) angle, (float) random.nextDouble(0.5, 1));
        }
        bursts.add(new Burst(origin, now, style, sparks));
        publish();
    }

    public synchronized void dissolve(Vec3 origin, List<Vec3> anchors, long now, long seed, DissolveStyle style) {
        if (anchors.isEmpty()) return;
        while (dissolves.size() >= MAX_DISSOLVES || (!dissolves.isEmpty() && pointCount() + anchors.size() > MAX_POINTS)) {
            dissolves.removeFirst();
        }
        SplittableRandom random = new SplittableRandom(seed);
        Point[] points = new Point[Math.min(anchors.size(), MAX_POINTS)];
        Vec3 center = Vec3.ZERO;
        for (Vec3 anchor : anchors) center = center.add(anchor);
        center = center.scale(1.0 / anchors.size());
        for (int i = 0; i < points.length; i++) {
            Vec3 p = anchors.get(i);
            Vec3 direction = p.subtract(center).normalize();
            Vec3 drift = direction.scale(random.nextDouble(0.32, 0.90) * style.chaos)
                    .add(random.nextDouble(-0.17, 0.17) * style.chaos,
                            random.nextDouble(0, 0.38) * style.chaos, random.nextDouble(-0.17, 0.17) * style.chaos);
            points[i] = new Point(p, drift, (float) random.nextDouble(0.72, 1.37),
                    (float) random.nextDouble(Math.TAU), (float) random.nextDouble(-3.7, 3.7));
        }
        dissolves.add(new Dissolve(origin, now, style, points));
        publish();
    }
    private int pointCount() { int count = 0; for (Dissolve d : dissolves) count += d.points.length; return count; }

    public void prepare(long now) {
        List<WorldScanWaves.Wave> waves = new ArrayList<>();
        for (Burst b : frame.bursts) {
            float t = progress(now, b.start, b.style.life);
            if (t <= 0 || t >= 1) continue;
            Style s = b.style;
            float radius = s.local ? Math.max(0.04f, s.radius * (1 - (float)Math.pow(1 - t, 3)))
                    : 1 + (s.radius - 1) * expo(t);
            float envelope = smooth(t / 0.045f) * (1 - smooth((t - 0.32f) / 0.68f));
            float camera = (float) Math.sin(Math.PI * clamp(t / 0.20f));
            waves.add(new WorldScanWaves.Wave(b.origin, radius, Math.max(0.25f, radius * (s.local ? 0.38f : 0.66f)),
                    t, envelope, s.primary, s.secondary, s.distortion, s.spikes ? camera : 0,
                    s.desaturate ? camera : 0, s.local));
        }
        WorldScanWaves.submit(this, waves);
    }

    public void render(Renderer3D renderer, Renderer3D depthRenderer, long now) {
        if (RenderState.cameraPos == null || RenderState.cameraRotation == null) return;
        Frame current = frame;
        if (current.bursts.isEmpty() && current.dissolves.isEmpty()) return;
        rightRotation.set(1f, 0f, 0f).rotate(RenderState.cameraRotation);
        upRotation.set(0f, 1f, 0f).rotate(RenderState.cameraRotation);
        double rx = rightRotation.x, ry = rightRotation.y, rz = rightRotation.z;
        double ux = upRotation.x, uy = upRotation.y, uz = upRotation.z;
        for (boolean depth : new boolean[]{true, false}) {
            Renderer3D target = depth ? depthRenderer : renderer;
            if (target == null) continue;
            MeshBuilder mesh = null;
            for (Burst b : current.bursts) {
                if (b.style.depth != depth || !visible(b.origin, 5 * b.style.scale)) continue;
                float t = progress(now, b.start, Math.min(b.style.life, 1000));
                if (t <= 0 || t >= 1) continue;
                if (mesh == null) mesh = mesh(target, depth);
                if (mesh == null) break;
                if (b.style.local) {
                    float flash = smooth(t / 0.035f) * (1 - smooth(t / 0.22f));
                    if (flash > 0.002f) {
                        float core = b.style.scale * (0.18f + 0.58f * smooth(t / 0.22f));
                        int halo = AnimatedRenderColors.scaleAlpha(b.style.primary, flash * 0.55f);
                        int whiteCore = AnimatedRenderColors.scaleAlpha(AnimatedRenderColors.mixArgb(b.style.primary, 0xFFFFFFFF, 0.72f), flash);
                        sprite(mesh, b.origin.x, b.origin.y, b.origin.z, rx, ry, rz, ux, uy, uz,
                                core * 1.65f, core * 1.65f, 0f, halo);
                        sprite(mesh, b.origin.x, b.origin.y, b.origin.z, rx, ry, rz, ux, uy, uz,
                                core * 0.68f, core * 0.68f, 0f, whiteCore);
                    }
                }
                for (Spark spark : b.sparks) {
                    float p = clamp(t / spark.life);
                    if (p >= 1) continue;
                    float expansion = 1 - (1-p)*(1-p);
                    double dx = spark.direction.x, dy = spark.direction.y, dz = spark.direction.z;
                    double travel = expansion * spark.speed * b.style.scale;
                    double px = b.origin.x + dx * travel;
                    double py = b.origin.y + dy * travel + (0.55 * p - 0.85 * p * p) * b.style.scale;
                    double pz = b.origin.z + dz * travel;
                    float alpha = smooth(p / 0.08f) * (1 - smooth((p - 0.30f) / 0.70f));
                    int color = AnimatedRenderColors.scaleAlpha(AnimatedRenderColors.mixArgb(b.style.primary, b.style.secondary,
                            0.5f + 0.5f * (float)Math.sin(spark.phase)), alpha);
                    float size = spark.size * b.style.scale * (1 - 0.45f*p);
                    if (b.style.local) {
                        double length = sparkScreenDirection(dx, dy, dz, rx, ry, rz, ux, uy, uz, sparkScratch);
                        if (length > 0.01) {
                            float rotation = (float) Math.atan2(sparkScratch[4], sparkScratch[3]);
                            float streak = size * (2.3f - 1.3f*p);
                            double offset = streak * 0.25 / length;
                            sprite(mesh, px - sparkScratch[0] * offset, py - sparkScratch[1] * offset,
                                    pz - sparkScratch[2] * offset, rx, ry, rz, ux, uy, uz,
                                    streak, size * 0.65f, rotation, AnimatedRenderColors.scaleAlpha(color, 0.6f));
                        }
                    }
                    sprite(mesh, px, py, pz, rx, ry, rz, ux, uy, uz, size, size, spark.phase + p, color);
                }
            }
            for (Dissolve d : current.dissolves) {
                if (d.style.depth != depth || !visible(d.origin, 10)) continue;
                long age = now - d.start;
                if (age < 0 || age >= d.style.hold + d.style.fade) continue;
                if (mesh == null) mesh = mesh(target, depth);
                if (mesh == null) break;
                float t = clamp((age - d.style.hold) / (float) d.style.fade);
                float lift = 1 - (1-t)*(1-t)*(1-t);
                float alpha = clamp(age / 80f) * (1 - smooth(t));
                for (Point p : d.points) {
                    double px = p.anchor.x + p.drift.x * lift
                            + Math.sin(age * 0.012 + p.phase) * 0.075 * d.style.chaos * t;
                    double py = p.anchor.y + p.drift.y * lift
                            + d.style.rise * lift * (0.75 + p.size * 0.35);
                    double pz = p.anchor.z + p.drift.z * lift
                            + Math.cos(age * 0.009 + p.phase * 1.37) * 0.055 * d.style.chaos * t;
                    float size = d.style.size * p.size * (1 + 0.08f * (float)Math.sin(age*0.018 + p.phase)) * (1 - 0.45f*smooth(t));
                    int color = AnimatedRenderColors.scaleAlpha(AnimatedRenderColors.mixArgb(d.style.primary, d.style.secondary,
                            0.5f + 0.5f * (float)Math.sin(p.phase)), alpha);
                    sprite(mesh, px, py, pz, rx, ry, rz, ux, uy, uz, size, size,
                            p.phase + age * 0.001f * p.spin, color);
                }
            }
        }
    }

    private static MeshBuilder mesh(Renderer3D target, boolean depth) {
        return target.batch(depth ? WorldRenderPipelines.WORLD_GLOW_SPRITE_DEPTH : WorldRenderPipelines.WORLD_GLOW_SPRITE,
                depth ? Renderer3D.DepthMode.MAIN : Renderer3D.DepthMode.NONE);
    }
    private static boolean visible(Vec3 p, double radius) {
        return p.distanceToSqr(RenderState.cameraPos) < 192 * 192 && Renderer3D.Culling.isInFrustum(
                p.x - radius, p.y - radius, p.z - radius,
                p.x + radius, p.y + radius, p.z + radius);
    }

    static double sparkScreenDirection(double dx, double dy, double dz,
                                       double rx, double ry, double rz,
                                       double ux, double uy, double uz,
                                       double[] out) {
        double dotRight = dx * rx + dy * ry + dz * rz;
        double dotUp = dx * ux + dy * uy + dz * uz;
        out[0] = rx * dotRight + ux * dotUp;
        out[1] = ry * dotRight + uy * dotUp;
        out[2] = rz * dotRight + uz * dotUp;
        out[3] = dotRight;
        out[4] = dotUp;
        return Math.sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]);
    }

    static void spriteCorners(double px, double py, double pz,
                              double rx, double ry, double rz,
                              double ux, double uy, double uz,
                              float width, float height, float angle, double[] out) {
        double c = Math.cos(angle), s = Math.sin(angle);
        double halfWidth = width * 0.5, halfHeight = height * 0.5;
        double xx = (rx * c + ux * s) * halfWidth;
        double xy = (ry * c + uy * s) * halfWidth;
        double xz = (rz * c + uz * s) * halfWidth;
        double yx = (ux * c - rx * s) * halfHeight;
        double yy = (uy * c - ry * s) * halfHeight;
        double yz = (uz * c - rz * s) * halfHeight;
        out[0] = px - xx - yx;
        out[1] = py - xy - yy;
        out[2] = pz - xz - yz;
        out[3] = px + xx - yx;
        out[4] = py + xy - yy;
        out[5] = pz + xz - yz;
        out[6] = px + xx + yx;
        out[7] = py + xy + yy;
        out[8] = pz + xz + yz;
        out[9] = px - xx + yx;
        out[10] = py - xy + yy;
        out[11] = pz - xz + yz;
    }

    private void sprite(MeshBuilder mesh, double px, double py, double pz,
                        double rx, double ry, double rz,
                        double ux, double uy, double uz,
                        float width, float height, float angle, int color) {
        spriteCorners(px, py, pz, rx, ry, rz, ux, uy, uz, width, height, angle, spriteScratch);
        mesh.ensureQuadCapacity();
        int a = vertex(mesh, spriteScratch, 0, 0, 1, color);
        int b = vertex(mesh, spriteScratch, 3, 1, 1, color);
        int d = vertex(mesh, spriteScratch, 6, 1, 0, color);
        int e = vertex(mesh, spriteScratch, 9, 0, 0, color);
        mesh.quad(a,b,d,e);
    }
    private static int vertex(MeshBuilder mesh, double[] corners, int offset, float u, float v, int color) {
        return mesh.vec3(corners[offset], corners[offset + 1], corners[offset + 2]).vec2(u,v).colorArgb(color).next();
    }
    public static float clamp(float t) { return Math.max(0, Math.min(1, t)); }
    public static float smooth(float t) { t = clamp(t); return t*t*(3-2*t); }
    public static float progress(long now,long start,long life) { return clamp((now-start)/(float)Math.max(1,life)); }
    static float expo(float t) { t = clamp(t); if(t == 0 || t == 1) return t; return t < 0.5f ? (float)Math.pow(2,20*t-10)/2 : (2-(float)Math.pow(2,10-20*t))/2; }
}
