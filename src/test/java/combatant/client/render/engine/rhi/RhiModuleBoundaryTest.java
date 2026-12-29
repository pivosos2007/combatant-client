/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

final class RhiModuleBoundaryTest {
    private static final Pattern DISALLOWED_BYTECODE_REFERENCE = Pattern.compile(
            "combatant/client/(?!render/engine/(?:rhi|framegraph)/|util/logging/[A-Za-z0-9_$]+)[A-Za-z0-9_/$]+");

    @Test
    void isolatedRhiAndFrameGraphClassesAvoidUpperLayerDependencies() throws Exception {
        try (InputStream manifest = getClass().getResourceAsStream("/combatant/rhi-boundary-sources.txt")) {
            assertNotNull(manifest, "Missing RHI source manifest");
            var sources = new String(manifest.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .map(String::strip).filter(line -> !line.isEmpty() && !line.startsWith("#")).toList();
            assertFalse(sources.isEmpty());
            for (String source : sources) {
                String resource = "/" + source.substring(0, source.length() - ".java".length()) + ".class";
                try (InputStream input = getClass().getResourceAsStream(resource)) {
                    assertNotNull(input, resource);
                    checkDependencies(resource, input.readAllBytes());
                }
            }
        }
    }

    private static void checkDependencies(String className, byte[] bytes) {
        String constantPool = new String(bytes, StandardCharsets.ISO_8859_1);
        Matcher matcher = DISALLOWED_BYTECODE_REFERENCE.matcher(constantPool);
        if (matcher.find()) fail(className + " references " + matcher.group());
        assertFalse(constantPool.contains("org/slf4j/"), className + " bypasses DebugLog");
    }
}
