/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.SectionPos;

/**
 * Immutable, world-space snapshot of opaque full-cube occupancy used by background ray jobs.
 * Missing section keys mean the section contents are unknown, which callers must treat as
 * fail-open. The section map is published once and never mutated afterwards.
 */
public final class OcclusionWorld {
    public enum CellState {
        TRANSPARENT,
        OPAQUE,
        UNKNOWN
    }

    public enum BrickState {
        EMPTY,
        MIXED,
        FULL,
        UNKNOWN
    }

    public static final OcclusionWorld EMPTY = new OcclusionWorld(0L, new Long2ObjectOpenHashMap<>());

    private final long generation;
    private final Long2ObjectMap<OcclusionSection> sections;
    private final int sectionCount;

    /**
     * Takes ownership of {@code sections}. The map must not be modified after construction.
     */
    public OcclusionWorld(long generation, Long2ObjectOpenHashMap<OcclusionSection> sections) {
        if (sections == null) throw new IllegalArgumentException("section map is required");
        this.generation = generation;
        this.sections = sections;
        this.sectionCount = sections.size();
    }

    public long generation() {
        return generation;
    }

    public int sectionCount() {
        return sectionCount;
    }

    /** Returns the shared empty snapshot for an all-air section, or null when unknown. */
    public OcclusionSection section(int sectionX, int sectionY, int sectionZ) {
        return sections.get(sectionKey(sectionX, sectionY, sectionZ));
    }

    public CellState stateAt(int blockX, int blockY, int blockZ) {
        OcclusionSection section = sections.get(sectionKey(
                blockX >> 4, blockY >> 4, blockZ >> 4));
        if (section == null) return CellState.UNKNOWN;
        return section.isOpaque(blockX & 15, blockY & 15, blockZ & 15)
                ? CellState.OPAQUE : CellState.TRANSPARENT;
    }

    /** Returns the conservative state of a 4x4x4-block brick of the shared hierarchy. */
    public BrickState brickState(int brickX, int brickY, int brickZ) {
        OcclusionSection section = sections.get(sectionKey(
                brickX >> 2, brickY >> 2, brickZ >> 2));
        if (section == null) return BrickState.UNKNOWN;
        if (section.isEmpty()) return BrickState.EMPTY;
        long mask = section.brickMask(brickIndex(brickX, brickY, brickZ));
        if (mask == 0L) return BrickState.EMPTY;
        return mask == -1L ? BrickState.FULL : BrickState.MIXED;
    }

    /** Local 64-bit block mask of a MIXED brick; empty or unknown bricks return zero. */
    public long brickMask(int brickX, int brickY, int brickZ) {
        OcclusionSection section = sections.get(sectionKey(
                brickX >> 2, brickY >> 2, brickZ >> 2));
        if (section == null || section.isEmpty()) return 0L;
        return section.brickMask(brickIndex(brickX, brickY, brickZ));
    }

    private static int brickIndex(int brickX, int brickY, int brickZ) {
        return (brickX & 3) | ((brickZ & 3) << 2) | ((brickY & 3) << 4);
    }

    /** Uses Minecraft's section packing so coordinates across the full world range stay distinct. */
    public static long sectionKey(int sectionX, int sectionY, int sectionZ) {
        return SectionPos.asLong(sectionX, sectionY, sectionZ);
    }
}
