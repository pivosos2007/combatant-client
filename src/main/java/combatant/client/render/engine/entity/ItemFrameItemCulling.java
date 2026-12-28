/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.entity;

import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Optional one-face culling for items submitted inside an item frame. The decision is limited to
 * modest, axis-aligned item transforms and never removes faces for nearby block items, unknown
 * contexts or frames whose backing block is not a full occluding wall.
 * Idea and transform direction rules adapted from MoreCulling (GPL-3.0-only).
 */
public final class ItemFrameItemCulling {
    private static final ThreadLocal<FramePool> CURRENT = ThreadLocal.withInitial(FramePool::new);
    private static final ThreadLocal<ArrayList<BakedQuad>> FILTER_SCRATCH = ThreadLocal.withInitial(ArrayList::new);

    /** Immutable-style value object retained for direct callers and tests. */
    public static final class Context {
        private boolean frameInvisible;
        private boolean backOccluded;
        private Vec3 cameraPos;
        private double frameX;
        private double frameY;
        private double frameZ;

        public Context(boolean frameInvisible, boolean backOccluded,
                       Vec3 cameraPos, double frameX, double frameY, double frameZ) {
            set(frameInvisible, backOccluded, cameraPos, frameX, frameY, frameZ);
        }

        void set(boolean frameInvisible, boolean backOccluded,
                 Vec3 cameraPos, double frameX, double frameY, double frameZ) {
            this.frameInvisible = frameInvisible;
            this.backOccluded = backOccluded;
            this.cameraPos = cameraPos;
            this.frameX = frameX;
            this.frameY = frameY;
            this.frameZ = frameZ;
        }

        public boolean frameInvisible() { return frameInvisible; }
        public boolean backOccluded() { return backOccluded; }
        public Vec3 cameraPos() { return cameraPos; }
        public double frameX() { return frameX; }
        public double frameY() { return frameY; }
        public double frameZ() { return frameZ; }

        public Vec3 framePosition() {
            return new Vec3(frameX, frameY, frameZ);
        }

        boolean cameraWithin(double distance) {
            if (cameraPos == null) return false;
            double dx = cameraPos.x() - frameX;
            double dy = cameraPos.y() - frameY;
            double dz = cameraPos.z() - frameZ;
            return dx * dx + dy * dy + dz * dz <= distance * distance;
        }
    }

    public static final class Scope implements AutoCloseable {
        private final boolean pushed;
        private boolean closed;

        private Scope(boolean pushed) {
            this.pushed = pushed;
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            if (pushed) pop();
        }
    }

    private static final class FramePool {
        private Context[] frames = new Context[4];
        private int depth;

        Context frame(int index) {
            if (index >= frames.length) frames = Arrays.copyOf(frames, frames.length * 2);
            Context context = frames[index];
            if (context == null) {
                context = new Context(false, false, null, 0.0, 0.0, 0.0);
                frames[index] = context;
            }
            return context;
        }
    }

    private ItemFrameItemCulling() {
    }

    /** Compatibility entry point for callers that already have a {@link Context} value. */
    public static Scope enter(Context context) {
        if (context == null) return new Scope(false);
        push(context.frameInvisible, context.backOccluded, context.cameraPos,
                context.frameX, context.frameY, context.frameZ);
        return new Scope(true);
    }

    /** Pushes a reusable context frame without allocating; pair every call with {@link #pop()}. */
    public static void push(boolean frameInvisible, boolean backOccluded, Vec3 cameraPos,
                            double frameX, double frameY, double frameZ) {
        FramePool pool = CURRENT.get();
        pool.frame(pool.depth++).set(frameInvisible, backOccluded, cameraPos, frameX, frameY, frameZ);
    }

    /** Pops the innermost context frame. Extra pops are ignored. */
    public static void pop() {
        FramePool pool = CURRENT.get();
        if (pool.depth > 0) pool.depth--;
    }

    /** Returns the borrowed active context, or null outside an item-frame submission. */
    public static Context current() {
        FramePool pool = CURRENT.get();
        return pool.depth == 0 ? null : pool.frames[pool.depth - 1];
    }

    public static boolean isBackOccluded(BlockState behindState, Direction facing) {
        if (behindState == null || facing == null || facing.getAxis().isVertical()) return false;
        return behindState.canOcclude() && behindState.getFaceOcclusionShape(facing) == Shapes.block();
    }

    public static boolean canCullTransformation(ItemTransform transform) {
        if (transform == null) return false;
        if (transform.scale().x() > 1.0f || transform.scale().y() > 1.0f || transform.scale().z() > 1.0f) {
            return false;
        }
        if (transform.rotation().x() % 90.0f != 0.0f
                || transform.rotation().z() % 90.0f != 0.0f
                || transform.rotation().y() % 90.0f != 0.0f) {
            return false;
        }
        return transform.translation().x() == 0.0f
                && transform.translation().y() == 0.0f
                && transform.translation().z() == 0.0f;
    }

    public static Direction excludedFace(ItemTransform transform) {
        if (transform == null) return null;
        boolean mirrored = transform.scale().x() < 0.0f;
        Direction base = mirrored ? Direction.SOUTH : Direction.NORTH;
        return changeDirectionUsingTransformation(base, transform);
    }

    public static boolean shouldKeepQuad(Direction quadDirection, Context context,
                                         boolean usesBlockLight, ItemTransform transform) {
        if (quadDirection == null) return true;
        Direction excluded = excludedFaceForFiltering(usesBlockLight, transform, context);
        return excluded == null || quadDirection != excluded;
    }

    private static Direction excludedFaceForFiltering(boolean usesBlockLight,
                                                      ItemTransform transform,
                                                      Context context) {
        if (context == null || transform == null) return null;
        boolean canCull = ((!usesBlockLight && !context.frameInvisible()) || context.backOccluded())
                && canCullTransformation(transform);
        if (!canCull) return null;
        if (usesBlockLight && context.cameraWithin(3.0)) return null;
        return excludedFace(transform);
    }

    public static ItemQuads filterQuads(ItemQuads quads, boolean usesBlockLight,
                                        ItemTransform transform, Context context) {
        if (quads == null || quads.isEmpty() || context == null) return quads;
        Direction excluded = excludedFaceForFiltering(usesBlockLight, transform, context);
        if (excluded == null) return quads;
        if (!quads.solid().isEmpty()) {
            List<BakedQuad> culledSolid = filterList(quads.solid(), excluded);
            if (quads.translucent().isEmpty()) {
                if (culledSolid == quads.solid()) return quads;
                return new ItemQuads(culledSolid, culledSolid, List.of());
            }
            List<BakedQuad> culledAll = filterList(quads.all(), excluded);
            List<BakedQuad> culledTranslucent = filterList(quads.translucent(), excluded);
            if (culledAll == quads.all() && culledSolid == quads.solid()
                    && culledTranslucent == quads.translucent()) {
                return quads;
            }
            return new ItemQuads(culledAll, culledSolid, culledTranslucent);
        }
        List<BakedQuad> culledQuads = filterList(quads.translucent(), excluded);
        if (culledQuads == quads.translucent()) return quads;
        return new ItemQuads(culledQuads, List.of(), culledQuads);
    }

    private static List<BakedQuad> filterList(List<BakedQuad> quads, Direction excluded) {
        if (quads.isEmpty()) return quads;
        ArrayList<BakedQuad> filtered = null;
        try {
            for (int index = 0; index < quads.size(); index++) {
                BakedQuad quad = quads.get(index);
                if (quad != null && quad.direction() == excluded) {
                    if (filtered == null) {
                        filtered = FILTER_SCRATCH.get();
                        filtered.clear();
                        for (int prefix = 0; prefix < index; prefix++) {
                            filtered.add(quads.get(prefix));
                        }
                    }
                    continue;
                }
                if (filtered != null) filtered.add(quad);
            }
            if (filtered == null) return quads;
            return filtered.isEmpty() ? List.of() : List.copyOf(filtered);
        } finally {
            if (filtered != null) filtered.clear();
        }
    }

    private static Direction changeDirectionUsingTransformation(Direction direction, ItemTransform transform) {
        float yRot = transform.rotation().y();
        if (yRot == 0.0f) return direction.getOpposite();
        if (yRot == 90.0f) return direction.getCounterClockWise();
        if (yRot == 270.0f) return direction.getClockWise();
        return direction;
    }
}
