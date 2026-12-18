/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import net.minecraft.resources.Identifier;

/**
 * Immutable defaults for a logical sound and its encoded resource.
 * Playback options may override flags and multiply gain and pitch. Construction
 * does not resolve the resource or check backend capabilities.
 *
 * @param id logical registry identity, not null
 * @param resource resource identifier used for decoding, not null
 * @param gain linear gain multiplier, floored at zero
 * @param pitch playback-rate multiplier, floored at 0.01
 * @param looping whether playback repeats by default
 * @param spatial whether the source is spatial by default
 * @param rolloff distance-attenuation factor, floored at zero
 * @param referenceDistance reference distance in world units, floored at 0.01
 * @param maxDistance maximum attenuation distance in world units, raised to at least the reference distance
 */
public record SoundDefinition(
        Identifier id,
        Identifier resource,
        float gain,
        float pitch,
        boolean looping,
        boolean spatial,
        float rolloff,
        float referenceDistance,
        float maxDistance
) {
    /**
     * Normalizes the lower bounds of finite scalar defaults.
     * @throws IllegalArgumentException if either identifier is null or any scalar is non-finite
     */
    public SoundDefinition {
        if (id == null) throw new IllegalArgumentException("Sound id cannot be null");
        if (resource == null) throw new IllegalArgumentException("Sound resource cannot be null");
        gain = Math.max(0.0f, SoundParameters.finite(gain, "gain"));
        pitch = Math.max(0.01f, SoundParameters.finite(pitch, "pitch"));
        rolloff = Math.max(0.0f, SoundParameters.finite(rolloff, "rolloff"));
        referenceDistance = Math.max(0.01f, SoundParameters.finite(referenceDistance, "referenceDistance"));
        maxDistance = Math.max(referenceDistance, SoundParameters.finite(maxDistance, "maxDistance"));
    }

    /**
     * Creates non-looping, non-spatial defaults without consulting the registry.
     * @param resource resource identifier, also used as the logical id
     * @return definition with unit gain and pitch and a maximum distance of 64
     */
    public static SoundDefinition direct(Identifier resource) {
        return new SoundDefinition(resource, resource, 1.0f, 1.0f, false, false, 1.0f, 1.0f, 64.0f);
    }
}
