/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

/**
 * Immutable four-band equalizer parameters consumed when constructing an OpenAL EFX effect.
 * The record itself does not allocate or update an effect. Each component is clamped
 * independently to the bounds below; NaN is rejected. Infinite values are clamped to
 * the corresponding endpoints.
 *
 * @param lowGainDb low-band gain in decibels, -18 through 18
 * @param lowCutoffHz low-band cutoff frequency in Hz, 50 through 800
 * @param mid1GainDb first mid-band gain in decibels, -18 through 18
 * @param mid1CenterHz first mid-band center frequency in Hz, 200 through 3000
 * @param mid1Width first mid-band EFX width parameter, 0.01 through 1
 * @param mid2GainDb second mid-band gain in decibels, -18 through 18
 * @param mid2CenterHz second mid-band center frequency in Hz, 1000 through 8000
 * @param mid2Width second mid-band EFX width parameter, 0.01 through 1
 * @param highGainDb high-band gain in decibels, -18 through 18
 * @param highCutoffHz high-band cutoff frequency in Hz, 4000 through 16000
 * @param wetMix effect-slot gain, 0 through 1; playback uses its complement for the direct filter
 */
public record SoundEqualizer(
        float lowGainDb,
        float lowCutoffHz,
        float mid1GainDb,
        float mid1CenterHz,
        float mid1Width,
        float mid2GainDb,
        float mid2CenterHz,
        float mid2Width,
        float highGainDb,
        float highCutoffHz,
        float wetMix
) {
    /** Zero dB in every band, with default frequencies and full effect-slot gain. */
    public static final SoundEqualizer FLAT = new SoundEqualizer(
            0.0f, 200.0f,
            0.0f, 500.0f, 1.0f,
            0.0f, 3_000.0f, 1.0f,
            0.0f, 6_000.0f,
            1.0f
    );

    /**
     * Normalizes the supplied parameters before they can be used by the native effect.
     * @throws IllegalArgumentException if any parameter is NaN
     */
    public SoundEqualizer {
        lowGainDb = clamp(lowGainDb, -18.0f, 18.0f);
        lowCutoffHz = clamp(lowCutoffHz, 50.0f, 800.0f);
        mid1GainDb = clamp(mid1GainDb, -18.0f, 18.0f);
        mid1CenterHz = clamp(mid1CenterHz, 200.0f, 3_000.0f);
        mid1Width = clamp(mid1Width, 0.01f, 1.0f);
        mid2GainDb = clamp(mid2GainDb, -18.0f, 18.0f);
        mid2CenterHz = clamp(mid2CenterHz, 1_000.0f, 8_000.0f);
        mid2Width = clamp(mid2Width, 0.01f, 1.0f);
        highGainDb = clamp(highGainDb, -18.0f, 18.0f);
        highCutoffHz = clamp(highCutoffHz, 4_000.0f, 16_000.0f);
        wetMix = clamp(wetMix, 0.0f, 1.0f);
    }

    /**
     * Returns a copy with the low band replaced.
     * Values are normalized by the record constructor.
     * @param gainDb gain in decibels
     * @param cutoffHz cutoff frequency in Hz
     * @return the new equalizer parameters
     * @throws IllegalArgumentException if any supplied parameter is NaN
     */
    public SoundEqualizer withLow(float gainDb, float cutoffHz) {
        return new SoundEqualizer(gainDb, cutoffHz, mid1GainDb, mid1CenterHz, mid1Width,
                mid2GainDb, mid2CenterHz, mid2Width, highGainDb, highCutoffHz, wetMix);
    }

    /**
     * Returns a copy with the first mid band replaced.
     * Values are normalized by the record constructor.
     * @param gainDb gain in decibels
     * @param centerHz center frequency in Hz
     * @param width EFX width parameter
     * @return the new equalizer parameters
     * @throws IllegalArgumentException if any supplied parameter is NaN
     */
    public SoundEqualizer withMid1(float gainDb, float centerHz, float width) {
        return new SoundEqualizer(lowGainDb, lowCutoffHz, gainDb, centerHz, width,
                mid2GainDb, mid2CenterHz, mid2Width, highGainDb, highCutoffHz, wetMix);
    }

    /**
     * Returns a copy with the second mid band replaced.
     * Values are normalized by the record constructor.
     * @param gainDb gain in decibels
     * @param centerHz center frequency in Hz
     * @param width EFX width parameter
     * @return the new equalizer parameters
     * @throws IllegalArgumentException if any supplied parameter is NaN
     */
    public SoundEqualizer withMid2(float gainDb, float centerHz, float width) {
        return new SoundEqualizer(lowGainDb, lowCutoffHz, mid1GainDb, mid1CenterHz, mid1Width,
                gainDb, centerHz, width, highGainDb, highCutoffHz, wetMix);
    }

    /**
     * Returns a copy with the high band replaced.
     * Values are normalized by the record constructor.
     * @param gainDb gain in decibels
     * @param cutoffHz cutoff frequency in Hz
     * @return the new equalizer parameters
     * @throws IllegalArgumentException if any supplied parameter is NaN
     */
    public SoundEqualizer withHigh(float gainDb, float cutoffHz) {
        return new SoundEqualizer(lowGainDb, lowCutoffHz, mid1GainDb, mid1CenterHz, mid1Width,
                mid2GainDb, mid2CenterHz, mid2Width, gainDb, cutoffHz, wetMix);
    }

    /**
     * Returns a copy with the effect-slot gain replaced.
     * Values are normalized by the record constructor.
     * @param mix wet gain between zero and one
     * @return the new equalizer parameters
     * @throws IllegalArgumentException if any supplied parameter is NaN
     */
    public SoundEqualizer withWetMix(float mix) {
        return new SoundEqualizer(lowGainDb, lowCutoffHz, mid1GainDb, mid1CenterHz, mid1Width,
                mid2GainDb, mid2CenterHz, mid2Width, highGainDb, highCutoffHz, mix);
    }

    float lowGainLinear() { return dbToLinear(lowGainDb); }
    float mid1GainLinear() { return dbToLinear(mid1GainDb); }
    float mid2GainLinear() { return dbToLinear(mid2GainDb); }
    float highGainLinear() { return dbToLinear(highGainDb); }

    /** Converts amplitude gain in dB to a linear EFX gain bounded by 0.126 and 7.943. */
    private static float dbToLinear(float db) {
        return clamp((float) Math.pow(10.0, db / 20.0), 0.126f, 7.943f);
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) throw new IllegalArgumentException("Equalizer parameter is NaN");
        return Math.max(min, Math.min(max, value));
    }
}
