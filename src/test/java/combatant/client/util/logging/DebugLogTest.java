/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.logging;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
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

    /**
     * Uses the null-pattern rejection at the dispatch boundary to distinguish an admitted call
     * from a suppressed one without depending on a particular SLF4J backend or its log level.
     * The unique key avoids interference from the process-wide, non-resettable history.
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
