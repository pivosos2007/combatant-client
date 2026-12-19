/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.error;

import combatant.client.config.model.SettingFailure;
import combatant.client.config.values.BooleanValue;
import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.features.gui.clickgui.settings.SettingIsolation;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

final class ErrorHandlingAndScopeTest {

    @AfterEach
    void tearDown() {
        ErrorHandler.clearSession();
        // Ensure interrupted flag is always clean after tests.
        Thread.interrupted();
    }

    @Test
    void failureRegistryBoundsHistoryAcrossRolloverAndUpdatesFastPath() {
        FailureRegistry registry = new FailureRegistry();
        Object firstKey = new Object();
        Object secondKey = new Object();

        assertTrue(registry.healthy(firstKey));
        assertFalse(registry.blocked(firstKey));
        assertNull(registry.snapshot(firstKey));
        assertFalse(registry.current(firstKey, 1L));

        FailureRegistry.Failure first = registry.report(
                firstKey, FailureRegistry.Scope.COMPONENT, "owner-0", "comp-0", "phase", new RuntimeException("boom-0"));
        FailureRegistry.Failure second = registry.report(
                secondKey, FailureRegistry.Scope.COMPONENT, "owner-1", "comp-1", "phase", new RuntimeException("boom-1"));

        assertFalse(registry.healthy(firstKey));
        assertTrue(registry.blocked(firstKey));
        assertEquals(first, registry.snapshot(firstKey));
        assertTrue(registry.current(firstKey, first.id()));

        // Push > 128 more distinct failures so firstKey and secondKey roll out of history while staying active.
        List<Object> extraKeys = new ArrayList<>();
        for (int i = 0; i < 150; i++) {
            Object key = new Object();
            extraKeys.add(key);
            registry.report(key, FailureRegistry.Scope.COMPONENT, "owner-" + i, "comp-" + i, "phase",
                    new RuntimeException("boom-" + i));
        }
        assertEquals(128, registry.history().size());

        // Recovering a rolled-over active failure must keep history bounded <= 128.
        assertNotNull(registry.quarantine(firstKey));
        assertNotNull(registry.beginRecovery(firstKey));
        assertTrue(registry.recovered(firstKey));
        assertTrue(registry.history().size() <= 128);
        assertTrue(registry.healthy(firstKey));

        // Failing during recovery of a rolled-over active entry must keep history bounded <= 128.
        assertNotNull(registry.quarantine(secondKey));
        assertNotNull(registry.beginRecovery(secondKey));
        registry.report(secondKey, FailureRegistry.Scope.COMPONENT, "owner-1", "comp-1", "recovery",
                new RuntimeException("recovery-boom"));
        assertTrue(registry.history().size() <= 128);

        // Forgetting active failures must keep history bounded <= 128 and restore empty fast path.
        assertNotNull(registry.forget(secondKey));
        assertTrue(registry.history().size() <= 128);
        for (Object key : extraKeys) {
            registry.forget(key);
            assertTrue(registry.history().size() <= 128);
        }

        assertTrue(registry.healthy(firstKey));
        assertTrue(registry.healthy(secondKey));
        assertFalse(registry.blocked(secondKey));
        assertNull(registry.snapshot(secondKey));
        assertFalse(registry.current(secondKey, second.id()));
    }

    @Test
    void errorHandlerNullRecoveringAndIdempotentRecoveryScope() throws Exception {
        assertFalse(ErrorHandler.isRecovering(null));

        Object keyA = new Object();
        Object keyB = new Object();

        ErrorHandler.report(keyA, FailureRegistry.Scope.COMPONENT, "a", "a", "p",
                new RuntimeException("a"), FailureBoundary.ISOLATE);
        ErrorHandler.quarantine(keyA);
        ErrorHandler.beginRecovery(keyA);

        ErrorHandler.report(keyB, FailureRegistry.Scope.COMPONENT, "b", "b", "p",
                new RuntimeException("b"), FailureBoundary.ISOLATE);
        ErrorHandler.quarantine(keyB);
        ErrorHandler.beginRecovery(keyB);

        AutoCloseable scopeA = ErrorHandler.recoveryScope(keyA);
        assertTrue(ErrorHandler.isRecovering(keyA));
        assertFalse(ErrorHandler.isRecovering(null));
        assertThrows(IllegalStateException.class, () -> ErrorHandler.recoveryScope(keyB));

        scopeA.close();
        assertFalse(ErrorHandler.isRecovering(keyA));

        try (AutoCloseable scopeB = ErrorHandler.recoveryScope(keyB)) {
            assertTrue(ErrorHandler.isRecovering(keyB));
            // Double-closing the previously closed scopeA must NOT clobber scopeB.
            scopeA.close();
            assertTrue(ErrorHandler.isRecovering(keyB));
            assertTrue(ErrorHandler.canRun(keyB));
        }
        assertFalse(ErrorHandler.isRecovering(keyB));
    }

    @Test
    void ownerScopeCloseDrainsAllResourcesAndUnregistersOnInterruptedException() {
        OwnerScope scope = new OwnerScope(ErrorHandlingAndScopeTest.class, OwnerScope.Lifetime.FEATURE, () -> true);
        ErrorHandler.report(scope, FailureRegistry.Scope.COMPONENT, "scope", "scope", "p",
                new RuntimeException("prior"), FailureBoundary.ISOLATE);
        assertNotNull(ErrorHandler.failure(scope));

        AtomicBoolean earlierClosed = new AtomicBoolean();
        scope.own(() -> earlierClosed.set(true));
        scope.own(() -> { throw new InterruptedException("stop"); });

        IllegalStateException thrown = assertThrows(IllegalStateException.class, scope::close);
        assertInstanceOf(InterruptedException.class, thrown.getCause());
        assertTrue(Thread.interrupted(), "Interrupt flag must be preserved");
        assertTrue(earlierClosed.get(), "Remaining resources must still close");
        assertNull(ErrorHandler.failure(scope), "ErrorHandler.unregister(scope) must run");
        assertTrue(scope.isClosed());
    }

    @Test
    void ownerScopeCloseDrainsAllResourcesAndUnregistersOnAssertionError() {
        OwnerScope scope = new OwnerScope(ErrorHandlingAndScopeTest.class, OwnerScope.Lifetime.FEATURE, () -> true);
        ErrorHandler.report(scope, FailureRegistry.Scope.COMPONENT, "scope", "scope", "p",
                new RuntimeException("prior"), FailureBoundary.ISOLATE);
        assertNotNull(ErrorHandler.failure(scope));

        AtomicBoolean earlierClosed = new AtomicBoolean();
        scope.own(() -> {
            earlierClosed.set(true);
            throw new IllegalStateException("secondary");
        });
        scope.own(() -> { throw new AssertionError("fatal-check"); });

        AssertionError thrown = assertThrows(AssertionError.class, scope::close);
        assertEquals("fatal-check", thrown.getMessage());
        assertEquals(1, thrown.getSuppressed().length);
        assertInstanceOf(IllegalStateException.class, thrown.getSuppressed()[0]);
        assertTrue(earlierClosed.get(), "Remaining resources must still close after AssertionError");
        assertNull(ErrorHandler.failure(scope), "ErrorHandler.unregister(scope) must run");
    }

    @Test
    void ownerScopeRunRejectsNullBoundaryAndNullAction() {
        try (OwnerScope inactive = new OwnerScope(ErrorHandlingAndScopeTest.class, OwnerScope.Lifetime.FEATURE, () -> false);
             OwnerScope active = new OwnerScope(ErrorHandlingAndScopeTest.class, OwnerScope.Lifetime.FEATURE, () -> true,
                     (phase, ex) -> { })) {
            assertThrows(NullPointerException.class, () -> inactive.run("p", null, () -> { }));
            assertThrows(NullPointerException.class, () -> inactive.run("p", FailureBoundary.ISOLATE, null));
            assertThrows(NullPointerException.class, () -> active.run("p", null, () -> { }));
            assertThrows(NullPointerException.class, () -> active.run("p", FailureBoundary.ISOLATE, null));
        }
    }

    @Test
    void settingFailureKeysOnValueAndSurvivesRecreation() {
        BooleanValue value = new BooleanValue("flag", false);
        Setting first = testSetting(value);
        SettingFailure.report(value, "write", new RuntimeException("boom"));
        ErrorHandler.quarantine(value);
        assertNotNull(ErrorHandler.failure(value));
        assertNull(ErrorHandler.failure(first));
        assertTrue(SettingIsolation.settingBlocked(first));
        Setting recreated = testSetting(value);
        assertTrue(SettingIsolation.settingBlocked(recreated));
        assertNotNull(SettingIsolation.settingFailure(recreated));
        AtomicBoolean ran = new AtomicBoolean();
        assertFalse(SettingIsolation.runSetting(recreated, "click", () -> ran.set(true)));
        assertFalse(ran.get());
        assertTrue(SettingFailure.retry(value, () -> {
            value.set(true);
            return true;
        }));
        assertFalse(SettingIsolation.settingBlocked(recreated));
    }

    private static Setting testSetting(BooleanValue value) {
        return new Setting("flag", value) {
            @Override public void render(float x, float y, float width, float mouseX, float mouseY) { }
            @Override public void mouseClicked(double mx, double my, int button) { }
            @Override public float getHeight() { return 12f; }
        };
    }
}
