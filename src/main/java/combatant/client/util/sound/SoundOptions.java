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
 * Immutable per-play overrides, resolved against a {@link SoundDefinition} by
 * {@link SoundRequest#create(SoundDefinition, SoundOptions)}. Null flags inherit
 * the definition's defaults; spatial details are independent of the spatial flag.
 * Numeric overrides must remain finite after conversion to float; invalid values
 * cause {@link IllegalArgumentException} during construction or replacement.
 *
 * @param gain linear multiplier applied to the definition's gain
 * @param pitch multiplier applied to the definition's playback rate
 * @param looping explicit repeat flag, or null to inherit
 * @param spatial explicit spatial flag, or null to inherit
 * @param spatialization optional source-local parameters
 * @param equalizer optional equalizer; null requests no explicit equalizer
 */
public record SoundOptions(
        float gain,
        float pitch,
        @Nullable Boolean looping,
        @Nullable Boolean spatial,
        @Nullable SoundSpatialization spatialization,
        @Nullable SoundEqualizer equalizer
) {
    /** Unit multipliers with no explicit overrides. */
    public static final SoundOptions DEFAULT = new SoundOptions(
            1.0f, 1.0f, null, null, null, null
    );

    /**
     * Floors finite gain at zero and finite pitch at 0.01.
     * @throws IllegalArgumentException if gain or pitch is non-finite
     */
    public SoundOptions {
        gain = Math.max(0.0f, SoundParameters.finite(gain, "gain"));
        pitch = Math.max(0.01f, SoundParameters.finite(pitch, "pitch"));
    }

    public static SoundOptions gain(double gain) {
        return DEFAULT.withGain(gain);
    }

    /**
     * Creates spatial options at a world-space position with otherwise default parameters.
     * @param position source position; null is normalized to the origin
     * @return spatial playback options
     */
    public static SoundOptions at(Vec3 position) {
        return DEFAULT.withPosition(position);
    }

    public static SoundOptions at(double x, double y, double z) {
        return at(new Vec3(x, y, z));
    }

    public SoundOptions withGain(double value) {
        return new SoundOptions((float) value, pitch, looping, spatial, spatialization, equalizer);
    }

    public SoundOptions withPitch(double value) {
        return new SoundOptions(gain, (float) value, looping, spatial, spatialization, equalizer);
    }

    public SoundOptions withLooping(boolean value) {
        return new SoundOptions(gain, pitch, value, spatial, spatialization, equalizer);
    }

    /**
     * Disables spatial playback and removes spatial details, retaining the
     * multipliers, looping override and equalizer.
     * @return non-spatial options
     */
    public SoundOptions relative() {
        return new SoundOptions(gain, pitch, looping, false, null, equalizer);
    }

    /**
     * Enables spatial playback and replaces all spatial details with defaults
     * at the supplied position, rather than editing only the previous position.
     * @param value world-space source position; null selects the origin
     * @return updated options
     */
    public SoundOptions withPosition(Vec3 value) {
        return withSpatialization(SoundSpatialization.at(value));
    }

    public SoundOptions withPosition(double x, double y, double z) {
        return withPosition(new Vec3(x, y, z));
    }

    /**
     * Enables spatial playback and replaces its attenuation parameters. If no
     * spatial details exist, starts with a source at the world origin.
     * @param reference reference distance in world units
     * @param maximum maximum distance in world units
     * @param rolloffFactor distance-attenuation multiplier
     * @return updated options; scalar bounds are applied when creating a request
     */
    public SoundOptions withDistances(double reference, double maximum, double rolloffFactor) {
        SoundSpatialization current = spatialization == null ? SoundSpatialization.at(Vec3.ZERO) : spatialization;
        return withSpatialization(current.withDistances((float) reference, (float) maximum, (float) rolloffFactor));
    }

    /**
     * Replaces the spatial details and enables spatial playback, even when the
     * supplied details are null.
     * @param value replacement details, or null for definition defaults and origin
     * @return updated spatial options
     */
    public SoundOptions withSpatialization(SoundSpatialization value) {
        return new SoundOptions(gain, pitch, looping, true, value, equalizer);
    }

    public SoundOptions withEqualizer(SoundEqualizer value) {
        return new SoundOptions(gain, pitch, looping, spatial, spatialization, value);
    }
}
