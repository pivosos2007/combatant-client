/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

/**
 * Mirrors GrimAC 2.x DuplicateRotPlace (scaffolding) bookkeeping for the rotations and block-use
 * packets emitted while AutoCrystal is active.
 * <p>
 * DuplicateRotPlace remembers the absolute yaw delta of the last rotation-bearing movement packet
 * before a block placement. A later block placement preceded by a rotation update whose absolute
 * yaw delta is within 0.0001 of the previously placed delta, and greater than 2 degrees, is flagged.
 * The guard observes the packets that actually leave the client, so it also follows rotations
 * submitted by other modules between placements.
 */
public final class AutoCrystalRotationGuard {
    /** Grim only compares yaw deltas larger than 2 degrees. */
    public static final float MIN_DUPLICATE_DELTA_YAW = 2.0f;
    /** Grim treats yaw deltas closer than this as identical. */
    public static final float DUPLICATE_DELTA_EPSILON = 0.0001f;

    private float lastYaw;
    private boolean hasLastYaw;
    private float lastRotationDeltaYawAbs;
    private float lastPlacedDeltaYawAbs;
    private boolean rotatedSincePlace;

    /** Forgets the current session, including the delta of the last placed block. */
    public void reset() {
        lastYaw = 0.0f;
        hasLastYaw = false;
        lastRotationDeltaYawAbs = 0.0f;
        lastPlacedDeltaYawAbs = 0.0f;
        rotatedSincePlace = false;
    }

    /** Resets and seeds the reference yaw (the rotation the server currently knows). */
    public void reset(float referenceYaw) {
        reset();
        seed(referenceYaw);
    }

    /** Seeds the reference yaw only while the guard has no reference yet. */
    public void seedIfUnseeded(float referenceYaw) {
        if (!hasLastYaw) seed(referenceYaw);
    }

    /** Seeds or re-aligns the reference yaw without discarding the last placed delta. */
    public void synchronizeReference(float referenceYaw) {
        seed(referenceYaw);
    }

    private void seed(float yaw) {
        if (!Float.isFinite(yaw)) return;
        lastYaw = yaw;
        hasLastYaw = true;
    }

    /**
     * Records the yaw sent by an outgoing rotation-bearing movement packet. Packets cancelled
     * before leaving the client must not be passed here.
     */
    public void noteRotation(float newYaw) {
        if (!Float.isFinite(newYaw)) return;
        if (!hasLastYaw) {
            seed(newYaw);
            lastRotationDeltaYawAbs = 0.0f;
            rotatedSincePlace = true;
            return;
        }
        lastRotationDeltaYawAbs = yawDeltaAbs(lastYaw, newYaw);
        lastYaw = newYaw;
        rotatedSincePlace = true;
    }

    /**
     * Records an outgoing block placement packet (USE_ITEM_ON) using Grim's sequencing:
     * placements without a preceding rotation update do not overwrite the stored placed delta.
     */
    public void notePlacement() {
        if (!rotatedSincePlace) return;
        lastPlacedDeltaYawAbs = lastRotationDeltaYawAbs;
        rotatedSincePlace = false;
    }

    /** Whether a block placement emitted now would be flagged by DuplicateRotPlace. */
    public boolean wouldFlagPlacement() {
        return rotatedSincePlace && wouldFlagRotationDelta(lastRotationDeltaYawAbs);
    }

    /** Whether a rotation update with this absolute yaw delta followed by a placement would flag. */
    public boolean wouldFlagRotationDelta(float deltaYawAbs) {
        return Float.isFinite(deltaYawAbs)
                && deltaYawAbs > MIN_DUPLICATE_DELTA_YAW
                && Math.abs(deltaYawAbs - lastPlacedDeltaYawAbs) < DUPLICATE_DELTA_EPSILON;
    }

    /** Absolute yaw delta as the server computes it, wrapping across the 360 boundary. */
    public static float yawDeltaAbs(float fromYaw, float toYaw) {
        if (!Float.isFinite(fromYaw) || !Float.isFinite(toYaw)) return 0.0f;
        float delta = (toYaw - fromYaw) % 360.0f;
        if (delta >= 180.0f) delta -= 360.0f;
        if (delta < -180.0f) delta += 360.0f;
        return Math.abs(delta);
    }

    public boolean hasLastYaw() {
        return hasLastYaw;
    }

    public float lastYaw() {
        return lastYaw;
    }

    public float lastRotationDeltaYawAbs() {
        return lastRotationDeltaYawAbs;
    }

    public float lastPlacedDeltaYawAbs() {
        return lastPlacedDeltaYawAbs;
    }

    public boolean rotatedSincePlace() {
        return rotatedSincePlace;
    }
}
