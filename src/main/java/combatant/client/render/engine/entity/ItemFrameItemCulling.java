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
import java.util.List;

/**
 * Optional one-face culling for items submitted inside an item frame. The decision is limited to
 * modest, axis-aligned item transforms and never removes faces for nearby block items, unknown
 * contexts or frames whose backing block is not a full occluding wall.
 * Idea and transform direction rules adapted from MoreCulling (GPL-3.0-only).
 */
public final class ItemFrameItemCulling {
    private static final ThreadLocal<Context> CURRENT = new ThreadLocal<>();

    public record Context(boolean frameInvisible, boolean backOccluded,
                          Vec3 cameraPos, double frameX, double frameY, double frameZ) {
        public Vec3 framePosition() {
            return new Vec3(frameX, frameY, frameZ);
        }
    }

    public static final class Scope implements AutoCloseable {
        private final Context previous;
        private boolean closed;

        private Scope(Context previous) {
            this.previous = previous;
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    private ItemFrameItemCulling() {
    }

    public static Scope enter(Context context) {
        Context previous = CURRENT.get();
        CURRENT.set(context);
        return new Scope(previous);
    }

    public static Context current() {
        return CURRENT.get();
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
        if (quadDirection == null || context == null || transform == null) return true;
        boolean canCull = ((!usesBlockLight && !context.frameInvisible()) || context.backOccluded())
                && canCullTransformation(transform);
        if (!canCull) return true;
        if (usesBlockLight && context.cameraPos() != null
                && context.cameraPos().distanceTo(context.framePosition()) <= 3.0) {
            return true;
        }
        Direction excluded = excludedFace(transform);
        return excluded == null || quadDirection != excluded;
    }

    public static ItemQuads filterQuads(ItemQuads quads, boolean usesBlockLight,
                                        ItemTransform transform, Context context) {
        if (quads == null || quads.isEmpty() || context == null) return quads;
        if (!quads.solid().isEmpty()) {
            List<BakedQuad> culledSolid = filterList(quads.solid(), usesBlockLight, transform, context);
            if (quads.translucent().isEmpty()) {
                if (culledSolid == quads.solid()) return quads;
                return new ItemQuads(culledSolid, culledSolid, List.of());
            }
            List<BakedQuad> culledAll = filterList(quads.all(), usesBlockLight, transform, context);
            List<BakedQuad> culledTranslucent = filterList(quads.translucent(), usesBlockLight, transform, context);
            if (culledAll == quads.all() && culledSolid == quads.solid()
                    && culledTranslucent == quads.translucent()) {
                return quads;
            }
            return new ItemQuads(culledAll, culledSolid, culledTranslucent);
        }
        List<BakedQuad> culledQuads = filterList(quads.translucent(), usesBlockLight, transform, context);
        if (culledQuads == quads.translucent()) return quads;
        return new ItemQuads(culledQuads, List.of(), culledQuads);
    }

    private static List<BakedQuad> filterList(List<BakedQuad> quads, boolean usesBlockLight,
                                              ItemTransform transform, Context context) {
        List<BakedQuad> filtered = null;
        for (int index = 0; index < quads.size(); index++) {
            BakedQuad quad = quads.get(index);
            if (!shouldKeepQuad(quad == null ? null : quad.direction(), context, usesBlockLight, transform)) {
                if (filtered == null) {
                    filtered = new ArrayList<>(quads.size());
                    filtered.addAll(quads.subList(0, index));
                }
            } else if (filtered != null) {
                filtered.add(quad);
            }
        }
        return filtered == null ? quads : List.copyOf(filtered);
    }

    private static Direction changeDirectionUsingTransformation(Direction direction, ItemTransform transform) {
        float yRot = transform.rotation().y();
        if (yRot == 0.0f) return direction.getOpposite();
        if (yRot == 90.0f) return direction.getCounterClockWise();
        if (yRot == 270.0f) return direction.getClockWise();
        return direction;
    }
}
