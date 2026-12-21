/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModuleListMotionTest {
    private static final float EPSILON = 0.0001f;
    private static final ModuleListMotion.Palette A = new ModuleListMotion.Palette(
            0xFF101010, 0xFF202020, 0xFFFF0000, 0xFF800000);
    private static final ModuleListMotion.Palette B = new ModuleListMotion.Palette(
            0xFF303030, 0xFF404040, 0xFF0000FF, 0xFF000080);
    private static final ModuleListMotion.Palette C = new ModuleListMotion.Palette(
            0xFF505050, 0xFF606060, 0xFF00FF00, 0xFF008000);

    @Test
    void revealRetargetsWithoutJumpAndFinishesExactly() {
        var v = new ModuleListMotion.Value();
        v.retarget(1f, 1000, ModuleListMotion.ENTER_MS);
        assertEquals(0f, v.sample(1000), EPSILON);
        assertEquals(0.5f, v.sample(1110), EPSILON);
        v.retarget(0f, 1110, ModuleListMotion.EXIT_MS);
        assertEquals(0.5f, v.sample(1110), EPSILON);
        assertEquals(0.25f, v.sample(1190), EPSILON);
        v.retarget(1f, 1190, ModuleListMotion.ENTER_MS);
        assertEquals(0.25f, v.sample(1190), EPSILON);
        assertEquals(1f, v.sample(1410), EPSILON);
        v.retarget(0f, 1410, ModuleListMotion.EXIT_MS);
        assertEquals(0f, v.sample(1570), EPSILON);
    }

    @Test
    void widthRetargetUsesCurrentSampleAndRepeatedTargetsDoNotRestart() {
        var width = new ModuleListMotion.Value();
        width.snap(80f, 0);
        width.retarget(160f, 100, ModuleListMotion.WIDTH_MS);
        for (int now = 101; now < 280; now++) {
            width.retarget(160f, now, ModuleListMotion.WIDTH_MS);
            assertTrue(width.sample(now) >= 80f && width.sample(now) <= 160f);
        }
        assertEquals(160f, width.sample(280), EPSILON);
        width.retarget(40f, 280, ModuleListMotion.WIDTH_MS);
        assertEquals(160f, width.sample(280), EPSILON);
        assertEquals(100f, width.sample(370), EPSILON);
        width.retarget(130f, 370, ModuleListMotion.WIDTH_MS);
        assertEquals(100f, width.sample(370), EPSILON);
        assertEquals(130f, width.sample(550), EPSILON);
    }

    @Test
    void reorderPreservesPositionAndDoesNotRestartForIdenticalPackedOffsets() {
        var offset = new ModuleListMotion.Value();
        offset.snap(0f, 0);
        ModuleListMotion.reorder(offset, 20f, 0f, 0);
        assertEquals(20f, offset.sample(0), EPSILON);
        assertEquals(10f, offset.sample(90), EPSILON);
        ModuleListMotion.reorder(offset, 0f, 30f, 90);
        assertEquals(10f, 30f + offset.sample(90), EPSILON);
        ModuleListMotion.reorder(offset, 30f, 30f, 100);
        assertEquals(0f, offset.sample(270), EPSILON);
        assertEquals(30f, 30f + offset.sample(270), EPSILON);
    }

    @Test
    void themeTransitionIsStaggeredAndInterruptible() {
        var first = new ModuleListMotion.PaletteTransition();
        var second = new ModuleListMotion.PaletteTransition();
        assertEquals(A, first.update(A, 1000, 0));
        assertEquals(A, second.update(A, 1000, 4));
        assertEquals(A, first.update(B, 1100, 0));
        assertEquals(A, second.update(B, 1100, 4));
        assertEquals(A, second.sample(1196));
        assertEquals(A.mix(B, 0.5f), first.sample(1280));
        assertNotEquals(first.sample(1280), second.sample(1280));
        var current = first.sample(1280);
        assertEquals(current, first.update(C, 1280, 0));
        assertEquals(current.mix(C, 0.5f), first.sample(1460));
        assertEquals(C, first.sample(1640));
        assertEquals(B, second.sample(1556));
        assertEquals(B, second.update(B, 1600, 4));
    }

    @Test
    void waveIsScaleIndependentAndUsesElapsedTimeRatherThanFrameCount() {
        double phase = 0.0;
        for (int i = 0; i < 100; i++) phase = ModuleListMotion.advanceWave(phase, 10, 18);
        double other = 0.0;
        for (int i = 0; i < 20; i++) other = ModuleListMotion.advanceWave(other, 50, 18);
        assertEquals(phase, other, 1e-9);
        assertEquals(phase, ModuleListMotion.advanceWave(phase, 0, 54), 1e-9);
        assertEquals(ModuleListMotion.wave(20f, 1f, phase), ModuleListMotion.wave(40f, 2f, phase), EPSILON);
        assertNotEquals(ModuleListMotion.wave(0f, 1f, phase), ModuleListMotion.wave(30f, 1f, phase));
        for (int i = 0; i < 100; i++) {
            float w = ModuleListMotion.wave(i, 0.67f, phase);
            assertTrue(w >= 0f && w <= 1f);
        }
        assertNotEquals(0xFFFFFFFF, ModuleListMotion.secondary(0xFFFFFFFF, 0xFFFFFFFF));
        assertNotEquals(0xFF000000, ModuleListMotion.secondary(0xFF000000, 0xFF000000));
        assertEquals(0xFF112233, ModuleListMotion.secondary(0xFF000000, 0xFF112233));
    }

    @Test
    void textFitNeverExceedsAnimatedBounds() {
        assertEquals(1f, ModuleListMotion.fit(100f, 100f, 10f, 10f), EPSILON);
        assertEquals(0.5f, ModuleListMotion.fit(50f, 100f, 10f, 10f), EPSILON);
        assertEquals(0.25f, ModuleListMotion.fit(100f, 100f, 2.5f, 10f), EPSILON);
        assertEquals(0f, ModuleListMotion.fit(0f, 100f, 10f, 10f), EPSILON);
        assertEquals(1f, ModuleListMotion.fit(200f, 100f, 20f, 10f), EPSILON);
    }
}
