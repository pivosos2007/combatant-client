/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Immutable source-local 3D parameters; construction does not change listener state.
 * Vector components and explicit scalar overrides must remain finite after float conversion.
 *
 * @param position world-space position; null selects the origin
 * @param velocity source velocity; null selects the zero vector
 * @param direction source direction, not normalized; null selects the zero vector
 * @param rolloff distance-attenuation override, or null to inherit
 * @param referenceDistance reference distance in world units, or null to inherit
 * @param maxDistance maximum distance in world units, or null to inherit
 * @param coneInnerAngle inner angle in degrees, clamped to 0 through 360
 * @param coneOuterAngle outer angle in degrees, clamped between the inner angle and 360
 * @param coneOuterGain linear gain outside the cone, clamped to 0 through 1
 * @param airAbsorption source-local air absorption factor, clamped to 0 through 10
 * @param roomRolloff source-local room rolloff factor, clamped to 0 through 10
 */
public record SoundSpatialization(
        Vec3 position,
        Vec3 velocity,
        Vec3 direction,
        @Nullable Float rolloff,
        @Nullable Float referenceDistance,
        @Nullable Float maxDistance,
        float coneInnerAngle,
        float coneOuterAngle,
        float coneOuterGain,
        float airAbsorption,
        float roomRolloff
) {
    /**
     * Normalizes vectors and cone/environment bounds; distance overrides retain
     * their supplied finite values until resolved by {@link SoundRequest}.
     * @throws IllegalArgumentException if any explicit numeric parameter is non-finite after float conversion
     */
    public SoundSpatialization {
        position = SoundParameters.vector(position, "position");
        velocity = SoundParameters.vector(velocity, "velocity");
        direction = SoundParameters.vector(direction, "direction");
        if (rolloff != null) SoundParameters.finite(rolloff, "rolloff");
        if (referenceDistance != null) SoundParameters.finite(referenceDistance, "referenceDistance");
        if (maxDistance != null) SoundParameters.finite(maxDistance, "maxDistance");
        coneInnerAngle = clamp(SoundParameters.finite(coneInnerAngle, "coneInnerAngle"), 0.0f, 360.0f);
        coneOuterAngle = clamp(SoundParameters.finite(coneOuterAngle, "coneOuterAngle"), coneInnerAngle, 360.0f);
        coneOuterGain = clamp(SoundParameters.finite(coneOuterGain, "coneOuterGain"), 0.0f, 1.0f);
        airAbsorption = clamp(SoundParameters.finite(airAbsorption, "airAbsorption"), 0.0f, 10.0f);
        roomRolloff = clamp(SoundParameters.finite(roomRolloff, "roomRolloff"), 0.0f, 10.0f);
    }

    public static SoundSpatialization at(Vec3 position) {
        return new SoundSpatialization(position, Vec3.ZERO, Vec3.ZERO, null, null, null,
                360.0f, 360.0f, 0.0f, 0.0f, 0.0f);
    }

    public SoundSpatialization withVelocity(Vec3 value) {
        return new SoundSpatialization(position, value, direction, rolloff, referenceDistance, maxDistance,
                coneInnerAngle, coneOuterAngle, coneOuterGain, airAbsorption, roomRolloff);
    }

    public SoundSpatialization withCone(Vec3 direction, float innerAngle, float outerAngle, float outerGain) {
        return new SoundSpatialization(position, velocity, direction, rolloff, referenceDistance, maxDistance,
                innerAngle, outerAngle, outerGain, airAbsorption, roomRolloff);
    }

    public SoundSpatialization withDistances(float reference, float maximum, float rolloffFactor) {
        return new SoundSpatialization(position, velocity, direction, rolloffFactor, reference, maximum,
                coneInnerAngle, coneOuterAngle, coneOuterGain, airAbsorption, roomRolloff);
    }

    public SoundSpatialization withEnvironment(float airAbsorptionFactor, float roomRolloffFactor) {
        return new SoundSpatialization(position, velocity, direction, rolloff, referenceDistance, maxDistance,
                coneInnerAngle, coneOuterAngle, coneOuterGain, airAbsorptionFactor, roomRolloffFactor);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
