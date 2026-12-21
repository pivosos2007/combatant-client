/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.trail;

import combatant.client.render.effects.mask.WorldPostProcessMasks;
import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.util.resources.asset.TextureCatalog;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.Random;
import java.util.function.IntUnaryOperator;

@TextureCatalog
public final class ShardTrail {
    public static final Identifier GLOW = Identifier.fromNamespaceAndPath("combatant", "textures/particles/shard_trail.png");
    public static final Identifier MASK = Identifier.fromNamespaceAndPath("combatant", "textures/particles/shard_trail_mask.png");
    public static final int MAX_BURSTS = 64;
    public static final int MASK_BUDGET = 96;
    private static final int BEAM_SEGMENTS = 3;
    private static final int LINE_SEGMENTS = 14;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private final ArrayDeque<Burst> bursts = new ArrayDeque<>();
    private final Random random;
    private Vec3 lastSpawn, lastPosition;
    private double lastSpawnTime = Double.NEGATIVE_INFINITY;
    private double lastTime = Double.NEGATIVE_INFINITY;
    private int phase;

    public record Options(float life, float length, int density, float opacity, float tint,
                          float distortion, float reflection, boolean sparks, boolean shards, boolean lines, float speed) {}

    private record Spark(Vec3 u, Vec3 v, double radius, double phase, double speed,
                         double size, double born, double end, double wobble, double rotation) {}
    private record Burst(Vec3 origin, double time, Vec3 direction, Vec3 offset, Vec3 axis,
                         Vec3 side, Vec3 bend, double length, double width, float intensity,
                         double linePhase, double lineSway, double lineLift, double lineLength,
                         double lineWidth, int phase, Spark[] sparks) {}

    public ShardTrail(long seed) { random = new Random(seed); }

    public void update(Vec3 pos, Vec3 velocity, float yaw, double now, Options options) {
        if (!Double.isFinite(pos.x) || !Double.isFinite(pos.y) || !Double.isFinite(pos.z) || !Double.isFinite(now)) return;
        if (now < lastTime || (lastPosition != null && lastPosition.distanceTo(pos) > ShardTrailMath.TELEPORT_DISTANCE)) {
            bursts.clear();
            lastSpawn = pos;
            lastSpawnTime = now;
            lastPosition = pos;
            lastTime = now;
            return;
        }
        while (!bursts.isEmpty() && now - bursts.peekFirst().time >= options.life) bursts.removeFirst();
        if (lastSpawn == null) {
            spawn(pos, velocity, yaw, now);
        } else if (lastPosition != null && now > lastTime) {
            // Intersect the current motion segment with both the temporal and spatial emission gates.
            // The bounded catch-up avoids generating a backlog after an unusually long frame.
            double start = lastTime;
            Vec3 from = lastPosition;
            for (int i = 0; i < 8 && now > start; i++) {
                double t = Math.max(0, (lastSpawnTime + ShardTrailMath.interval(options.density) - start) / (now - start));
                if (t > 1) break;
                Vec3 candidate = from.lerp(pos, t);
                if (candidate.distanceTo(lastSpawn) < ShardTrailMath.MIN_SPACING) {
                    if (pos.distanceTo(lastSpawn) < ShardTrailMath.MIN_SPACING) break;
                    double lo = t, hi = 1;
                    for (int j = 0; j < 16; j++) {
                        double mid = (lo + hi) * 0.5;
                        if (from.lerp(pos, mid).distanceTo(lastSpawn) < ShardTrailMath.MIN_SPACING) lo = mid;
                        else hi = mid;
                    }
                    t = hi;
                    candidate = from.lerp(pos, t);
                }
                double born = start + (now - start) * t;
                if (now - born < options.life) spawn(candidate, velocity, yaw, born);
                else {
                    lastSpawn = candidate;
                    lastSpawnTime = born;
                }
                from = candidate;
                start = born;
            }
        }
        lastTime = now;
        lastPosition = pos;
    }

    private void spawn(Vec3 pos, Vec3 velocity, float yaw, double now) {
        Vec3 motion = lastSpawn == null ? velocity : pos.subtract(lastSpawn);
        double horizontal = Math.hypot(motion.x, motion.z);
        Vec3 direction = horizontal > 1e-5 ? new Vec3(motion.x / horizontal, 0, motion.z / horizontal)
                : new Vec3(Math.cos(Math.toRadians(yaw + 90)), 0, Math.sin(Math.toRadians(yaw + 90)));
        double pitch = Math.max(-0.6, Math.min(0.6, motion.y / Math.max(0.05, horizontal)));
        Vec3 side = new Vec3(-direction.z, 0, direction.x);
        double[] p = ShardTrailMath.sampleSurface(random);
        double a = Math.toRadians(-yaw), c = Math.cos(a), s = Math.sin(a);
        Vec3 offset = new Vec3(p[0]*c-p[2]*s, p[1], p[0]*s+p[2]*c);
        double ahead = offset.dot(direction);
        if (ahead > 0) offset = offset.subtract(direction.scale(2*ahead));
        boolean hero = random.nextDouble() < 0.18;
        Vec3 axis = direction.add(0, Math.max(-0.9, Math.min(0.9, pitch + (random.nextDouble()-0.5)*0.7)), 0).normalize();
        Vec3 bend = side.scale((random.nextDouble()-0.5)*0.08).add(0,(random.nextDouble()-0.5)*0.08,0);
        Spark[] sparks = new Spark[4 + random.nextInt(3)];
        for (int i = 0; i < sparks.length; i++) sparks[i] = spark();
        if (bursts.size() >= MAX_BURSTS) bursts.removeFirst();
        bursts.addLast(new Burst(pos, now, direction, offset, axis, side, bend,
                hero ? 1.7 : 0.55+random.nextDouble()*0.5,
                0.07*(hero ? 1.45 : 0.65+random.nextDouble()*0.4), hero ? 1.35f : 1f,
                random.nextDouble()*Math.PI*2, 0.15+random.nextDouble()*0.25,
                (random.nextDouble()-0.3)*0.5,
                (1.7+random.nextDouble()*0.9)*Math.max(0.45,Math.min(1.3,horizontal/0.35)),
                0.04+random.nextDouble()*0.035, phase++ * 73, sparks));
        lastSpawn = pos;
        lastSpawnTime = now;
    }

    private Spark spark() {
        double z = random.nextDouble()*2-1, a = random.nextDouble()*Math.PI*2;
        double r = Math.sqrt(Math.max(0,1-z*z));
        Vec3 normal = new Vec3(r*Math.cos(a),z,r*Math.sin(a));
        Vec3 u = normal.cross(Math.abs(z)<0.9 ? UP : new Vec3(1,0,0)).normalize();
        return new Spark(u, normal.cross(u).normalize(), 0.2+random.nextDouble()*0.1,
                random.nextDouble()*Math.PI*2, (0.5+random.nextDouble()*1.8)*(random.nextBoolean()?1:-1),
                0.014+random.nextDouble()*0.02, random.nextDouble()*0.12, 0.55+random.nextDouble()*0.45,
                0.05+random.nextDouble()*0.05, random.nextDouble()*Math.PI*2);
    }

    public boolean hasBursts() { return !bursts.isEmpty(); }

    int burstCount() { return bursts.size(); }

    public int render(MeshBuilder glow, MeshBuilder sparkMesh, Vec3 camera, double now, Options opt,
                      IntUnaryOperator color, boolean depth, int maskBudget, Vec3 right, Vec3 up) {
        // Newest bursts get the finite shared refraction budget first.
        int masks = 0;
        for (Iterator<Burst> it = bursts.descendingIterator(); it.hasNext();) {
            Burst b = it.next();
            double t = (now-b.time)/opt.life;
            if (t < 0 || t >= 1) continue;
            float env = ShardTrailMath.envelope(t);
            if (env < 0.01f) continue;
            Vec3 origin = b.origin.subtract(b.direction.scale(ShardTrailMath.drift(t)));
            double length = (0.5+opt.length*0.03)*b.length;
            if (!Renderer3D.Culling.isInFrustum(new AABB(origin.x-3,origin.y-3,origin.z-3,
                    origin.x+3,origin.y+4,origin.z+3))) continue;
            Vec3 center = origin.add(b.offset);
            float near = ShardTrailMath.nearFade(center.distanceTo(camera),length);
            int rgb = color.applyAsInt(b.phase);
            if (opt.shards && near > 0) {
                int argb = tint(rgb,opt.tint,env*opt.opacity*near*b.intensity);
                Vec3 previous = null;
                for (int i=0;i<=BEAM_SEGMENTS;i++) {
                    double u = i/(double)BEAM_SEGMENTS;
                    Vec3 point = center.add(b.axis.scale((2*u-1)*length)).add(b.bend.scale(ShardTrailMath.bow(u)));
                    if (previous != null) {
                        double start = (i-1)/(double)BEAM_SEGMENTS;
                        span(glow,previous,point,b.side.scale(b.width),b.side.scale(b.width),start,u,argb);
                        span(glow,previous,point,UP.scale(b.width),UP.scale(b.width),start,u,argb);
                        if (masks < maskBudget && (opt.distortion>0 || opt.reflection>0) && env*near*opt.opacity>0.003f) {
                            Vec3 side = cameraSide(previous,point,camera).scale(b.width*1.5);
                            mask(previous,point,side,side,opt.distortion,opt.reflection,env*near*opt.opacity,depth);
                            masks++;
                        }
                    }
                    previous=point;
                }
                if (opt.sparks && sparkMesh != null) {
                    for (Spark sp : b.sparks) {
                        float alpha = env*opt.opacity*near*ShardTrailMath.clamp((t-sp.born)/0.1)
                                *(1-ShardTrailMath.clamp((t-sp.end+0.2)/0.2));
                        alpha *= 0.82f + 0.18f*(float)Math.sin((now-b.time)*13+sp.phase);
                        if (alpha<0.02f) continue;
                        double angle = (now-b.time)*opt.speed*sp.speed*2*Math.PI+sp.phase;
                        double radius = sp.radius*(0.85+t*0.25);
                        Vec3 p = center.add(sp.u.scale(Math.cos(angle)*radius)).add(sp.v.scale(Math.sin(angle)*radius))
                                .subtract(b.direction.scale(t*t*0.55))
                                .add(Math.sin(angle*0.6+sp.phase)*sp.wobble, Math.sin(angle*0.85)*sp.wobble,
                                        Math.cos(angle*0.7)*sp.wobble);
                        int core=tint(rgb,opt.tint,alpha), halo=tint(rgb,opt.tint*0.55f,alpha*0.36f);
                        billboard(sparkMesh,p,right,up,sp.size*3.4,sp.size*3.4,halo);
                        billboard(sparkMesh,p,right,up,sp.size*1.9,sp.size*1.9,halo);
                        billboard(sparkMesh,p,right,up,sp.size,sp.size,core);
                        Vec3 r = right.scale(Math.cos(sp.rotation)).add(up.scale(Math.sin(sp.rotation)));
                        Vec3 u = up.scale(Math.cos(sp.rotation)).subtract(right.scale(Math.sin(sp.rotation)));
                        billboard(sparkMesh,p,r,u,sp.size*1.5,sp.size*0.2,tint(rgb,opt.tint,alpha*0.5f));
                        billboard(sparkMesh,p,r,u,sp.size*0.2,sp.size*1.5,tint(rgb,opt.tint,alpha*0.5f));
                    }
                }
            }
            if (opt.lines) {
                double growth=ShardTrailMath.clamp(t/0.3), len=(0.5+opt.length*0.03)*b.lineLength*growth;
                Vec3 base=origin.add(0,0.35+0.9*(0.5+0.5*Math.sin(b.linePhase)),0);
                float fade=ShardTrailMath.nearFade(base.distanceTo(camera),len+0.1);
                if (fade<=0 || len<0.001) continue;
                int argb=tint(rgb,opt.tint*0.85f,env*opt.opacity*fade*0.5f);
                Vec3 previous=null, oldSide=null;
                for (int i=0;i<=LINE_SEGMENTS;i++) {
                    double u=i/(double)LINE_SEGMENTS;
                    Vec3 point=base.subtract(b.axis.scale(u*len)).add(b.side.scale(Math.sin(u*Math.PI*1.6+b.linePhase)*b.lineSway))
                            .add(0,ShardTrailMath.bow(u)*b.lineLift,0);
                    if (previous!=null) {
                        Vec3 side=cameraSide(previous,point,camera);
                        double w=b.lineWidth*(0.5+0.5*growth);
                        Vec3 s0=(oldSide==null?side:oldSide).scale(w*Math.max(0.05,ShardTrailMath.bow((i-1)/(double)LINE_SEGMENTS)));
                        Vec3 s1=side.scale(w*Math.max(0.05,ShardTrailMath.bow(u)));
                        span(glow,previous,point,s0,s1,(i-1)/(double)LINE_SEGMENTS,u,argb);
                        if (masks<maskBudget && (opt.distortion>0 || opt.reflection>0) && env*fade*opt.opacity>0.003f) {
                            mask(previous,point,s0.scale(1.5),s1.scale(1.5),opt.distortion,opt.reflection,env*fade*opt.opacity,depth);
                            masks++;
                        }
                        oldSide=side;
                    }
                    previous=point;
                }
            }
        }
        return masks;
    }

    private static Vec3 cameraSide(Vec3 a, Vec3 b, Vec3 camera) {
        Vec3 d=b.subtract(a), n=d.cross(camera.subtract(a));
        if (n.lengthSqr()<1e-10) n=d.cross(UP);
        return n.lengthSqr()<1e-10 ? new Vec3(1,0,0) : n.normalize();
    }

    private static int tint(int color, float amount, float alpha) {
        int mixed=AnimatedRenderColors.mixArgb(0xffffffff,color|0xff000000,amount);
        return (mixed&0xffffff)|(Math.round(255*ShardTrailMath.clamp(alpha*((color>>>24)/255f)))<<24);
    }

    private static void mask(Vec3 a,Vec3 b,Vec3 s0,Vec3 s1,float strength,float reflection,float alpha,boolean depth) {
        WorldPostProcessMasks.glassStrip(MASK,a.subtract(s0),b.subtract(s1),b.add(s1),a.add(s0),
                ShardTrailMath.clamp(strength/3f),0.08f,reflection,alpha,depth);
    }

    private static void span(MeshBuilder mesh,Vec3 a,Vec3 b,Vec3 s0,Vec3 s1,double u0,double u1,int color) {
        quad(mesh,a.subtract(s0),b.subtract(s1),b.add(s1),a.add(s0),u0,u1,color);
    }

    private static void billboard(MeshBuilder mesh,Vec3 center,Vec3 right,Vec3 up,double w,double h,int color) {
        Vec3 r=right.scale(w),u=up.scale(h);
        quad(mesh,center.subtract(r).subtract(u),center.add(r).subtract(u),center.add(r).add(u),center.subtract(r).add(u),0,1,color);
    }

    private static void quad(MeshBuilder mesh,Vec3 a,Vec3 b,Vec3 c,Vec3 d,double u0,double u1,int color) {
        mesh.ensureQuadCapacity();
        int i=mesh.vec3(a.x,a.y,a.z).vec2(u0,1).colorArgb(color).next();
        int j=mesh.vec3(b.x,b.y,b.z).vec2(u1,1).colorArgb(color).next();
        int k=mesh.vec3(c.x,c.y,c.z).vec2(u1,0).colorArgb(color).next();
        int l=mesh.vec3(d.x,d.y,d.z).vec2(u0,0).colorArgb(color).next();
        mesh.quad(i,j,k,l);
    }
}
