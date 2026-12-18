/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.input.CombatantInput;
import combatant.client.input.InputAction;
import combatant.client.input.InputDevice;
import combatant.client.input.InputFocus;
import combatant.client.input.InputKey;
import combatant.client.input.InputKeys;
import combatant.client.input.InputModifierMask;
import combatant.client.input.InputModifiers;
import combatant.client.input.event.KeyboardInputEvent;
import combatant.client.runtime.OwnerScope;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class UiControlLifecycleTest {
    private static final String ACTION = "@mounted.edit";
    private static final UiPointerEvent LEFT = new UiPointerEvent(10, 10, 0);
    private static final UiBounds BOUNDS = new UiBounds(0, 0, 100, 100);

    private static UiNodeSpec control(String key) {
        return new UiNodeSpec(key, UiNodeType.BUTTON, UiProps.EMPTY, UiStyle.DEFAULT, "",
                Map.of("click", ACTION), Map.of(), List.of());
    }

    private static final class Route implements UiControlLifecycle {
        final boolean drag, keyboard, text;
        final List<UiControlEvent> events = new ArrayList<>();
        int cancels, pumps;
        boolean pending = true;
        boolean failCancellation;
        Runnable onCancel;

        Route(boolean drag, boolean keyboard) { this(drag, keyboard, false); }
        Route(boolean drag, boolean keyboard, boolean text) {
            this.drag = drag; this.keyboard = keyboard; this.text = text;
        }
        @Override public boolean dragEnabled() { return drag; }
        @Override public boolean keyboardEnabled() { return keyboard; }
        @Override public boolean textEnabled() { return text; }
        @Override public boolean canBeginDrag() { return drag; }
        @Override public void cancel() {
            cancels++;
            if (onCancel != null) onCancel.run();
            if (failCancellation) throw new IllegalStateException("injected cancellation failure");
        }
        @Override public boolean pump() { pumps++; return pending; }
    }

    private static void attach(UiRuntime runtime, UiNode node, Route route) {
        var identity = node.componentIdentities().getFirst();
        var scope = runtime.actions().scoped(identity.owner());
        scope.registerMounted(identity, "edit", UiControlEvent.class, ref -> ref.argument().isEmpty(),
                (ctx, event) -> { assertSame(node, ctx.node()); route.events.add(event); return true; });
        scope.attachMountedControl(identity, "edit", route);
    }

    @Test void dragRetainsOriginalButtonAndTargetOutsideBoundsAndPumpsUntilDrained() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control("@component:6:Editor:1:a:"));
            var node = runtime.root();
            node.setBounds(BOUNDS);
            var route = new Route(true, false);
            attach(runtime, node, route);
            var input = runtime.input();
            input.pumpControls();
            assertEquals(0, route.pumps);
            assertTrue(input.pointerDown(node, LEFT));
            input.updateHover(node, 25, 10);
            input.updateHover(node, 25, 10);
            assertFalse(input.pointerUp(node, new UiPointerEvent(80, 10, 1)));
            assertSame(node, input.state().pressedNode());
            assertTrue(input.pointerUp(node, new UiPointerEvent(150, 10, 0)));
            assertNull(input.state().pressedNode());
            assertEquals(List.of(new UiControlEvent.Drag(UiControlEvent.Phase.BEGIN, 10, 10, 0),
                    new UiControlEvent.Drag(UiControlEvent.Phase.UPDATE, 25, 10, 0),
                    new UiControlEvent.Drag(UiControlEvent.Phase.UPDATE, 150, 10, 0),
                    new UiControlEvent.Drag(UiControlEvent.Phase.END, 150, 10, 0)), route.events);
            input.pumpControls();
            assertEquals(1, route.pumps);
            assertEquals(0, route.cancels);
            route.pending = false;
            input.pumpControls();
            input.pumpControls();
            assertEquals(2, route.pumps);
            assertEquals(0, route.cancels);
        } finally { runtime.releaseDocument(); }
    }

    @Test void focusLossAndRegistrationReplacementDirectlyCancelEvenWhenDispatchIsUnavailable() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control("@component:6:Editor:1:a:"));
            var node = runtime.root();
            node.setBounds(BOUNDS);
            var route = new Route(true, true);
            attach(runtime, node, route);
            var input = runtime.input();
            var key = new UiKeyboardEvent(65, 30, 2);
            assertFalse(input.keyDown(node, key));
            input.focus(node);
            assertTrue(input.keyDown(node, key));
            assertTrue(node.state().focusVisible());
            assertEquals(List.of(key), route.events);
            input.focus(null);
            assertEquals(1, route.cancels);
            input.focus(null);
            assertEquals(1, route.cancels);
            route.pending = false;
            input.pumpControls();
            route.pending = true;
            assertTrue(input.pointerDown(node, LEFT));
            var replacement = new Route(true, true);
            var oldCapture = runtime.actions().capture(ACTION, node);
            attach(runtime, node, replacement);
            assertNull(runtime.actions().controlLifecycle(oldCapture, node));
            input.pruneInactive();
            assertEquals(2, route.cancels);
            assertNull(input.state().pressedNode());
            assertFalse(input.pointerUp(node, LEFT));
            assertTrue(replacement.events.isEmpty());
            assertEquals(0, replacement.cancels);
            route.pending = false;
            input.pumpControls();
            assertTrue(input.pointerDown(node, LEFT));
            node.state().setDisabled(true);
            input.pruneInactive();
            assertEquals(1, replacement.cancels);
            assertNull(input.state().pressedNode());
            assertNull(input.state().focusedNode());
            assertEquals(1, replacement.events.size()); // no synthetic dispatch to an ineligible node
        } finally { runtime.releaseDocument(); }
    }

    @Test void failedCancellationCannotInterruptCommittedTreePublication() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control("@component:6:Editor:1:a:"));
            var previous = runtime.root();
            previous.setBounds(BOUNDS);
            var route = new Route(true, false);
            route.failCancellation = true;
            attach(runtime, previous, route);
            var input = runtime.input();
            assertTrue(input.pointerDown(previous, LEFT));
            var capture = input.state().pressedRegistration();
            var scope = previous.componentIdentities().getFirst().owner();
            long revision = runtime.treeRevision();

            assertTrue(runtime.trySetTree(control("@component:6:Editor:1:b:"), () -> true));
            var next = runtime.root();
            assertNotSame(previous, next);
            assertTrue(input.hasCommittedRoot(next));
            assertEquals(revision + 1, runtime.treeRevision());
            assertTrue(runtime.diagnostics().counters().lastError().isEmpty());
            assertFalse(scope.isActive());
            assertFalse(runtime.actions().isCurrent(capture));
            assertNull(input.state().pressedNode());
            assertNull(input.state().focusedNode());
            assertEquals(1, route.cancels);
            input.pumpControls();
            input.pumpControls();
            assertEquals(0, route.pumps);
            assertEquals(1, route.cancels);
        } finally { runtime.releaseDocument(); }
    }

    @Test void failedCancellationRevokesLiveRegistrationAndDoesNotPumpIt() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control("@component:6:Editor:1:a:"));
            var node = runtime.root();
            node.setBounds(BOUNDS);
            var route = new Route(true, false);
            route.failCancellation = true;
            attach(runtime, node, route);
            var input = runtime.input();
            assertTrue(input.pointerDown(node, LEFT));
            var capture = input.state().pressedRegistration();
            input.focus(null);
            assertEquals(1, route.cancels);
            assertFalse(runtime.actions().isCurrent(capture));
            assertNull(runtime.actions().capture(ACTION, node));
            input.pumpControls();
            assertEquals(0, route.pumps);
            var replacement = new Route(true, false);
            attach(runtime, node, replacement);
            assertTrue(input.pointerDown(node, LEFT));
            assertEquals(1, replacement.events.size());
            assertEquals(1, route.events.size());
        } finally { runtime.releaseDocument(); }
    }

    @Test void failedCancellationCannotRevokeSynchronousReplacement() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control("@component:6:Editor:1:a:"));
            var node = runtime.root();
            node.setBounds(BOUNDS);
            var route = new Route(true, false);
            var replacement = new Route(true, false);
            route.failCancellation = true;
            route.onCancel = () -> attach(runtime, node, replacement);
            attach(runtime, node, route);
            var input = runtime.input();
            assertTrue(input.pointerDown(node, LEFT));
            var capture = input.state().pressedRegistration();
            input.focus(null);
            assertFalse(runtime.actions().isCurrent(capture));
            assertNotNull(runtime.actions().capture(ACTION, node));
            input.pumpControls();
            assertEquals(0, route.pumps);
            assertTrue(input.pointerDown(node, LEFT));
            assertEquals(1, replacement.events.size());
            assertEquals(1, route.cancels);
        } finally { runtime.releaseDocument(); }
    }

    @Test void optOutPreservesOrdinaryClickAndDoesNotRouteKeys() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control("@component:6:Editor:1:a:"));
            var node = runtime.root();
            node.setBounds(BOUNDS);
            var route = new Route(false, false);
            attach(runtime, node, route);
            var input = runtime.input();
            assertTrue(input.pointerDown(node, LEFT));
            assertTrue(route.events.isEmpty());
            assertTrue(input.pointerUp(node, LEFT));
            assertEquals(List.of(LEFT), route.events);
            assertFalse(input.keyDown(node, new UiKeyboardEvent(65, 30, 0)));
            input.cancelPointer();
            assertEquals(1, route.cancels);
            input.cancelPointer();
            assertEquals(1, route.cancels);
        } finally { runtime.releaseDocument(); }
    }

    private static KeyboardInputEvent key(int physical, int shortcut, InputAction action, InputModifiers modifiers) {
        return new KeyboardInputEvent(new InputKey(physical, shortcut, InputDevice.KEYBOARD, "test"),
                action, modifiers, new InputFocus.Snapshot(true, false));
    }

    @Test void combatantKeyPressRepeatAndReleaseRetainExactFocusIdentity() {
        var runtime = new UiRuntime();
        try (var owner = new OwnerScope(UiControlLifecycleTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            runtime.setTree(control("@component:6:Editor:1:a:"));
            var node = runtime.root();
            var route = new Route(false, true);
            attach(runtime, node, route);
            var input = runtime.input();
            var host = input.attachCombatantInput(owner, () -> true);
            input.focus(node);
            var mods = new InputModifiers(true, false, false, false, false, false, true);
            int mask = InputModifierMask.SHIFT | InputModifierMask.SHORTCUT;
            var orphanRepeat = key(InputKeys.A, 'a', InputAction.REPEAT, mods);
            host.onKeyboard(orphanRepeat);
            assertFalse(orphanRepeat.isCancelled());
            var press = key(InputKeys.A, 'a', InputAction.PRESS, mods);
            host.onKeyboard(press);
            assertTrue(press.isCancelled());
            var repeat = key(InputKeys.A, 'a', InputAction.REPEAT, mods);
            host.onKeyboard(repeat);
            assertTrue(repeat.isCancelled());
            assertEquals(List.of(new UiKeyboardEvent(InputKeys.A, 'a', mask, false),
                    new UiKeyboardEvent(InputKeys.A, 'a', mask, true)), route.events);
            input.focus(null);
            input.focus(node); // same node, different focus lease
            host.onKeyboard(key(InputKeys.A, 'a', InputAction.REPEAT, mods));
            assertEquals(2, route.events.size());
            assertEquals(1, route.cancels);
            route.pending = false;
            input.pumpControls();
            var release = key(InputKeys.A, 'a', InputAction.RELEASE, mods);
            host.onKeyboard(release);
            assertTrue(release.isCancelled());
            var replacement = new Route(false, true);
            attach(runtime, node, replacement);
            host.onKeyboard(key(InputKeys.A, 'a', InputAction.PRESS, mods));
            assertEquals(1, replacement.events.size());
            var newer = new Route(false, true);
            attach(runtime, node, newer);
            host.onKeyboard(key(InputKeys.A, 'a', InputAction.REPEAT, mods));
            assertTrue(newer.events.isEmpty());
            var escape = key(InputKeys.ESCAPE, 0, InputAction.PRESS, InputModifiers.NONE);
            host.onKeyboard(escape);
            assertFalse(escape.isCancelled());
        } finally { runtime.releaseDocument(); }
    }

    @Test void hostLossRevokesPendingInputAndForeignTextOwnerIsNotConsumed() {
        var runtime = new UiRuntime();
        var active = new AtomicBoolean(true);
        Object foreignText = new Object();
        try (var owner = new OwnerScope(UiControlLifecycleTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            runtime.setTree(control("@component:6:Editor:1:a:"));
            var node = runtime.root();
            var route = new Route(false, true);
            attach(runtime, node, route);
            var input = runtime.input();
            var host = input.attachCombatantInput(owner, active::get);
            input.focus(node);
            host.onKeyboard(key(InputKeys.ENTER, 0, InputAction.PRESS, InputModifiers.NONE));
            long epoch = input.controlOwnershipEpoch();
            active.set(false);
            assertFalse(input.controlInputActive()); // before the next owner pump
            input.pumpControls();
            assertTrue(input.controlOwnershipEpoch() > epoch);
            assertEquals(1, route.cancels);
            assertNull(input.state().focusedNode());
            active.set(true);
            input.pumpControls();
            input.focus(node);
            CombatantInput.focus().claimText(foreignText);
            var foreign = key(InputKeys.ENTER, 0, InputAction.PRESS, InputModifiers.NONE);
            host.onKeyboard(foreign);
            assertFalse(foreign.isCancelled());
            assertFalse(input.controlInputActive());
            assertEquals(1, route.events.size());
            assertFalse(host.insertText("not owned"));
            assertTrue(CombatantInput.focus().ownsText(foreignText));
            runtime.releaseDocument(); // owner remains open; terminal teardown must detach the listener
            assertFalse(owner.isClosed());
            assertFalse(host.claimTextArea(0, 0, 1, 1));
            assertFalse(host.insertText("retired"));
            host.close(); // idempotent, including eventual owner disposal
        } finally {
            CombatantInput.focus().releaseText(foreignText);
            runtime.releaseDocument();
        }
    }

    @Test void committedTextRequiresOptInAndCannotReuseAnOldFocusLease() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control("@component:6:Editor:1:a:"));
            var node = runtime.root();
            var input = runtime.input();
            attach(runtime, node, new Route(false, true));
            input.focus(node);
            assertNull(input.captureFocusedTarget(true));
            var route = new Route(false, true, true);
            attach(runtime, node, route);
            var target = input.captureFocusedTarget(true);
            assertNotNull(target);
            var text = new UiControlEvent.Text("a\uD83D\uDE00é");
            assertTrue(input.dispatchFocusedTarget(target, text));
            assertEquals(List.of(text), route.events);
            input.focus(null);
            input.focus(node);
            assertFalse(input.dispatchFocusedTarget(target, text));
            assertEquals(1, route.events.size());
            assertEquals(1, route.cancels);
        } finally { runtime.releaseDocument(); }
    }
}
