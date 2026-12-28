/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.mask;

import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WorldPostProcessMasksScratchTest {
    private static final Identifier A = Identifier.fromNamespaceAndPath("combatant", "mask_a");
    private static final Identifier B = Identifier.fromNamespaceAndPath("combatant", "mask_b");

    @Test
    void maskBatchScratchGroupsByTextureAndDepthAndReusesPooledBatches() {
        WorldPostProcessMasks.DistortionQuad first = quad(A, true, 1.0f, 0.0f);
        WorldPostProcessMasks.DistortionQuad second = quad(B, false, 0.0f, 1.0f);
        WorldPostProcessMasks.DistortionQuad third = quad(A, true, 0.0f, 0.0f);
        WorldPostProcessMasks.DistortionQuad fourth = quad(A, false, 1.0f, 0.0f);
        var scratch = new WorldPostProcessMasks.MaskBatchScratch();

        scratch.add(A, true, first);
        scratch.add(B, false, second);
        scratch.add(A, true, third);
        scratch.add(A, false, fourth);

        List<WorldPostProcessMasks.MaskBatch> batches = scratch.batches();
        assertEquals(3, batches.size());
        assertEquals(A, batches.get(0).texture);
        assertTrue(batches.get(0).depthTest);
        assertEquals(List.of(first, third), batches.get(0).quads);
        assertEquals(B, batches.get(1).texture);
        assertFalse(batches.get(1).depthTest);
        assertEquals(List.of(second), batches.get(1).quads);
        assertEquals(A, batches.get(2).texture);
        assertFalse(batches.get(2).depthTest);
        assertEquals(List.of(fourth), batches.get(2).quads);

        var single = new WorldPostProcessMasks.MaskBatchScratch();
        single.add(A, true, first);
        WorldPostProcessMasks.MaskBatch pooled = single.batches().get(0);
        single.release();
        assertTrue(single.isEmpty());
        single.add(B, false, second);
        assertSame(pooled, single.batches().get(0));
        assertEquals(B, single.batches().get(0).texture);
        assertFalse(single.batches().get(0).depthTest);
        assertEquals(List.of(second), single.batches().get(0).quads);
    }

    @Test
    void maskRequestsPredicatesScanWithoutStreams() {
        var empty = new WorldPostProcessMasks.MaskRequests(List.of(), List.of());
        assertTrue(empty.isEmpty());
        assertFalse(empty.hasDistortion());
        assertFalse(empty.hasReflection());
        assertFalse(empty.hasDepthRequests());
        assertFalse(empty.hasNoDepthRequests());

        var reflectionOnly = new WorldPostProcessMasks.MaskRequests(
                List.of(quad(A, false, 0.0f, 0.5f)), List.of());
        assertFalse(reflectionOnly.hasDistortion());
        assertTrue(reflectionOnly.hasReflection());
        assertFalse(reflectionOnly.hasDepthRequests());
        assertTrue(reflectionOnly.hasNoDepthRequests());

        var withSphere = new WorldPostProcessMasks.MaskRequests(
                List.of(quad(A, true, 0.0f, 0.5f)),
                List.of(sphere(false)));
        assertTrue(withSphere.hasDistortion());
        assertTrue(withSphere.hasReflection());
        assertTrue(withSphere.hasDepthRequests());
        assertTrue(withSphere.hasNoDepthRequests());

        var depthSphere = new WorldPostProcessMasks.MaskRequests(
                List.of(), List.of(sphere(true)));
        assertTrue(depthSphere.hasDistortion());
        assertFalse(depthSphere.hasReflection());
        assertTrue(depthSphere.hasDepthRequests());
        assertFalse(depthSphere.hasNoDepthRequests());
    }

    private static WorldPostProcessMasks.DistortionQuad quad(Identifier texture, boolean depthTest,
                                                             float strength, float reflection) {
        return new WorldPostProcessMasks.DistortionQuad(
                texture,
                -1.0, 0.0, -1.0,
                1.0, 0.0, -1.0,
                1.0, 1.0, -1.0,
                -1.0, 1.0, -1.0,
                strength, 0.0f, reflection, 1.0f, depthTest
        );
    }

    private static WorldPostProcessMasks.DistortionSphere sphere(boolean depthTest) {
        return new WorldPostProcessMasks.DistortionSphere(
                new Vec3(0.0, 0.0, -2.0), 1.0f, 0.0f,
                1.0f, 0.0f, 1.0f, 0.5f, 0.5f, 0.0f, depthTest
        );
    }
}
