/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.logging;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DebugLogTest {

    @Test
    void disabledOneShotDoesNotConsumeKey() {
        DebugMode previous = DebugLog.mode();
        try {
            assertAdmission(DebugLog::debugOnce, DebugMode.OFF, DebugMode.INFO);
            assertAdmission(DebugLog::infoOnce, DebugMode.OFF, DebugMode.INFO);
            assertAdmission(DebugLog::configOnce, DebugMode.OFF, DebugMode.CONFIG);
            assertAdmission(DebugLog::renderThreadOnce, DebugMode.OFF, DebugMode.RENDER_THREAD);
            assertAdmission(DebugLog::warnOnce, DebugMode.OFF, DebugMode.ERROR_AND_WARNINGS);
            assertAdmission(DebugLog::errorOnce, DebugMode.OFF, DebugMode.ERROR_ONLY);
        } finally {
            DebugLog.setMode(previous);
        }
    }

    @Test
    void otherBranchesDoNotConsumeKey() {
        DebugMode previous = DebugLog.mode();
        try {
            assertAdmission(DebugLog::debugOnce, DebugMode.CONFIG, DebugMode.INFO);
            assertAdmission(DebugLog::infoOnce, DebugMode.ERROR_ONLY, DebugMode.INFO);
            assertAdmission(DebugLog::configOnce, DebugMode.INFO, DebugMode.CONFIG);
            assertAdmission(DebugLog::renderThreadOnce, DebugMode.SERVERDEBUG, DebugMode.RENDER_THREAD);
            assertAdmission(DebugLog::warnOnce, DebugMode.ERROR_ONLY, DebugMode.ALL);
        } finally {
            DebugLog.setMode(previous);
        }
    }

    @Test
    void oneShotKeysRemainSharedAcrossSeveritiesAndModeChanges() {
        DebugMode previous = DebugLog.mode();
        String key = "test-debug-log:" + UUID.randomUUID();
        try {
            DebugLog.setMode(DebugMode.INFO);
            assertThrows(NullPointerException.class, () -> DebugLog.infoOnce(key, null));
            DebugLog.setMode(DebugMode.ERROR_ONLY);
            assertDoesNotThrow(() -> DebugLog.errorOnce(key, null));
        } finally {
            DebugLog.setMode(previous);
        }
    }

    @Test
    void boundedHistoryRefreshesRecencyAndEvictsLeastRecentlyUsedKey() {
        var history = new DebugLog.History<String>(2);
        assertNull(history.remember("a", "one"));
        assertNull(history.remember("b", "two"));
        assertEquals("one", history.remember("a", "three"));
        assertNull(history.remember("c", "four"));
        assertEquals("three", history.remember("a", "five"));
        assertNull(history.remember("b", "six"));
    }

    @Test
    void historyNormalizesNullKeysAndRejectsNullValues() {
        var history = new DebugLog.History<String>(2);
        assertNull(history.remember(null, "one"));
        assertEquals("one", history.remember("<null>", "two"));
        assertThrows(NullPointerException.class, () -> history.remember(null, null));
        assertEquals("two", history.remember(null, "three"));
        assertThrows(IllegalArgumentException.class, () -> new DebugLog.History<>(0));
    }

    @Test
    void concurrentHistoryReservationHasOneFirstObserver() throws Exception {
        var history = new DebugLog.History<Boolean>(2);
        var ready = new CountDownLatch(8);
        var start = new CountDownLatch(1);
        var first = new AtomicInteger();
        try (var executor = Executors.newFixedThreadPool(8)) {
            var tasks = new ArrayList<Future<?>>();
            for (int i = 0; i < 8; i++) {
                tasks.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Start timed out");
                    if (history.remember("shared", true) == null) first.incrementAndGet();
                    return null;
                }));
            }
            try {
                assertTrue(ready.await(5, TimeUnit.SECONDS));
            } finally {
                start.countDown();
            }
            for (var task : tasks) task.get(5, TimeUnit.SECONDS);
        }
        assertEquals(1, first.get());
    }

    @Test
    void modeAdmissionIsCapturedBeforeStateConversion() {
        DebugMode previous = DebugLog.mode();
        String key = "test-debug-log:" + UUID.randomUUID();
        try {
            DebugLog.setMode(DebugMode.INFO);
            Object disables = new Object() {
                @Override public String toString() {
                    DebugLog.setMode(DebugMode.OFF);
                    return "one";
                }
            };
            assertThrows(NullPointerException.class, () -> DebugLog.infoOnChange(key, disables, null));
            Object enables = new Object() {
                @Override public String toString() {
                    DebugLog.setMode(DebugMode.INFO);
                    return "two";
                }
            };
            assertDoesNotThrow(() -> DebugLog.infoOnChange(key, enables, null));
            assertDoesNotThrow(() -> DebugLog.infoOnChange(key, "two", null));
            assertThrows(NullPointerException.class, () -> DebugLog.infoOnChange(key, "three", null));
        } finally {
            DebugLog.setMode(previous);
        }
    }

    /**
     * Uses the null-pattern rejection at the dispatch boundary to distinguish an admitted call
     * from a suppressed one without depending on a particular SLF4J backend or its log level.
     * The unique key avoids interference from the process-wide history.
     */
    private static void assertAdmission(BiConsumer<String, String> once, DebugMode disabled, DebugMode enabled) {
        String key = "test-debug-log:" + UUID.randomUUID();
        DebugLog.setMode(disabled);
        assertDoesNotThrow(() -> once.accept(key, null));
        DebugLog.setMode(enabled);
        assertThrows(NullPointerException.class, () -> once.accept(key, null));
        assertDoesNotThrow(() -> once.accept(key, null));
    }
}
