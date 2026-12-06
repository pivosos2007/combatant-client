/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.AABB;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.material.FluidState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/** Client-thread queries over loaded vanilla sections. Visitors must not mutate the world. */
public final class WorldBlockQueries {
    private final ClientWorldView view;
    private final ClientLevel level;

    WorldBlockQueries(ClientWorldView view, ClientLevel level) {
        this.view = view;
        this.level = level;
    }

    /** Local block-content version; not a validity token for neighbor-dependent shapes or tag predicates. */
    public record SectionRevision(long worldEpoch, long sectionKey, long generation, long revision) { }

    /** Immutable local block-content dependencies. No claim about dynamic shapes, entities or tags. */
    public record RegionDependencies(long worldEpoch, List<SectionRevision> sections) {
        public RegionDependencies { sections = List.copyOf(sections); }
    }

    /** Inclusive dependency bounds, including any neighbor cells required by the caller.
     * Null means at least one requested in-height section is unavailable. Never loads chunks.
     */
    public RegionDependencies captureDependencies(BlockPos min, BlockPos max) {
        view.requireActive();
        Objects.requireNonNull(min);
        Objects.requireNonNull(max);
        if (min.getX() > max.getX() || min.getY() > max.getY() || min.getZ() > max.getZ()) {
            throw new IllegalArgumentException("Inverted dependency region");
        }
        int y0 = Math.max(min.getY(), level.getMinY());
        int y1 = Math.min(max.getY(), level.getMaxY() - 1);
        if (y0 > y1) return new RegionDependencies(view.worldEpoch(), List.of());
        int x0 = min.getX() >> 4, x1 = max.getX() >> 4;
        int z0 = min.getZ() >> 4, z1 = max.getZ() >> 4;
        if (!view.regionLoaded(new ChunkRegion(x0, z0, x1, z1))) return null;
        var versions = new ArrayList<SectionRevision>();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            for (int y = y0 >> 4; y <= y1 >> 4; y++) {
                var section = section(x, y, z);
                if (section == null) return null;
                versions.add(revision(SectionPos.asLong(x, y, z), section));
            }
        }
        return new RegionDependencies(view.worldEpoch(), versions);
    }

    /** Re-checks actual chunk storage, generation and revision, including silent cache eviction. */
    public boolean dependenciesCurrent(RegionDependencies dependencies) {
        view.requireActive();
        if (dependencies == null || dependencies.worldEpoch() != view.worldEpoch()) return false;
        for (var version : dependencies.sections()) {
            if (compareRevision(version.sectionKey(), version) != SectionStatus.CURRENT) return false;
        }
        return true;
    }

    /** Capture raw block facts for a bounded caller-selected region. The caller budgets
     * section visits (including missing sections); no implicit radius or worker is allocated.
     * Payloads are section-aligned; cells outside the requested bounds or build height remain unknown.
     * Debug worlds synthesize block data and
     * cannot use the palette-backed snapshot. Capture and commit validation are owner-thread only.
     */
    public WorldBlockSnapshot captureSnapshot(WorldBlockSnapshot.Bounds bounds, int sectionVisitBudget) {
        view.requireActive();
        Objects.requireNonNull(bounds);
        if (sectionVisitBudget < 0) throw new IllegalArgumentException("Negative capture budget");
        var stamp = view.stamp();
        var sections = new HashMap<Long, WorldBlockSnapshot.Section>();
        if (level.isDebug()) return new WorldBlockSnapshot(stamp, bounds, null,
                WorldBlockSnapshot.Coverage.UNSUPPORTED_DEBUG_WORLD, 0, sections);
        var inHeight = bounds.intersectHeight(level.getMinY(), level.getMaxY() - 1);
        if (inHeight == null) return new WorldBlockSnapshot(stamp, bounds, null,
                WorldBlockSnapshot.Coverage.PARTIAL_UNAVAILABLE, 0, sections);
        var window = new ChunkRegion(bounds.minX() >> 4, bounds.minZ() >> 4,
                bounds.maxX() >> 4, bounds.maxZ() >> 4).intersection(view.chunkWindow());
        int visited = 0;
        boolean exhausted = false;
        if (window != null) {
            int minY = inHeight.minY() >> 4;
            int height = (inHeight.maxY() >> 4) - minY + 1;
            capture:
            for (int x = window.minX(); x <= window.maxX(); x++) for (int z = window.minZ(); z <= window.maxZ(); z++) {
                int attempts = Math.min(height, sectionVisitBudget - visited);
                if (attempts == 0) { exhausted = true; break capture; }
                var chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk != null) {
                    var column = chunk.getSections();
                    for (int i = 0; i < attempts; i++) {
                        int y = minY + i;
                        int index = level.getSectionIndexFromSectionY(y);
                        if (index < 0 || index >= column.length || column[index] == null) continue;
                        var section = column[index];
                        long key = SectionPos.asLong(x, y, z);
                        var version = revision(key, section);
                        var payload = ((SectionFactsOwner) section).combatant$sectionFacts().snapshot(section);
                        sections.put(key, new WorldBlockSnapshot.Section(version, payload));
                    }
                }
                visited += attempts;
                if (attempts < height) { exhausted = true; break capture; }
            }
        }
        var status = exhausted ? WorldBlockSnapshot.Coverage.BUDGET_EXHAUSTED
                : bounds.equals(inHeight) && sections.size() == inHeight.sectionCount() ? WorldBlockSnapshot.Coverage.COMPLETE
                : WorldBlockSnapshot.Coverage.PARTIAL_UNAVAILABLE;
        return new WorldBlockSnapshot(stamp, bounds, inHeight, status, visited, sections);
    }

    /** Validates complete raw content only, independently of unrelated tick/entity changes.
     * Worker results additionally need their task/consumer generation checked at commit.
     * Partial captures require a new capture before they can prove a complete region current.
     */
    public boolean snapshotCurrent(WorldBlockSnapshot snapshot) {
        view.requireActive();
        return snapshot != null && snapshot.coverage() == WorldBlockSnapshot.Coverage.COMPLETE
                && !level.isDebug() && dependenciesCurrent(snapshot.dependencies());
    }

    /** Owner-thread dependency collection for one query sequence. First-read versions are retained. */
    public DependencyTracker trackDependencies() {
        view.requireActive();
        return new DependencyTracker();
    }

    public final class DependencyTracker {
        private final Long2ObjectOpenHashMap<SectionRevision> versions = new Long2ObjectOpenHashMap<>();

        private DependencyTracker() { }

        public boolean capture(AABB bounds) {
            if (!ClientWorldView.validRegion(bounds)) return false;
            return capture(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                    BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ));
        }

        /** Inclusive block bounds; caller includes all necessary neighboring cells. */
        public boolean capture(BlockPos min, BlockPos max) {
            view.requireActive();
            if (min.getX() > max.getX() || min.getY() > max.getY() || min.getZ() > max.getZ()) {
                throw new IllegalArgumentException("Inverted dependency region");
            }
            int y0 = Math.max(min.getY(), level.getMinY());
            int y1 = Math.min(max.getY(), level.getMaxY() - 1);
            if (y0 > y1) return true;
            int x0 = min.getX() >> 4, x1 = max.getX() >> 4;
            int z0 = min.getZ() >> 4, z1 = max.getZ() >> 4;
            if (!view.regionLoaded(new ChunkRegion(x0, z0, x1, z1))) return false;
            for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                for (int y = y0 >> 4; y <= y1 >> 4; y++) {
                    long key = SectionPos.asLong(x, y, z);
                    if (versions.containsKey(key)) continue;
                    var section = section(x, y, z);
                    if (section == null) return false;
                    versions.put(key, revision(key, section));
                }
            }
            return true;
        }

        public boolean current() {
            view.requireActive();
            for (var entry : versions.long2ObjectEntrySet()) {
                if (compareRevision(entry.getLongKey(), entry.getValue()) != SectionStatus.CURRENT) return false;
            }
            return true;
        }

        public RegionDependencies snapshot() {
            view.requireActive();
            var sections = new ArrayList<>(versions.values());
            sections.sort(java.util.Comparator.comparingLong(SectionRevision::sectionKey));
            return new RegionDependencies(view.worldEpoch(), sections);
        }
    }

    public record VisitResult(boolean completeCoverage, boolean exhausted) { }
    public enum SectionStatus { UNAVAILABLE, CURRENT, CHANGED }

    @FunctionalInterface
    public interface BlockVisitor {
        boolean visit(int x, int y, int z, BlockState state);
    }

    @FunctionalInterface
    interface FluidVisitor {
        boolean visit(int x, int y, int z, FluidState state);
    }

    /** Null denotes an unavailable section; never loads chunks. */
    public SectionRevision revision(long key) {
        view.requireActive();
        var section = section(SectionPos.x(key), SectionPos.y(key), SectionPos.z(key));
        return section == null ? null : revision(key, section);
    }

    public SectionStatus compareRevision(long key, SectionRevision previous) {
        view.requireActive();
        var section = section(SectionPos.x(key), SectionPos.y(key), SectionPos.z(key));
        if (section == null) return SectionStatus.UNAVAILABLE;
        if (previous == null || previous.worldEpoch() != view.worldEpoch() || previous.sectionKey() != key) {
            return SectionStatus.CHANGED;
        }
        var facts = ((SectionFactsOwner) section).combatant$existingSectionFacts();
        return facts != null && previous.generation() == facts.generation() && previous.revision() == facts.revision()
                ? SectionStatus.CURRENT : SectionStatus.CHANGED;
    }

    /** Returns the visited section revision, or null if unavailable. */
    public SectionRevision visitSection(long key, Predicate<BlockState> candidate, BlockVisitor visitor) {
        view.requireActive();
        Objects.requireNonNull(candidate);
        Objects.requireNonNull(visitor);
        int sx = SectionPos.x(key), sy = SectionPos.y(key), sz = SectionPos.z(key);
        var section = section(sx, sy, sz);
        if (section == null) return null;
        SectionRevision revision = revision(key, section);
        int x = sx << 4, y = sy << 4, z = sz << 4;
        visit(section, candidate, visitor, x, Math.max(y, level.getMinY()), z, x + 15,
                Math.min(y + 15, level.getMaxY() - 1), z + 15);
        return revision;
    }

    /** Inclusive block bounds. Candidate must depend only on BlockState. Unknown chunks are not visited. */
    public VisitResult visitLoaded(BlockPos min, BlockPos max, Predicate<BlockState> candidate, BlockVisitor visitor) {
        view.requireActive();
        Objects.requireNonNull(candidate);
        Objects.requireNonNull(visitor);
        int x0 = min.getX(), y0 = Math.max(min.getY(), level.getMinY()), z0 = min.getZ();
        int x1 = max.getX(), y1 = Math.min(max.getY(), level.getMaxY() - 1), z1 = max.getZ();
        if (x0 > x1 || y0 > y1 || z0 > z1) return new VisitResult(true, true);
        ChunkRegion requested = new ChunkRegion(x0 >> 4, z0 >> 4, x1 >> 4, z1 >> 4);
        ChunkRegion window = requested.intersection(view.chunkWindow());
        if (window == null) return new VisitResult(false, true);
        boolean complete = view.regionLoaded(requested);
        for (int sx = window.minX(); sx <= window.maxX(); sx++) {
            for (int sz = window.minZ(); sz <= window.maxZ(); sz++) {
                var chunk = level.getChunkSource().getChunk(sx, sz, ChunkStatus.FULL, false);
                if (chunk == null) continue;
                for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                    var section = chunk.getSections()[level.getSectionIndexFromSectionY(sy)];
                    if (section == null) { complete = false; continue; }
                    if (!visit(section, candidate, visitor, Math.max(x0, sx << 4), Math.max(y0, sy << 4),
                            Math.max(z0, sz << 4), Math.min(x1, (sx << 4) + 15),
                            Math.min(y1, (sy << 4) + 15), Math.min(z1, (sz << 4) + 15))) {
                        return new VisitResult(complete, false);
                    }
                }
            }
        }
        return new VisitResult(complete, true);
    }

    private boolean visit(LevelChunkSection section, Predicate<BlockState> candidate, BlockVisitor visitor,
                          int x0, int y0, int z0, int x1, int y1, int z1) {
        // Debug worlds synthesize block states outside the palette.
        boolean debug = level.isDebug();
        boolean air = !debug && section.hasOnlyAir();
        if (!debug && !(air ? candidate.test(Blocks.AIR.defaultBlockState()) : section.maybeHas(candidate))) return true;
        BlockPos.MutableBlockPos pos = debug ? new BlockPos.MutableBlockPos() : null;
        for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) {
            BlockState state = debug ? level.getBlockState(pos.set(x, y, z))
                    : air ? Blocks.AIR.defaultBlockState() : section.getBlockState(x & 15, y & 15, z & 15);
            if (candidate.test(state) && !visitor.visit(x, y, z, state)) return false;
        }
        return true;
    }

    /** Caller establishes complete loaded coverage before invoking. */
    boolean visitFluids(int x0, int y0, int z0, int x1, int y1, int z1, FluidVisitor visitor) {
        for (int sx = x0 >> 4; sx <= x1 >> 4; sx++) for (int sz = z0 >> 4; sz <= z1 >> 4; sz++) {
            var chunk = level.getChunkSource().getChunk(sx, sz, ChunkStatus.FULL, false);
            if (chunk == null) return false;
            int bx = sx << 4, bz = sz << 4;
            for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                var section = chunk.getSections()[level.getSectionIndexFromSectionY(sy)];
                if (section == null) return false;
                if (!section.hasFluid() || section.hasOnlyAir()) continue;
                int by = sy << 4;
                if (!visitFluidSection(section, bx, by, bz, Math.max(x0 - bx, 0), Math.max(y0 - by, 0), Math.max(z0 - bz, 0),
                        Math.min(x1 - bx, 15), Math.min(y1 - by, 15), Math.min(z1 - bz, 15), visitor)) return true;
            }
        }
        return true;
    }

    private static boolean visitFluidSection(LevelChunkSection section, int bx, int by, int bz,
                                             int x0, int y0, int z0, int x1, int y1, int z1, FluidVisitor visitor) {
        SectionFactsOwner owner = (SectionFactsOwner) section;
        WorldSectionFacts facts = owner.combatant$existingSectionFacts();
        for (int x = x0 & ~3; x <= x1; x += 4) for (int y = y0 & ~3; y <= y1; y += 4) for (int z = z0 & ~3; z <= z1; z += 4) {
            int brick = WorldSectionFacts.brickIndex(x, y, z);
            boolean whole = x >= x0 && x + 3 <= x1 && y >= y0 && y + 3 <= y1 && z >= z0 && z + 3 <= z1;
            if (whole || (facts != null && facts.hasFluidMask(brick))) {
                if (facts == null) facts = owner.combatant$sectionFacts();
                long mask = facts.fluidMask(section, brick);
                while (mask != 0) {
                    int bit = Long.numberOfTrailingZeros(mask);
                    mask &= mask - 1;
                    int lx = x + (bit & 3), ly = y + (bit >>> 4), lz = z + ((bit >>> 2) & 3);
                    if (!whole && (lx < x0 || lx > x1 || ly < y0 || ly > y1 || lz < z0 || lz > z1)) continue;
                    if (!visitor.visit(bx + lx, by + ly, bz + lz, section.getFluidState(lx, ly, lz))) return false;
                }
            } else {
                for (int lx = Math.max(x, x0); lx <= Math.min(x + 3, x1); lx++)
                    for (int ly = Math.max(y, y0); ly <= Math.min(y + 3, y1); ly++)
                        for (int lz = Math.max(z, z0); lz <= Math.min(z + 3, z1); lz++) {
                            FluidState fluid = section.getFluidState(lx, ly, lz);
                            if (!fluid.isEmpty() && !visitor.visit(bx + lx, by + ly, bz + lz, fluid)) return false;
                        }
            }
        }
        return true;
    }

    /** Conservative air proof over inclusive block bounds. False includes occupied cells and unavailable sections. */
    boolean knownAir(int x0, int y0, int z0, int x1, int y1, int z1) {
        if (level.isDebug()) return false;
        y0 = Math.max(y0, level.getMinY());
        y1 = Math.min(y1, level.getMaxY() - 1);
        if (y0 > y1) return true;
        for (int sx = x0 >> 4; sx <= x1 >> 4; sx++) for (int sz = z0 >> 4; sz <= z1 >> 4; sz++) {
            var chunk = level.getChunkSource().getChunk(sx, sz, ChunkStatus.FULL, false);
            if (chunk == null) return false;
            var sections = chunk.getSections();
            for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                var section = sections[level.getSectionIndexFromSectionY(sy)];
                if (section == null) return false;
                if (section.hasOnlyAir()) continue;
                int bx = sx << 4, by = sy << 4, bz = sz << 4;
                var facts = ((SectionFactsOwner) section).combatant$sectionFacts();
                if (!facts.knownCollisionAir(section,
                        Math.max(0, x0 - bx), Math.max(0, y0 - by), Math.max(0, z0 - bz),
                        Math.min(15, x1 - bx), Math.min(15, y1 - by), Math.min(15, z1 - bz))) return false;
            }
        }
        return true;
    }

    /** Negative proof from vanilla section fluid counts. Unavailable sections are not dry. */
    boolean knownDry(int x0, int y0, int z0, int x1, int y1, int z1) {
        if (level.isDebug()) return false;
        y0 = Math.max(y0, level.getMinY());
        y1 = Math.min(y1, level.getMaxY() - 1);
        if (y0 > y1) return true;
        for (int sx = x0 >> 4; sx <= x1 >> 4; sx++) for (int sz = z0 >> 4; sz <= z1 >> 4; sz++) {
            var chunk = level.getChunkSource().getChunk(sx, sz, ChunkStatus.FULL, false);
            if (chunk == null) return false;
            var sections = chunk.getSections();
            for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                var section = sections[level.getSectionIndexFromSectionY(sy)];
                if (section == null || section.hasFluid()) return false;
            }
        }
        return true;
    }

    /** True only for a loaded in-height section with no fluid cells. */
    public boolean isDrySection(int sx, int sy, int sz) {
        view.requireActive();
        if (level.isDebug()) return false;
        var section = section(sx, sy, sz);
        return section != null && !section.hasFluid();
    }

    /** True only for a loaded section proven air by the vanilla section counter. */
    public boolean isAirSection(int sx, int sy, int sz) {
        view.requireActive();
        if (level.isDebug()) return false;
        var section = section(sx, sy, sz);
        return section != null && section.hasOnlyAir() && !section.hasFluid();
    }

    /** Negative proof for the state-cache geometry mode, including nonstandard air states. */
    boolean isCachedShapeEmptySection(int sx, int sy, int sz) {
        view.requireActive();
        if (level.isDebug()) return false;
        var section = section(sx, sy, sz);
        return section != null && section.hasOnlyAir() && !section.hasFluid()
                && !section.maybeHas(state -> state.getBlock().hasDynamicShape()
                || !state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty());
    }

    WorldSectionFacts staticGeometryFacts(int sx, int sy, int sz) {
        view.requireActive();
        var section = section(sx, sy, sz);
        return section == null ? null : ((SectionFactsOwner) section).combatant$sectionFacts();
    }

    private LevelChunkSection section(int sx, int sy, int sz) {
        var chunk = level.getChunkSource().getChunk(sx, sz, ChunkStatus.FULL, false);
        if (chunk == null) return null;
        int index = level.getSectionIndexFromSectionY(sy);
        var sections = chunk.getSections();
        return index < 0 || index >= sections.length ? null : sections[index];
    }

    private SectionRevision revision(long key, LevelChunkSection section) {
        var facts = ((SectionFactsOwner) section).combatant$sectionFacts();
        facts.bindChanges(view.sectionChanges(), key);
        return new SectionRevision(view.worldEpoch(), key, facts.generation(), facts.revision());
    }
}
