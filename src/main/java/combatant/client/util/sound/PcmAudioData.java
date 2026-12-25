/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import org.lwjgl.openal.AL10;

/**
 * Interleaved signed 16-bit little-endian PCM samples for audio upload.
 *
 * <p>The sample array is retained and exposed by reference. Callers must not
 * mutate it while another consumer reads or uploads it. Record equality compares
 * the array by identity rather than by sample content.
 *
 * @param channels channel count, either one or two
 * @param sampleRate sample frames per second, greater than zero
 * @param data nonempty sample array; callers must supply complete frames of
 *             {@code channels * Short.BYTES} bytes
 */
public record PcmAudioData(int channels, int sampleRate, byte[] data) {
    /**
     * Retains the supplied sample array without copying it.
     * @throws IllegalArgumentException if the channel count or sample rate is
     *         unsupported, or the sample array is null, empty or not frame-aligned
     */
    public PcmAudioData {
        if (channels != 1 && channels != 2) throw new IllegalArgumentException("Only mono/stereo PCM is supported");
        if (sampleRate <= 0) throw new IllegalArgumentException("Invalid sample rate");
        if (data == null || data.length == 0) throw new IllegalArgumentException("PCM data is empty");
        if (data.length % (channels * Short.BYTES) != 0) throw new IllegalArgumentException("Incomplete PCM frame");
    }

    /**
     * Returns the OpenAL format constant for the channel count and 16-bit samples.
     * @return {@link AL10#AL_FORMAT_MONO16} or {@link AL10#AL_FORMAT_STEREO16}
     */
    public int openAlFormat() {
        return channels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16;
    }

    /**
     * Converts stereo frames to mono by averaging signed samples, rounding toward zero.
     * @return this instance for mono input, otherwise a new buffer at the same sample rate
     */
    public PcmAudioData toMono() {
        if (channels == 1) return this;
        byte[] mono = new byte[data.length / 2];
        int out = 0;
        for (int i = 0; i + 3 < data.length; i += 4) {
            int left = (short) ((data[i] & 0xff) | (data[i + 1] << 8));
            int right = (short) ((data[i + 2] & 0xff) | (data[i + 3] << 8));
            short sample = (short) ((left + right) / 2);
            mono[out++] = (byte) sample;
            mono[out++] = (byte) (sample >>> 8);
        }
        return new PcmAudioData(1, sampleRate, mono);
    }
}
