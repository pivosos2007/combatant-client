/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import combatant.client.config.persist.ConfigDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

final class ConfigFlushTest {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    @TempDir
    Path dir;

    @Test
    void flushScheduledOnlyFlushesPendingDocumentsOffThreadWithoutException() throws Exception {
        Path file = dir.resolve("shutdown-flush.json");
        ConfigSerializer.scheduleDocumentForTest(
                file,
                ConfigDocument.json(GSON, "{\"enabled\":true}", Set.of())
        );

        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread shutdownHookThread = new Thread(() -> {
            try {
                ConfigSerializer.flushScheduledOnly();
            } catch (Throwable t) {
                error.set(t);
            }
        }, "test-shutdown-hook");
        shutdownHookThread.start();
        shutdownHookThread.join(5000);

        assertFalse(shutdownHookThread.isAlive(), "shutdown hook flush timed out");
        assertNull(error.get(), () -> "Unexpected exception from off-thread flush: " + error.get());
        assertTrue(Files.exists(file), "Scheduled config document was not written on flushScheduledOnly");
        assertTrue(JsonParser.parseString(Files.readString(file)).getAsJsonObject().get("enabled").getAsBoolean());
    }
}
