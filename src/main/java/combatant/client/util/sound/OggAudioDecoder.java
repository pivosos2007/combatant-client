/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;

/**
 * Whole-stream Ogg Vorbis decoder using STB, with heap-owned PCM output.
 * The decoder copies native samples to little-endian bytes before releasing
 * the decoded native buffer; the input stream remains owned by the caller.
 *
 * <p>Compressed input and decoded samples coexist during conversion. This is
 * not a streaming decoder and does not provide a bound on native decode memory.
 */
final class OggAudioDecoder implements AudioDecoder {
    @Override
    public PcmAudioData decode(InputStream input) throws IOException {
        byte[] compressed = input.readAllBytes();
        if (compressed.length == 0) throw new IOException("Empty OGG stream");

        ByteBuffer encoded = BufferUtils.createByteBuffer(compressed.length);
        encoded.put(compressed).flip();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer channelsOut = stack.mallocInt(1);
            IntBuffer sampleRateOut = stack.mallocInt(1);
            ShortBuffer decoded = STBVorbis.stb_vorbis_decode_memory(encoded, channelsOut, sampleRateOut);
            if (decoded == null) throw new IOException("STB Vorbis could not decode the OGG stream");
            // The returned native allocation must be freed even if format validation or conversion fails.
            try {
                return copyPcm(decoded, channelsOut.get(0), sampleRateOut.get(0));
            } finally {
                MemoryUtil.memFree(decoded);
            }
        }
    }

    /**
     * Copies the remaining signed samples as little-endian PCM without moving the source cursor.
     * @param decoded sample view borrowed for the duration of this call
     * @param channels channel count supplied by the decoder
     * @param sampleRate sample frames per second supplied by the decoder
     * @return heap-owned, frame-aligned PCM
     * @throws IOException if the metadata or sample count cannot represent supported PCM
     */
    static PcmAudioData copyPcm(ShortBuffer decoded, int channels, int sampleRate) throws IOException {
        if (channels != 1 && channels != 2) {
            throw new IOException("Unsupported OGG channel count: " + channels);
        }
        if (sampleRate <= 0) throw new IOException("Invalid OGG sample rate: " + sampleRate);
        int samples = decoded.remaining();
        if (samples == 0 || samples % channels != 0) throw new IOException("Invalid OGG sample count: " + samples);
        if (samples > Integer.MAX_VALUE / Short.BYTES) throw new IOException("OGG PCM exceeds byte array capacity");

        byte[] pcm = new byte[samples * Short.BYTES];
        int start = decoded.position();
        for (int i = 0, out = 0; i < samples; i++) {
            short sample = decoded.get(start + i);
            pcm[out++] = (byte) sample;
            pcm[out++] = (byte) (sample >>> 8);
        }
        return new PcmAudioData(channels, sampleRate, pcm);
    }
}
