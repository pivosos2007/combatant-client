/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.ItemIdSetValue;
import combatant.client.config.values.ModeValue;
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

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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

    @Test
    void existingAnimationModesRemainAndNewStylesAreAppended() {
        ViewModel viewModel = new ViewModel();
        try {
            List<String> modes = viewModel.animMode.getOptions();
            for (String legacy : List.of("Back", "Smooth Down", "Block", "Smooth", "Swipe Back", "Block Down",
                    "New", "7", "Forward", "Glide", "Tap", "Blocking", "Touch", "Slant", "Spin",
                    "Helicopter", "Stab", "Circle", "Wave", "360 Swing", "SmoothVanilla", "SwipeBackDown",
                    "Vanilla", "Flip", "Side", "Overhead", "Hammer", "Chop", "Arc", "Double", "Shake",
                    "Shove", "Slash", "Thrust")) {
                assertTrue(modes.contains(legacy), "Missing legacy animation mode: " + legacy);
            }
            assertEquals(List.of("Fluid Arc", "Feather Flick", "Heavy Cleave", "Snap Slash", "Pendulum", "Orbit Twist"),
                    modes.subList(modes.size() - 6, modes.size()));
            assertEquals(40, modes.size());
        } finally {
            viewModel.toggleBind().detach();
        }
    }

    @Test
    void newSwingStylesMirrorRestAtIdentityAndStayDistinct() {
        List<String> newModes = List.of("Fluid Arc", "Feather Flick", "Heavy Cleave", "Snap Slash", "Pendulum", "Orbit Twist");
        Matrix4f previous = null;
        for (String mode : newModes) {
            for (HumanoidArm arm : HumanoidArm.values()) {
                assertTrue(new Matrix4f().equals(poseMatrix(mode, 0.0f, arm, ViewModel.PoseConfig.DEFAULT, false, "Y", 0.0f, false), 1e-4f),
                        () -> mode + " " + arm + " must be identity at progress 0");
                assertTrue(new Matrix4f().equals(poseMatrix(mode, 1.0f, arm, ViewModel.PoseConfig.DEFAULT, false, "Y", 0.0f, false), 1e-4f),
                        () -> mode + " " + arm + " must be identity at progress 1");
                Matrix4f right = poseMatrix(mode, 0.45f, HumanoidArm.RIGHT, ViewModel.PoseConfig.DEFAULT, true, "Y", 35.0f, false);
                Matrix4f left = poseMatrix(mode, 0.45f, HumanoidArm.LEFT, ViewModel.PoseConfig.DEFAULT, true, "Y", 35.0f, false);
                assertXMirrored(right, left, mode);
                assertFinite(right, mode + " right");
                assertFinite(left, mode + " left");
            }
            Matrix4f mid = poseMatrix(mode, 0.45f, HumanoidArm.RIGHT, ViewModel.PoseConfig.DEFAULT, false, "Y", 0.0f, false);
            assertNotEquals(new Matrix4f(), mid, mode + " must move during the swing");
            assertOrthonormal(mid, mode);
            if (previous != null) {
                assertFalse(previous.equals(mid, 1e-4f), mode + " should differ from the previous new style");
            }
            previous = mid;
            for (float p = 0.02f; p < 1.0f; p += 0.08f) {
                assertFinite(poseMatrix(mode, p, HumanoidArm.RIGHT, ViewModel.PoseConfig.DEFAULT, true, "X", 20.0f, false), mode + " p=" + p);
            }
        }
    }

    @Test
    void everyModeStaysARigidRotationWithoutNonUniformScaleShear() {
        ViewModel viewModel = new ViewModel();
        try {
            for (String mode : viewModel.animMode.getOptions()) {
                for (float progress : new float[]{0.0f, 0.2f, 0.45f, 0.8f, 1.0f}) {
                    Matrix4f matrix = poseMatrix(mode, progress, HumanoidArm.RIGHT,
                            ViewModel.PoseConfig.DEFAULT, true, "Z", 25.0f, false);
                    assertFinite(matrix, mode + " p=" + progress);
                    assertOrthonormal(matrix, mode + " p=" + progress);
                }
            }
        } finally {
            viewModel.toggleBind().detach();
        }
    }

    @Test
    void curvesHaveExactRestEndpointsAndDistinctInteriorSamples() {
        ViewModel viewModel = new ViewModel();
        try {
            List<String> curves = viewModel.animCurve.getOptions();
            assertEquals(List.of("Smooth", "Snappy", "Linear", "Overshoot", "Cubic"), curves);
            for (String curve : curves) {
                ViewModel.PoseConfig config = new ViewModel.PoseConfig(curve, 1.0f, 1.0f, 0.5f, 1.0f, 0.25f);
                assertTrue(new Matrix4f().equals(poseMatrix("Smooth", 0.0f, config), 1e-4f), curve + " endpoint 0");
                assertTrue(new Matrix4f().equals(poseMatrix("Smooth", 1.0f, config), 1e-4f), curve + " endpoint 1");
                for (float p = 0.05f; p < 1.0f; p += 0.05f) {
                    assertFinite(poseMatrix("Smooth", p, config), curve + " p=" + p);
                }
                assertNotEquals(poseMatrix("Smooth", 0.25f, config), poseMatrix("Smooth", 0.75f, config),
                        curve + " should not be time-symmetric");
            }
            Matrix4f smoothQuarter = poseMatrix("Smooth", 0.25f, new ViewModel.PoseConfig("Smooth", 1, 1, 0.5f, 1, 0.25f));
            for (String other : List.of("Snappy", "Linear", "Overshoot", "Cubic")) {
                Matrix4f candidate = poseMatrix("Smooth", 0.25f, new ViewModel.PoseConfig(other, 1, 1, 0.5f, 1, 0.25f));
                assertFalse(smoothQuarter.equals(candidate, 1e-4f), "Curve " + other + " should differ from Smooth at p=0.25");
            }
            Matrix4f smoothMid = poseMatrix("Smooth", 0.5f, new ViewModel.PoseConfig("Smooth", 1, 1, 0.5f, 1, 0.25f));
            assertFalse(smoothMid.equals(poseMatrix("Smooth", 0.5f,
                    new ViewModel.PoseConfig("Snappy", 1, 1, 0.5f, 1, 0.25f)), 1e-4f), "Snappy differs at p=0.5");
            assertFalse(smoothMid.equals(poseMatrix("Smooth", 0.5f,
                    new ViewModel.PoseConfig("Overshoot", 1, 1, 0.5f, 1, 0.25f)), 1e-4f), "Overshoot differs at p=0.5");
        } finally {
            viewModel.toggleBind().detach();
        }
    }

    @Test
    void tuningConfigClampsNonFiniteValuesAndScalesDriveTheMatrix() {
        ViewModel.PoseConfig sanitized = new ViewModel.PoseConfig("Unknown", Float.NaN,
                Float.POSITIVE_INFINITY, Float.NaN, Float.NEGATIVE_INFINITY, Float.NaN);
        assertEquals("Smooth", sanitized.curve());
        assertEquals(1.0f, sanitized.rotationScale(), 1e-6f);
        assertEquals(1.0f, sanitized.translationScale(), 1e-6f);
        assertEquals(0.5f, sanitized.followThrough(), 1e-6f);
        assertEquals(1.0f, sanitized.offhandStrength(), 1e-6f);
        assertEquals(0.25f, sanitized.accent(), 1e-6f);

        ViewModel.PoseConfig clamped = new ViewModel.PoseConfig("overshoot", 5f, -3f, 9f, 7f, -2f);
        assertEquals("Overshoot", clamped.curve());
        assertEquals(2.0f, clamped.rotationScale(), 1e-6f);
        assertEquals(0.0f, clamped.translationScale(), 1e-6f);
        assertEquals(2.0f, clamped.followThrough(), 1e-6f);
        assertEquals(2.0f, clamped.offhandStrength(), 1e-6f);
        assertEquals(0.0f, clamped.accent(), 1e-6f);

        ViewModel.PoseConfig base = new ViewModel.PoseConfig("Smooth", 1f, 1f, 0.5f, 1f, 0.25f);
        Matrix4f full = poseMatrix("Smooth", 0.45f, base);

        Matrix4f noRotation = poseMatrix("Smooth", 0.45f, new ViewModel.PoseConfig("Smooth", 0f, 1f, 0.5f, 1f, 0.25f));
        assertEquals(1.0f, noRotation.m00(), 1e-4f);
        assertEquals(0.0f, noRotation.m01(), 1e-4f);
        assertEquals(0.0f, noRotation.m10(), 1e-4f);
        assertEquals(1.0f, noRotation.m11(), 1e-4f);
        assertEquals(1.0f, noRotation.m22(), 1e-4f);
        assertFalse(full.equals(noRotation, 1e-4f));

        Matrix4f noTranslation = poseMatrix("Smooth", 0.45f, new ViewModel.PoseConfig("Smooth", 1f, 0f, 0.5f, 1f, 0.25f));
        assertEquals(0.0f, noTranslation.m30(), 1e-4f);
        assertEquals(0.0f, noTranslation.m31(), 1e-4f);
        assertEquals(0.0f, noTranslation.m32(), 1e-4f);
        assertNotEquals(0.0f, noTranslation.m01(), 1e-3f, "rotation should remain with zero translation scale");

        Matrix4f doubleTranslation = poseMatrix("Smooth", 0.45f, new ViewModel.PoseConfig("Smooth", 1f, 2f, 0.5f, 1f, 0.25f));
        assertEquals(full.m30() * 2.0f, doubleTranslation.m30(), 1e-4f);
        assertEquals(full.m31() * 2.0f, doubleTranslation.m31(), 1e-4f);
        assertEquals(full.m32() * 2.0f, doubleTranslation.m32(), 1e-4f);

        Matrix4f noFollow = poseMatrix("Smooth", 0.7f, new ViewModel.PoseConfig("Smooth", 1f, 1f, 0f, 1f, 0.25f));
        Matrix4f strongFollow = poseMatrix("Smooth", 0.7f, new ViewModel.PoseConfig("Smooth", 1f, 1f, 2f, 1f, 0.25f));
        assertFalse(noFollow.equals(strongFollow, 1e-4f), "follow-through should change late-phase pose");
        assertTrue(new Matrix4f().equals(poseMatrix("Smooth", 0.0f,
                new ViewModel.PoseConfig("Smooth", 1f, 1f, 2f, 1f, 2f)), 1e-4f));
        assertTrue(new Matrix4f().equals(poseMatrix("Smooth", 1.0f,
                new ViewModel.PoseConfig("Smooth", 1f, 1f, 2f, 1f, 2f)), 1e-4f));

        ViewModel.PoseConfig offhandConfig = new ViewModel.PoseConfig("Smooth", 1f, 1f, 0.5f, 0.5f, 0f);
        Matrix4f asMain = poseMatrix("Smooth", 0.45f, HumanoidArm.RIGHT, offhandConfig, false, "Y", 0f, false);
        Matrix4f asOffhand = poseMatrix("Smooth", 0.45f, HumanoidArm.RIGHT, offhandConfig, false, "Y", 0f, true);
        assertEquals(asMain.m30() * 0.5f, asOffhand.m30(), 1e-4f, "offhand multiplier scales X translation");
        assertEquals(asMain.m31() * 0.5f, asOffhand.m31(), 1e-4f, "offhand multiplier scales Y translation");
        assertEquals(asMain.m32() * 0.5f, asOffhand.m32(), 1e-4f, "offhand multiplier scales Z translation");
        assertFalse(asMain.equals(asOffhand, 1e-4f));
        Matrix4f zeroOffhand = poseMatrix("Smooth", 0.45f, HumanoidArm.RIGHT,
                new ViewModel.PoseConfig("Smooth", 1f, 1f, 0.5f, 0f, 0f), false, "Y", 0f, true);
        assertTrue(new Matrix4f().equals(zeroOffhand, 1e-4f), "zero offhand strength should rest at identity for Smooth");

        PoseStack safeStack = new PoseStack();
        ViewModel.applySwingPose(safeStack, HumanoidArm.RIGHT, new ViewModel.PoseRequest("Smooth", Float.NaN,
                Float.POSITIVE_INFINITY, true, null, Float.NaN, sanitized, false));
        assertFinite(safeStack.last().pose(), "non-finite request");
    }

    @Test
    void spinKeepsPivotMirrorsAcrossAxesAndChangesRotation() {
        ViewModel.PoseConfig config = ViewModel.PoseConfig.DEFAULT;
        Matrix4f base = poseMatrix("Smooth", 0.45f, HumanoidArm.RIGHT, config, false, "Y", 0f, false);
        for (String axis : new String[]{"X", "Y", "Z"}) {
            Matrix4f spunRight = poseMatrix("Smooth", 0.45f, HumanoidArm.RIGHT, config, true, axis, 35f, false);
            Matrix4f spunLeft = poseMatrix("Smooth", 0.45f, HumanoidArm.LEFT, config, true, axis, 35f, false);
            assertXMirrored(spunRight, spunLeft, "spin " + axis);
            assertFinite(spunRight, "spin " + axis);
            assertOrthonormal(spunRight, "spin " + axis);
            assertEquals(base.m30(), spunRight.m30(), 1e-4f, axis + " spin must preserve pivot X");
            assertEquals(base.m31(), spunRight.m31(), 1e-4f, axis + " spin must preserve pivot Y");
            assertEquals(base.m32(), spunRight.m32(), 1e-4f, axis + " spin must preserve pivot Z");
            assertFalse(base.equals(spunRight, 1e-4f), axis + " spin must change orientation");
        }
        PoseStack nanSpin = new PoseStack();
        ViewModel.applySwingPose(nanSpin, HumanoidArm.RIGHT, new ViewModel.PoseRequest("Smooth", 0.45f, 5f,
                true, "Y", Float.NaN, config, false));
        assertFinite(nanSpin.last().pose(), "NaN spin");
    }

    @Test
    void handOffsetsRespectSwingEnabledAndLiquidLayering() {
        PoseStack enabled = new PoseStack();
        ViewModel.applyBasicHandOffsets(enabled, false, true, 0.25f, -0.1f, 0.3f, 0.5f);
        Matrix4f enabledMatrix = enabled.last().pose();
        assertEquals(0.25f, enabledMatrix.m30(), 1e-4f);
        assertEquals(-0.1f, enabledMatrix.m31(), 1e-4f);
        assertEquals(0.3f, enabledMatrix.m32(), 1e-4f);

        PoseStack swingDisabled = new PoseStack();
        ViewModel.applyBasicHandOffsets(swingDisabled, true, false, 0.25f, -0.1f, 0.3f, 0.5f);
        Matrix4f disabledMatrix = swingDisabled.last().pose();
        assertEquals(0.0f, disabledMatrix.m30(), 1e-4f);
        assertEquals(0.0f, disabledMatrix.m31(), 1e-4f);
        assertEquals(0.5f, disabledMatrix.m32(), 1e-4f, "liquid offset applies even without swing offsets");

        PoseStack nonFinite = new PoseStack();
        ViewModel.applyBasicHandOffsets(nonFinite, true, true, Float.NaN, Float.POSITIVE_INFINITY, 0f, Float.NaN);
        assertTrue(new Matrix4f().equals(nonFinite.last().pose(), 1e-4f));
    }

    @Test
    void equipLoweringIsSanitizedAndVisibleIndependentlyOfSwingToggle() {
        assertEquals(0.5f, ViewModel.scaleEquipProgress(0.5f, 1.0f), 1e-5f);
        assertEquals(0.25f, ViewModel.scaleEquipProgress(0.5f, 0.5f), 1e-5f);
        assertEquals(0.5f, ViewModel.scaleEquipProgress(0.5f, Float.NaN), 1e-5f);
        assertEquals(0.0f, ViewModel.scaleEquipProgress(Float.NaN, 1.0f), 1e-5f);
        assertEquals(1.0f, ViewModel.scaleEquipProgress(0.5f, 2.0f), 1e-5f);

        ViewModel viewModel = new ViewModel();
        try {
            BooleanValue swingEnabled = (BooleanValue) setting(viewModel, "swing_enabled");
            assertNotNull(swingEnabled);
            assertTrue(setting(viewModel, "equip_lowering_factor").isVisible());
            swingEnabled.set(false);
            assertTrue(setting(viewModel, "equip_lowering_factor").isVisible(),
                    "equip lowering applies regardless of swing toggle and must stay visible");
            assertFalse(setting(viewModel, "swing_offset_x").isVisible());
        } finally {
            viewModel.toggleBind().detach();
        }
    }

    @Test
    void newSettingVisibilityTracksModeSwingMiniAndSpinDependencies() {
        ViewModel viewModel = new ViewModel();
        try {
            BooleanValue swingEnabled = (BooleanValue) setting(viewModel, "swing_enabled");
            BooleanValue continuousSpin = (BooleanValue) setting(viewModel, "anim_spin_enabled");
            BooleanValue miniAll = (BooleanValue) setting(viewModel, "mini_all_items");
            ItemIdSetValue miniItems = (ItemIdSetValue) setting(viewModel, "mini_items");
            ModeValue mode = (ModeValue) setting(viewModel, "mode");

            for (String key : List.of("anim_profile", "anim_mode", "anim_speed", "anim_strength", "anim_curve",
                    "anim_rotation_scale", "anim_translation_scale", "anim_follow_through",
                    "anim_offhand_strength", "anim_accent", "anim_spin_enabled")) {
                assertTrue(setting(viewModel, key).isVisible(), key + " should be visible in Basic mode with swing on");
            }
            assertFalse(setting(viewModel, "anim_spin_speed").isVisible());
            assertFalse(setting(viewModel, "anim_spin_axis").isVisible());
            continuousSpin.set(true);
            assertTrue(setting(viewModel, "anim_spin_speed").isVisible());
            assertTrue(setting(viewModel, "anim_spin_axis").isVisible());

            swingEnabled.set(false);
            for (String key : List.of("anim_profile", "anim_mode", "anim_speed", "anim_strength", "anim_curve",
                    "anim_rotation_scale", "anim_translation_scale", "anim_follow_through",
                    "anim_offhand_strength", "anim_accent", "anim_spin_enabled", "anim_spin_speed",
                    "anim_spin_axis", "swing_offset_x")) {
                assertFalse(setting(viewModel, key).isVisible(), key + " should hide when swing is disabled");
            }
            assertTrue(setting(viewModel, "equip_lowering_factor").isVisible());
            assertTrue(setting(viewModel, "liquid_offset_z").isVisible());
            swingEnabled.set(true);
            continuousSpin.set(false);

            assertFalse(setting(viewModel, "mini_scale").isVisible());
            miniAll.set(true);
            assertTrue(setting(viewModel, "mini_scale").isVisible());
            assertFalse(miniItems.isVisible());
            miniAll.set(false);
            assertTrue(miniItems.addId("diamond_sword"));
            assertTrue(setting(viewModel, "mini_scale").isVisible());

            assertTrue(mode.set("HMI").isApplied());
            assertFalse(setting(viewModel, "anim_mode").isVisible());
            assertFalse(setting(viewModel, "equip_lowering_factor").isVisible());
            assertFalse(setting(viewModel, "swing_offset_x").isVisible());
            assertTrue(setting(viewModel, "mini_all_items").isVisible());
            assertTrue(setting(viewModel, "mini_scale").isVisible());
        } finally {
            viewModel.toggleBind().detach();
        }
    }

    @Test
    void profilesApplyCuratedValuesAndManualTuningReturnsToCustom() {
        ViewModel viewModel = new ViewModel();
        try {
            assertEquals("Custom", viewModel.animProfile.get());
            assertEquals(List.of("Custom", "Balanced", "Competitive", "Cinematic", "Minimal"),
                    viewModel.animProfile.getOptions());
            assertTrue(viewModel.animProfile.set("Cinematic").isApplied());
            assertEquals("Cinematic", viewModel.animProfile.get());
            assertEquals("Fluid Arc", viewModel.animMode.get());
            assertEquals(0.9f, viewModel.animSpeed.get(), 1e-5f);
            assertEquals(6.5f, viewModel.animStrength.get(), 1e-5f);
            assertEquals("Cubic", viewModel.animCurve.get());
            assertEquals(1.15f, viewModel.animRotationScale.get(), 1e-5f);
            assertEquals(1.1f, viewModel.animTranslationScale.get(), 1e-5f);
            assertEquals(1.1f, viewModel.animFollowThrough.get(), 1e-5f);
            assertEquals(1.0f, viewModel.animOffhandStrength.get(), 1e-5f);
            assertEquals(0.6f, viewModel.animAccent.get(), 1e-5f);

            assertTrue(viewModel.animSpeed.set(1.5f).isApplied());
            assertEquals("Custom", viewModel.animProfile.get(), "manual tuning should switch to Custom");
            assertEquals(1.5f, viewModel.animSpeed.get(), 1e-5f);

            assertTrue(viewModel.animProfile.set("Competitive").isApplied());
            assertEquals("Snap Slash", viewModel.animMode.get());
            assertEquals("Snappy", viewModel.animCurve.get());
            assertEquals(1.35f, viewModel.animSpeed.get(), 1e-5f);
            assertTrue(viewModel.animCurve.select("Linear").isApplied());
            assertEquals("Custom", viewModel.animProfile.get(), "manual curve change should switch to Custom");

            assertTrue(viewModel.animProfile.set("Minimal").isApplied());
            assertEquals("Smooth", viewModel.animMode.get());
            assertEquals("Linear", viewModel.animCurve.get());
            assertEquals(2.5f, viewModel.animStrength.get(), 1e-5f);
            assertEquals(0.0f, viewModel.animAccent.get(), 1e-5f);

            assertTrue(viewModel.animProfile.set("Balanced").isApplied());
            assertEquals("Smooth", viewModel.animMode.get());
            assertEquals(1.0f, viewModel.animSpeed.get(), 1e-5f);
            assertEquals(5.0f, viewModel.animStrength.get(), 1e-5f);
            assertEquals(0.5f, viewModel.animFollowThrough.get(), 1e-5f);
            assertEquals(0.25f, viewModel.animAccent.get(), 1e-5f);
        } finally {
            viewModel.toggleBind().detach();
        }

        ViewModel loaded = new ViewModel();
        try {
            loaded.getSettingDefs();
            loaded.animMode.fromJson("Arc");
            loaded.animSpeed.fromJson(2.5);
            loaded.animStrength.fromJson(7.0);
            loaded.animProfile.fromJson("Cinematic");
            assertEquals("Arc", loaded.animMode.get(), "loading saved values must not apply a preset");
            assertEquals(2.5f, loaded.animSpeed.get(), 1e-5f);
            assertEquals(7.0f, loaded.animStrength.get(), 1e-5f);
            assertEquals("Cinematic", loaded.animProfile.get());
        } finally {
            loaded.toggleBind().detach();
        }
    }

    @Test
    void swingCycleSequencesMultipleRapidReswings() {
        var cycle = new ViewModel.SwingCycle();
        Object first = new Object();
        Object second = new Object();
        Object third = new Object();
        assertEquals(0.0f, cycle.sample(first, 6, 0.0f, 0.0), 1e-5f);
        assertEquals(2f / 6f, cycle.sample(second, 6, 0.0f, 2.0), 1e-5f);
        assertEquals(4f / 6f, cycle.sample(third, 6, 0.0f, 4.0), 1e-5f);
        assertEquals(0.5f, cycle.sample(null, 0, 0.0f, 9.0), 1e-5f);
        assertEquals(2f / 6f, cycle.sample(null, 0, 0.0f, 14.0), 1e-5f);
        assertEquals(0.0f, cycle.sample(null, 0, 0.0f, 18.0), 1e-5f);
    }

    private static ConfigValue<?> setting(ViewModel viewModel, String name) {
        ConfigValue<?> value = viewModel.getConfigValue(name);
        assertNotNull(value, "Missing setting: " + name);
        return value;
    }

    private static Matrix4f poseMatrix(String mode, float progress, ViewModel.PoseConfig config) {
        return poseMatrix(mode, progress, HumanoidArm.RIGHT, config, false, "Y", 0.0f, false);
    }

    private static Matrix4f poseMatrix(String mode, float progress, HumanoidArm arm, ViewModel.PoseConfig config,
                                       boolean applySpin, String spinAxis, float spinDegrees, boolean offhand) {
        PoseStack stack = new PoseStack();
        ViewModel.applySwingPose(stack, arm, new ViewModel.PoseRequest(mode, progress, 5.0f, applySpin,
                spinAxis, spinDegrees, config, offhand));
        return new Matrix4f(stack.last().pose());
    }

    private static void assertFinite(Matrix4f matrix, String context) {
        float[] values = {matrix.m00(), matrix.m01(), matrix.m02(), matrix.m03(),
                matrix.m10(), matrix.m11(), matrix.m12(), matrix.m13(),
                matrix.m20(), matrix.m21(), matrix.m22(), matrix.m23(),
                matrix.m30(), matrix.m31(), matrix.m32(), matrix.m33()};
        for (int i = 0; i < values.length; i++) {
            float value = values[i];
            assertTrue(Float.isFinite(value), context + " matrix entry " + i + " is not finite: " + value);
        }
    }

    private static void assertOrthonormal(Matrix4f matrix, String context) {
        float c0x = matrix.m00(), c0y = matrix.m10(), c0z = matrix.m20();
        float c1x = matrix.m01(), c1y = matrix.m11(), c1z = matrix.m21();
        float c2x = matrix.m02(), c2y = matrix.m12(), c2z = matrix.m22();
        assertEquals(1.0f, c0x * c0x + c0y * c0y + c0z * c0z, 1e-3f, context + " col0 length");
        assertEquals(1.0f, c1x * c1x + c1y * c1y + c1z * c1z, 1e-3f, context + " col1 length");
        assertEquals(1.0f, c2x * c2x + c2y * c2y + c2z * c2z, 1e-3f, context + " col2 length");
        assertEquals(0.0f, c0x * c1x + c0y * c1y + c0z * c1z, 1e-3f, context + " col0.col1");
        assertEquals(0.0f, c0x * c2x + c0y * c2y + c0z * c2z, 1e-3f, context + " col0.col2");
        assertEquals(0.0f, c1x * c2x + c1y * c2y + c1z * c2z, 1e-3f, context + " col1.col2");
        float det = c0x * (c1y * c2z - c1z * c2y)
                - c0y * (c1x * c2z - c1z * c2x)
                + c0z * (c1x * c2y - c1y * c2x);
        assertEquals(1.0f, det, 1e-3f, context + " determinant");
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
        assertEquals(-right.m30(), left.m30(), 1e-4f, mode + " m30 (X translation)");
        assertEquals(right.m31(), left.m31(), 1e-4f, mode + " m31 (Y translation)");
        assertEquals(right.m32(), left.m32(), 1e-4f, mode + " m32 (Z translation)");
        assertEquals(right.m33(), left.m33(), 1e-4f, mode + " m33");
    }
}
