/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import combatant.client.config.model.SettingFailure;
import combatant.client.runtime.error.ErrorHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigValueHealthAndLifetimeTest {

    @Test
    void quarantinedValueBlocksOrdinaryMutationsAndAllowsRecoveryScopeOnly() throws Exception {
        BooleanValue value = new BooleanValue("health_flag", false);
        try {
            SettingFailure.report(value, "write", new IllegalStateException("boom"));
            ErrorHandler.quarantine(value);
            assertFalse(SettingFailure.canRun(value));

            MutationResult blocked = value.set(true);
            assertEquals(MutationResult.Outcome.PROHIBITED, blocked.outcome());
            assertEquals("value.unhealthy", blocked.reason().code());
            assertFalse(value.get());

            LoadResult blockedLoad = value.fromJson(true);
            assertEquals(LoadResult.Status.FAILED, blockedLoad.status());
            assertFalse(value.get());

            assertNotNull(ErrorHandler.beginRecovery(value));
            try (AutoCloseable scope = ErrorHandler.recoveryScope(value)) {
                assertTrue(SettingFailure.canRun(value));
                MutationResult recovered = value.set(true);
                assertEquals(MutationResult.Outcome.APPLIED, recovered.outcome());
                assertTrue(value.get());
            }
        } finally {
            ErrorHandler.unregister(value);
        }
    }

    @Test
    void disposedValueBlocksAllMutationPathsAndUnregistersIncidents() {
        BooleanValue scalar = new BooleanValue("disposed_flag", false);
        SettingFailure.report(scalar, "write", new IllegalStateException("incident"));
        assertNotNull(ErrorHandler.failure(scalar));

        scalar.dispose();
        assertNull(ErrorHandler.failure(scalar));
        assertEquals(MutationResult.Outcome.PROHIBITED, scalar.set(true).outcome());
        assertEquals("value.disposed", scalar.set(true).reason().code());
        assertEquals(LoadResult.Status.FAILED, scalar.fromJson(true).status());
        assertThrows(IllegalStateException.class, () -> scalar.subscribe(rev -> { }));

        SetValue setVal = new SetValue("disposed_set", Set.of("a"));
        setVal.dispose();
        assertEquals(MutationResult.Outcome.PROHIBITED, setVal.set(Set.of("b")).outcome());
        assertEquals(LoadResult.Status.FAILED, setVal.fromJson(List.of("b")).status());

        ItemIdSetValue itemSet = new ItemIdSetValue("disposed_items", Set.of("minecraft:stone"));
        itemSet.dispose();
        assertFalse(itemSet.addId("minecraft:dirt"));
        assertEquals(LoadResult.Status.FAILED, itemSet.fromJson(List.of("minecraft:dirt")).status());

        RGBColorValue fallback = new RGBColorValue("fallback", "#FFFFFF");
        ColorListValue colorList = new ColorListValue("disposed_colors", Set.of("minecraft:stone"), fallback);
        colorList.dispose();
        assertEquals(MutationResult.Outcome.PROHIBITED,
                colorList.replaceColorEntries(List.of(new ColorListValue.ColorEntry("minecraft:stone", null))).outcome());
        assertEquals(LoadResult.Status.FAILED, colorList.fromJson(List.of("minecraft:stone")).status());
    }

    @Test
    void offThreadMutationsAndLoadsThrowIllegalStateException() throws InterruptedException {
        BooleanValue value = new BooleanValue("thread_guard", false);
        AtomicReference<Throwable> mutateErr = new AtomicReference<>();
        AtomicReference<Throwable> loadErr = new AtomicReference<>();
        AtomicReference<Throwable> subErr = new AtomicReference<>();

        Thread worker = new Thread(() -> {
            try { value.set(true); } catch (Throwable t) { mutateErr.set(t); }
            try { value.fromJson(true); } catch (Throwable t) { loadErr.set(t); }
            try { value.subscribe(rev -> { }); } catch (Throwable t) { subErr.set(t); }
        });
        worker.start();
        worker.join();

        assertTrue(mutateErr.get() instanceof IllegalStateException);
        assertTrue(loadErr.get() instanceof IllegalStateException);
        assertTrue(subErr.get() instanceof IllegalStateException);
        assertFalse(value.get());
    }
}
