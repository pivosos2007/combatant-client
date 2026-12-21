/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import java.io.IOException;
import java.io.InputStream;

/** Decodes an encoded audio stream into interleaved PCM samples. */
interface AudioDecoder {
    /**
     * Reads encoded bytes from the current stream position without closing the stream.
     * @param input the caller-owned input stream
     * @return decoded PCM with a sample array independent of the encoded input
     * @throws IOException if reading fails or the decoder rejects the encoded audio
     */
    PcmAudioData decode(InputStream input) throws IOException;
}
