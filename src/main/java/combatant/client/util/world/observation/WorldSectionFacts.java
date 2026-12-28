/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** Owner-thread metadata attached lazily to a vanilla section. No chunk or world references. */
public final class WorldSectionFacts {
    private static final AtomicLong NEXT_GENERATION = new AtomicLong();
    private final long generation = NEXT_GENERATION.incrementAndGet();
    private long revision;
    private WorldSectionChanges changes;
    private long sectionKey;

    // Bound when a live query first observes this section; no ClientLevel reference.
    void bindChanges(WorldSectionChanges changes, long sectionKey) {
        this.changes = changes;
        this.sectionKey = sectionKey;
    }

    private void publishChange() {
        if (changes != null) changes.sectionChanged(sectionKey);
    }
    // One word per 4x4x4 brick; bit layout is x | z << 2 | y << 4.
    private long[] fluids;
    private long readyBricks;
    // Proven canonical vanilla-air bricks. No extra dense array or retained world reference.
    private long emptyCollisionBricks;
    // Captures own the payload; the section only remembers it while some reader retains it.
    private WeakReference<WorldBlockSnapshot.Payload> snapshot;
    // Visibility culling snapshots follow the same revision as the section facts.
    private combatant.client.render.engine.visibility.OcclusionSection cachedOcclusion;
    private long cachedOcclusionRevision = -1L;
    private Map<Integer, WeakReference<WorldCollisionSnapshot.Bucket>> staticBricks;
    private long emptyStaticBricks;
    private long staticShapeEpoch = -1;
    private long staticSectionKey;

    WorldCollisionSnapshot.Bucket staticBrick(long key, long shapeEpoch, int brick) {
        if (staticShapeEpoch != shapeEpoch || staticSectionKey != key) return null;
        if ((emptyStaticBricks & (1L << brick)) != 0) return WorldCollisionSnapshot.Bucket.EMPTY;
        if (staticBricks == null) return null;
        var reference = staticBricks.get(brick);
        return reference == null ? null : reference.get();
    }

    void rememberStaticBrick(long key, long shapeEpoch, int brick, WorldCollisionSnapshot.Bucket payload) {
        if (staticShapeEpoch != shapeEpoch || staticSectionKey != key) {
            staticBricks = null;
            emptyStaticBricks = 0;
            staticShapeEpoch = shapeEpoch;
            staticSectionKey = key;
        }
        if (payload == WorldCollisionSnapshot.Bucket.EMPTY) {
            emptyStaticBricks |= 1L << brick;
            if (staticBricks != null) staticBricks.remove(brick);
        } else {
            emptyStaticBricks &= ~(1L << brick);
            if (staticBricks == null) staticBricks = new HashMap<>();
            staticBricks.put(brick, new WeakReference<>(payload));
        }
    }

    WorldBlockSnapshot.Payload snapshot(LevelChunkSection section) {
        WorldBlockSnapshot.Payload payload = existingSnapshot();
        if (payload == null) {
            payload = WorldBlockSnapshot.Payload.capture(section);
            snapshot = new WeakReference<>(payload);
            // The immutable payload now supplies the same fluid masks. Do not retain both.
            fluids = null;
            readyBricks = 0;
        }
        return payload;
    }

    private WorldBlockSnapshot.Payload existingSnapshot() {
        return snapshot == null ? null : snapshot.get();
    }

    public long generation() { return generation; }
    public long revision() { return revision; }

    /** Returns the opaque-cube snapshot captured for this exact section revision, or null. */
    public combatant.client.render.engine.visibility.OcclusionSection cachedOcclusion(long revision) {
        return cachedOcclusionRevision == revision ? cachedOcclusion : null;
    }

    public void storeOcclusion(long revision,
                               combatant.client.render.engine.visibility.OcclusionSection snapshot) {
        cachedOcclusionRevision = revision;
        cachedOcclusion = snapshot;
    }

    public void changed(int x, int y, int z, BlockState before, BlockState after) {
        if (before == after) return;
        revision++;
        snapshot = null;
        cachedOcclusion = null;
        cachedOcclusionRevision = -1L;
        int brick = brickIndex(x, y, z);
        if (staticBricks != null) staticBricks.remove(brick);
        emptyStaticBricks &= ~(1L << brick);
        if (!canonicalAir(after)) emptyCollisionBricks &= ~(1L << brick);
        if ((readyBricks & (1L << brick)) != 0) {
            long bit = 1L << cellIndex(x, y, z);
            if (after.getFluidState().isEmpty()) fluids[brick] &= ~bit;
            else fluids[brick] |= bit;
        }
        publishChange();
    }

    public void replaced() {
        revision++;
        snapshot = null;
        cachedOcclusion = null;
        cachedOcclusionRevision = -1L;
        readyBricks = 0;
        staticBricks = null;
        emptyStaticBricks = 0;
        emptyCollisionBricks = 0;
        fluids = null;
        publishChange();
    }

    boolean hasFluidMask(int brick) { return existingSnapshot() != null || (readyBricks & (1L << brick)) != 0; }

    long fluidMask(LevelChunkSection section, int brick) {
        WorldBlockSnapshot.Payload payload = existingSnapshot();
        if (payload != null) return payload.fluidMask(brick);
        if ((readyBricks & (1L << brick)) == 0) {
            int x = (brick & 3) << 2, z = ((brick >>> 2) & 3) << 2, y = (brick >>> 4) << 2;
            long mask = 0;
            for (int i = 0; i < 64; i++) {
                if (!section.getFluidState(x + (i & 3), y + (i >>> 4), z + ((i >>> 2) & 3)).isEmpty()) {
                    mask |= 1L << i;
                }
            }
            if (fluids == null) fluids = new long[64];
            fluids[brick] = mask;
            readyBricks |= 1L << brick;
        }
        return fluids[brick];
    }

    /** Only the three vanilla air blocks are accepted for the local collision fast path. */
    private static boolean canonicalAir(BlockState state) {
        var block = state.getBlock();
        return block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR;
    }

    /** Local inclusive section coordinates; only cache a proof for a whole brick.
     * A partial query reads only the cells it actually needs. A failed proof is not a collision.
     */
    boolean knownCollisionAir(LevelChunkSection section, int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int by = y0 & ~3; by <= y1; by += 4) for (int bz = z0 & ~3; bz <= z1; bz += 4) {
            for (int bx = x0 & ~3; bx <= x1; bx += 4) {
                long bit = 1L << brickIndex(bx, by, bz);
                if ((emptyCollisionBricks & bit) != 0) continue;
                int ax = Math.max(x0, bx), ay = Math.max(y0, by), az = Math.max(z0, bz);
                int ex = Math.min(x1, bx + 3), ey = Math.min(y1, by + 3), ez = Math.min(z1, bz + 3);
                for (int y = ay; y <= ey; y++) for (int z = az; z <= ez; z++) for (int x = ax; x <= ex; x++) {
                    if (!canonicalAir(section.getBlockState(x, y, z))) return false;
                }
                if (ax == bx && ay == by && az == bz && ex == bx + 3 && ey == by + 3 && ez == bz + 3) {
                    emptyCollisionBricks |= bit;
                }
            }
        }
        return true;
    }

    static int brickIndex(int x, int y, int z) { return (x >>> 2) | ((z >>> 2) << 2) | ((y >>> 2) << 4); }
    static int cellIndex(int x, int y, int z) { return (x & 3) | ((z & 3) << 2) | ((y & 3) << 4); }
}
