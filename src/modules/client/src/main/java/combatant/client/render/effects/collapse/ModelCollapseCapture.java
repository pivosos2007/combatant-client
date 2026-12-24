/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.collapse;

import combatant.client.mixins.accessors.ModelPartAccessor;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.rendertype.RenderType;
import java.util.IdentityHashMap;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class ModelCollapseCapture {
    public static final int MAX_FACES = 8192;
    private ModelCollapseCapture() {}

    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    public static Scope current() { return CURRENT.get(); }

    public static final class Scope implements AutoCloseable {
        private final Scope previous;
        public final Target target;
        public final Vec3 camera;
        public final boolean hide;
        public Builder builder;
        private final IdentityHashMap<RenderType, Identifier> armorTextures = new IdentityHashMap<>();
        public RuntimeException failure;

        public Scope(Target target, Vec3 camera, boolean hide) {
            previous = CURRENT.get();
            this.target = target;
            this.camera = camera;
            this.hide = hide;
            CURRENT.set(this);
        }

        public void armorTexture(RenderType type, Identifier texture) {
            if (builder != null) armorTextures.put(type, texture);
        }

        public Identifier takeArmorTexture(RenderType type) { return armorTextures.remove(type); }

        public void fail(RuntimeException error) {
            failure = error;
            builder = null;
            armorTextures.clear();
        }

        @Override public void close() {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    public record Target(UUID uuid, int entityId, long generation, Vec3 origin, Vec3 motion,
                         float height, boolean dead, boolean danger) {}

    public interface TargetState {
        Target combatant$getCollapseTarget();
        void combatant$setCollapseTarget(Target target);
    }

    public record Vertex(float x, float y, float z, float u, float v) {
        Vertex mix(Vertex b, float t) {
            return new Vertex(x + (b.x - x) * t, y + (b.y - y) * t, z + (b.z - z) * t,
                    u + (b.u - u) * t, v + (b.v - v) * t);
        }
        double distance(Vertex b) {
            double dx = x - b.x, dy = y - b.y, dz = z - b.z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
    }

    public record Face(Identifier texture, int tint, Vertex a, Vertex b, Vertex c, Vertex d) {
        public boolean triangle() { return d == null; }
    }

    public record Snapshot(Target target, long capturedNanos, List<Face> faces) {
        public Snapshot { faces = List.copyOf(faces); }
    }

    public static final class Builder {
        private final ArrayList<Face> faces = new ArrayList<>();
        private final Vector3f scratch = new Vector3f();
        private final Target target;
        private final Matrix4f frame;
        private final Vec3 camera;

        public Builder(Target target, Matrix4fc pose, Vec3 camera) {
            this.target = target;
            this.camera = camera;
            frame = frameForPose(pose);
        }

        public Matrix4f frame() { return new Matrix4f(frame); }
        public Matrix4f frameForPose(Matrix4fc pose) {
            return new Matrix4f(pose).translateLocal((float)(camera.x - target.origin.x),
                    (float)(camera.y - target.origin.y), (float)(camera.z - target.origin.z));
        }
        public boolean full() { return faces.size() >= MAX_FACES; }

        public Vertex vertex(Matrix4fc transform, float x, float y, float z, float u, float v) {
            transform.transformPosition(x, y, z, scratch);
            return new Vertex(scratch.x, scratch.y, scratch.z, u, v);
        }

        private static boolean valid(Vertex v) {
            return Float.isFinite(v.x) && Float.isFinite(v.y) && Float.isFinite(v.z)
                    && Float.isFinite(v.u) && Float.isFinite(v.v)
                    && Math.abs(v.x) < 32 && Math.abs(v.y) < 32 && Math.abs(v.z) < 32;
        }

        public void face(Identifier texture, int tint, Vertex a, Vertex b, Vertex c, Vertex d) {
            if (full() || texture == null || !valid(a) || !valid(b) || !valid(c)
                    || (d != null && !valid(d))) return;
            if (a.distance(b) < 1e-6 || a.distance(c) < 1e-6) return;
            if (d != null && c.distance(d) < 1e-6) d = null;
            faces.add(new Face(texture, tint, a, b, c, d));
        }

        public Snapshot finish(long now) {
            return faces.isEmpty() ? null : new Snapshot(target, now, faces);
        }

        @SuppressWarnings({"rawtypes", "unchecked"})
        public void vanilla(Model<?> model, Object state, Identifier texture, int tint) {
            vanilla(model, state, texture, tint, frame);
        }

        @SuppressWarnings({"rawtypes", "unchecked"})
        public void vanilla(Model<?> model, Object state, Identifier texture, int tint, Matrix4fc transform) {
            ((Model) model).setupAnim(state);
            part(model.root(), transform, texture, tint, 0);
        }

        private void part(ModelPart part, Matrix4fc parent, Identifier texture, int tint, int depth) {
            if (part == null || !part.visible || full() || depth > 48) return;
            Matrix4f transform = new Matrix4f(parent).translate(part.x / 16f, part.y / 16f, part.z / 16f)
                    .rotateZYX(part.zRot, part.yRot, part.xRot).scale(part.xScale, part.yScale, part.zScale);
            ModelPartAccessor access = (ModelPartAccessor)(Object)part;
            if (!part.skipDraw) {
                for (ModelPart.Cube cube : access.combatant$getCubes()) {
                    for (ModelPart.Polygon polygon : cube.polygons) {
                        if (full()) return;
                        ModelPart.Vertex[] v = polygon.vertices();
                        if (v.length != 4) continue;
                        face(texture, tint, vertex(transform, v[0]), vertex(transform, v[1]),
                                vertex(transform, v[2]), vertex(transform, v[3]));
                    }
                }
            }
            for (ModelPart child : access.combatant$getChildren().values()) {
                if (full()) return;
                part(child, transform, texture, tint, depth + 1);
            }
        }

        private Vertex vertex(Matrix4fc transform, ModelPart.Vertex v) {
            return vertex(transform, v.worldX(), v.worldY(), v.worldZ(), v.u(), v.v());
        }
    }
}
