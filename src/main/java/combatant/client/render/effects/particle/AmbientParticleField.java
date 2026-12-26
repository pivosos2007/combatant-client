/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.particle;

import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.TextureStorage;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.uniform.MeshBuilder;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;

/**
 * Ambient particle state advanced by client ticks and interpolated during render submission.
 * Positions are in world coordinates. Sprite velocity is measured in blocks per tick;
 * dash velocity is measured in blocks per second.
 */
public final class AmbientParticleField {
    private static final int ATLAS_COLUMNS = 4;
    private static final int ATLAS_ROWS = 3;
    private static final int ATLAS_CELL = 128;
    private static final SpriteUv[] SPRITE_UVS = createSpriteUvs();
    private static final int DASH_STATIONS = 7;
    private static final double TICK_SECONDS = 0.05;
    private final ArrayList<Sprite> sprites = new ArrayList<>();
    private final ArrayList<Dash> dashes = new ArrayList<>();
    private final Map<Long, List<AABB>> collisionShapes = new HashMap<>();
    private static final List<AABB> UNLOADED = List.of(new AABB(0, 0, 0, 1, 1, 1));
    private final int[] stripIndices = new int[DASH_STATIONS * 4];
    private final Vector3f cameraRight = new Vector3f();
    private final Vector3f cameraUp = new Vector3f();
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();
    private Vec3 lastPosition;
    private Vec3 flow = new Vec3(0, 0, 1);
    private double speed;
    private float intensity;
    private double emissionCredit;

    public enum Shape {
        MIXED, POINT, STAR, LIGHTNING, CROSS, CROWN, HEART, LINE, RHOMBUS, DOLLAR, SNOWFLAKE, TRIANGLE
    }

    public enum Collision {
        BOUNCE(1), STRONG_BOUNCE(1.5), VERY_STRONG_BOUNCE(2), WEAK_BOUNCE(0.75),
        VERY_WEAK_BOUNCE(0.5), IGNORE(0), STICK(0), DISAPPEAR(0), SLIDE(0), SLOW_SLIDE(0);

        private final double restitution;
        Collision(double restitution) { this.restitution = restitution; }
    }

    public record SpriteSettings(Shape shape, int limit, int attempts, double radius, double height,
                                 int fadeMs, double motion, double gravity, double lateral,
                                 double longitudinal, Collision collision) {}

    public record DashSettings(int count, double radius, double length, double width, double speed,
                               double spread, boolean motionOnly) {}

    public void clear() {
        sprites.clear();
        dashes.clear();
        collisionShapes.clear();
        lastPosition = null;
        flow = new Vec3(0, 0, 1);
        speed = 0;
        intensity = 0;
        emissionCredit = 0;
    }

    private void trackPosition(Vec3 position) {
        if (lastPosition != null && position.distanceToSqr(lastPosition) > 256) {
            clear();
            lastPosition = position;
        }
    }

    public void tickSprites(ClientLevel level, Vec3 center, Vec3 look, SpriteSettings settings) {
        trackPosition(center);
        collisionShapes.clear();
        lastPosition = center;
        long now = System.nanoTime();
        Vec3 forward = new Vec3(look.x, 0, look.z).normalize();
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        Vec3 acceleration = forward.scale(settings.longitudinal * 0.0007 * settings.motion)
                .add(side.scale(settings.lateral * 0.0007 * settings.motion))
                .add(0, settings.gravity * 0.000625 * settings.motion - 0.0006, 0);
        double maxDistance = settings.radius * 1.8 + settings.height + 8;
        sprites.removeIf(sprite -> sprite.dead || now - sprite.born >= sprite.fadeNanos * 2
                || sprite.pos.distanceToSqr(center) > maxDistance * maxDistance);
        while (sprites.size() > settings.limit) sprites.removeLast();
        Predicate<Vec3> blocked = p -> occupied(level, p);
        for (Sprite sprite : sprites) sprite.step(blocked, acceleration, settings.collision);
        sprites.removeIf(sprite -> sprite.dead);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < settings.attempts && sprites.size() < settings.limit; i++) {
            Vec3 p = center.add(random.nextDouble(-settings.radius, settings.radius),
                    random.nextDouble(0.5, Math.max(0.55, settings.height)),
                    random.nextDouble(-settings.radius, settings.radius));
            if (look.dot(p.subtract(center).normalize()) <= 0.1 || occupied(level, p)) continue;
            int texture = settings.shape == Shape.MIXED ? random.nextInt(Shape.values().length - 1)
                    : settings.shape.ordinal() - 1;
            Vec3 velocity = new Vec3(random.nextDouble(-0.04, 0.04), random.nextDouble(0, 0.05),
                    random.nextDouble(-0.04, 0.04)).scale(settings.motion);
            sprites.add(new Sprite(p, velocity, now, settings.fadeMs * 1_000_000L,
                    texture, random.nextFloat() * (float) Math.PI, random.nextInt(360)));
        }
    }

    public void tickDashes(ClientLevel level, Vec3 position, Vec3 center, Vec3 look, DashSettings settings) {
        trackPosition(position);
        collisionShapes.clear();
        Vec3 delta = lastPosition == null ? Vec3.ZERO : position.subtract(lastPosition);
        lastPosition = position;
        double measuredSpeed = delta.length() / TICK_SECONDS;
        speed += (measuredSpeed - speed) * (1 - Math.exp(-7 * TICK_SECONDS));
        Vec3 horizontal = new Vec3(look.x, 0, look.z).normalize();
        if (horizontal.lengthSqr() < 1e-8) horizontal = flow;
        Vec3 heading = measuredSpeed > 0.35 ? new Vec3(delta.x, delta.y * 0.35, delta.z).normalize() : horizontal;
        double headingBlend = 1 - Math.exp(-9 * TICK_SECONDS);
        Vec3 blended = flow.scale(1 - headingBlend).add(heading.scale(headingBlend));
        flow = blended.lengthSqr() < 1e-8 ? heading : blended.normalize();
        float wanted = (float) Math.max(settings.motionOnly ? 0 : 0.3, Math.clamp((speed - 1.1) / 4.5, 0, 1));
        intensity += (wanted - intensity) * (float) (1 - Math.exp(-5 * TICK_SECONDS));
        double limit = settings.radius * 1.45 + 4;
        for (Dash dash : dashes) dash.step();
        dashes.removeIf(dash -> dash.age >= dash.life || dash.pos.distanceToSqr(center) > limit * limit);
        while (dashes.size() > settings.count) dashes.removeLast();
        int missing = Math.max(0, Math.round(settings.count * intensity) - dashes.size());
        if (missing == 0) { emissionCredit = 0; return; }
        emissionCredit += missing * 5.5 * TICK_SECONDS;
        int attempts = Math.min(missing, Math.min(24, (int) emissionCredit));
        emissionCredit -= (int) emissionCredit;
        Vec3 side = new Vec3(flow.z, 0, -flow.x).normalize();
        if (side.lengthSqr() < 1e-8) side = new Vec3(1, 0, 0);
        Vec3 vertical = flow.cross(side).normalize();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0, emitted = 0; i < attempts * 3 && emitted < attempts; i++) {
            double angle = random.nextDouble(0, Math.PI * 2);
            double lateral = settings.radius * random.nextDouble(0.22, 1);
            double ahead = settings.radius * random.nextDouble(0.55, 1.7) + 1.6;
            Vec3 p = center.add(flow.scale(ahead)).add(side.scale(Math.cos(angle) * lateral))
                    .add(vertical.scale(Math.sin(angle) * lateral));
            if (occupied(level, p)) continue;
            double tilt = Math.tan(Math.toRadians(settings.spread));
            Vec3 direction = flow.scale(-1).add(side.scale((random.nextDouble() * 2 - 1) * tilt))
                    .add(vertical.scale((random.nextDouble() * 2 - 1) * tilt * 0.75)).normalize();
            double travelSpeed = (7 + speed * 2.4) * settings.speed;
            double length = 1.7 * settings.length * random.nextDouble(0.5, 1.6) * (0.65 + intensity * 0.55);
            double life = Math.clamp((ahead + settings.radius * 1.45 + length) / Math.max(1, travelSpeed), 0.35, 3);
            dashes.add(new Dash(p, direction, travelSpeed * random.nextDouble(0.82, 1.24), length,
                    0.022 * settings.width * random.nextDouble(0.55, 1.5), random.nextFloat(0.55f, 1),
                    random.nextFloat(0.16f, 0.36f), life, random.nextInt(360)));
            emitted++;
        }
    }

    public void renderSprites(Renderer3D renderer, boolean depth, float partial, float size,
                              boolean scaleWithAlpha, boolean gradient, float gradientAngle,
                              IntUnaryOperator colors, IntUnaryOperator secondaryColors) {
        if (sprites.isEmpty()) return;
        MeshBuilder mesh = renderer.batchTextured(depth ? WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE_LIQUID_IGNORE
                        : WorldRenderPipelines.WORLD_TEXTURED_ADDITIVE, TextureStorage.AMBIENT_PARTICLE_ATLAS,
                depth ? Renderer3D.DepthMode.PRE_DEPTH : Renderer3D.DepthMode.NONE);
        if (mesh == null) return;
        mesh.ensureCapacity(sprites.size() * 4, sprites.size() * 6);
        cameraRight.set(1, 0, 0).rotate(RenderState.cameraRotation);
        cameraUp.set(0, 1, 0).rotate(RenderState.cameraRotation);
        AmbientParticleMath.SpriteGradient weights = gradient ? AmbientParticleMath.spriteGradient(gradientAngle) : null;
        long now = System.nanoTime();
        for (Sprite sprite : sprites) {
            float alpha = AmbientParticleMath.spriteAlpha((now - sprite.born) / (double) sprite.fadeNanos);
            if (alpha <= 0.004f) continue;
            float half = size * 0.006f * (scaleWithAlpha ? alpha : 1);
            Vec3 p = sprite.previous.lerp(sprite.pos, partial);
            if (!visible(p, half * 1.42)) continue;
            int color = colors.applyAsInt(sprite.phase);
            int end = gradient ? secondaryColors.applyAsInt(sprite.phase) : color;
            drawSprite(mesh, sprite, p, half, alpha, color, end, weights);
        }
    }

    private void drawSprite(MeshBuilder mesh, Sprite sprite, Vec3 p, float half, float alpha,
                            int color, int end, AmbientParticleMath.SpriteGradient weights) {
        AmbientParticleMath.spriteBasis(cameraRight, cameraUp, sprite.cosine, sprite.sine, half, right, up);
        SpriteUv uv = sprite.uv;
        int bottomLeft = withAlpha(color, alpha);
        int bottomRight = bottomLeft;
        int topRight = bottomLeft;
        int topLeft = bottomLeft;
        if (weights != null && color != end) {
            bottomLeft = withAlpha(AnimatedRenderColors.mixArgb(color, end, weights.bottomLeft()), alpha);
            bottomRight = withAlpha(AnimatedRenderColors.mixArgb(color, end, weights.bottomRight()), alpha);
            topRight = withAlpha(AnimatedRenderColors.mixArgb(color, end, weights.topRight()), alpha);
            topLeft = withAlpha(AnimatedRenderColors.mixArgb(color, end, weights.topLeft()), alpha);
        }
        int a = spriteVertex(mesh, p, -1, -1, uv.u0(), uv.v1(), bottomLeft);
        int b = spriteVertex(mesh, p, 1, -1, uv.u1(), uv.v1(), bottomRight);
        int c = spriteVertex(mesh, p, 1, 1, uv.u1(), uv.v0(), topRight);
        int d = spriteVertex(mesh, p, -1, 1, uv.u0(), uv.v0(), topLeft);
        mesh.quad(a, b, c, d);
    }

    private int spriteVertex(MeshBuilder mesh, Vec3 p, int x, int y, double u, double v, int argb) {
        return mesh.vec3(p.x + x * right.x + y * up.x, p.y + x * right.y + y * up.y,
                        p.z + x * right.z + y * up.z).vec2(u, v).colorArgb(argb).next();
    }

    private static SpriteUv[] createSpriteUvs() {
        SpriteUv[] entries = new SpriteUv[ATLAS_COLUMNS * ATLAS_ROWS];
        for (int i = 0; i < entries.length; i++) {
            int column = i % ATLAS_COLUMNS;
            int row = i / ATLAS_COLUMNS;
            entries[i] = new SpriteUv(
                    (column * ATLAS_CELL + 0.5) / (ATLAS_COLUMNS * ATLAS_CELL),
                    ((column + 1) * ATLAS_CELL - 0.5) / (ATLAS_COLUMNS * ATLAS_CELL),
                    (row * ATLAS_CELL + 0.5) / (ATLAS_ROWS * ATLAS_CELL),
                    ((row + 1) * ATLAS_CELL - 0.5) / (ATLAS_ROWS * ATLAS_CELL));
        }
        return entries;
    }

    private record SpriteUv(double u0, double u1, double v0, double v1) {}

    public void renderDashes(Renderer3D renderer, boolean depth, float partial, float opacity,
                             float glow, IntUnaryOperator colors, int spread) {
        if (dashes.isEmpty() || opacity <= 0.002f && glow <= 0.002f) return;
        Renderer3D.DepthMode depthMode = depth ? Renderer3D.DepthMode.PRE_DEPTH : Renderer3D.DepthMode.NONE;
        MeshBuilder body = opacity > 0.002f ? renderer.batch(depth ? WorldRenderPipelines.WORLD_COLORED_LIQUID_IGNORE
                : WorldRenderPipelines.WORLD_COLORED, depthMode) : null;
        MeshBuilder light = glow > 0.002f ? renderer.batch(depth ? WorldRenderPipelines.WORLD_COLORED_ADDITIVE_DEPTH
                : WorldRenderPipelines.WORLD_COLORED_ADDITIVE, depthMode) : null;
        if (body == null && light == null) return;
        if (body != null) body.ensureCapacity(dashes.size() * DASH_STATIONS * 4, dashes.size() * 108);
        if (light != null) light.ensureCapacity(dashes.size() * DASH_STATIONS * 3, dashes.size() * 72);
        for (Dash dash : dashes) {
            double age = Math.max(0, dash.age - TICK_SECONDS * (1 - partial));
            float fade = AmbientParticleMath.dashAlpha(age, dash.life) * dash.brightness;
            if (fade <= 0.003f) continue;
            Vec3 head = dash.previous.lerp(dash.pos, partial);
            Vec3 tail = head.subtract(dash.direction.scale(dash.length));
            if (!visible(head.lerp(tail, 0.5), dash.length * 0.5 + dash.width * 2.1)) continue;
            Vec3 side = dash.direction.cross(head.subtract(RenderState.cameraPos)).normalize();
            if (side.lengthSqr() < 1e-8) {
                side = dash.direction.cross(Math.abs(dash.direction.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
            }
            int headColor = colors.applyAsInt(dash.phase);
            int tailColor = colors.applyAsInt(dash.phase + spread);
            if (body != null) strip(body, dash, head, side, headColor, tailColor, fade * opacity, false);
            if (light != null) strip(light, dash, head, side, headColor, tailColor, fade * glow, true);
        }
    }

    private void strip(MeshBuilder mesh, Dash dash, Vec3 head, Vec3 side, int headColor, int tailColor,
                       float fade, boolean glow) {
        int columns = glow ? 3 : 4;
        for (int station = 0; station < DASH_STATIONS; station++) {
            float t = station / (float) (DASH_STATIONS - 1);
            double distance = dash.length * t;
            double x = head.x - dash.direction.x * distance;
            double y = head.y - dash.direction.y * distance;
            double z = head.z - dash.direction.z * distance;
            double width = dash.width * AmbientParticleMath.dashWidth(t, dash.belly) * (glow ? 2.1 : 1);
            float alpha = fade * (1 - t) * (1 - 0.7f * t);
            if (glow) alpha *= AmbientParticleMath.headGlow(t);
            int c = AnimatedRenderColors.mixArgb(headColor, tailColor, t);
            for (int column = 0; column < columns; column++) {
                double offset = column == 0 ? -width : column == columns - 1 ? width
                        : glow ? 0 : (column == 1 ? -0.34 : 0.34) * width;
                int argb = withAlpha(c, column == 0 || column == columns - 1 ? 0 : alpha);
                stripIndices[station * columns + column] = mesh.vec3(x + side.x * offset,
                        y + side.y * offset, z + side.z * offset).colorArgb(argb).next();
            }
        }
        for (int station = 0; station < DASH_STATIONS - 1; station++) {
            for (int column = 0; column < columns - 1; column++) {
                int i = station * columns + column;
                mesh.quad(stripIndices[i], stripIndices[i + 1], stripIndices[i + columns + 1], stripIndices[i + columns]);
            }
        }
    }

    private static boolean visible(Vec3 p, double extent) {
        return RenderState.frustum == null || Renderer3D.Culling.isInFrustum(new AABB(
                p.x - extent, p.y - extent, p.z - extent, p.x + extent, p.y + extent, p.z + extent));
    }

    private static int withAlpha(int argb, float alpha) {
        return argb & 0x00FFFFFF | Math.clamp(Math.round((argb >>> 24) * alpha), 0, 255) << 24;
    }

    private boolean occupied(ClientLevel level, Vec3 p) {
        BlockPos block = BlockPos.containing(p);
        List<AABB> boxes = collisionShapes.get(block.asLong());
        if (boxes == null) {
            if (!level.hasChunkAt(block)) boxes = UNLOADED;
            else {
                var state = level.getBlockState(block);
                boxes = state.isAir() ? List.of() : state.getCollisionShape(level, block).toAabbs();
            }
            if (collisionShapes.size() < 8192) collisionShapes.put(block.asLong(), boxes);
        }
        double x = p.x - block.getX(), y = p.y - block.getY(), z = p.z - block.getZ();
        for (AABB box : boxes) {
            if (x >= box.minX && x < box.maxX && y >= box.minY && y < box.maxY && z >= box.minZ && z < box.maxZ) return true;
        }
        return false;
    }

    private static final class Sprite {
        private Vec3 previous, pos, velocity;
        private final long born, fadeNanos;
        private final SpriteUv uv;
        private final int phase;
        private final float cosine, sine;
        private boolean dead, stuck;

        private Sprite(Vec3 position, Vec3 velocity, long born, long fadeNanos, int texture, float angle, int phase) {
            this.previous = this.pos = position;
            this.velocity = velocity;
            this.born = born;
            this.fadeNanos = fadeNanos;
            this.uv = SPRITE_UVS[texture];
            this.cosine = (float) Math.cos(angle);
            this.sine = (float) Math.sin(angle);
            this.phase = phase;
        }

        private void step(Predicate<Vec3> blocked, Vec3 acceleration, Collision collision) {
            previous = pos;
            if (stuck) return;
            velocity = velocity.add(acceleration);
            velocity = new Vec3(Math.clamp(velocity.x, -0.5, 0.5), Math.clamp(velocity.y, -0.5, 0.5), Math.clamp(velocity.z, -0.5, 0.5));
            if (collision == Collision.IGNORE) { pos = pos.add(velocity); return; }
            double x = velocity.x, y = velocity.y, z = velocity.z;
            int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z))) / 0.1));
            for (int i = 0; i < steps; i++) {
                Vec3 py = pos.add(0, y / steps, 0);
                if (y != 0 && blocked.test(py)) {
                    if (terminal(collision)) return;
                    y = -y * collision.restitution;
                    if (collision == Collision.SLOW_SLIDE) { x *= 0.875; z *= 0.875; }
                } else pos = py;
                Vec3 px = pos.add(x / steps, 0, 0);
                if (x != 0 && blocked.test(px)) {
                    if (terminal(collision)) return;
                    x = -x * collision.restitution;
                    if (collision == Collision.SLOW_SLIDE) z *= 0.875;
                } else pos = px;
                Vec3 pz = pos.add(0, 0, z / steps);
                if (z != 0 && blocked.test(pz)) {
                    if (terminal(collision)) return;
                    z = -z * collision.restitution;
                    if (collision == Collision.SLOW_SLIDE) x *= 0.875;
                } else pos = pz;
            }
            velocity = new Vec3(x, y, z);
        }

        private boolean terminal(Collision collision) {
            if (collision == Collision.DISAPPEAR) { dead = true; return true; }
            if (collision == Collision.STICK) { stuck = true; velocity = Vec3.ZERO; return true; }
            return false;
        }
    }

    private static final class Dash {
        private Vec3 previous, pos;
        private final Vec3 direction;
        private final double speed, length, width, life;
        private final float brightness, belly;
        private final int phase;
        private double age;

        private Dash(Vec3 position, Vec3 direction, double speed, double length, double width,
                     float brightness, float belly, double life, int phase) {
            this.previous = this.pos = position;
            this.direction = direction;
            this.speed = speed;
            this.length = length;
            this.width = width;
            this.brightness = brightness;
            this.belly = belly;
            this.life = life;
            this.phase = phase;
        }

        private void step() {
            previous = pos;
            pos = pos.add(direction.scale(speed * TICK_SECONDS));
            age += TICK_SECONDS;
        }
    }
}
