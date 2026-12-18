/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class ViewModelSwingTest {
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
    void leftArmMirrorsRightArmSymmetricallyAcrossBakedSwingModes() {
        String[] modes = {"SwipeBackDown", "Swipe Back", "New", "Block Down", "Forward", "Side", "Hammer", "Arc"};
        for (String mode : modes) {
            PoseStack right = new PoseStack();
            PoseStack left = new PoseStack();
            ViewModel.applySwingPose(mode, 0.45f, 1.0f, true, "Y", 35.0f, right, HumanoidArm.RIGHT);
            ViewModel.applySwingPose(mode, 0.45f, 1.0f, true, "Y", 35.0f, left, HumanoidArm.LEFT);
            assertXMirrored(right.last().pose(), left.last().pose(), mode);
        }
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
