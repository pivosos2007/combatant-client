/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.backend.gl;

import combatant.client.render.engine.rhi.shader.PersistentShaderCache;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class GlShaderProgramCacheTest {
    @TempDir
    Path directory;

    @BeforeEach
    void configure() {
        PersistentShaderCache.setRootForTests(directory);
        PersistentShaderCache.resetStats();
    }

    @AfterEach
    void restore() {
        PersistentShaderCache.setRootForTests(null);
        PersistentShaderCache.resetStats();
    }

    @Test
    void programPayloadRoundTripsAndRejectsMalformedData() {
        byte[] binary = {1, 2, 3, 4, 5};
        byte[] encoded = GlShaderProgramCache.encodeProgram(new GlShaderProgramCache.CachedProgram(7, binary));
        assertNotNull(encoded);
        GlShaderProgramCache.CachedProgram decoded = GlShaderProgramCache.decodeProgram(encoded);
        assertNotNull(decoded);
        assertEquals(7, decoded.format());
        assertArrayEquals(binary, decoded.binary());

        assertNull(GlShaderProgramCache.encodeProgram(new GlShaderProgramCache.CachedProgram(7, new byte[0])));
        assertNull(GlShaderProgramCache.decodeProgram(null));
        assertNull(GlShaderProgramCache.decodeProgram(new byte[4]));
        byte[] wrongLength = encoded.clone();
        wrongLength[7] ^= 1;
        assertNull(GlShaderProgramCache.decodeProgram(wrongLength));
    }

    @Test
    void decompiledSourceListRoundTripsUnicodeAndRejectsCountMismatch() {
        List<String> sources = List.of("#version 450\nvoid main() {}", "//日本語\nvoid main() {}");
        byte[] encoded = GlShaderProgramCache.encodeDecompiled(sources);
        assertNotNull(encoded);
        assertEquals(sources, GlShaderProgramCache.decodeDecompiled(encoded, 2));
        assertNull(GlShaderProgramCache.decodeDecompiled(encoded, 1));
        assertNull(GlShaderProgramCache.decodeDecompiled(new byte[]{0, 0, 0, 2, 0, 0, 0, 9}, 2));
        assertNull(GlShaderProgramCache.decodeDecompiled(encoded, 3));
    }

    @Test
    void storesAndLoadsChecksummedEntriesThroughThePersistentStore() {
        GlShaderProgramCache.CachedProgram program = new GlShaderProgramCache.CachedProgram(3, new byte[]{9, 8, 7});
        GlShaderProgramCache.storeProgram("compat-key", program.format(), program.binary());
        GlShaderProgramCache.storeDecompiled("compat-key", List.of("source-a", "source-b"));

        GlShaderProgramCache.CachedProgram loaded = GlShaderProgramCache.loadProgram("compat-key");
        assertNotNull(loaded);
        assertEquals(3, loaded.format());
        assertArrayEquals(new byte[]{9, 8, 7}, loaded.binary());
        assertEquals(List.of("source-a", "source-b"),
                GlShaderProgramCache.loadDecompiled("compat-key", 2));
        assertNull(GlShaderProgramCache.loadDecompiled("missing-key", 1));

        GlShaderProgramCache.discardProgram("compat-key");
        assertNull(GlShaderProgramCache.loadProgram("compat-key"));
        assertNotNull(GlShaderProgramCache.loadDecompiled("compat-key", 2),
                "discarding a program entry must not delete decompiled sources");
    }

    @Test
    void invalidStoredDecompiledPayloadIsDeletedAndReportedAsMiss() {
        byte[] invalid = "broken".getBytes(StandardCharsets.UTF_8);
        assertTrue(PersistentShaderCache.write("gl-glsl", "decode-key", invalid));
        assertNull(GlShaderProgramCache.loadDecompiled("decode-key", 1));
        assertNull(PersistentShaderCache.read("gl-glsl", "decode-key"));
    }
}
