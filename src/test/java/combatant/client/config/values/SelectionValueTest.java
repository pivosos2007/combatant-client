/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.values;

import combatant.client.config.MutationPolicy;
import combatant.client.config.MutationResult;
import combatant.client.config.SettingReason;
import combatant.client.config.SettingStatus;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.runtime.error.FailureIsolation;
import combatant.client.runtime.error.FailureRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class SelectionValueTest {

    enum SampleMode implements EnumValue.IdProvider {
        FAST("fast"),
        ACCURATE("accurate"),
        LOCKED("locked");

        private final String id;

        SampleMode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    @AfterEach
    void tearDown() {
        FailureIsolation.clearSession();
    }

    @Test
    void enumSelectionHonorsPerOptionStatusAndPublishesChanges() {
        EnumValue<SampleMode> value = new EnumValue<>("sample_mode", SampleMode.FAST, SampleMode.class)
                .withOptionStatusResolver(id -> {
                    if ("locked".equals(id)) {
                        SettingReason reason = SettingReason.literal("Requires pro mode");
                        return new SettingStatus(true, false, List.of(reason), true, List.of(),
                                FailureRegistry.State.HEALTHY, null);
                    }
                    return SettingStatus.healthy(true);
                });

        AtomicInteger changes = new AtomicInteger();
        value.subscribe(rev -> changes.incrementAndGet());

        assertEquals("fast", value.selectedId());
        assertTrue(value.isSelectionAvailable());

        MutationResult prohibited = value.selectById("locked", MutationPolicy.INTERACTIVE);
        assertEquals(MutationResult.Status.PROHIBITED, prohibited.status());
        assertEquals("Requires pro mode", prohibited.reason().resolve());
        assertEquals(SampleMode.FAST, value.get());
        assertEquals(0, changes.get());

        MutationResult applied = value.selectById("accurate", MutationPolicy.INTERACTIVE);
        assertEquals(MutationResult.Status.APPLIED, applied.status());
        assertEquals(SampleMode.ACCURATE, value.get());
        assertEquals(1, changes.get());

        assertEquals(MutationResult.Status.UNCHANGED, value.selectById("accurate", MutationPolicy.INTERACTIVE).status());
        assertEquals(MutationResult.Status.INVALID, value.selectById("nonexistent", MutationPolicy.INTERACTIVE).status());
        assertEquals(1, changes.get());
    }

    @Test
    void dynamicModeReportsMissingSelectionAndIsolatesThrowingProvider() {
        AtomicBoolean throwError = new AtomicBoolean(false);
        AtomicBoolean includeSaved = new AtomicBoolean(false);

        ModeValue value = new ModeValue(
                "dynamic_theme",
                "saved_pack",
                () -> {
                    if (throwError.get()) throw new IllegalStateException("provider boom");
                    return includeSaved.get() ? List.of("default", "saved_pack") : List.of("default");
                },
                id -> id);

        assertFalse(value.isSelectionAvailable());
        assertEquals(List.of("default", "saved_pack"), value.optionIds());

        includeSaved.set(true);
        assertTrue(value.isSelectionAvailable());
        assertEquals(List.of("default", "saved_pack"), value.optionIds());

        throwError.set(true);
        assertFalse(value.isSelectionAvailable());
        assertEquals(List.of("saved_pack"), value.optionIds());
        assertFalse(ErrorHandler.canRun(value));
    }
}
