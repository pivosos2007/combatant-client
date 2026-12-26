/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.combat;

import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.block.interaction.BlockInteractionPipeline;
import combatant.client.util.block.interaction.FaceVisibility;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import combatant.client.config.values.ModeValue;
import combatant.client.util.raycast.RaycastUtil;
import combatant.client.util.target.TargetingUtil;

import java.util.concurrent.atomic.AtomicLong;

public enum CombatRotationModeUtil {
    ;

    public static final String MODE_ROTATIONS = "ROTATIONS";
    public static final String MODE_NO_ROTATIONS = "NO_ROTATIONS";

    public static boolean usesRotations(ModeValue modeValue) {
        return modeValue != null && MODE_ROTATIONS.equalsIgnoreCase(modeValue.get());
    }

    public static boolean isNoRotations(ModeValue modeValue) {
        return modeValue != null && MODE_NO_ROTATIONS.equalsIgnoreCase(modeValue.get());
    }

    /**
     * GCD-grid yaw offsets in mouse steps used to make consecutive placement aims distinct.
     * No entry is zero and adjacent entries differ by at least two steps (including the wrap), so
     * a varied aim differs from an unvaried one and after normalization the resulting yaw still
     * differs by at least one grid step even when Rotation.normalize() nudges a 0.5-multiple
     * delta. At the highest vanilla sensitivity one step is about 0.61 degrees, keeping every
     * offset below 1.3 degrees inside the aimed face and below the 2 degree floor GrimAC's
     * DuplicateRotPlace check needs before comparing deltas.
     */
    private static final int[] AIM_YAW_STEP_PATTERN = {2, -2, 2, -2, 1, -1, 2, -2, 1, -1};
    private static final float FALLBACK_AIM_STEP_DEGREES = 0.05f;
    private static final AtomicLong AIM_EPOCH = new AtomicLong();

    /**
     * Advances the aim-variation epoch after one admitted block interaction. Consecutive
     * placements therefore never reuse the same yaw offset, which keeps their preceding
     * move-packet yaw deltas distinct (GrimAC DuplicateRotPlace).
     */
    public static void noteBlockInteractionAdmitted() {
        AIM_EPOCH.incrementAndGet();
    }

    /**
     * Adds a small GCD-grid yaw offset to an unnormalized aim rotation. The offset is stable for
     * every aim computed before the next admitted block interaction, so re-aiming while waiting
     * does not drift or oscillate, and changes after each admitted placement so two placements
     * can never carry the same preceding yaw delta. Normalize the result afterwards;
     * {@link #variedAim(BlockHitResult, Vec3)} does both steps.
     *
     * @param rawAim unnormalized rotation toward the clicked point, or null
     * @return the yaw-varied rotation, or the input when it is null or non-finite
     */
    public static Rotation varyAimRotation(Rotation rawAim) {
        if (rawAim == null) return null;
        float yaw = rawAim.yaw();
        float pitch = rawAim.pitch();
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return rawAim;
        double gcd = RotationUtil.gcd();
        float step = (float) (gcd > 0.0 && Double.isFinite(gcd) ? gcd : FALLBACK_AIM_STEP_DEGREES);
        int unit = AIM_YAW_STEP_PATTERN[(int) Math.floorMod(AIM_EPOCH.get(), (long) AIM_YAW_STEP_PATTERN.length)];
        float variedYaw = yaw + unit * step;
        if (!Float.isFinite(variedYaw)) return rawAim;
        return new Rotation(variedYaw, pitch);
    }

    /**
     * Rotation toward a block hit with a small GCD-grid yaw variation, normalized against the
     * server view like the plain {@code lookingAt(...).normalize()} path. Callers that already
     * hold a raw rotation use {@link #varyAimRotation(Rotation)} followed by normalize.
     *
     * @param hit block hit whose click point is aimed at
     * @param eyes current eye position
     * @return normalized varied rotation, or Rotation.ZERO for null input
     */
    public static Rotation variedAim(BlockHitResult hit, Vec3 eyes) {
        if (hit == null || hit.getLocation() == null || eyes == null) return Rotation.ZERO;
        return varyAimRotation(Rotation.lookingAt(hit.getLocation(), eyes)).normalize();
    }

    public static boolean canClickBlock(LocalPlayer player, BlockHitResult hit, double reach, boolean rotate) {
        return player != null && canClickBlock(player.getEyePosition(), FaceVisibility.serverEyePosition(player),
                hit, reach, rotate, rotate ? RotationManager.INSTANCE.getServerRotation() : null);
    }

    static boolean canClickBlock(Vec3 eyes, Vec3 sentEyes, BlockHitResult hit, double reach,
                                 boolean rotate, Rotation sentLook) {
        if (hit == null || eyes == null || sentEyes == null || !Double.isFinite(reach) || reach <= 0.0) return false;
        var pos = hit.getBlockPos();
        AABB cube = new AABB(pos);
        return cube.distanceToSqr(eyes) <= reach * reach && cube.distanceToSqr(sentEyes) <= reach * reach
                && FaceVisibility.isVisibleFrom(eyes, pos, hit.getDirection())
                && FaceVisibility.isVisibleFrom(sentEyes, pos, hit.getDirection())
                && (!rotate || BlockInteractionPipeline.rayMeetsCube(sentEyes, sentLook, pos, reach));
    }

    public static boolean canAttackWithoutRotations(Minecraft mc, LivingEntity target, double range) {
        return canAttackWithoutRotations(mc, target, range, false);
    }

    public static boolean canAttackWithoutRotations(Minecraft mc,
                                                    LivingEntity target,
                                                    double range,
                                                    boolean requireLineOfSight) {
        if (mc == null || mc.player == null || target == null || !target.isAlive()) {
            return false;
        }

        double safeRange = Math.max(0.0, range);
        Vec3 eyes = mc.player.getEyePosition();
        double distSq = TargetingUtil.distanceToEntityBoxSq(eyes, target);
        if (distSq > safeRange * safeRange) {
            return false;
        }

        return !requireLineOfSight || hasLineOfSightToEntityBox(eyes, target.getBoundingBox(), safeRange);
    }

    public static boolean hasLineOfSightToEntityBox(Vec3 eyes, AABB box, double range) {
        if (eyes == null || box == null) {
            return false;
        }

        if (box.contains(eyes)) {
            return true;
        }

        double maxDistanceSq = range * range + 1.0E-6;
        double centerX = (box.minX + box.maxX) * 0.5;
        double centerY = (box.minY + box.maxY) * 0.5;
        double centerZ = (box.minZ + box.maxZ) * 0.5;
        double verticalInset = Math.min(0.25, Math.max(0.0, (box.maxY - box.minY) * 0.25));
        double lowerY = box.minY + verticalInset;
        double upperY = box.maxY - verticalInset;

        return isVisiblePointInRange(eyes, clampToBox(eyes, box), maxDistanceSq)
                || isVisiblePointInRange(eyes, new Vec3(centerX, centerY, centerZ), maxDistanceSq)
                || isVisiblePointInRange(eyes, new Vec3(centerX, lowerY, centerZ), maxDistanceSq)
                || isVisiblePointInRange(eyes, new Vec3(centerX, upperY, centerZ), maxDistanceSq)
                || isVisiblePointInRange(eyes, new Vec3(box.minX, centerY, centerZ), maxDistanceSq)
                || isVisiblePointInRange(eyes, new Vec3(box.maxX, centerY, centerZ), maxDistanceSq)
                || isVisiblePointInRange(eyes, new Vec3(centerX, centerY, box.minZ), maxDistanceSq)
                || isVisiblePointInRange(eyes, new Vec3(centerX, centerY, box.maxZ), maxDistanceSq);
    }

    private static Vec3 clampToBox(Vec3 point, AABB box) {
        return new Vec3(
                clamp(point.x, box.minX, box.maxX),
                clamp(point.y, box.minY, box.maxY),
                clamp(point.z, box.minZ, box.maxZ)
        );
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static boolean isVisiblePointInRange(Vec3 eyes, Vec3 point, double maxDistanceSq) {
        return point != null
                && eyes.distanceToSqr(point) <= maxDistanceSq
                && RaycastUtil.hasLineOfSightPoint(eyes, point);
    }
}
