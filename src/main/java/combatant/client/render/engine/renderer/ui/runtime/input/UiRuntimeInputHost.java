/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.input.CombatantInput;
import combatant.client.input.InputAction;
import combatant.client.input.InputDevice;
import combatant.client.input.InputKeys;
import combatant.client.input.InputModifierMask;
import combatant.client.input.event.KeyboardInputEvent;
import combatant.client.input.minecraft.CombatantTextInputBridge;
import combatant.client.input.minecraft.CombatantTextInputTarget;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * One owner-scoped retained input host. The screen/window owner chooses exactly one active
 * document and supplies a predicate covering both screen identity and window activity.
 * Keyboard input comes from Combatant's normalized router, never from GLFW or a second poller.
 * Committed text comes only through the existing platform text-input ownership bridge.
 */
public final class UiRuntimeInputHost implements AutoCloseable, CombatantTextInputTarget {
    private static final int MAX_KEY_CAPTURES = 64;
    private final Thread thread = Thread.currentThread();
    private UiInputDispatcher dispatcher;
    private OwnerScope owner;
    private BooleanSupplier activeScreen;
    private Int2ObjectOpenHashMap<UiInputDispatcher.FocusedTarget> keys;
    private UiInputDispatcher.FocusedTarget textTarget;
    private boolean closed, suspended, synchronizing, tabCaptured, escapeCaptured;

    UiRuntimeInputHost(UiInputDispatcher dispatcher, OwnerScope owner, BooleanSupplier activeScreen) {
        this.dispatcher = Objects.requireNonNull(dispatcher);
        this.owner = Objects.requireNonNull(owner);
        this.activeScreen = Objects.requireNonNull(activeScreen);
        owner.requireOpen();
        Events.BUS.registerIsolated(this);
        try { owner.own(this); }
        catch (RuntimeException failure) {
            Events.BUS.unregister(this);
            throw failure;
        }
    }

    private boolean active() {
        var scope = owner;
        var screen = activeScreen;
        return !closed && scope != null && screen != null && scope.isActive()
                && ErrorHandler.canRun(this) && screen.getAsBoolean() && !closed;
    }

    boolean allowsControl() {
        return Thread.currentThread() == thread && active()
                && !CombatantInput.focus().hasForeignTextOwner(this);
    }

    boolean ownsTextTarget(UiNode origin) {
        return allowsControl() && CombatantInput.focus().ownsText(this)
                && CombatantTextInputBridge.owns(this) && textTarget != null
                && textTarget.origin() == origin && dispatcher.currentFocusedTarget(textTarget);
    }

    /** Owner turn before the document pumps receipts, including documents with no active gesture. */
    void synchronize() {
        requireThread();
        if (closed || synchronizing) return;
        synchronizing = true;
        try {
            boolean allowed = allowsControl();
            if (closed) return;
            if (!allowed) {
                if (!suspended) {
                    suspended = true;
                    clearKeys();
                    try { releaseText(); }
                    finally { dispatcher.cancelHostInput(); }
                }
                return;
            }
            suspended = false;
            if (textTarget != null && (!CombatantTextInputBridge.owns(this) || !CombatantInput.focus().ownsText(this))) {
                // The platform can revoke ownership independently of a retained focus update.
                clearKeys();
                try { releaseText(); }
                finally { dispatcher.cancelHostInput(); }
            } else focusChanged();
        } finally { synchronizing = false; }
    }

    /** Keep a repeat/release bound to the exact press target. A retired capture is consumed
     * but never redirected to the new focused control. Plain Tab owns one navigation press;
     * Escape owns a press only when a live interaction was cancelled. */
    @EventHandler(priority = 100)
    void onKeyboard(KeyboardInputEvent event) {
        if (Thread.currentThread() != thread || closed) return;
        synchronize();
        if (!allowsControl() || event.focus() == null || !event.focus().screenFocused()
                || event.focus().textFocused() && !CombatantTextInputBridge.owns(this)) return;
        if (event.key() == null || event.key().device() != InputDevice.KEYBOARD) return;
        int key = event.key().physicalKey();
        if (event.action() == InputAction.RELEASE) {
            if (key == InputKeys.TAB && tabCaptured) {
                tabCaptured = false;
                event.cancel();
            }
            if (key == InputKeys.ESCAPE && escapeCaptured) {
                escapeCaptured = false;
                event.cancel();
            }
            if (keys != null && keys.remove(key) != null) event.cancel();
            return;
        }
        if (event.isCancelled() || event.action() == null || event.modifiers() == null
                || key == InputKeys.UNKNOWN
                || InputKeys.isModifier(event.key())) return;
        if (key == InputKeys.TAB) {
            if (tabCaptured) { event.cancel(); return; }
            // Never adopt a repeat whose original press belonged to another consumer.
            if (event.action() != InputAction.PRESS) return;
            var navigation = normalized(event, false);
            if (UiInputDispatcher.traversalKey(navigation)
                    && dispatcher.traverseFocus(
                            InputModifierMask.has(navigation.modifiers(), InputModifierMask.SHIFT))) {
                event.cancel();
                if (allowsControl()) tabCaptured = true;
            }
            return;
        }
        if (key == InputKeys.ESCAPE) {
            if (escapeCaptured) { event.cancel(); return; }
            if (event.action() == InputAction.PRESS && UiInputDispatcher.unmodifiedKey(normalized(event, false))
                    && dispatcher.cancelInteraction()) {
                event.cancel();
                if (allowsControl()) escapeCaptured = true;
            }
            return;
        }
        var captured = keys == null ? null : keys.get(key);
        if (event.action() == InputAction.REPEAT) {
            if (captured != null) {
                event.cancel();
                dispatcher.dispatchFocusedTarget(captured, normalized(event, true));
            }
            return;
        }
        if (captured != null) { event.cancel(); return; } // duplicate physical press
        if (keys != null && keys.size() >= MAX_KEY_CAPTURES) return;
        var target = dispatcher.pressFocusedKey(normalized(event, false));
        if (target != null) {
            event.cancel();
            if (!allowsControl()) return;
            if (keys == null) keys = new Int2ObjectOpenHashMap<>();
            keys.put(key, target);
        }
    }

    private static UiKeyboardEvent normalized(KeyboardInputEvent event, boolean repeat) {
        return new UiKeyboardEvent(event.key().physicalKey(), event.key().shortcutKey(), event.modifiers().mask(), repeat);
    }

    /**
     * After layout, the screen supplies the platform text-input rectangle in the coordinate
     * space required by CombatantTextInputBridge. Only a focused text-enabled route may claim it.
     * Repeated calls update the area, not the registration or native text-input lifetime.
     */
    public boolean claimTextArea(int x0, int y0, int x1, int y1) {
        requireThread();
        synchronize();
        if (!allowsControl() || x1 < x0 || y1 < y0) return false;
        var target = textTarget;
        if (target == null) target = dispatcher.captureFocusedTarget(true);
        if (target == null) return false;
        textTarget = target;
        CombatantTextInputBridge.focus(this, x0, y0, x1, y1);
        if (!ownsTextTarget(target.origin())) {
            releaseText();
            return false;
        }
        return true;
    }

    @Override public boolean insertText(String text) {
        if (Thread.currentThread() != thread || closed) return false;
        synchronize();
        var target = textTarget;
        if (target == null || !ownsTextTarget(target.origin()) || text == null || text.isEmpty()
                || text.length() > UiControlEvent.Text.MAX_UTF16_UNITS) return false;
        return dispatcher.dispatchFocusedTarget(target, new UiControlEvent.Text(text));
    }

    void focusChanged() {
        if (textTarget != null && !dispatcher.currentFocusedTarget(textTarget)) releaseText();
    }

    void documentReleased() {
        clearKeys();
        releaseText();
    }

    private void clearKeys() {
        tabCaptured = escapeCaptured = false;
        if (keys != null) keys.clear();
    }

    private void releaseText() {
        textTarget = null;
        if (CombatantTextInputBridge.owns(this)) CombatantTextInputBridge.blur(this);
    }

    private void requireThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("UI input host outside owner thread");
    }

    @Override public void close() {
        requireThread();
        if (closed) return;
        closed = true;
        var attached = dispatcher;
        Events.BUS.unregister(this);
        try {
            try { documentReleased(); }
            finally { attached.cancelHostInput(); }
        } finally {
            attached.detachInputHost(this);
            dispatcher = null;
            owner = null;
            activeScreen = null;
            keys = null;
            ErrorHandler.unregister(this);
        }
    }
}
