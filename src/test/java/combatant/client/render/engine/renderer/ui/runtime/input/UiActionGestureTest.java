/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiAction;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiActionGestureTest {
    private static final UiPointerEvent LEFT = new UiPointerEvent(10, 10, 0);
    private static final UiPointerEvent RIGHT = new UiPointerEvent(10, 10, 1);

    private static OwnerScope owner() {
        return new OwnerScope(UiActionGestureTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true,
                (phase, failure) -> { throw new AssertionError(phase, failure); });
    }

    private static final class Fixture {
        final UiActionRegistry registry = new UiActionRegistry();
        final UiInputDispatcher input = new UiInputDispatcher(registry);
        final UiNode node = UiNode.fromSpec(new UiNodeSpec("control", UiNodeType.BUTTON,
                UiProps.of("materialRipple", true), null, "", Map.of("click", "control.click:arg"), Map.of(), List.of()));

        Fixture() {
            node.setBounds(new UiBounds(0, 0, 100, 100));
            input.commitTree(node);
        }

        void press() {
            assertTrue(input.pointerDown(node, LEFT));
            assertSame(node, input.state().pressedNode());
            assertTrue(node.state().active());
        }

        boolean release() { return input.pointerUp(node, LEFT); }
    }

    private static UiAction count(AtomicInteger calls) {
        return context -> { calls.incrementAndGet(); return true; };
    }

    @Test
    void replacementUnderSameScopedKeyCancelsTheGesture() {
        var f = new Fixture();
        var first = new AtomicInteger();
        var second = new AtomicInteger();
        try (var owner = owner()) {
            var scope = f.registry.scoped(owner);
            scope.register("control.click", count(first));
            f.press();
            scope.register("control.click", count(second));
            f.input.pruneInactive();
            assertNull(f.input.state().pressedNode());
            assertFalse(f.node.state().active());
            assertFalse(f.release());
            assertEquals(0, first.get());
            assertEquals(0, second.get());
            f.press();
            assertTrue(f.release());
            assertEquals(1, second.get());
        }
    }

    @Test
    void ownerCloseAndReuseCannotActivateNewOwner() {
        var f = new Fixture();
        var calls = new AtomicInteger();
        UiAction same = count(calls);
        try (var first = owner(); var second = owner()) {
            f.registry.scoped(first).register("control.click", same);
            f.press();
            first.close();
            f.registry.scoped(second).register("control.click", same);
            assertFalse(f.release());
            assertEquals(0, calls.get());
            f.press();
            assertTrue(f.release());
            assertEquals(1, calls.get());
        }
    }

    @Test
    void legacyRefreshKeepsSlotButRemovalAndReinsertDoNot() {
        var f = new Fixture();
        var before = new AtomicInteger();
        var after = new AtomicInteger();
        UiAction handler = count(after);
        f.registry.register("control.click", count(before));
        f.press();
        f.registry.register("control.click", handler);
        assertTrue(f.release());
        assertEquals(0, before.get());
        assertEquals(1, after.get());
        f.press();
        f.registry.unregister("control.click");
        f.registry.register("control.click", handler);
        assertFalse(f.release());
        assertEquals(1, after.get());
    }

    @Test
    void exactOverrideAndFallbackNeverInheritOldGesture() {
        var f = new Fixture();
        var calls = new AtomicInteger();
        UiAction same = count(calls);
        f.registry.register("control.click", same);
        f.press();
        f.registry.register("control.click:arg", same);
        assertFalse(f.release());
        f.press();
        f.registry.unregister("control.click:arg");
        assertFalse(f.release());
        assertEquals(0, calls.get());
        f.press();
        assertTrue(f.release());
        assertEquals(1, calls.get());
    }

    @Test
    void registrationAfterPressDoesNotActivateAnUnresolvedAction() {
        var f = new Fixture();
        var calls = new AtomicInteger();
        f.press();
        f.registry.register("control.click", count(calls));
        assertFalse(f.release());
        assertEquals(0, calls.get());
        f.press();
        assertTrue(f.release());
        assertEquals(1, calls.get());
    }

    @Test
    void unrelatedChangesPreserveGestureAndReleaseIsConsumedOnce() {
        var f = new Fixture();
        var calls = new AtomicInteger();
        try (var owner = owner()) {
            var scope = f.registry.scoped(owner);
            scope.register("control.click", count(calls));
            f.press();
            scope.register("other.click", context -> true);
            scope.unregister("other.click");
            f.registry.register("native", context -> true);
            f.input.commitTree(f.node);
            assertFalse(f.input.pointerUp(f.node, RIGHT));
            assertSame(f.node, f.input.state().pressedNode());
            assertTrue(f.release());
            assertFalse(f.release());
            assertEquals(1, calls.get());
        }
    }

    @Test
    void clearAndForeignRegistryCannotReuseCapturedIdentity() {
        var f = new Fixture();
        var other = new UiActionRegistry();
        var calls = new AtomicInteger();
        UiAction same = count(calls);
        f.registry.register("control.click", same);
        other.register("control.click", same);
        var captured = f.registry.capture("control.click:arg");
        assertFalse(other.isCurrent(captured));
        assertFalse(other.dispatchCaptured(captured, null));
        f.press();
        f.registry.clear();
        f.registry.register("control.click", same);
        assertFalse(f.registry.isCurrent(captured));
        assertFalse(f.release());
        assertEquals(0, calls.get());
    }

    @Test
    void validatorCannotExecuteAfterReentrantReplacement() {
        var f = new Fixture();
        var calls = new AtomicInteger();
        try (var owner = owner()) {
            var scope = f.registry.scoped(owner);
            scope.registerTyped("control.click", UiPointerEvent.class, ref -> {
                scope.register("control.click", count(calls));
                return true;
            }, (context, event) -> { calls.incrementAndGet(); return true; });
            f.press();
            assertFalse(f.release());
            assertEquals(0, calls.get());
            f.press();
            assertTrue(f.release());
            assertEquals(1, calls.get());
        }
    }

    @Test
    void observedDeactivationCancelsRatherThanResumingOldGesture() {
        var f = new Fixture();
        var active = new AtomicBoolean(true);
        var calls = new AtomicInteger();
        try (var owner = new OwnerScope(UiActionGestureTest.class, OwnerScope.Lifetime.DOCUMENT, active::get)) {
            f.registry.scoped(owner).register("control.click", count(calls));
            f.press();
            active.set(false);
            f.input.pruneInactive();
            assertNull(f.input.state().pressedNode());
            active.set(true);
            assertFalse(f.release());
            assertEquals(0, calls.get());
        }
    }

    @Test
    void capturedDispatchStillValidatesNodeAndTypedPayload() {
        var f = new Fixture();
        var calls = new AtomicInteger();
        try (var owner = owner()) {
            f.registry.scoped(owner).registerTyped("control.click", UiPointerEvent.class,
                    ref -> ref.argument().equals("arg"), (context, event) -> {
                        assertSame(event, context.event());
                        assertEquals("arg", context.ref().argument());
                        calls.incrementAndGet(); return true;
                    });
            var token = f.registry.capture("control.click:arg");
            assertFalse(f.registry.dispatchCaptured(token, null));
            assertFalse(f.registry.dispatchCaptured(token, new UiActionContext(new Fixture().node, null, LEFT)));
            f.press();
            assertTrue(f.release());
            assertEquals(1, calls.get());
        }
    }
}
