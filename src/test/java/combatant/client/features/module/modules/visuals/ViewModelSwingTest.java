/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ViewModelSwingTest {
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
        viewModel.setEnabled(true);
        assertTrue(viewModel.shouldSwingItem(null));
    }

    @Test
    void leftArmMirrorsRightArmSymmetricallyAcrossBakedSwingModes() {
        String[] modes = {"Smooth", "SwipeBackDown", "Swipe Back", "New", "Block Down", "Forward", "Side", "Hammer", "Arc"};
        for (String mode : modes) {
            PoseStack right = new PoseStack();
            PoseStack left = new PoseStack();
            ViewModel.applySwingPose(mode, 0.45f, 5.0f, true, "Y", 35.0f, right, HumanoidArm.RIGHT);
            ViewModel.applySwingPose(mode, 0.45f, 5.0f, true, "Y", 35.0f, left, HumanoidArm.LEFT);
            assertXMirrored(right.last().pose(), left.last().pose(), mode);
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
