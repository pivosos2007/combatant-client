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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntUnaryOperator;

/**
 * Ambient particle state advanced by client ticks and interpolated during render submission.
 * Positions are in world coordinates. Sprite velocity is measured in blocks per tick;
 * dash velocity is measured in blocks per second.
 */
public final class AmbientParticleField {
    private static final int ATLAS_COLUMNS = 4;
    private static final int ATLAS_ROWS = 3;
    private static final int ATLAS_CELL = 128;
    private static final int DASH_STATIONS = 7;
    private static final double TICK_SECONDS = 0.05;
    static final int MAX_POOLED_SPRITES = 1500;
    static final int MAX_POOLED_DASHES = 220;
    private final ArrayList<Sprite> sprites = new ArrayList<>();
    private final ArrayList<Dash> dashes = new ArrayList<>();
    private final ArrayList<Sprite> spritePool = new ArrayList<>();
    private final ArrayList<Dash> dashPool = new ArrayList<>();
    private final Map<Long, List<AABB>> collisionShapes = new HashMap<>();
    private static final List<AABB> UNLOADED = List.of(new AABB(0, 0, 0, 1, 1, 1));
    private final int[] stripIndices = new int[DASH_STATIONS * 4];
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
    private final double[] vectorScratch = new double[3];
    private final double[] flow = {0.0, 0.0, 1.0};
    private boolean hasLastPosition;
    private double lastPositionX, lastPositionY, lastPositionZ;
    private double speed;
    private float intensity;
    private double emissionCredit;

    public enum Shape {
        MIXED, POINT, STAR, LIGHTNING, CROSS, CROWN, HEART, LINE, RHOMBUS, DOLLAR, SNOWFLAKE, TRIANGLE
    }

    private static final int SHAPE_COUNT = Shape.values().length;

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
        for (int index = sprites.size() - 1; index >= 0; index--) recycleSprite(sprites.remove(index));
        for (int index = dashes.size() - 1; index >= 0; index--) recycleDash(dashes.remove(index));
        collisionShapes.clear();
        hasLastPosition = false;
        lastPositionX = 0.0;
        lastPositionY = 0.0;
        lastPositionZ = 0.0;
        flow[0] = 0.0;
        flow[1] = 0.0;
        flow[2] = 1.0;
        speed = 0;
        intensity = 0;
        emissionCredit = 0;
    }

    private void trackPosition(double x, double y, double z) {
        if (!hasLastPosition) return;
        double dx = x - lastPositionX;
        double dy = y - lastPositionY;
        double dz = z - lastPositionZ;
        if (dx * dx + dy * dy + dz * dz > 256.0) {
            clear();
            setLastPosition(x, y, z);
        }
    }

    private void setLastPosition(double x, double y, double z) {
        hasLastPosition = true;
        lastPositionX = x;
        lastPositionY = y;
        lastPositionZ = z;
    }

    public void tickSprites(ClientLevel level, Vec3 center, Vec3 look, SpriteSettings settings) {
        tickSprites(level, center.x, center.y, center.z, look.x, look.y, look.z, settings);
    }

    public void tickSprites(ClientLevel level,
                            double centerX, double centerY, double centerZ,
                            double lookX, double lookY, double lookZ,
                            SpriteSettings settings) {
        trackPosition(centerX, centerY, centerZ);
        collisionShapes.clear();
        setLastPosition(centerX, centerY, centerZ);
        long now = System.nanoTime();
        spriteAcceleration(lookX, lookZ, settings.longitudinal, settings.lateral,
                settings.motion, settings.gravity, vectorScratch);
        double accelerationX = vectorScratch[0];
        double accelerationY = vectorScratch[1];
        double accelerationZ = vectorScratch[2];
        double maxDistance = settings.radius * 1.8 + settings.height + 8;
        double maxDistanceSq = maxDistance * maxDistance;
        for (int index = sprites.size() - 1; index >= 0; index--) {
            Sprite sprite = sprites.get(index);
            if (sprite.dead || now - sprite.born >= sprite.fadeNanos * 2
                    || sprite.kinematics.distanceSquaredTo(centerX, centerY, centerZ) > maxDistanceSq) {
                recycleSprite(sprites.remove(index));
            }
        }
        while (sprites.size() > settings.limit) recycleSprite(sprites.removeLast());
        for (int index = 0; index < sprites.size(); index++) {
            sprites.get(index).step(this, level, accelerationX, accelerationY, accelerationZ, settings.collision);
        }
        for (int index = sprites.size() - 1; index >= 0; index--) {
            if (sprites.get(index).dead) recycleSprite(sprites.remove(index));
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < settings.attempts && sprites.size() < settings.limit; i++) {
            double px = centerX + random.nextDouble(-settings.radius, settings.radius);
            double py = centerY + random.nextDouble(0.5, Math.max(0.55, settings.height));
            double pz = centerZ + random.nextDouble(-settings.radius, settings.radius);
            double ox = px - centerX, oy = py - centerY, oz = pz - centerZ;
            double distanceSq = ox * ox + oy * oy + oz * oz;
            double length = Math.sqrt(distanceSq);
            if (length < 9.999999747378752E-6) continue;
            double nx = ox / length, ny = oy / length, nz = oz / length;
            if (lookX * nx + lookY * ny + lookZ * nz <= 0.1 || occupied(level, px, py, pz)) continue;
            int texture = settings.shape == Shape.MIXED ? random.nextInt(SHAPE_COUNT - 1)
                    : settings.shape.ordinal() - 1;
            double velocityX = random.nextDouble(-0.04, 0.04) * settings.motion;
            double velocityY = random.nextDouble(0, 0.05) * settings.motion;
            double velocityZ = random.nextDouble(-0.04, 0.04) * settings.motion;
            Sprite sprite = spritePool.isEmpty() ? new Sprite() : spritePool.removeLast();
            sprite.reset(px, py, pz, velocityX, velocityY, velocityZ, now,
                    settings.fadeMs * 1_000_000L, texture, random.nextFloat() * (float) Math.PI,
                    random.nextInt(360));
            sprites.add(sprite);
        }
    }

    public void tickDashes(ClientLevel level, Vec3 position, Vec3 center, Vec3 look, DashSettings settings) {
        tickDashes(level, position.x, position.y, position.z, center.x, center.y, center.z,
                look.x, look.y, look.z, settings);
    }

    public void tickDashes(ClientLevel level,
                           double positionX, double positionY, double positionZ,
                           double centerX, double centerY, double centerZ,
                           double lookX, double lookY, double lookZ,
                           DashSettings settings) {
        trackPosition(positionX, positionY, positionZ);
        collisionShapes.clear();
        double deltaX = hasLastPosition ? positionX - lastPositionX : 0.0;
        double deltaY = hasLastPosition ? positionY - lastPositionY : 0.0;
        double deltaZ = hasLastPosition ? positionZ - lastPositionZ : 0.0;
        setLastPosition(positionX, positionY, positionZ);
        double measuredSpeed = Math.sqrt(deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ) / TICK_SECONDS;
        speed += (measuredSpeed - speed) * (1 - Math.exp(-7 * TICK_SECONDS));
        double headingBlend = 1 - Math.exp(-9 * TICK_SECONDS);
        updateDashFlow(flow, deltaX, deltaY, deltaZ, measuredSpeed, lookX, lookZ, headingBlend, vectorScratch);
        float wanted = (float) Math.max(settings.motionOnly ? 0 : 0.3, Math.clamp((speed - 1.1) / 4.5, 0, 1));
        intensity += (wanted - intensity) * (float) (1 - Math.exp(-5 * TICK_SECONDS));
        double limit = settings.radius * 1.45 + 4;
        for (Dash dash : dashes) dash.step();
        double limitSq = limit * limit;
        for (int index = dashes.size() - 1; index >= 0; index--) {
            Dash dash = dashes.get(index);
            if (dash.age >= dash.life
                    || dash.kinematics.distanceSquaredTo(centerX, centerY, centerZ) > limitSq) {
                recycleDash(dashes.remove(index));
            }
        }
        while (dashes.size() > settings.count) recycleDash(dashes.removeLast());
        int missing = Math.max(0, Math.round(settings.count * intensity) - dashes.size());
        if (missing == 0) { emissionCredit = 0; return; }
        emissionCredit += missing * 5.5 * TICK_SECONDS;
        int attempts = Math.min(missing, Math.min(24, (int) emissionCredit));
        emissionCredit -= (int) emissionCredit;
        double flowX = flow[0], flowY = flow[1], flowZ = flow[2];
        AmbientParticleMath.normalize(flowZ, 0.0, -flowX, vectorScratch);
        double sideX = vectorScratch[0], sideY = vectorScratch[1], sideZ = vectorScratch[2];
        if (sideX * sideX + sideY * sideY + sideZ * sideZ < 1e-8) {
            sideX = 1.0;
            sideY = 0.0;
            sideZ = 0.0;
        }
        AmbientParticleMath.cross(flowX, flowY, flowZ, sideX, sideY, sideZ, vectorScratch);
        AmbientParticleMath.normalize(vectorScratch[0], vectorScratch[1], vectorScratch[2], vectorScratch);
        double verticalX = vectorScratch[0], verticalY = vectorScratch[1], verticalZ = vectorScratch[2];
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0, emitted = 0; i < attempts * 3 && emitted < attempts; i++) {
            double angle = random.nextDouble(0, Math.PI * 2);
            double lateral = settings.radius * random.nextDouble(0.22, 1);
            double ahead = settings.radius * random.nextDouble(0.55, 1.7) + 1.6;
            double cosAngle = Math.cos(angle);
            double sinAngle = Math.sin(angle);
            double px = centerX + flowX * ahead + sideX * (cosAngle * lateral)
                    + verticalX * (sinAngle * lateral);
            double py = centerY + flowY * ahead + sideY * (cosAngle * lateral)
                    + verticalY * (sinAngle * lateral);
            double pz = centerZ + flowZ * ahead + sideZ * (cosAngle * lateral)
                    + verticalZ * (sinAngle * lateral);
            if (occupied(level, px, py, pz)) continue;
            double tilt = Math.tan(Math.toRadians(settings.spread));
            double sideTilt = (random.nextDouble() * 2 - 1) * tilt;
            double verticalTilt = (random.nextDouble() * 2 - 1) * tilt * 0.75;
            double directionX = -flowX + sideX * sideTilt + verticalX * verticalTilt;
            double directionY = -flowY + sideY * sideTilt + verticalY * verticalTilt;
            double directionZ = -flowZ + sideZ * sideTilt + verticalZ * verticalTilt;
            AmbientParticleMath.normalize(directionX, directionY, directionZ, vectorScratch);
            directionX = vectorScratch[0];
            directionY = vectorScratch[1];
            directionZ = vectorScratch[2];
            double travelSpeed = (7 + speed * 2.4) * settings.speed;
            double length = 1.7 * settings.length * random.nextDouble(0.5, 1.6) * (0.65 + intensity * 0.55);
            double life = Math.clamp((ahead + settings.radius * 1.45 + length) / Math.max(1, travelSpeed), 0.35, 3);
            Dash dash = dashPool.isEmpty() ? new Dash() : dashPool.removeLast();
            dash.reset(px, py, pz, directionX, directionY, directionZ,
                    travelSpeed * random.nextDouble(0.82, 1.24), length,
                    0.022 * settings.width * random.nextDouble(0.55, 1.5), random.nextFloat(0.55f, 1),
                    random.nextFloat(0.16f, 0.36f), life, random.nextInt(360));
            dashes.add(dash);
            emitted++;
        }
    }

    private void recycleSprite(Sprite sprite) {
        if (sprite != null && spritePool.size() < MAX_POOLED_SPRITES) spritePool.add(sprite);
    }

    private void recycleDash(Dash dash) {
        if (dash != null && dashPool.size() < MAX_POOLED_DASHES) dashPool.add(dash);
    }

    int pooledSpriteCount() {
        return spritePool.size();
    }

    int pooledDashCount() {
        return dashPool.size();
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
        long now = System.nanoTime();
        for (Sprite sprite : sprites) {
            float alpha = AmbientParticleMath.spriteAlpha((now - sprite.born) / (double) sprite.fadeNanos);
            if (alpha <= 0.004f) continue;
            float half = size * 0.006f * (scaleWithAlpha ? alpha : 1);
            double px = sprite.kinematics.interpolatedX(partial);
            double py = sprite.kinematics.interpolatedY(partial);
            double pz = sprite.kinematics.interpolatedZ(partial);
            if (!visible(px, py, pz, half * 1.42)) continue;
            int color = colors.applyAsInt(sprite.phase);
            int end = gradient ? secondaryColors.applyAsInt(sprite.phase) : color;
            drawSprite(mesh, sprite, px, py, pz, half, alpha, color, end, gradientAngle);
        }
    }

    private void drawSprite(MeshBuilder mesh, Sprite sprite, double px, double py, double pz,
                            float half, float alpha, int color, int end, float angle) {
        float c = (float) Math.cos(sprite.angle), s = (float) Math.sin(sprite.angle);
        right.set(c, s, 0).rotate(RenderState.cameraRotation).mul(half);
        up.set(-s, c, 0).rotate(RenderState.cameraRotation).mul(half);
        int column = sprite.texture % ATLAS_COLUMNS, row = sprite.texture / ATLAS_COLUMNS;
        double u0 = (column * ATLAS_CELL + 0.5) / (ATLAS_COLUMNS * ATLAS_CELL);
        double u1 = ((column + 1) * ATLAS_CELL - 0.5) / (ATLAS_COLUMNS * ATLAS_CELL);
        double v0 = (row * ATLAS_CELL + 0.5) / (ATLAS_ROWS * ATLAS_CELL);
        double v1 = ((row + 1) * ATLAS_CELL - 0.5) / (ATLAS_ROWS * ATLAS_CELL);
        double gx = Math.cos(Math.toRadians(angle)), gy = Math.sin(Math.toRadians(angle));
        double denom = Math.abs(gx) + Math.abs(gy);
        int a = spriteVertex(mesh, px, py, pz, -1, -1, u0, v1, color, end, alpha, gx, gy, denom);
        int b = spriteVertex(mesh, px, py, pz, 1, -1, u1, v1, color, end, alpha, gx, gy, denom);
        int cIndex = spriteVertex(mesh, px, py, pz, 1, 1, u1, v0, color, end, alpha, gx, gy, denom);
        int d = spriteVertex(mesh, px, py, pz, -1, 1, u0, v0, color, end, alpha, gx, gy, denom);
        mesh.quad(a, b, cIndex, d);
    }

    private int spriteVertex(MeshBuilder mesh, double px, double py, double pz,
                             int x, int y, double u, double v, int color,
                             int end, float alpha, double gx, double gy, double denom) {
        float t = (float) (0.5 + 0.5 * (x * gx + y * gy) / denom);
        return mesh.vec3(px + x * right.x + y * up.x, py + x * right.y + y * up.y,
                        pz + x * right.z + y * up.z).vec2(u, v)
                .colorArgb(withAlpha(AnimatedRenderColors.mixArgb(color, end, t), alpha)).next();
    }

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
            double hx = dash.kinematics.interpolatedX(partial);
            double hy = dash.kinematics.interpolatedY(partial);
            double hz = dash.kinematics.interpolatedZ(partial);
            double tx = hx - dash.directionX * dash.length;
            double ty = hy - dash.directionY * dash.length;
            double tz = hz - dash.directionZ * dash.length;
            double mx = hx + (tx - hx) * 0.5;
            double my = hy + (ty - hy) * 0.5;
            double mz = hz + (tz - hz) * 0.5;
            if (!visible(mx, my, mz, dash.length * 0.5 + dash.width * 2.1)) continue;

            double cameraX = RenderState.cameraPos.x;
            double cameraY = RenderState.cameraPos.y;
            double cameraZ = RenderState.cameraPos.z;
            double vx = hx - cameraX, vy = hy - cameraY, vz = hz - cameraZ;
            double sx = dash.directionY * vz - dash.directionZ * vy;
            double sy = dash.directionZ * vx - dash.directionX * vz;
            double sz = dash.directionX * vy - dash.directionY * vx;
            double lengthSq = sx * sx + sy * sy + sz * sz;
            if (lengthSq < 1.0e-10) {
                if (Math.abs(dash.directionY) < 0.9) {
                    sx = -dash.directionZ;
                    sy = 0.0;
                    sz = dash.directionX;
                } else {
                    sx = 0.0;
                    sy = dash.directionZ;
                    sz = -dash.directionY;
                }
                lengthSq = sx * sx + sy * sy + sz * sz;
            }
            if (lengthSq < 1.0e-10) {
                sx = 0.0;
                sy = 0.0;
                sz = 0.0;
            } else {
                double invLength = 1.0 / Math.sqrt(lengthSq);
                sx *= invLength;
                sy *= invLength;
                sz *= invLength;
            }

            int headColor = colors.applyAsInt(dash.phase);
            int tailColor = colors.applyAsInt(dash.phase + spread);
            if (body != null) {
                strip(body, dash, hx, hy, hz, sx, sy, sz, headColor, tailColor, fade * opacity, false);
            }
            if (light != null) {
                strip(light, dash, hx, hy, hz, sx, sy, sz, headColor, tailColor, fade * glow, true);
            }
        }
    }

    private void strip(MeshBuilder mesh, Dash dash,
                       double hx, double hy, double hz,
                       double sx, double sy, double sz,
                       int headColor, int tailColor, float fade, boolean glow) {
        int columns = glow ? 3 : 4;
        for (int station = 0; station < DASH_STATIONS; station++) {
            float t = station / (float) (DASH_STATIONS - 1);
            double distance = dash.length * t;
            double px = hx - dash.directionX * distance;
            double py = hy - dash.directionY * distance;
            double pz = hz - dash.directionZ * distance;
            double width = dash.width * AmbientParticleMath.dashWidth(t, dash.belly) * (glow ? 2.1 : 1);
            float alpha = fade * (1 - t) * (1 - 0.7f * t);
            if (glow) alpha *= AmbientParticleMath.headGlow(t);
            int c = AnimatedRenderColors.mixArgb(headColor, tailColor, t);
            for (int column = 0; column < columns; column++) {
                double offset = column == 0 ? -width : column == columns - 1 ? width
                        : glow ? 0 : (column == 1 ? -0.34 : 0.34) * width;
                int argb = withAlpha(c, column == 0 || column == columns - 1 ? 0 : alpha);
                stripIndices[station * columns + column] = mesh.vec3(px + sx * offset,
                        py + sy * offset, pz + sz * offset).colorArgb(argb).next();
            }
        }
        for (int station = 0; station < DASH_STATIONS - 1; station++) {
            for (int column = 0; column < columns - 1; column++) {
                int i = station * columns + column;
                mesh.quad(stripIndices[i], stripIndices[i + 1], stripIndices[i + columns + 1], stripIndices[i + columns]);
            }
        }
    }

    static void spriteAcceleration(double lookX, double lookZ, double longitudinal, double lateral,
                                   double motion, double gravity, double[] out) {
        AmbientParticleMath.normalize(lookX, 0.0, lookZ, out);
        double forwardX = out[0];
        double forwardZ = out[2];
        double sideX = -forwardZ;
        double sideZ = forwardX;
        double longitudinalScale = longitudinal * 0.0007 * motion;
        double lateralScale = lateral * 0.0007 * motion;
        out[0] = forwardX * longitudinalScale + sideX * lateralScale;
        out[1] = gravity * 0.000625 * motion - 0.0006;
        out[2] = forwardZ * longitudinalScale + sideZ * lateralScale;
    }

    static void updateDashFlow(double[] flow, double deltaX, double deltaY, double deltaZ,
                               double measuredSpeed, double lookX, double lookZ,
                               double headingBlend, double[] scratch) {
        AmbientParticleMath.normalize(lookX, 0.0, lookZ, scratch);
        double horizontalX = scratch[0];
        double horizontalY = scratch[1];
        double horizontalZ = scratch[2];
        if (horizontalX * horizontalX + horizontalY * horizontalY + horizontalZ * horizontalZ < 1e-8) {
            horizontalX = flow[0];
            horizontalY = flow[1];
            horizontalZ = flow[2];
        }
        double headingX = horizontalX;
        double headingY = horizontalY;
        double headingZ = horizontalZ;
        if (measuredSpeed > 0.35) {
            AmbientParticleMath.normalize(deltaX, deltaY * 0.35, deltaZ, scratch);
            headingX = scratch[0];
            headingY = scratch[1];
            headingZ = scratch[2];
        }
        double remainder = 1.0 - headingBlend;
        double blendedX = flow[0] * remainder + headingX * headingBlend;
        double blendedY = flow[1] * remainder + headingY * headingBlend;
        double blendedZ = flow[2] * remainder + headingZ * headingBlend;
        if (blendedX * blendedX + blendedY * blendedY + blendedZ * blendedZ < 1e-8) {
            flow[0] = headingX;
            flow[1] = headingY;
            flow[2] = headingZ;
            return;
        }
        AmbientParticleMath.normalize(blendedX, blendedY, blendedZ, scratch);
        flow[0] = scratch[0];
        flow[1] = scratch[1];
        flow[2] = scratch[2];
    }

    private static boolean visible(double x, double y, double z, double extent) {
        return RenderState.frustum == null || Renderer3D.Culling.isInFrustum(
                x - extent, y - extent, z - extent,
                x + extent, y + extent, z + extent);
    }

    private static int withAlpha(int argb, float alpha) {
        return argb & 0x00FFFFFF | Math.clamp(Math.round((argb >>> 24) * alpha), 0, 255) << 24;
    }

    private boolean occupied(ClientLevel level, double x, double y, double z) {
        BlockPos.MutableBlockPos block = probe.set(x, y, z);
        long key = block.asLong();
        List<AABB> boxes = collisionShapes.get(key);
        if (boxes == null) {
            if (!level.hasChunkAt(block)) boxes = UNLOADED;
            else {
                var state = level.getBlockState(block);
                boxes = state.isAir() ? List.of() : state.getCollisionShape(level, block).toAabbs();
            }
            if (collisionShapes.size() < 8192) collisionShapes.put(key, boxes);
        }
        double localX = x - block.getX(), localY = y - block.getY(), localZ = z - block.getZ();
        for (AABB box : boxes) {
            if (localX >= box.minX && localX < box.maxX
                    && localY >= box.minY && localY < box.maxY
                    && localZ >= box.minZ && localZ < box.maxZ) return true;
        }
        return false;
    }

    static final class Sprite {
        private final ParticleKinematics kinematics = new ParticleKinematics();
        private long born, fadeNanos;
        private int texture, phase;
        private float angle;
        private boolean dead, stuck;

        Sprite() {
        }

        private void reset(double x, double y, double z, double velocityX, double velocityY, double velocityZ,
                           long born, long fadeNanos, int texture, float angle, int phase) {
            kinematics.resetPosition(x, y, z);
            kinematics.resetRotation(0.0, 0.0, 0.0);
            kinematics.setVelocity(velocityX, velocityY, velocityZ);
            kinematics.setAngularVelocity(0.0, 0.0, 0.0);
            this.born = born;
            this.fadeNanos = fadeNanos;
            this.texture = texture;
            this.angle = angle;
            this.phase = phase;
            this.dead = false;
            this.stuck = false;
        }

        private void step(AmbientParticleField field, ClientLevel level,
                          double accelerationX, double accelerationY, double accelerationZ,
                          Collision collision) {
            kinematics.savePrevious();
            if (stuck) return;
            double velocityX = Math.clamp(kinematics.velocityX() + accelerationX, -0.5, 0.5);
            double velocityY = Math.clamp(kinematics.velocityY() + accelerationY, -0.5, 0.5);
            double velocityZ = Math.clamp(kinematics.velocityZ() + accelerationZ, -0.5, 0.5);
            kinematics.setVelocity(velocityX, velocityY, velocityZ);
            if (collision == Collision.IGNORE) {
                kinematics.addVelocity();
                return;
            }
            double x = velocityX, y = velocityY, z = velocityZ;
            int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z))) / 0.1));
            double px = kinematics.x(), py = kinematics.y(), pz = kinematics.z();
            for (int i = 0; i < steps; i++) {
                if (y != 0) {
                    double nextY = py + y / steps;
                    if (field.occupied(level, px, nextY, pz)) {
                        if (terminal(collision)) {
                            kinematics.setPosition(px, py, pz);
                            return;
                        }
                        y = -y * collision.restitution;
                        if (collision == Collision.SLOW_SLIDE) {
                            x *= 0.875;
                            z *= 0.875;
                        }
                    } else {
                        py = nextY;
                    }
                }
                if (x != 0) {
                    double nextX = px + x / steps;
                    if (field.occupied(level, nextX, py, pz)) {
                        if (terminal(collision)) {
                            kinematics.setPosition(px, py, pz);
                            return;
                        }
                        x = -x * collision.restitution;
                        if (collision == Collision.SLOW_SLIDE) z *= 0.875;
                    } else {
                        px = nextX;
                    }
                }
                if (z != 0) {
                    double nextZ = pz + z / steps;
                    if (field.occupied(level, px, py, nextZ)) {
                        if (terminal(collision)) {
                            kinematics.setPosition(px, py, pz);
                            return;
                        }
                        z = -z * collision.restitution;
                        if (collision == Collision.SLOW_SLIDE) x *= 0.875;
                    } else {
                        pz = nextZ;
                    }
                }
            }
            kinematics.setPosition(px, py, pz);
            kinematics.setVelocity(x, y, z);
        }

        private boolean terminal(Collision collision) {
            if (collision == Collision.DISAPPEAR) {
                dead = true;
                return true;
            }
            if (collision == Collision.STICK) {
                stuck = true;
                kinematics.setVelocity(0.0, 0.0, 0.0);
                return true;
            }
            return false;
        }
    }

    static final class Dash {
        private final ParticleKinematics kinematics = new ParticleKinematics();
        private double directionX, directionY, directionZ;
        private double length, width, life;
        private float brightness, belly;
        private int phase;
        private double age;

        Dash() {
        }

        private void reset(double positionX, double positionY, double positionZ,
                           double directionX, double directionY, double directionZ,
                           double speed, double length, double width,
                           float brightness, float belly, double life, int phase) {
            kinematics.resetPosition(positionX, positionY, positionZ);
            double step = speed * TICK_SECONDS;
            kinematics.setVelocity(directionX * step, directionY * step, directionZ * step);
            this.directionX = directionX;
            this.directionY = directionY;
            this.directionZ = directionZ;
            this.length = length;
            this.width = width;
            this.brightness = brightness;
            this.belly = belly;
            this.life = life;
            this.phase = phase;
            this.age = 0.0;
        }

        private void step() {
            kinematics.advancePosition();
            age += TICK_SECONDS;
        }
    }
}
