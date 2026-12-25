/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.core;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector2f;
import org.joml.Vector2fc;

import java.util.Objects;

/** Primary world view capture, published on the render thread. */
public enum CombatantWorldMatrices {
    ;
    public enum Projection {
        RENDER, UNJITTERED_RENDER, FRUSTUM
    }

    private static @Nullable Snapshot current;
    private static int version;

    public static void reset() {
        version++;
        current = null;
    }

    public static void capture(Matrix4fc positionMatrix, Matrix4fc renderProjectionMatrix, Matrix4fc frustumProjectionMatrix) {
        capture(positionMatrix, renderProjectionMatrix, frustumProjectionMatrix, null);
    }

    public static void capture(Matrix4fc positionMatrix, Matrix4fc renderProjectionMatrix, Matrix4fc frustumProjectionMatrix, Vec3 cameraPos) {
        capture(positionMatrix, renderProjectionMatrix, renderProjectionMatrix, frustumProjectionMatrix, null, cameraPos);
    }

    public static void capture(Matrix4fc positionMatrix, Matrix4fc renderProjectionMatrix,
                               Matrix4fc unjitteredRenderProjectionMatrix, Matrix4fc frustumProjectionMatrix,
                               Vector2fc jitterPixels, Vec3 cameraPos) {
        version++;
        if (!finite(positionMatrix) || !finite(renderProjectionMatrix) || !finite(unjitteredRenderProjectionMatrix)
                || !finite(frustumProjectionMatrix)
                || (jitterPixels != null && (!Float.isFinite(jitterPixels.x()) || !Float.isFinite(jitterPixels.y())))
                || !finite(cameraPos)) {
            current = null;
            return;
        }
        Matrix4f render = new Matrix4f(renderProjectionMatrix);
        Matrix4f unjittered = renderProjectionMatrix == unjitteredRenderProjectionMatrix
                ? render : new Matrix4f(unjitteredRenderProjectionMatrix);
        Matrix4f frustum = frustumProjectionMatrix == renderProjectionMatrix ? render
                : frustumProjectionMatrix == unjitteredRenderProjectionMatrix ? unjittered
                : new Matrix4f(frustumProjectionMatrix);
        current = new Snapshot(version, new Matrix4f(positionMatrix), render, unjittered, frustum,
                jitterPixels == null ? new Vector2f() : new Vector2f(jitterPixels), cameraPos);
    }

    public static void capturePosition(Matrix4fc positionMatrix, Vec3 cameraPos) {
        Snapshot previous = current;
        if (previous == null || positionMatrix == null) return;
        if (!finite(positionMatrix) || !finite(cameraPos)) {
            reset();
            return;
        }
        Vec3 origin = cameraPos != null ? cameraPos : previous.cameraPosition;
        if (previous.position.equals(positionMatrix, 0.0f) && Objects.equals(origin, previous.cameraPosition)) return;
        current = new Snapshot(++version, new Matrix4f(positionMatrix), previous.renderProjection,
                previous.unjitteredProjection, previous.frustumProjection, previous.jitterPixels, origin);
    }

    private static boolean finite(Matrix4fc value) {
        return value != null && value.isFinite();
    }

    private static boolean finite(Vec3 origin) {
        return origin == null || (Double.isFinite(origin.x) && Double.isFinite(origin.y) && Double.isFinite(origin.z));
    }

    public static int version() { return version; }
    public static boolean isValid() { return current != null; }

    /** Returns the current immutable capture, or null before a valid world view is published. */
    public static @Nullable Snapshot snapshot() { return current; }

    public static Matrix4f positionMatrix() {
        return current != null ? current.copyPosition(new Matrix4f()) : null;
    }

    public static Matrix4f renderProjectionMatrix() {
        return current != null ? current.copyProjection(Projection.RENDER, new Matrix4f()) : null;
    }

    public static Matrix4f unjitteredRenderProjectionMatrix() {
        return current != null ? current.copyProjection(Projection.UNJITTERED_RENDER, new Matrix4f()) : null;
    }

    public static Matrix4f frustumProjectionMatrix() {
        return current != null ? current.copyProjection(Projection.FRUSTUM, new Matrix4f()) : null;
    }

    public static Vector2f jitterPixels() {
        return current != null ? current.copyJitterPixels(new Vector2f()) : new Vector2f();
    }

    public static @Nullable Vec3 cameraPosition() {
        return current != null ? current.cameraPosition() : null;
    }

    /**
     * Immutable primary view inputs, safe to retain beyond the capture revision.
     * Matrices use JOML column-vector conventions; VP maps camera-relative coordinates to clip space.
     * Subtract the double-precision camera origin before converting world coordinates to floats.
     * Derived matrices are computed on demand and never exposed as mutable backing objects.
     */
    public static final class Snapshot {
        private final int revision;
        private final Matrix4f position;
        private final Matrix4f renderProjection;
        private final Matrix4f unjitteredProjection;
        private final Matrix4f frustumProjection;
        private final Vector2f jitterPixels;
        private final Vec3 cameraPosition;
        private volatile Derived renderDerived;
        private volatile Derived unjitteredDerived;
        private volatile Derived frustumDerived;

        private Snapshot(int revision, Matrix4f position, Matrix4f renderProjection,
                         Matrix4f unjitteredProjection, Matrix4f frustumProjection,
                         Vector2f jitterPixels, Vec3 cameraPosition) {
            this.revision = revision;
            this.position = position;
            this.renderProjection = renderProjection;
            this.unjitteredProjection = unjitteredProjection;
            this.frustumProjection = frustumProjection;
            this.jitterPixels = jitterPixels;
            this.cameraPosition = cameraPosition;
        }

        public int revision() { return revision; }
        public @Nullable Vec3 cameraPosition() { return cameraPosition; }

        public Matrix4f copyPosition(Matrix4f destination) { return destination.set(position); }
        public Vector2f copyJitterPixels(Vector2f destination) { return destination.set(jitterPixels); }
        public Matrix4f copyProjection(Projection variant, Matrix4f destination) {
            return destination.set(projection(variant));
        }

        /** Returns false without modifying destination if the derived matrix is non-finite. */
        public boolean copyViewProjection(Projection variant, Matrix4f destination) {
            Matrix4f matrix = derived(variant).viewProjection;
            if (matrix == null) return false;
            destination.set(matrix);
            return true;
        }

        /** Returns false without modifying destination for singular or non-finite transforms. */
        public boolean copyInverseViewProjection(Projection variant, Matrix4f destination) {
            Matrix4f matrix = derived(variant).inverse();
            if (matrix == null) return false;
            destination.set(matrix);
            return true;
        }

        private Matrix4f projection(Projection variant) {
            return switch (variant) {
                case RENDER -> renderProjection;
                case UNJITTERED_RENDER -> unjitteredProjection;
                case FRUSTUM -> frustumProjection;
            };
        }

        private Derived cached(Projection variant) {
            return switch (variant) {
                case RENDER -> renderDerived;
                case UNJITTERED_RENDER -> unjitteredDerived;
                case FRUSTUM -> frustumDerived;
            };
        }

        private Derived derived(Projection variant) {
            Matrix4f source = projection(variant);
            if (source == renderProjection) variant = Projection.RENDER;
            else if (source == unjitteredProjection) variant = Projection.UNJITTERED_RENDER;
            Derived result = cached(variant);
            if (result != null) return result;
            synchronized (this) {
                result = cached(variant);
                if (result != null) return result;
                Matrix4f matrix = source.mul(position, new Matrix4f());
                result = new Derived(matrix.isFinite() ? matrix : null);
                switch (variant) {
                    case RENDER -> renderDerived = result;
                    case UNJITTERED_RENDER -> unjitteredDerived = result;
                    case FRUSTUM -> frustumDerived = result;
                }
                return result;
            }
        }
    }

    private static final class Derived {
        private final Matrix4f viewProjection;
        private Matrix4f inverse;
        private volatile boolean inverseComputed;

        private Derived(Matrix4f viewProjection) { this.viewProjection = viewProjection; }

        private Matrix4f inverse() {
            if (!inverseComputed) {
                synchronized (this) {
                    if (!inverseComputed) {
                        if (viewProjection != null) {
                            float determinant = viewProjection.determinant();
                            if (Float.isFinite(determinant) && determinant != 0.0f) {
                                Matrix4f value = viewProjection.invert(new Matrix4f());
                                if (value.isFinite()) inverse = value;
                            }
                        }
                        inverseComputed = true;
                    }
                }
            }
            return inverse;
        }
    }
}
