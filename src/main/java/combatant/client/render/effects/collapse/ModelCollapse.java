/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.collapse;

import combatant.client.render.effects.collapse.ModelCollapseCapture.Face;
import combatant.client.render.effects.collapse.ModelCollapseCapture.Snapshot;
import combatant.client.render.effects.collapse.ModelCollapseCapture.Target;
import combatant.client.render.effects.collapse.ModelCollapseCapture.Vertex;
import combatant.client.render.engine.profiler.TracyProfiler;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.engine.world.WorldSurfaceLighting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.*;

public final class ModelCollapse {
    private static final int MAX_TRACKED = 8;
    private static final int MAX_PILES = 8;
    private static final int MAX_PER_PILE = 1800;
    private static final int MAX_TOTAL = 3500;
    private static final int MAX_SHELL_FACES = 16384;
    private static final long USE_NANOS = 1_200_000_000L;
    private static final long TTL_NANOS = 2_500_000_000L;
    private static final long DEAD_WAIT_NANOS = 500_000_000L;
    private static final int[][] CUBE_FACES = {{0,4,6,2},{1,3,7,5},{0,1,5,4},{2,6,7,3},{0,2,3,1},{4,5,7,6}};
    private static final int[][] FACE_NORMALS = {{-1,0,0},{1,0,0},{0,-1,0},{0,1,0},{0,0,-1},{0,0,1}};

    public record Settings(double size, double impulse, double bounce, double life,
                           double waveSeconds, boolean topDown, double range) {}
    private record Pending(Vec3 origin, long time, Settings settings) {}
    private record Piece(Identifier texture, int tint, float u, float v, float half,
                         float ax, float ay, float az, double release) {}
    private record PileFrame(UUID uuid, Vec3 origin, List<Face> shell, Piece[] pieces,
                             double[] transforms, double age, double previousAge, Settings settings,
                             float minY, float maxY) {}

    private final LinkedHashMap<UUID, Snapshot> snapshots = new LinkedHashMap<>();
    private final LinkedHashMap<UUID, Long> attempts = new LinkedHashMap<>();
    private final LinkedHashMap<UUID, Pending> pending = new LinkedHashMap<>();
    private final LinkedHashMap<UUID, DissolveRequest> dissolveRequests = new LinkedHashMap<>();
    private record DissolveRequest(Vec3 origin, long time) {}
    private final ArrayList<Pile> piles = new ArrayList<>();
    private final Random random = new Random();
    private volatile List<PileFrame> published = List.of();
    private volatile long generation;
    private long captureWindow;
    private int windowCaptures;

    public long generation() { return generation; }

    public synchronized void clear() {
        generation++;
        snapshots.clear(); attempts.clear(); pending.clear(); dissolveRequests.clear(); piles.clear();
        published = List.of(); captureWindow = 0; windowCaptures = 0;
    }

    public synchronized boolean wantsDeadCapture(UUID uuid) { return pending.containsKey(uuid) || dissolveRequests.containsKey(uuid); }

    public synchronized boolean requestDissolve(UUID uuid, Vec3 origin) {
        if (dissolveRequests.size() >= MAX_TRACKED || dissolveRequests.containsKey(uuid)) return false;
        dissolveRequests.put(uuid, new DissolveRequest(origin, System.nanoTime()));
        return true;
    }

    public synchronized Snapshot pollDissolve(UUID uuid) {
        DissolveRequest request = dissolveRequests.get(uuid);
        if (request == null) return null;
        Snapshot snapshot = snapshots.get(uuid);
        long now = System.nanoTime();
        if (snapshot != null && now - snapshot.capturedNanos() <= USE_NANOS
                && snapshot.target().origin().distanceToSqr(request.origin()) < 9) {
            dissolveRequests.remove(uuid);
            return snapshot;
        }
        if (now - request.time() > DEAD_WAIT_NANOS) dissolveRequests.remove(uuid);
        return null;
    }

    public synchronized void cancelDissolveRequests() { dissolveRequests.clear(); }
    public synchronized void clearPiles() { pending.clear(); piles.clear(); published = List.of(); }


    public synchronized ModelCollapseCapture.Builder begin(Target target, Matrix4fc matrix, Vec3 camera) {
        if (target == null || target.generation() != generation || camera == null) return null;
        long now = System.nanoTime();
        Snapshot existing = snapshots.get(target.uuid());
        if (target.dead()) {
            boolean needCollapse = pending.containsKey(target.uuid()) && !usable(existing, pending.get(target.uuid()), now);
            DissolveRequest dissolve = dissolveRequests.get(target.uuid());
            boolean needDissolve = dissolve != null && (existing == null || now - existing.capturedNanos() > USE_NANOS
                    || existing.target().origin().distanceToSqr(dissolve.origin()) >= 9);
            if (!needCollapse && !needDissolve) return null;
        }
        long interval = target.dead() ? 30_000_000L : target.danger() ? 100_000_000L : 400_000_000L;
        Long last = attempts.get(target.uuid());
        if (last != null && now-last < interval) return null;
        if (existing == null && snapshots.size() >= MAX_TRACKED) {
            UUID victim = null;
            for (var e : snapshots.entrySet()) {
                if (!wantsDeadCapture(e.getKey()) && (!e.getValue().target().danger() || now-e.getValue().capturedNanos() > USE_NANOS)) {
                    victim = e.getKey(); break;
                }
            }
            if (!target.danger() && !target.dead() || victim == null) return null;
            snapshots.remove(victim);
        }
        if (now-captureWindow >= 16_000_000L) { captureWindow = now; windowCaptures = 0; }
        if (windowCaptures >= 2) return null;
        windowCaptures++;
        attempts.put(target.uuid(), now);
        while (attempts.size() > 32) attempts.remove(attempts.keySet().iterator().next());
        return new ModelCollapseCapture.Builder(target,matrix,camera);
    }

    public synchronized void finish(ModelCollapseCapture.Builder builder) {
        if (builder == null || builder.full()) return;
        Snapshot snapshot = builder.finish(System.nanoTime());
        if (snapshot == null || snapshot.target().generation() != generation) return;
        if (snapshot.target().dead() && !wantsDeadCapture(snapshot.target().uuid())) return;
        if (!snapshots.containsKey(snapshot.target().uuid()) && snapshots.size() >= MAX_TRACKED) return;
        snapshots.remove(snapshot.target().uuid());
        snapshots.put(snapshot.target().uuid(), snapshot);
    }

    public synchronized void confirmDeath(UUID uuid, Vec3 origin, Settings settings) {
        if (pending.containsKey(uuid) || piles.stream().anyMatch(p -> p.uuid.equals(uuid))) return;
        if (pending.size() >= MAX_TRACKED) return;
        pending.put(uuid, new Pending(origin,System.nanoTime(),settings));
    }

    private static boolean usable(Snapshot snapshot, Pending death, long now) {
        return snapshot != null && death != null && now-snapshot.capturedNanos() <= USE_NANOS
                && snapshot.target().origin().distanceToSqr(death.origin()) < 9;
    }

    public boolean hiding(Target target) {
        if (target == null || !target.dead() || target.generation() != generation) return false;
        for (PileFrame frame : published) if (frame.uuid.equals(target.uuid())
                && frame.origin.distanceToSqr(target.origin()) < 9) return true;
        return false;
    }

    public synchronized void tick(ClientLevel level, Vec3 player) {
        try (TracyProfiler.Scope ignored = TracyProfiler.beginZone("kill-effect:collapse-tick")) {
            long now = System.nanoTime();
            snapshots.values().removeIf(s -> now-s.capturedNanos() > TTL_NANOS);
            dissolveRequests.values().removeIf(r -> now-r.time() > DEAD_WAIT_NANOS);
            attempts.values().removeIf(t -> now-t > TTL_NANOS);
            var iterator = pending.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                Pending death = entry.getValue();
                Snapshot snapshot = snapshots.get(entry.getKey());
                if (usable(snapshot,death,now)) {
                    spawn(snapshot, death.settings());
                    snapshots.remove(entry.getKey());
                    iterator.remove();
                } else if (now-death.time() > DEAD_WAIT_NANOS) iterator.remove();
            }
            if (piles.isEmpty()) { published = List.of(); return; }
            CollapseCollision collision = new CollapseCollision(level);
            ArrayList<PileFrame> frames = new ArrayList<>(piles.size());
            for (Iterator<Pile> it = piles.iterator(); it.hasNext();) {
                Pile pile = it.next();
                if (pile.origin.distanceToSqr(player) > Math.pow(pile.settings.range()+24,2)
                        || pile.age >= pile.settings.life()) { it.remove(); continue; }
                pile.tick(collision,level.getMinY()-8);
                if (!pile.hasBodies()) { it.remove(); continue; }
                frames.add(pile.frame());
            }
            published = List.copyOf(frames);
        }
    }

    private void spawn(Snapshot snapshot, Settings settings) {
        if (piles.size() >= MAX_PILES) return;
        int occupied = 0, shellFaces = 0;
        for (Pile pile : piles) {
            occupied += pile.pieces.length;
            if (pile.age < pile.settings.waveSeconds()) shellFaces += pile.shell.size();
        }
        int budget = Math.min(MAX_PER_PILE, MAX_TOTAL-occupied);
        if (budget < 40 || shellFaces+snapshot.faces().size() > MAX_SHELL_FACES) return;
        var samples = CollapseSurface.sample(snapshot.faces(),settings.size(),budget,random);
        if (samples.isEmpty()) return;
        piles.add(new Pile(snapshot,settings,samples,random));
    }

    private static final class Pile {
        final UUID uuid;
        final Vec3 origin;
        final Settings settings;
        List<Face> shell;
        final Piece[] pieces;
        final CollapsePhysics.Body[] bodies;
        final float minY,maxY;
        double age,previousAge;
        int ticks;
        final double[] previous;

        Pile(Snapshot snapshot, Settings settings, List<CollapseSurface.Sample> samples, Random random) {
            uuid = snapshot.target().uuid(); origin = snapshot.target().origin(); this.settings = settings;
            shell = snapshot.faces();
            float[] bounds = CollapseSurface.yBounds(shell);
            minY = bounds[0]; maxY = bounds[1];
            pieces = new Piece[samples.size()]; bodies = new CollapsePhysics.Body[samples.size()];
            previous = new double[samples.size()*4];
            for (int i=0;i<samples.size();i++) {
                var sample = samples.get(i);
                Vertex v = sample.center();
                Vector3f direction = new Vector3f(v.x(),v.y()-(minY+maxY)*0.5f,v.z());
                if (direction.lengthSquared() < 1e-6f) direction.set(0,1,0); else direction.normalize();
                double force = settings.impulse()*(1.1+random.nextDouble()*2.1);
                Vec3 motion = snapshot.target().motion();
                double vx = direction.x*force*0.8+clampMotion(motion.x)*2+(random.nextDouble()-0.5)*settings.impulse()*0.5;
                double vy = direction.y*force*0.45+settings.impulse()*(0.5+random.nextDouble()*1.3)+clampMotion(motion.y);
                double vz = direction.z*force*0.8+clampMotion(motion.z)*2+(random.nextDouble()-0.5)*settings.impulse()*0.5;
                Vector3f axis = new Vector3f(random.nextFloat()*2-1,random.nextFloat()*2-1,random.nextFloat()*2-1);
                if (axis.lengthSquared()<1e-6f) axis.set(0,1,0); else axis.normalize();
                float half = sample.half()*(0.98f+random.nextFloat()*0.12f);
                double release = CollapsePhysics.waveRelease(v.y(),minY,maxY,settings.waveSeconds(),settings.topDown());
                pieces[i] = new Piece(sample.texture(),sample.tint(),v.u(),v.v(),half,axis.x,axis.y,axis.z,release);
                bodies[i] = new CollapsePhysics.Body(origin.x+v.x(),origin.y+v.y(),origin.z+v.z(),half,vx,vy,vz,
                        (random.nextDouble()*2-1)*(3+settings.impulse()*5));
                bodies[i].angle = random.nextDouble() * Math.PI * 2;
                savePrevious(i);
            }
        }
        private static double clampMotion(double x) { return Double.isFinite(x)?Math.max(-2,Math.min(2,x)):0; }
        void savePrevious(int i) {
            var b=bodies[i]; int at=i*4;
            previous[at]=b.x; previous[at+1]=b.y; previous[at+2]=b.z; previous[at+3]=b.angle;
        }
        void tick(CollapseCollision collision,double voidY) {
            ticks++; previousAge=age;
            for(int i=0;i<bodies.length;i++) savePrevious(i);
            for(int step=0;step<3;step++) {
                age+=CollapsePhysics.STEP;
                for(int i=0;i<bodies.length;i++) {
                    var b=bodies[i];
                    if(b.dead) continue;
                    if(!b.released && age>=pieces[i].release) b.release(collision);
                    if(step==0 && ticks%5==0) b.wakeIfUnsupported(collision);
                    b.step(collision,settings.bounce());
                    if(b.y<voidY || !Double.isFinite(b.y)) b.dead=true;
                }
            }
            if(previousAge>=settings.waveSeconds()) shell=List.of();
        }
        boolean hasBodies(){for(var b:bodies)if(!b.dead)return true;return false;}
        PileFrame frame() {
            double[] transforms=new double[bodies.length*8];
            for(int i=0;i<bodies.length;i++) {
                var b=bodies[i];int at=i*8;System.arraycopy(previous,i*4,transforms,at,4);
                transforms[at+4]=b.dead?Double.NaN:b.x;transforms[at+5]=b.y;transforms[at+6]=b.z;transforms[at+7]=b.angle;
            }
            return new PileFrame(uuid,origin,shell,pieces,transforms,age,previousAge,settings,minY,maxY);
        }
    }

    public boolean hasGeometry() { return !published.isEmpty(); }

    public void render(Renderer3D renderer,float tickDelta) {
        List<PileFrame> frames=published;
        if(frames.isEmpty())return;
        WorldSurfaceLighting lighting = WorldSurfaceLighting.capture(Minecraft.getInstance());
        if (lighting == null) return;
        try(TracyProfiler.Scope ignored=TracyProfiler.beginZone("kill-effect:collapse-render")) {
            float delta=Math.max(0,Math.min(1,tickDelta));
            Map<Identifier,MeshBuilder> meshes=new HashMap<>();
            Map<Identifier,int[]> textureSizes=new HashMap<>();
            Vertex[] clipped=new Vertex[6];
            Vector3f normal = new Vector3f();
            Vector3f[] corners=new Vector3f[8];for(int i=0;i<8;i++)corners[i]=new Vector3f();
            for(PileFrame frame:frames) {
                double age=lerp(frame.previousAge,frame.age,delta);
                if(age<frame.settings.waveSeconds() && !frame.shell.isEmpty()) {
                    float progress=(float)(age/frame.settings.waveSeconds());
                    float plane=frame.settings.topDown()?frame.maxY-(frame.maxY-frame.minY)*progress:frame.minY+(frame.maxY-frame.minY)*progress;
                    for(Face face:frame.shell) {
                        int n=CollapseSurface.remaining(face,plane,frame.settings.topDown(),clipped);
                        if(n<3)continue;
                        MeshBuilder mesh=mesh(renderer,lighting,meshes,face.texture());if(mesh==null)continue;
                        mesh.ensureCapacity(n,(n-2)*3);
                        CollapseSurface.normal(face, normal);
                        int tint = face.tint() | 0xFF000000;
                        int base=put(mesh,lighting,frame.origin,clipped[0],tint,normal),last=put(mesh,lighting,frame.origin,clipped[1],tint,normal);
                        for(int k=2;k<n;k++){int next=put(mesh,lighting,frame.origin,clipped[k],tint,normal);mesh.triangle(base,last,next);last=next;}
                    }
                }
                float shrink=(float)CollapsePhysics.shrink(age,frame.settings.life());
                if(shrink<0.001f)continue;
                for(int i=0;i<frame.pieces.length;i++) {
                    Piece p=frame.pieces[i];int at=i*8;double[] t=frame.transforms;
                    if(age<p.release||!Double.isFinite(t[at+4]))continue;
                    MeshBuilder mesh=mesh(renderer,lighting,meshes,p.texture);if(mesh==null)continue;
                    int[] dimensions=textureSizes.computeIfAbsent(p.texture,ModelCollapse::textureSize);
                    float u=texel(p.u,dimensions[0]),v=texel(p.v,dimensions[1]);
                    double x=lerp(t[at],t[at+4],delta),y=lerp(t[at+1],t[at+5],delta),z=lerp(t[at+2],t[at+6],delta);
                    float angle=(float)lerp(t[at+3],t[at+7],delta),half=p.half*shrink;
                    for(int c=0;c<8;c++)corners[c].set((c&1)==0?-half:half,(c&2)==0?-half:half,(c&4)==0?-half:half)
                            .rotateAxis(angle,p.ax,p.ay,p.az);
                    mesh.ensureCapacity(24,36);
                    int light = lighting.light(x, y, z);
                    for(int f=0;f<6;f++){
                        int[] axis = FACE_NORMALS[f];
                        normal.set(axis[0], axis[1], axis[2]).rotateAxis(angle,p.ax,p.ay,p.az);
                        int color=p.tint | 0xFF000000;int[] ids=CUBE_FACES[f];
                        int a=cubeVertex(mesh,corners[ids[0]],x,y,z,u,v,color,normal,light),b=cubeVertex(mesh,corners[ids[1]],x,y,z,u,v,color,normal,light),
                                c=cubeVertex(mesh,corners[ids[2]],x,y,z,u,v,color,normal,light),d=cubeVertex(mesh,corners[ids[3]],x,y,z,u,v,color,normal,light);
                        mesh.quad(a,b,c,d);
                    }
                }
            }
        }
    }
    private static MeshBuilder mesh(Renderer3D r,WorldSurfaceLighting lighting,Map<Identifier,MeshBuilder> meshes,Identifier texture) {
        return meshes.computeIfAbsent(texture,id->lighting.batch(r,id));
    }
    private static int put(MeshBuilder mesh,WorldSurfaceLighting lighting,Vec3 origin,Vertex v,int color,Vector3f normal){
        double x=origin.x+v.x(),y=origin.y+v.y(),z=origin.z+v.z();
        return WorldSurfaceLighting.vertex(mesh,x,y,z,v.u(),v.v(),color,normal,lighting.light(x,y,z));
    }
    private static int cubeVertex(MeshBuilder mesh,Vector3f c,double x,double y,double z,float u,float v,int color,Vector3f normal,int light){
        return WorldSurfaceLighting.vertex(mesh,x+c.x,y+c.y,z+c.z,u,v,color,normal,light);
    }
    private static double lerp(double a,double b,float t){return a+(b-a)*t;}
    private static int[] textureSize(Identifier texture){
        var tex=Minecraft.getInstance().getTextureManager().getTexture(texture);
        var view=tex==null?null:tex.getTextureView();
        return view==null?new int[]{0,0}:new int[]{view.getWidth(0),view.getHeight(0)};
    }
    private static float texel(float v,int size){return size<=0?v:(Math.max(0,Math.min(size-1,(int)Math.floor(v*size)))+0.5f)/size;}
}
