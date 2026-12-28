/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.visibility;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WorldVisibilityServiceTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void entityCullingBoundsMergeMatchesMinmaxAndVelocityExpansion() {
        AABB bounds = new AABB(0, 0, 0, 1, 2, 1);
        double startX = -1, startY = 0, startZ = 0;
        double endX = 1, endY = -1, endZ = 1;
        Vec3 velocity = new Vec3(4, -0.5, 0);
        AABB merged = bounds.minmax(bounds.move(startX, startY, startZ))
                .minmax(bounds.move(endX, endY, endZ));
        assertEquals(VisibilityCullingPolicy.expandVelocity(merged, velocity.x, velocity.y, velocity.z),
                WorldVisibilityService.mergeEntityCullingBounds(bounds,
                        startX, startY, startZ, endX, endY, endZ, velocity));
        assertEquals(VisibilityCullingPolicy.expandVelocity(bounds, 100, -100, 0),
                WorldVisibilityService.mergeEntityCullingBounds(bounds,
                        0, 0, 0, 0, 0, 0, new Vec3(100, -100, 0)));
        assertEquals(merged, WorldVisibilityService.mergeEntityCullingBounds(bounds,
                startX, startY, startZ, endX, endY, endZ, new Vec3(Double.NaN, 0, 0)));
        assertNull(WorldVisibilityService.mergeEntityCullingBounds(
                new AABB(0, 0, 0, Double.NaN, 1, 1), 0, 0, 0, 0, 0, 0, Vec3.ZERO));
        assertTrue(VisibilityCullingPolicy.validBox(0, 0, 0, 1, 1, 1));
        assertFalse(VisibilityCullingPolicy.validBox(0, 0, 0, 1, Double.NaN, 1));
        assertFalse(VisibilityCullingPolicy.validBox(1, 0, 0, 0, 1, 1));
    }

    @Test
    void defaultBlockEntityBoundsAreCachedByBlockPosition() {
        WorldVisibilityService service = WorldVisibilityService.get();
        BlockPos pos = new BlockPos(12345, 64, -54321);
        AABB first = service.blockEntityBounds(new ChestBlockEntity(pos, Blocks.CHEST.defaultBlockState()));
        AABB second = service.blockEntityBounds(new ChestBlockEntity(pos, Blocks.CHEST.defaultBlockState()));
        assertSame(first, second);
        assertEquals(new AABB(pos), first);
        BlockPos otherPos = new BlockPos(12346, 64, -54321);
        AABB other = service.blockEntityBounds(new ChestBlockEntity(otherPos, Blocks.CHEST.defaultBlockState()));
        assertNotSame(first, other);
        assertEquals(new AABB(otherPos), other);
    }
    @Test
    void nestedBypassScopesKeepTheRenderBypassUntilTheOuterScopeCloses() {
        WorldVisibilityService service = WorldVisibilityService.get();
        assertFalse(service.isRenderBypass());
        WorldVisibilityService.RenderBypass outer = service.bypassRendering();
        assertTrue(service.isRenderBypass());
        WorldVisibilityService.RenderBypass inner = service.bypassRendering();
        inner.close();
        inner.close();
        assertTrue(service.isRenderBypass());
        outer.close();
        outer.close();
        assertFalse(service.isRenderBypass());
    }

    @Test
    void disableTickCullingBoxScopeRestoresPreviousBox() {
        WorldVisibilityService service = WorldVisibilityService.get();
        AABB previous = service.getDisableTickCullingBox();
        AABB box = new AABB(0, 0, 0, 16, 16, 16);
        try (WorldVisibilityService.Registration ignored = service.setDisableTickCullingBoxScoped(box)) {
            assertSame(box, service.getDisableTickCullingBox());
        }
        assertSame(previous, service.getDisableTickCullingBox());
    }

    @Test
    void nullTargetsAndDiagnosticsAreSafeBeforeAnyWorldIsPrepared() {
        WorldVisibilityService service = WorldVisibilityService.get();
        assertDoesNotThrow(() -> service.forceVisible((net.minecraft.world.entity.Entity) null));
        assertDoesNotThrow(() -> service.forceVisible((net.minecraft.world.level.block.entity.BlockEntity) null));
        assertFalse(service.shouldSkipEntityTick(null));
        assertFalse(service.shouldSkipBlockEntity(null, false));
        assertFalse(service.shouldSkipBlockEntity(null, true));
        assertFalse(service.shouldCullRenderState(null));
        assertTrue(service.isBoxVisibleFrom(null, null));
        WorldVisibilityStatsSnapshot snapshot = service.statsSnapshot();
        assertFalse(snapshot.debugLines().isEmpty());
        assertTrue(snapshot.debugLines().getFirst().startsWith("visibility:"));
        assertNull(service.getDisableTickCullingBox());
    }

    @Test
    void frameAndTickBoundariesResetDiagnosticCounters() {
        WorldVisibilityService service = WorldVisibilityService.get();
        service.beginRenderFrame();
        service.beginEntityTick();
        WorldVisibilityStatsSnapshot snapshot = service.statsSnapshot();
        assertEquals(0L, snapshot.entityChecks());
        assertEquals(0L, snapshot.entitiesCulled());
        assertEquals(0L, snapshot.blockEntityChecks());
        assertEquals(0L, snapshot.blockEntitiesCulled());
        assertEquals(0L, snapshot.tickedEntities());
        assertEquals(0L, snapshot.skippedEntityTicks());
        assertEquals(0, snapshot.rejectedJobs());
    }

    @Test
    void debugLinesAreSeparateStableLabelLines() {
        WorldVisibilityStatsSnapshot snapshot = new WorldVisibilityStatsSnapshot(
                30L, 12L, 14L, 4L, 10L, 120L, 8L, 2, 0, 7L, 1234, true);
        var lines = snapshot.debugLines();
        assertEquals(5, lines.size());
        assertEquals("visibility: ready, sections 1234", lines.get(0));
        assertEquals("visibility entities culled/checked: 12/30", lines.get(1));
        assertEquals("visibility block entities culled/checked: 4/14", lines.get(2));
        assertEquals("visibility ticks skipped/checked: 8/128", lines.get(3));
        assertEquals("visibility queries pending/rejected: 2/0", lines.get(4));
        for (String line : lines) {
            assertFalse(line.contains("\n"));
        }
    }
}
