/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ViewModelSwingTest {
    @BeforeAll
    static void bootstrapRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void idlePoseIsPerHandAndDoesNotStackWithUseOrSwing() {
        AvatarRenderState state = new AvatarRenderState();
        assertTrue(ViewModel.isHandAtRest(state, InteractionHand.MAIN_HAND, 0));
        state.currentSwing = new LivingEntity.SwingDescription(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, 6);
        assertFalse(ViewModel.isHandAtRest(state, InteractionHand.MAIN_HAND, 0));
        assertTrue(ViewModel.isHandAtRest(state, InteractionHand.OFF_HAND, 0));
        state.isUsingItem = true;
        state.useItemHand = InteractionHand.OFF_HAND;
        assertFalse(ViewModel.isHandAtRest(state, InteractionHand.OFF_HAND, 5));
        state.currentSwing = null;
        assertTrue(ViewModel.isHandAtRest(state, InteractionHand.MAIN_HAND, 5));
        state.isAutoSpinAttack = true;
        assertFalse(ViewModel.isHandAtRest(state, InteractionHand.MAIN_HAND, 0));
    }

    @Test
    void staticSwingPoseKeepsTheBaseRotationAndMirrorsIt() {
        PoseStack right = new PoseStack();
        PoseStack left = new PoseStack();
        ViewModel.applySwingPose("SwipeBackDown", 0, 5, false, "Y", 0, right, HumanoidArm.RIGHT);
        ViewModel.applySwingPose("SwipeBackDown", 0, 5, false, "Y", 0, left, HumanoidArm.LEFT);
        assertNotEquals(new Matrix4f(), right.last().pose());
        assertXMirrored(right.last().pose(), left.last().pose(), "SwipeBackDown");
    }

    @Test
    void scaleSwingDurationSupportsSlowerAndFasterSpeedsWithMinimumOneTick() {
        assertEquals(12, ViewModel.scaleSwingDuration(6, 0.5f));
        assertEquals(6, ViewModel.scaleSwingDuration(6, 1.0f));
        assertEquals(3, ViewModel.scaleSwingDuration(6, 2.0f));
        assertEquals(1, ViewModel.scaleSwingDuration(6, 100.0f));
        assertEquals(6, ViewModel.scaleSwingDuration(6, 0.0f));
        assertEquals(6, ViewModel.scaleSwingDuration(6, Float.NaN));
    }

    @Test
    void shouldSwingDefaultsTrueWhenEnabledInBasicMode() {
        ViewModel viewModel = new ViewModel();
        try {
            viewModel.setEnabled(true);
            assertTrue(viewModel.shouldSwingItem(null));
        } finally {
            viewModel.toggleBind().detach();
        }
    }

    @Test
    void applyHeldPoseHandlesNullPlayerSafely() {
        ViewModel viewModel = new ViewModel();
        try {
            PoseStack stack = new PoseStack();
            viewModel.applyHeldPose(null, 0.0f, 0.0f, stack, HumanoidArm.RIGHT);
            viewModel.applyHeldPose(null, 0.5f, 0.5f, stack, HumanoidArm.LEFT);
            assertTrue(Float.isFinite(stack.last().pose().m30()));
        } finally {
            viewModel.toggleBind().detach();
        }
    }

    @Test
    void leftArmMirrorsRightArmSymmetricallyAcrossBakedSwingModes() {
        ViewModel viewModel = new ViewModel();
        try {
            for (String mode : viewModel.animMode.getOptions()) {
                PoseStack right = new PoseStack();
                PoseStack left = new PoseStack();
                ViewModel.applySwingPose(mode, 0.45f, 5.0f, true, "Y", 35.0f, right, HumanoidArm.RIGHT);
                ViewModel.applySwingPose(mode, 0.45f, 5.0f, true, "Y", 35.0f, left, HumanoidArm.LEFT);
                assertXMirrored(right.last().pose(), left.last().pose(), mode);
            }
        } finally {
            viewModel.toggleBind().detach();
        }
    }

    @Test
    void smoothModeAppliesFullThreeDimensionalMirroredArcAndReturnsToRest() {
        PoseStack right = new PoseStack();
        PoseStack left = new PoseStack();
        ViewModel.applySwingPose("Smooth", 0.45f, 5.0f, false, "Y", 0.0f, right, HumanoidArm.RIGHT);
        ViewModel.applySwingPose("Smooth", 0.45f, 5.0f, false, "Y", 0.0f, left, HumanoidArm.LEFT);

        Matrix4f rightPose = right.last().pose();
        Matrix4f leftPose = left.last().pose();
        assertXMirrored(rightPose, leftPose, "Smooth");
        assertEquals(-rightPose.m30(), leftPose.m30(), 1e-4f, "Smooth m30 (X translation) should mirror");
        assertEquals(rightPose.m31(), leftPose.m31(), 1e-4f, "Smooth m31 (Y translation) should match");
        assertEquals(rightPose.m32(), leftPose.m32(), 1e-4f, "Smooth m32 (Z translation) should match");
        assertNotEquals(0.0f, rightPose.m30(), 1e-3f, "Smooth should translate along X");
        assertNotEquals(0.0f, rightPose.m31(), 1e-3f, "Smooth should translate along Y");
        assertNotEquals(0.0f, rightPose.m32(), 1e-3f, "Smooth should translate along Z");
        assertNotEquals(0.0f, rightPose.m01(), 1e-3f, "Smooth should include YP/ZP arc rotation");

        PoseStack restStart = new PoseStack();
        PoseStack restEnd = new PoseStack();
        ViewModel.applySwingPose("Smooth", 0.0f, 5.0f, false, "Y", 0.0f, restStart, HumanoidArm.RIGHT);
        ViewModel.applySwingPose("Smooth", 1.0f, 5.0f, false, "Y", 0.0f, restEnd, HumanoidArm.RIGHT);
        assertTrue(new Matrix4f().equals(restStart.last().pose(), 1e-4f), "Smooth at progress=0 should be identity");
        assertTrue(new Matrix4f().equals(restEnd.last().pose(), 1e-4f), "Smooth at progress=1 should return to identity");
    }

    @Test
    void newModeEndPitchReturnsSmoothlyToZeroAtSwingEnd() {
        assertEquals(0.0f, ViewModel.newModeEndPitch(0.8f), 1e-3f);
        assertEquals(10.0f, ViewModel.newModeEndPitch(0.9f), 1e-3f);
        assertEquals(0.0f, ViewModel.newModeEndPitch(1.0f), 1e-3f);
    }

    @Test
    void recoverySurvivesClearedSwingAndRepeatedRenderPasses() {
        var cycle = new ViewModel.SwingCycle();
        Object swing = new Object();
        assertEquals(0.5f, cycle.sample(swing, 6, 0.5f, 10.0), 1e-5f);
        assertEquals(0.9f, cycle.sample(null, 0, 0, 12.4), 1e-5f);
        assertEquals(0.9f, cycle.sample(null, 0, 0, 12.4), 1e-5f);
        assertEquals(0.0f, cycle.sample(null, 0, 0, 13.0), 1e-5f);
    }

    @Test
    void rapidRestartCompletesFirstArcBeforeNextOne() {
        var cycle = new ViewModel.SwingCycle();
        Object next = new Object();
        cycle.sample(new Object(), 6, 0, 0);
        assertEquals(4f / 6, cycle.sample(next, 6, 0, 4), 1e-5f);
        assertEquals(5f / 6, cycle.sample(next, 6, 1f / 6, 5), 1e-5f);
        assertEquals(0.5f, cycle.sample(next, 6, 5f / 6, 9), 1e-5f);
        assertEquals(0.0f, cycle.sample(null, 0, 0, 12), 1e-5f);
    }

    @Test
    void customRestPoseMatchesEndOfSwingForEveryModeAndBothArms() {
        ViewModel viewModel = new ViewModel();
        try {
            var modes = viewModel.animMode.getOptions();
            assertTrue(modes.contains("Helicopter"));
            assertTrue(modes.contains("Shake"));
            assertTrue(modes.contains("Circle"));
            for (String mode : modes) {
                for (HumanoidArm arm : HumanoidArm.values()) {
                    PoseStack rest = new PoseStack();
                    PoseStack end = new PoseStack();
                    ViewModel.applySwingPose(mode, 0.0f, 5.0f, false, "Y", 0.0f, rest, arm);
                    ViewModel.applySwingPose(mode, 1.0f, 5.0f, false, "Y", 0.0f, end, arm);
                    assertTrue(rest.last().pose().equals(end.last().pose(), 1e-4f),
                            () -> mode + " " + arm + " pose(0) != pose(1)");
                }
            }
        } finally {
            viewModel.toggleBind().detach();
        }
    }

    @Test
    void helicopterShakeAndCircleAreStillAtRest() throws InterruptedException {
        for (String mode : new String[]{"Helicopter", "Shake", "Circle"}) {
            for (HumanoidArm arm : HumanoidArm.values()) {
                PoseStack restAtT0 = new PoseStack();
                ViewModel.applySwingPose(mode, 0.0f, 5.0f, false, "Y", 0.0f, restAtT0, arm);
                Thread.sleep(15L);
                PoseStack restAtT1 = new PoseStack();
                ViewModel.applySwingPose(mode, 0.0f, 5.0f, false, "Y", 0.0f, restAtT1, arm);
                PoseStack end = new PoseStack();
                ViewModel.applySwingPose(mode, 1.0f, 5.0f, false, "Y", 0.0f, end, arm);

                Matrix4f identity = new Matrix4f();
                assertTrue(identity.equals(restAtT0.last().pose(), 1e-4f),
                        () -> mode + " " + arm + " should be identity at rest (progress=0)");
                assertTrue(restAtT0.last().pose().equals(restAtT1.last().pose(), 1e-4f),
                        () -> mode + " " + arm + " rest pose should not jitter over time");
                assertTrue(identity.equals(end.last().pose(), 1e-4f),
                        () -> mode + " " + arm + " should return to identity at progress=1");
            }
        }
    }

    @Test
    void swingCycleCompletesFullArcForFastSlowAndEmptyHandSwings() {
        var cycle = new ViewModel.SwingCycle();
        assertEquals(0.0f, cycle.sample(null, 0, 0.0f, 0.0), 1e-5f);

        Object emptyHandSwing = new Object();
        int scaledTicks = ViewModel.scaleSwingDuration(6, 0.5f);
        assertEquals(12, scaledTicks);
        assertEquals(0.0f, cycle.sample(emptyHandSwing, scaledTicks, 0.0f, 100.0), 1e-5f);
        // Even if vanilla clears the swing description halfway through, the full [0,1] arc completes
        assertEquals(0.5f, cycle.sample(null, 0, 0.0f, 106.0), 1e-5f);
        assertEquals(0.75f, cycle.sample(null, 0, 0.0f, 109.0), 1e-5f);
        assertEquals(0.0f, cycle.sample(null, 0, 0.0f, 112.0), 1e-5f);
    }

    private static void assertXMirrored(Matrix4f right, Matrix4f left, String mode) {
        assertEquals(right.m00(), left.m00(), 1e-4f, mode + " m00");
        assertEquals(-right.m01(), left.m01(), 1e-4f, mode + " m01");
        assertEquals(-right.m02(), left.m02(), 1e-4f, mode + " m02");
        assertEquals(-right.m03(), left.m03(), 1e-4f, mode + " m03 (X translation)");
        assertEquals(-right.m10(), left.m10(), 1e-4f, mode + " m10");
        assertEquals(right.m11(), left.m11(), 1e-4f, mode + " m11");
        assertEquals(right.m12(), left.m12(), 1e-4f, mode + " m12");
        assertEquals(right.m13(), left.m13(), 1e-4f, mode + " m13 (Y translation)");
        assertEquals(-right.m20(), left.m20(), 1e-4f, mode + " m20");
        assertEquals(right.m21(), left.m21(), 1e-4f, mode + " m21");
        assertEquals(right.m22(), left.m22(), 1e-4f, mode + " m22");
        assertEquals(right.m23(), left.m23(), 1e-4f, mode + " m23 (Z translation)");
    }
}
