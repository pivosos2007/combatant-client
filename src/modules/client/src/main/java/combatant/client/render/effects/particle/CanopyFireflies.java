/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.effects.particle;

import combatant.client.mixins.accessors.LevelRendererAccessor;
import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.pipeline.world.WorldRenderPipelines;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.sky.DreamSkyLighting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Random;

/** Local canopy field, with bounded spawn probes and independent fly lifetimes. */
public final class CanopyFireflies {
    private final ArrayList<Fly> flies = new ArrayList<>(300);
    private final Random random = new Random();
    private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
    private final Vector3f right = new Vector3f(), up = new Vector3f();
    private ClientLevel world;
    private long lastNanos;
    private double clock;
    private float spawnCooldown;
    private int chunkX = Integer.MIN_VALUE, chunkZ = Integer.MIN_VALUE;

    public void clear() {
        flies.clear(); world = null; lastNanos = 0L; clock = 0.0;
        spawnCooldown = 0f; chunkX = chunkZ = Integer.MIN_VALUE;
    }

    public void render(Renderer3D renderer, Minecraft mc, int count, float radius, float size,
                       float glow, float speed, boolean nightOnly, int primary, int secondary) {
        if (mc.level != world) { clear(); world = mc.level; }
        if (world == null) return;
        Vec3 camera = RenderState.cameraPos;
        if (camera == null) return;
        long now = System.nanoTime();
        float dt = lastNanos == 0L ? 1f / 60f : Math.min(.1f, (now - lastNanos) * 1e-9f);
        lastNanos = now;
        clock += dt * speed;
        float presence = 1f - world.getRainLevel(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)) * .85f;
        if (nightOnly && world.dimensionType().hasSkyLight()) {
            if (mc.levelRenderer instanceof LevelRendererAccessor accessor) {
                presence *= DreamSkyLighting.nightFactor(accessor.combatant$getWorldRenderState().skyRenderState);
            } else presence = 0f;
        }
        int target = Math.round(count * presence);
        while (flies.size() > count) flies.removeLast();
        double rangeSq = (radius + 6.0) * (radius + 6.0);
        for (int i = flies.size() - 1; i >= 0; i--) {
            Fly f = flies.get(i);
            f.age += dt * speed;
            if (f.age >= f.life || f.home.distanceToSqr(camera) > rangeSq) flies.remove(i);
        }
        int cx = Mth.floor(camera.x) >> 4, cz = Mth.floor(camera.z) >> 4;
        if (cx != chunkX || cz != chunkZ) { chunkX = cx; chunkZ = cz; spawnCooldown = 0f; }
        spawnCooldown -= dt;
        if (flies.size() < target && spawnCooldown <= 0f) {
            int spawned = 0;
            for (int i = 0; i < 12 && spawned < 4 && flies.size() < target; i++) {
                if (trySpawn(camera, radius)) spawned++;
            }
            if (spawned == 0) spawnCooldown = flies.isEmpty() ? 1.5f : .15f;
        }
        if (flies.isEmpty() || presence <= .004f) return;
        MeshBuilder mesh = renderer.batch(WorldRenderPipelines.WORLD_GLOW_SPRITE_DEPTH, Renderer3D.DepthMode.PRE_DEPTH);
        if (mesh == null) return;
        right.set(1f, 0f, 0f).rotate(RenderState.cameraRotation);
        up.set(0f, 1f, 0f).rotate(RenderState.cameraRotation);
        mesh.ensureCapacity(flies.size() * 8, flies.size() * 12);
        for (Fly f : flies) {
            double x = f.home.x + f.wander * (Math.sin(clock * .61 + f.a) * .7 + Math.sin(clock * 1.37 + f.b) * .3);
            double y = f.home.y + f.wander * .45 * (Math.sin(clock * .83 + f.b) * .6 + Math.sin(clock * 1.91 + f.c) * .4);
            double z = f.home.z + f.wander * (Math.cos(clock * .53 + f.c) * .7 + Math.cos(clock * 1.19 + f.a) * .3);
            scratch.set(Mth.floor(x), Mth.floor(y), Mth.floor(z));
            if (!world.hasChunkAt(scratch) || !world.getBlockState(scratch).isAir()) continue;
            double dx = x-camera.x, dy = y-camera.y, dz = z-camera.z;
            if (dx * RenderState.cameraLook.x + dy * RenderState.cameraLook.y + dz * RenderState.cameraLook.z < -1.0) continue;
            float distance = (float) Math.sqrt(dx*dx + dy*dy + dz*dz);
            float fade = Math.min(1f, Math.min(f.age / 1.6f, (f.life - f.age) / 2.2f));
            fade *= 1f - Math.clamp((distance - radius*.7f) / (radius*.3f + 6f), 0f, 1f);
            double pulse = clock * f.blinkSpeed + f.blinkPhase;
            float phase = (float) (pulse - Math.floor(pulse));
            float blink;
            if (phase < f.duty) {
                float wave = (float) Math.sin(phase / f.duty * Math.PI);
                blink = .2f + .8f * wave * wave;
            } else {
                float tail = 1f - (phase - f.duty) / (1f - f.duty);
                blink = .08f + .12f * tail * tail;
            }
            float alpha = fade * blink * presence;
            if (alpha <= .01f) continue;
            int tint = mix(primary, secondary, f.tint);
            float halfSize = .08f * size * f.scale;
            quad(mesh, x,y,z, halfSize * 3.2f, withAlpha(tint, alpha * glow * .32f));
            quad(mesh, x,y,z, halfSize, withAlpha(mix(tint, 0xFFFFFFFF, .55f), alpha * Math.min(1f, glow*.5f + .5f)));
        }
    }

    private boolean trySpawn(Vec3 camera, float radius) {
        double angle = random.nextDouble() * Math.PI * 2.0;
        double distance = 3.0 + Math.sqrt(random.nextDouble()) * (radius - 3.0);
        int x = Mth.floor(camera.x + Math.cos(angle) * distance);
        int z = Mth.floor(camera.z + Math.sin(angle) * distance);
        scratch.set(x, Mth.floor(camera.y), z);
        if (!world.hasChunkAt(scratch)) return false;
        int top = world.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        if (top <= world.getMinY() || Math.abs(top - camera.y) > Math.min(40.0, radius + 6.0)) return false;
        scratch.set(x, top - 1, z);
        if (!world.getBlockState(scratch).is(BlockTags.LEAVES)) return false;
        int bottom = top - 1;
        for (int i = 0; i < 6 && bottom > world.getMinY(); i++) {
            scratch.set(x, bottom - 1, z);
            if (!world.getBlockState(scratch).is(BlockTags.LEAVES)) break;
            bottom--;
        }
        for (int i = 0; i < 3; i++) {
            double px = x + .5 + (random.nextDouble() - .5) * 3.2;
            double pz = z + .5 + (random.nextDouble() - .5) * 3.2;
            double py = bottom - 2.5 + random.nextDouble() * (top - bottom + 3.3);
            scratch.set(Mth.floor(px), Mth.floor(py), Mth.floor(pz));
            if (!world.hasChunkAt(scratch) || !world.getBlockState(scratch).isAir()) continue;
            flies.add(new Fly(new Vec3(px,py,pz), random));
            return true;
        }
        return false;
    }

    private void quad(MeshBuilder mesh, double x, double y, double z, float halfSize, int color) {
        double rx = right.x * halfSize, ry = right.y * halfSize, rz = right.z * halfSize;
        double ux = up.x * halfSize, uy = up.y * halfSize, uz = up.z * halfSize;
        int a = mesh.vec3(x-rx-ux,y-ry-uy,z-rz-uz).vec2(0,1).colorArgb(color).next();
        int b = mesh.vec3(x+rx-ux,y+ry-uy,z+rz-uz).vec2(1,1).colorArgb(color).next();
        int c = mesh.vec3(x+rx+ux,y+ry+uy,z+rz+uz).vec2(1,0).colorArgb(color).next();
        int d = mesh.vec3(x-rx+ux,y-ry+uy,z-rz+uz).vec2(0,0).colorArgb(color).next();
        mesh.quad(a,b,c,d);
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(Mth.lerp(t, (a >> 16)&255, (b >> 16)&255));
        int g = Math.round(Mth.lerp(t, (a >> 8)&255, (b >> 8)&255));
        int bl = Math.round(Mth.lerp(t, a&255, b&255));
        return 0xFF000000 | r<<16 | g<<8 | bl;
    }
    private static int withAlpha(int color, float alpha) {
        return Math.round(Math.clamp(alpha, 0f, 1f) * 255f) << 24 | color & 0xFFFFFF;
    }

    private static final class Fly {
        final Vec3 home;
        final float life, wander, a, b, c, blinkPhase, blinkSpeed, duty, scale, tint;
        float age;
        Fly(Vec3 home, Random random) {
            this.home = home; life = 9f + random.nextFloat()*13f; wander = .6f + random.nextFloat()*.9f;
            a = random.nextFloat()*6.2831853f; b = random.nextFloat()*6.2831853f; c = random.nextFloat()*6.2831853f;
            blinkPhase = random.nextFloat()*6.2831853f; blinkSpeed = .35f + random.nextFloat()*.75f;
            duty = .35f + random.nextFloat()*.35f; scale = .75f + random.nextFloat()*.5f; tint = random.nextFloat();
        }
    }
}
