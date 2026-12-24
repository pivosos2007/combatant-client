/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on LiquidBounce
 * (https://github.com/CCBlueX/LiquidBounce).
 * Copyright (c) 2015-2026 CCBlueX.
 *
 * LiquidBounce portions are licensed under GPLv3-or-later.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.util.aiming.data;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationUtil;

/**
 * Rotation data container (yaw/pitch).
 * <p>
 * Ported from LiquidBounce (CCBlueX).
 */
public record Rotation(float yaw, float pitch, boolean isNormalized) {

    public static final Rotation ZERO = new Rotation(0.0f, 0.0f, false);

    public Rotation(float yaw, float pitch) {
        this(yaw, pitch, false);
    }

    public static Rotation lookingAt(Vec3 point, Vec3 from) {
        if (point == null || from == null) {
            return Rotation.ZERO;
        }
        return fromRotationVec(point.subtract(from));
    }

    public static Rotation fromRotationVec(Vec3 lookVec) {
        if (lookVec == null) {
            return Rotation.ZERO;
        }
        return fromRotationVec(lookVec.x, lookVec.y, lookVec.z);
    }

    public static Rotation fromRotationVec(double diffX, double diffY, double diffZ) {
        if (!Double.isFinite(diffX) || !Double.isFinite(diffY) || !Double.isFinite(diffZ)) {
            return Rotation.ZERO;
        }
        float yaw = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(diffZ, diffX)) - 90.0f);
        float pitch = Mth.wrapDegrees((float) -Math.toDegrees(Math.atan2(diffY, Math.hypot(diffX, diffZ))));
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) {
            return Rotation.ZERO;
        }
        return new Rotation(yaw, Math.clamp(pitch, -90.0f, 90.0f), false);
    }

    private static float clamp(float v, float low, float high) {
        if (v < low) return low;
        if (v > high) return high;
        return v;
    }

    private static float quantizeDelta(float rawDelta, float gcd) {
        if (gcd <= 0.0f) {
            return rawDelta;
        }

        return Math.round(rawDelta / gcd) * gcd;
    }

    public Vec3 directionVector() {
        return Vec3.directionFromRotation(pitch, yaw);
    }

    public float xRot() {
        return pitch;
    }

    public float yRot() {
        return yaw;
    }

    /**
     * Fixes GCD and modulo 360 at yaw.
     */
    public Rotation normalize() {
        if (isNormalized && Float.isFinite(yaw) && Float.isFinite(pitch)
                && pitch >= -90.0f && pitch <= 90.0f) {
            return this;
        }

        Rotation base = RotationManager.INSTANCE.getServerRotation();
        if (base == null || (!base.isNormalized() && base == Rotation.ZERO)) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player != null) {
                base = new Rotation(mc.player.getYRot(), mc.player.getXRot(), true);
            } else {
                base = Rotation.ZERO;
            }
        }
        float baseYaw = Float.isFinite(base.yaw) ? base.yaw : 0.0f;
        float basePitch = Float.isFinite(base.pitch) ? Math.clamp(base.pitch, -90.0f, 90.0f) : 0.0f;
        Rotation safeBase = (baseYaw == base.yaw && basePitch == base.pitch)
                ? base : new Rotation(baseYaw, basePitch, true);

        float targetYaw = Float.isFinite(yaw) ? yaw : baseYaw;
        float targetPitch = Float.isFinite(pitch) ? Math.clamp(pitch, -90.0f, 90.0f) : basePitch;

        double gcd = RotationUtil.gcd();
        if (gcd <= 0.0 || !Double.isFinite(gcd)) {
            return new Rotation(targetYaw, targetPitch, true);
        }

        RotationDelta diff = safeBase.rotationDeltaTo(new Rotation(targetYaw, targetPitch, false));
        float g1 = quantizeDelta(diff.deltaYaw(), (float) gcd);
        float g2 = quantizeDelta(diff.deltaPitch(), (float) gcd);
        // Avoid exact 0-pitch delta during large horizontal snaps (Vulcan Aim D / G) while staying on the GCD grid.
        if (Math.abs(g1) > 2.75f && g2 == 0.0f && Math.abs(safeBase.pitch) < 85.0f) {
            g2 = (diff.deltaPitch() >= 0.0f ? 1.0f : -1.0f) * (float) gcd;
        }
        // Vulcan Aim B: yaw delta that is a multiple of 0.5 (mod 0.25 and mod 0.1 both zero) is flagged; nudge one gcd step.
        if (Math.abs(g1) > 0.0f && Math.abs(Math.IEEEremainder(g1, 0.5f)) < 1.0e-4f) {
            g1 += (g1 >= 0.0f ? 1.0f : -1.0f) * (float) gcd;
        }
        float ny = Float.isFinite(safeBase.yaw + g1) ? safeBase.yaw + g1 : targetYaw;
        float rawPitch = safeBase.pitch + g2;
        float np = Float.isFinite(rawPitch) ? Math.clamp(rawPitch, -90.0f, 90.0f) : targetPitch;
        return new Rotation(ny, np, true);
    }

    public float angleTo(Rotation other) {
        return Math.min(rotationDeltaTo(other).length(), 180.0f);
    }

    public RotationDelta rotationDeltaTo(Rotation other) {
        return new RotationDelta(
                RotationUtil.angleDifference(other.yaw, this.yaw),
                RotationUtil.angleDifference(other.pitch, this.pitch)
        );
    }

    public Rotation towardsLinear(Rotation other, float horizontalFactor, float verticalFactor) {
        if (other == null || !Float.isFinite(this.yaw) || !Float.isFinite(this.pitch)
                || !Float.isFinite(other.yaw) || !Float.isFinite(other.pitch)) {
            return this;
        }
        float safeHorizontal = Float.isNaN(horizontalFactor) ? 0.0f : Math.max(0.0f, Math.min(horizontalFactor, Float.MAX_VALUE));
        float safeVertical = Float.isNaN(verticalFactor) ? 0.0f : Math.max(0.0f, Math.min(verticalFactor, Float.MAX_VALUE));

        RotationDelta diff = rotationDeltaTo(other);
        float rotationDifference = diff.length();
        if (!Float.isFinite(rotationDifference) || rotationDifference <= 0.0f) {
            return this;
        }

        float straightLineYaw = Math.abs(diff.deltaYaw() / rotationDifference) * safeHorizontal;
        float straightLinePitch = Math.abs(diff.deltaPitch() / rotationDifference) * safeVertical;

        return new Rotation(
                this.yaw + clamp(diff.deltaYaw(), -straightLineYaw, straightLineYaw),
                this.pitch + clamp(diff.deltaPitch(), -straightLinePitch, straightLinePitch)
        );
    }

    public boolean approximatelyEquals(Rotation other) {
        return approximatelyEquals(other, 2.0f);
    }

    public boolean approximatelyEquals(Rotation other, float tolerance) {
        if (other == null || !Float.isFinite(tolerance)
                || !Float.isFinite(yaw) || !Float.isFinite(pitch)
                || !Float.isFinite(other.yaw) || !Float.isFinite(other.pitch)) {
            return false;
        }
        return angleTo(other) <= tolerance;
    }
}
