/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Immutable placement of a schematic in integer block coordinates. Local coordinates are mirrored,
 * rotated about local zero, then translated by the origin. No world or schematic bounds are checked.
 * Coordinate arithmetic uses {@code int}; callers must keep intermediate coordinates in range.
 *
 * @param origin the world position of local zero; {@code null} selects {@link BlockPos#ZERO},
 *               and mutable positions are copied
 * @param rotation the horizontal rotation after mirroring; {@code null} selects {@link Rotation#NONE}
 * @param mirror the horizontal reflection before rotation; {@code null} selects {@link Mirror#NONE}
 */
public record SchematicPlacement(BlockPos origin, Rotation rotation, Mirror mirror) {

    public SchematicPlacement {
        origin = origin == null ? BlockPos.ZERO : origin.immutable();
        rotation = rotation == null ? Rotation.NONE : rotation;
        mirror = mirror == null ? Mirror.NONE : mirror;
    }

    public static SchematicPlacement at(BlockPos origin) {
        return new SchematicPlacement(origin, Rotation.NONE, Mirror.NONE);
    }

    public SchematicPlacement withOrigin(BlockPos newOrigin) {
        return new SchematicPlacement(newOrigin, rotation, mirror);
    }

    public SchematicPlacement rotatedClockwise() {
        return new SchematicPlacement(origin, rotation.getRotated(Rotation.CLOCKWISE_90), mirror);
    }

    /**
     * Advances the reflection from none to left-right to front-back and back to none,
     * without changing the rotation or origin.
     *
     * @return the new placement
     */
    public SchematicPlacement withNextMirror() {
        Mirror next = switch (mirror) {
            case NONE -> Mirror.LEFT_RIGHT;
            case LEFT_RIGHT -> Mirror.FRONT_BACK;
            case FRONT_BACK -> Mirror.NONE;
        };
        return new SchematicPlacement(origin, rotation, next);
    }

    /**
     * Returns the world x coordinate after the horizontal transform and translation.
     *
     * @param x local x in blocks
     * @param z local z in blocks
     * @return world x in blocks
     */
    public int worldX(int x, int z) {
        return origin.getX() + rotatedX(mirroredX(x), mirroredZ(z));
    }

    /**
     * Translates local height independently of horizontal rotation or reflection.
     *
     * @param y local y in blocks
     * @return world y in blocks
     */
    public int worldY(int y) {
        return origin.getY() + y;
    }

    /**
     * Returns the world z coordinate after the horizontal transform and translation.
     *
     * @param x local x in blocks
     * @param z local z in blocks
     * @return world z in blocks
     */
    public int worldZ(int x, int z) {
        return origin.getZ() + rotatedZ(mirroredX(x), mirroredZ(z));
    }

    /**
     * Transforms a local block position into a caller-owned mutable position.
     *
     * @param x local x in blocks
     * @param y local y in blocks
     * @param z local z in blocks
     * @param out the non-null position to overwrite
     * @return {@code out}, not a detached copy
     */
    public BlockPos.MutableBlockPos toWorld(int x, int y, int z, BlockPos.MutableBlockPos out) {
        return out.set(worldX(x, z), worldY(y), worldZ(x, z));
    }

    /**
     * Transforms a local block position into a new immutable world position.
     *
     * @param x local x in blocks
     * @param y local y in blocks
     * @param z local z in blocks
     * @return the transformed position
     */
    public BlockPos toWorld(int x, int y, int z) {
        return new BlockPos(worldX(x, z), worldY(y), worldZ(x, z));
    }

    /**
     * Inverts the horizontal placement to obtain local x; the rotation is undone before the mirror.
     *
     * @param worldX absolute world x in blocks
     * @param worldZ absolute world z in blocks
     * @return local x in blocks, possibly outside the schematic
     */
    public int localX(int worldX, int worldZ) {
        int dx = worldX - origin.getX();
        int dz = worldZ - origin.getZ();
        return mirroredX(unrotatedX(dx, dz));
    }

    /**
     * Returns the local height without applying a horizontal transform.
     *
     * @param worldY absolute world y in blocks
     * @return height relative to the origin in blocks, possibly outside the schematic
     */
    public int localY(int worldY) {
        return worldY - origin.getY();
    }

    /**
     * Inverts the horizontal placement to obtain local z; the rotation is undone before the mirror.
     *
     * @param worldX absolute world x in blocks
     * @param worldZ absolute world z in blocks
     * @return local z in blocks, possibly outside the schematic
     */
    public int localZ(int worldX, int worldZ) {
        int dx = worldX - origin.getX();
        int dz = worldZ - origin.getZ();
        return mirroredZ(unrotatedZ(dx, dz));
    }

    /**
     * Applies the same mirror-then-rotation order to a block state's orientation-dependent properties.
     *
     * @param state the local block state, or {@code null}
     * @return the transformed state, or {@code null} for a null input
     */
    public BlockState transform(BlockState state) {
        return state == null ? null : state.mirror(mirror).rotate(rotation);
    }

    /**
     * Computes the inclusive world-space bounding box of a local box starting at zero.
     * The two opposite horizontal corners suffice because the transform only permutes and negates axes.
     * Dimensions must be positive; this method does not validate them.
     *
     * @param sizeX local width in blocks
     * @param sizeY local height in blocks
     * @param sizeZ local depth in blocks
     * @return a new six-element array in the order {@code minX, minY, minZ, maxX, maxY, maxZ}
     */
    public int[] worldBounds(int sizeX, int sizeY, int sizeZ) {
        int ax = worldX(0, 0), az = worldZ(0, 0);
        int bx = worldX(sizeX - 1, sizeZ - 1), bz = worldZ(sizeX - 1, sizeZ - 1);
        return new int[]{
                Math.min(ax, bx), origin.getY(), Math.min(az, bz),
                Math.max(ax, bx), origin.getY() + sizeY - 1, Math.max(az, bz)};
    }

    private int mirroredX(int x) {
        return mirror == Mirror.FRONT_BACK ? -x : x;
    }

    private int mirroredZ(int z) {
        return mirror == Mirror.LEFT_RIGHT ? -z : z;
    }

    private int rotatedX(int x, int z) {
        return switch (rotation) {
            case NONE -> x;
            case CLOCKWISE_90 -> -z;
            case CLOCKWISE_180 -> -x;
            case COUNTERCLOCKWISE_90 -> z;
        };
    }

    private int rotatedZ(int x, int z) {
        return switch (rotation) {
            case NONE -> z;
            case CLOCKWISE_90 -> x;
            case CLOCKWISE_180 -> -z;
            case COUNTERCLOCKWISE_90 -> -x;
        };
    }

    private int unrotatedX(int dx, int dz) {
        return switch (rotation) {
            case NONE -> dx;
            case CLOCKWISE_90 -> dz;
            case CLOCKWISE_180 -> -dx;
            case COUNTERCLOCKWISE_90 -> -dz;
        };
    }

    private int unrotatedZ(int dx, int dz) {
        return switch (rotation) {
            case NONE -> dz;
            case CLOCKWISE_90 -> -dx;
            case CLOCKWISE_180 -> -dz;
            case COUNTERCLOCKWISE_90 -> dx;
        };
    }
}
