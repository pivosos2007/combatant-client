/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.render.engine.renderer.ui.runtime.input.UiKeyboardEvent;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiScopedActionRegistryTest {
    private static OwnerScope owner() {
        return new OwnerScope(UiScopedActionRegistryTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true,
                (phase, failure) -> { throw new AssertionError(phase, failure); });
    }

    @Test
    void preservesNativeExactPrecedenceAndReplacement() {
        var registry = new UiActionRegistry();
        var fallback = new AtomicInteger();
        var exact = new AtomicInteger();
        registry.register("test", context -> { fallback.incrementAndGet(); return true; });
        registry.register("test:arg", context -> { exact.incrementAndGet(); return false; });
        assertFalse(registry.dispatch("test:arg", null));
        assertEquals(1, exact.get());
        assertEquals(0, fallback.get());
        registry.unregister("test:arg");
        assertTrue(registry.dispatch("test:arg", null));
        registry.register("test", context -> false);
        assertFalse(registry.dispatch("test", null));
        assertEquals(1, fallback.get());
    }

    @Test
    void ownerCloseRemovesOnlyItsActions() {
        var registry = new UiActionRegistry();
        try (var first = owner(); var second = owner()) {
            var scope = registry.scoped(first);
            assertSame(scope, registry.scoped(first));
            scope.register("first.click", context -> true);
            registry.scoped(second).register("second.click", context -> true);
            registry.register("native", context -> true);
            first.close();
            assertFalse(registry.contains("first.click"));
            assertFalse(registry.dispatch("first.click", null));
            assertTrue(registry.dispatch("second.click", null));
            assertTrue(registry.dispatch("native", null));
            assertThrows(IllegalStateException.class, () -> scope.register("late", context -> true));
            scope.close();
        }
        assertFalse(registry.contains("second.click"));
    }

    @Test
    void validatesEventTypeAndArgumentBeforeHandler() {
        var registry = new UiActionRegistry();
        var calls = new AtomicInteger();
        try (var owner = owner()) {
            registry.scoped(owner).registerTyped("test.click", UiPointerEvent.class,
                    ref -> ref.argument().equals("allow"), (context, event) -> {
                        assertSame(event, context.event());
                        assertEquals(0, event.button());
                        calls.incrementAndGet();
                        return true;
                    });
            var pointer = new UiActionContext(null, null, new UiPointerEvent(2, 3, 0));
            var keyboard = new UiActionContext(null, null, new UiKeyboardEvent(1, 2, 0));
            assertFalse(registry.dispatch("test.click:allow", null));
            assertFalse(registry.dispatch("test.click:allow", keyboard));
            assertFalse(registry.dispatch("test.click:deny", pointer));
            assertFalse(registry.dispatch("test.click", pointer));
            assertTrue(registry.dispatch("test.click:allow", pointer));
            assertEquals(1, calls.get());
        }
    }

    @Test
    void scopedKeyReservesArgumentFamilyAndCannotBeRemovedByAnotherOwner() {
        var registry = new UiActionRegistry();
        try (var first = owner(); var second = owner()) {
            var scope = registry.scoped(first);
            var other = registry.scoped(second);
            registry.register("test.click:old", context -> true);
            assertThrows(IllegalStateException.class, () -> scope.register("test.click", context -> true));
            registry.unregister("test.click:old");
            assertThrows(IllegalArgumentException.class, () -> scope.register("test.click:old", context -> true));
            scope.register("test.click", context -> true);
            assertThrows(IllegalStateException.class, () -> other.register("test.click", context -> true));
            assertThrows(IllegalStateException.class, () -> registry.register("test.click:old", context -> true));
            assertThrows(IllegalStateException.class, () -> registry.register("test.click", context -> true));
            scope.register("plain", context -> true);
            assertThrows(IllegalStateException.class, () -> registry.register("plain:arg", context -> true));
            assertTrue(registry.dispatch("plain:arg", null));
            registry.unregister("test.click");
            other.unregister("test.click");
            assertTrue(registry.dispatch("test.click:old", null));
            scope.unregister("test.click");
            assertFalse(registry.dispatch("test.click:old", null));
            other.register("test.click", context -> false);
            scope.close();
            assertTrue(registry.contains("test.click"));
        }
    }

    @Test
    void clearDetachesOldScopeWithoutDeletingReplacement() {
        var registry = new UiActionRegistry();
        try (var first = owner(); var second = owner()) {
            var old = registry.scoped(first);
            old.register("action", context -> false);
            registry.clear();
            assertFalse(registry.contains("action"));
            assertThrows(IllegalStateException.class, () -> old.register("action", context -> false));
            registry.scoped(second).register("action", context -> true);
            first.close();
            assertTrue(registry.dispatch("action", null));
        }
    }

    @Test
    void inactiveOwnerAndRetiredTreeSuppressDispatch() {
        var registry = new UiActionRegistry();
        var active = new AtomicBoolean(true);
        try (var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, active::get)) {
            registry.scoped(owner).register("action", context -> true);
            active.set(false);
            assertFalse(registry.dispatch("action", null));
            active.set(true);
            assertTrue(registry.dispatch("action", null));
            registry.bindRoot(null);
            assertFalse(registry.dispatch("action", null));
        }
    }

    @Test
    void validatorCannotDispatchAfterReentrantRetirement() {
        var registry = new UiActionRegistry();
        var calls = new AtomicInteger();
        try (var owner = owner()) {
            var scope = registry.scoped(owner);
            scope.registerTyped("action", UiPointerEvent.class, ref -> { scope.close(); return true; },
                    (context, event) -> { calls.incrementAndGet(); return true; });
            assertFalse(registry.dispatch("action", new UiActionContext(null, null, new UiPointerEvent(0, 0, 0))));
            assertEquals(0, calls.get());
        }
    }

    @Test
    void reportsRecoverableHandlerFailureThroughOwnerBoundary() {
        var registry = new UiActionRegistry();
        var reported = new AtomicReference<RuntimeException>();
        var expected = new IllegalArgumentException("invalid action");
        try (var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true,
                (phase, failure) -> { assertEquals("ui-action", phase); reported.set(failure); })) {
            registry.scoped(owner).register("action", context -> { throw expected; });
            assertFalse(registry.dispatch("action", null));
            assertSame(expected, reported.get());
        }
    }

    @Test
    void rejectsDispatchAndRegistrationOnForeignThread() throws InterruptedException {
        var registry = new UiActionRegistry();
        try (var owner = owner()) {
            var scope = registry.scoped(owner);
            scope.register("action", context -> true);
            var failure = new AtomicReference<Throwable>();
            Thread worker = new Thread(() -> {
                try {
                    assertThrows(IllegalStateException.class, () -> registry.dispatch("action", null));
                    assertThrows(IllegalStateException.class, () -> scope.register("other", context -> true));
                    assertThrows(IllegalStateException.class, scope::close);
                } catch (Throwable problem) { failure.set(problem); }
            });
            worker.start();
            worker.join();
            assertNull(failure.get());
            assertTrue(registry.dispatch("action", null));
        }
    }
}
