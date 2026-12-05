/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Detached block-content facts for a caller-selected region. Safe to read on any thread
 * after normal JVM publication. Neither this object nor its payloads retain a level,
 * entity, palette, block state or mutable position. Air and fluid presence are content
 * facts, NOT proofs of collision clearance, liquid height, or safe movement.
 */
public final class WorldBlockSnapshot {
    public enum Coverage { COMPLETE, PARTIAL_UNAVAILABLE, BUDGET_EXHAUSTED, UNSUPPORTED_DEBUG_WORLD }
    public enum Fact { NON_AIR, FLUID }
    public enum Presence { PRESENT, ABSENT, UNKNOWN }
    public enum Cell { UNKNOWN, AIR, NON_AIR, AIR_WITH_FLUID, NON_AIR_WITH_FLUID }

    /** Inclusive block bounds, not a radius. The capture never exposes cells outside these bounds. */
    public record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public Bounds {
            if (minX > maxX || minY > maxY || minZ > maxZ
                    || !valid(minX) || !valid(minY) || !valid(minZ)
                    || !valid(maxX) || !valid(maxY) || !valid(maxZ)) {
                throw new IllegalArgumentException("Invalid snapshot bounds");
            }
        }

        private static boolean valid(int value) { return Math.abs((long) value) <= Level.MAX_LEVEL_SIZE; }

        boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        boolean contains(Bounds other) {
            return contains(other.minX, other.minY, other.minZ) && contains(other.maxX, other.maxY, other.maxZ);
        }

        Bounds intersectHeight(int minHeight, int maxHeight) {
            int low = Math.max(minY, minHeight), high = Math.min(maxY, maxHeight);
            return low > high ? null : new Bounds(minX, low, minZ, maxX, high, maxZ);
        }

        boolean intersectsSection(int x, int y, int z) {
            return x >= minX >> 4 && x <= maxX >> 4 && y >= minY >> 4 && y <= maxY >> 4
                    && z >= minZ >> 4 && z <= maxZ >> 4;
        }

        long sectionCount() {
            long width = (long) (maxX >> 4) - (minX >> 4) + 1;
            long height = (long) (maxY >> 4) - (minY >> 4) + 1;
            long depth = (long) (maxZ >> 4) - (minZ >> 4) + 1;
            // Only used for comparisons with actual map/visit counts. Saturation cannot
            // turn an incomplete region into a complete one.
            if (width > Long.MAX_VALUE / height || width * height > Long.MAX_VALUE / depth) return Long.MAX_VALUE;
            return width * height * depth;
        }
    }

    record Section(WorldBlockQueries.SectionRevision revision, Payload payload) { }

    private final WorldObservationStamp observation;
    private final Bounds bounds;
    private final Bounds inHeightBounds;
    private final Coverage coverage;
    private final int visitedSections;
    private final Map<Long, Section> sections;
    private final WorldBlockQueries.RegionDependencies dependencies;

    WorldBlockSnapshot(WorldObservationStamp observation, Bounds bounds, Bounds inHeightBounds, Coverage coverage,
                       int visitedSections, Map<Long, Section> sections) {
        this.observation = observation;
        this.bounds = bounds;
        this.inHeightBounds = inHeightBounds;
        this.coverage = coverage;
        this.visitedSections = visitedSections;
        this.sections = Map.copyOf(sections);
        List<WorldBlockQueries.SectionRevision> versions = new ArrayList<>(sections.size());
        for (Section section : this.sections.values()) versions.add(section.revision());
        versions.sort(Comparator.comparingLong(WorldBlockQueries.SectionRevision::sectionKey));
        this.dependencies = new WorldBlockQueries.RegionDependencies(observation.worldEpoch(), versions);
    }

    public WorldObservationStamp observation() { return observation; }
    public Bounds bounds() { return bounds; }
    public Coverage coverage() { return coverage; }
    public int visitedSections() { return visitedSections; }
    public int capturedSections() { return sections.size(); }
    public WorldBlockQueries.RegionDependencies dependencies() { return dependencies; }

    public Cell cell(int x, int y, int z) {
        if (inHeightBounds == null || !inHeightBounds.contains(x, y, z)) return Cell.UNKNOWN;
        Section section = sections.get(SectionPos.asLong(x >> 4, y >> 4, z >> 4));
        if (section == null) return Cell.UNKNOWN;
        return section.payload().cell(x & 15, y & 15, z & 15);
    }

    /** A positive fact is valid even with partial coverage. ABSENT requires every requested cell. */
    public Presence any(Bounds query, Fact fact) {
        Objects.requireNonNull(query);
        Objects.requireNonNull(fact);
        if (!bounds.contains(query) || inHeightBounds == null) return Presence.UNKNOWN;
        Bounds inHeight = query.intersectHeight(inHeightBounds.minY(), inHeightBounds.maxY());
        if (inHeight == null) return Presence.UNKNOWN;
        boolean outsideHeight = !inHeight.equals(query);
        query = inHeight;
        long needed = query.sectionCount();
        if (needed <= sections.size()) {
            boolean missing = outsideHeight;
            for (int x = query.minX() >> 4; x <= query.maxX() >> 4; x++) {
                for (int z = query.minZ() >> 4; z <= query.maxZ() >> 4; z++) {
                    for (int y = query.minY() >> 4; y <= query.maxY() >> 4; y++) {
                        Section section = sections.get(SectionPos.asLong(x, y, z));
                        if (section == null) missing = true;
                        else if (matches(section, query, fact, x, y, z)) return Presence.PRESENT;
                    }
                }
            }
            return missing ? Presence.UNKNOWN : Presence.ABSENT;
        }
        // A wide partial request must not enumerate billions of missing sections.
        for (var entry : sections.entrySet()) {
            long key = entry.getKey();
            int x = SectionPos.x(key), y = SectionPos.y(key), z = SectionPos.z(key);
            if (query.intersectsSection(x, y, z) && matches(entry.getValue(), query, fact, x, y, z)) {
                return Presence.PRESENT;
            }
        }
        return Presence.UNKNOWN;
    }

    private static boolean matches(Section section, Bounds query, Fact fact, int sx, int sy, int sz) {
        int x = sx << 4, y = sy << 4, z = sz << 4;
        return section.payload().any(fact, Math.max(0, query.minX() - x), Math.max(0, query.minY() - y),
                Math.max(0, query.minZ() - z), Math.min(15, query.maxX() - x), Math.min(15, query.maxY() - y),
                Math.min(15, query.maxZ() - z));
    }

    /** One immutable payload per observed revision, shared by overlapping captures. */
    static final class Payload {
        private static final Payload EMPTY = new Payload(null, null);
        // 64 bricks, each a 64-bit 4x4x4 occupancy mask. Null means all bits zero.
        private final long[] nonAir;
        private final long[] fluid;

        private Payload(long[] nonAir, long[] fluid) {
            this.nonAir = nonAir;
            this.fluid = fluid;
        }

        static Payload capture(LevelChunkSection section) {
            if (!section.maybeHas(state -> !state.isAir() || !state.getFluidState().isEmpty())) return EMPTY;
            long[] nonAir = null, fluid = null;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                var state = section.getBlockState(x, y, z);
                int brick = WorldSectionFacts.brickIndex(x, y, z);
                long bit = 1L << WorldSectionFacts.cellIndex(x, y, z);
                if (!state.isAir()) {
                    if (nonAir == null) nonAir = new long[64];
                    nonAir[brick] |= bit;
                }
                if (!state.getFluidState().isEmpty()) {
                    if (fluid == null) fluid = new long[64];
                    fluid[brick] |= bit;
                }
            }
            return nonAir == null && fluid == null ? EMPTY : new Payload(nonAir, fluid);
        }

        long fluidMask(int brick) { return fluid == null ? 0L : fluid[brick]; }

        Cell cell(int x, int y, int z) {
            int brick = WorldSectionFacts.brickIndex(x, y, z);
            long bit = 1L << WorldSectionFacts.cellIndex(x, y, z);
            boolean air = nonAir == null || (nonAir[brick] & bit) == 0;
            boolean wet = (fluidMask(brick) & bit) != 0;
            return air ? (wet ? Cell.AIR_WITH_FLUID : Cell.AIR) : (wet ? Cell.NON_AIR_WITH_FLUID : Cell.NON_AIR);
        }

        boolean any(Fact fact, int x0, int y0, int z0, int x1, int y1, int z1) {
            long[] masks = fact == Fact.NON_AIR ? nonAir : fluid;
            if (masks == null) return false;
            for (int by = y0 & ~3; by <= y1; by += 4) for (int bz = z0 & ~3; bz <= z1; bz += 4) {
                for (int bx = x0 & ~3; bx <= x1; bx += 4) {
                    long bits = masks[WorldSectionFacts.brickIndex(bx, by, bz)];
                    if (bits == 0) continue;
                    int lx0 = Math.max(x0 - bx, 0), lx1 = Math.min(x1 - bx, 3);
                    int ly0 = Math.max(y0 - by, 0), ly1 = Math.min(y1 - by, 3);
                    int lz0 = Math.max(z0 - bz, 0), lz1 = Math.min(z1 - bz, 3);
                    if (lx0 == 0 && lx1 == 3 && ly0 == 0 && ly1 == 3 && lz0 == 0 && lz1 == 3) return true;
                    long row = ((1L << (lx1 - lx0 + 1)) - 1) << lx0;
                    for (int ly = ly0; ly <= ly1; ly++) for (int lz = lz0; lz <= lz1; lz++) {
                        if ((bits & (row << ((ly << 4) | (lz << 2)))) != 0) return true;
                    }
                }
            }
            return false;
        }
    }
}
