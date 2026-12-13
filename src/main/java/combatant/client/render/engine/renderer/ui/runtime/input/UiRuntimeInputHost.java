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
import combatant.client.input.event.TextCompositionEvent;
import combatant.client.input.minecraft.CombatantTextInputBridge;
import combatant.client.input.minecraft.CombatantTextInputTarget;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.util.text.ClipboardUtil;
import combatant.client.util.text.TextEditBuffer;
import combatant.client.render.engine.text.RuntimeTextLayout;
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
    // Set before cancellation/model reads, retained through a failed or terminal open.
    private UiInputDispatcher.FocusedTarget nativeTextTarget;
    private boolean openingEditor, claimingTextArea;
    private UiTextComposition composition = UiTextComposition.EMPTY;
    // A terminal editor remains the route marker until this exact text lease is released or reopened.
    private UiTextEditorSession editor;
    private UiSettingBinding.Result editorResult;
    private UiTextEditorPresentation terminalPresentation;
    private boolean readingPresentation;
    private UiTextEditorGeometry.Viewport editorViewport;
    private float editorViewportX;
    private NativePointer nativePointer;
    private UiMultiClickTracker multiClick;
    private boolean pumpingNativePointer;

    /** One marker for the dispatcher's exact pressed registration, even after selection cancels. */
    private static final class NativePointer {
        final UiNode origin;
        final UiActionRegistry.CapturedAction capture;
        final long focusEpoch, ownershipEpoch;
        final boolean extend;
        final float initialX;
        final long pressedAt;
        float x, appliedX = Float.NaN, appliedWidth;
        int clicks = 1;
        boolean dragged;
        TextEditBuffer.WordRange wordSeed;
        UiTextEditorSession.Snapshot expectedDraft;
        RuntimeTextLayout.CaretLayout appliedCarets;
        long tick;
        boolean started, cancelled;
        UiTextEditorSession session;
        NativePointer(UiNode origin, UiActionRegistry.CapturedAction capture, long focusEpoch,
                long ownershipEpoch, boolean extend, float x, long tick) {
            this.origin = origin; this.capture = capture; this.focusEpoch = focusEpoch;
            this.ownershipEpoch = ownershipEpoch; this.extend = extend; this.x = x; this.initialX = x;
            this.tick = this.pressedAt = tick;
        }
    }
    private UiTextEditorState.Tracker editorStateTracker;
    private Int2ObjectOpenHashMap<EditorKeyCapture> editorKeys;

    private record EditorKeyCapture(UiTextEditorSession session, boolean repeatable) { }
    private boolean closed, suspended, synchronizing, tabCaptured, escapeCaptured;
    private int collectionKeys, collectionRepeatBit;
    private long collectionRepeatEpoch;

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
        var target = textTarget;
        var input = dispatcher;
        return target != null && target.origin() == origin && input != null && allowsControl()
                && CombatantInput.focus().ownsText(this) && CombatantTextInputBridge.owns(this)
                && target.route() != null && target.route().textEnabled() && textTarget == target
                && input.currentFocusedTarget(target) && textTarget == target && dispatcher == input;
    }

    /** Pure owner-side route fence: do not invoke model, registry or platform callbacks here. */
    boolean nativeTextOwned(UiNode origin) {
        var target = nativeTextTarget;
        return target != null && textTarget == target && target.origin() == origin;
    }

    private boolean samePress(NativePointer pointer) {
        var input = dispatcher;
        return input != null && input.state().pressedNode() == pointer.origin
                && input.state().pressedButton() == 0 && input.state().pressedRegistration() == pointer.capture;
    }

    private boolean currentPress(NativePointer pointer) {
        return nativePointer == pointer && !pointer.cancelled && samePress(pointer)
                && dispatcher.state().focusedNode() == pointer.origin
                && dispatcher.controlFocusEpoch() == pointer.focusEpoch
                && dispatcher.controlOwnershipEpoch() == pointer.ownershipEpoch
                && !dispatcher.state().scrollbarPressed();
    }

    /** Allows the first native text lease to be claimed while this exact primary press is held. */
    boolean nativePointerPending(UiNode origin) {
        var pointer = nativePointer;
        return pointer != null && pointer.origin == origin && currentPress(pointer);
    }

    boolean beginNativePointer(UiNode origin, UiActionRegistry.CapturedAction capture,
            UiControlLifecycle route, float x, long now) {
        if (capture == null || route == null || (!nativeTextOwned(origin) && route.nativeTextEditor() == null)) return false;
        var input = dispatcher;
        if (input == null || input.state().pressedNode() != origin || input.state().focusedNode() != origin
                || input.state().pressedRegistration() != capture || input.state().pressedButton() != 0) return true;
        if (nativePointer != null) discardNativePointer();
        boolean extend = CombatantInput.state().isPressed(InputDevice.KEYBOARD, InputKeys.LEFT_SHIFT)
                || CombatantInput.state().isPressed(InputDevice.KEYBOARD, InputKeys.RIGHT_SHIFT);
        var pointer = new NativePointer(origin, capture, input.controlFocusEpoch(), input.controlOwnershipEpoch(), extend, x, now);
        nativePointer = pointer;
        if (nativeTextOwned(origin)) {
            pointer.session = editor;
            if (pointer.session == null || composition.active()) cancelNativePointerSelection();
        }
        if (!Float.isFinite(x)) cancelNativePointerSelection();
        else pumpNativePointer(now);
        return true;
    }

    void moveNativePointer(float x, long now) {
        var pointer = nativePointer;
        if (pointer == null) return;
        if (!Float.isFinite(x)) { cancelNativePointerSelection(); return; }
        pointer.x = x;
        if (!UiMultiClickTracker.withinSlop(pointer.initialX, x)) pointer.dragged = true;
        pumpNativePointer(now);
    }

    /** Release before hit testing, including releases outside the original control. */
    boolean finishNativePointer(float x, int button, long now) {
        var pointer = nativePointer;
        if (pointer == null || button != 0 || !samePress(pointer)) return false;
        boolean completedNormally = false;
        try {
            moveNativePointer(x, now);
            if (nativePointer == pointer && pointer.started && Float.isNaN(pointer.appliedX)) pumpNativePointer(now);
            completedNormally = true;
        } finally {
            if (nativePointer == pointer) {
                long held = now - pointer.pressedAt;
                var completed = completedNormally && currentPress(pointer) && pointer.started && !pointer.dragged && !pointer.extend
                        && pointer.session == editor && editorViewport != null
                        && pointer.appliedX == pointer.x - editorViewportX
                        && held >= 0 && held <= UiMultiClickTracker.WINDOW_NANOS
                        ? pointer.expectedDraft : null;
                discardNativePointer();
                if (completed != null) {
                    if (multiClick == null) multiClick = new UiMultiClickTracker();
                    multiClick.complete(completed, pointer.initialX, now, pointer.clicks);
                }
            }
        }
        return true;
    }

    void pruneNativePointer() {
        var pointer = nativePointer;
        if (pointer == null) return;
        if (!samePress(pointer)) discardNativePointer();
        else if (!currentPress(pointer)) cancelNativePointerSelection();
    }

    void discardNativePointer() {
        cancelNativePointerSelection();
        nativePointer = null;
    }

    private void cancelNativePointerSelection() {
        if (multiClick != null) multiClick.reset();
        var pointer = nativePointer;
        if (pointer != null) {
            pointer.cancelled = true;
            pointer.session = null;
            pointer.expectedDraft = null;
            pointer.wordSeed = null;
            pointer.appliedCarets = null;
        }
        if (editorViewport != null) editorViewport.endDrag();
    }

    /** Owner pump also advances selection for a stationary pointer beyond the viewport. */
    void pumpNativePointer(long now) {
        if (pumpingNativePointer) return;
        pumpingNativePointer = true;
        try { advanceNativePointer(now); }
        finally { pumpingNativePointer = false; }
    }

    private void advanceNativePointer(long now) {
        pruneNativePointer();
        var pointer = nativePointer;
        if (pointer == null) {
            if (multiClick != null) multiClick.expire(now);
            return;
        }
        if (pointer.cancelled) return;
        long elapsed = now - pointer.tick;
        pointer.tick = now;
        if (!nativeTextOwned(pointer.origin)) return; // first claim has not happened yet
        var session = editor;
        var target = textTarget;
        if (pointer.session == null) pointer.session = session;
        if (session == null || pointer.session != session || composition.active()) {
            cancelNativePointerSelection(); return;
        }
        var presentation = textEditorPresentation(pointer.origin);
        var viewport = editorViewport;
        if (!currentPress(pointer) || editor != session || textTarget != target) return;
        if (presentation == null || !presentation.editing() || composition.active()) {
            cancelNativePointerSelection(); return;
        }
        if (pointer.started && pointer.expectedDraft != presentation.draft()) {
            // An external native edit/selection changed the exact drag anchor.
            cancelNativePointerSelection(); return;
        }
        if (viewport == null) return;
        var geometry = viewport.pointerLayout(presentation);
        if (geometry == null) return; // presenter must publish shaping for the current text
        float x = pointer.x - editorViewportX;
        if (!Float.isFinite(x)) { cancelNativePointerSelection(); return; }
        // If the pointer moved before the first layout, retain the original anchor and then extend.
        float hitX = pointer.started ? x : pointer.initialX - editorViewportX;
        boolean outside = x < 0 || x > geometry.viewportWidth();
        if (pointer.started && !outside && x == pointer.appliedX && geometry.viewportWidth() == pointer.appliedWidth
                && pointer.appliedCarets == geometry.caretLayout()) return;
        var hit = viewport.dragHit(geometry, hitX, pointer.started ? elapsed : 0);
        if (hit == null) return;
        if (!pointer.started && multiClick != null) {
            pointer.clicks = pointer.extend ? 1 : multiClick.begin(presentation.draft(), pointer.initialX, pointer.pressedAt);
            if (pointer.extend) multiClick.reset();
        }
        UiTextEditorSession.Snapshot moved;
        try {
            moved = session.selectFromGeometry(presentation.draft(), hit.hit().offset(), pointer.started || pointer.extend,
                    hit.hit().leadingAffinity(), pointer.clicks, pointer.wordSeed,
                    () -> currentPress(pointer) && editor == session && editorViewport == viewport
                            && textTarget == target && nativeTextTarget == target && !composition.active()
                            && viewport.current(geometry, presentation));
        } finally { retireEditorView(target, session); }
        if (moved == null || !currentPress(pointer) || editor != session || editorViewport != viewport
                || textTarget != target) {
            if (nativePointer == pointer) cancelNativePointerSelection();
            return;
        }
        viewport.dragMoved(moved, hit);
        boolean first = !pointer.started;
        if (first && pointer.clicks == 2) pointer.wordSeed = new TextEditBuffer.WordRange(
                Math.min(moved.anchor(), moved.caret()), Math.max(moved.anchor(), moved.caret()));
        pointer.started = true;
        pointer.appliedX = hitX;
        pointer.appliedWidth = geometry.viewportWidth();
        pointer.expectedDraft = moved;
        pointer.appliedCarets = geometry.caretLayout();
        // No recursion or second shaping: the next owner turn uses the retained anchor.
        if (first && hitX != x) pointer.appliedX = Float.NaN;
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
                    var attached = dispatcher;
                    try { releaseText(); }
                    finally { if (dispatcher == attached && attached != null) attached.cancelHostInput(); }
                }
                return;
            }
            suspended = false;
            if (textTarget != null && (!CombatantTextInputBridge.owns(this) || !CombatantInput.focus().ownsText(this))) {
                // The platform can revoke ownership independently of a retained focus update.
                clearKeys();
                var attached = dispatcher;
                try { releaseText(); }
                finally { if (dispatcher == attached && attached != null) attached.cancelHostInput(); }
            } else focusChanged();
        } finally { synchronizing = false; }
    }

    /** Keep a repeat/release bound to the exact press target. A retired capture is consumed
     * but never redirected to the new focused control. Plain Tab owns one navigation press;
     * Outside the native editor, Escape owns a press when an interaction is cancelled or a portal dismissed. */
    @EventHandler(priority = 100)
    void onKeyboard(KeyboardInputEvent event) {
        if (Thread.currentThread() != thread || closed) return;
        synchronize();
        if (!allowsControl() || event.focus() == null || !event.focus().screenFocused()
                || event.focus().textFocused() && !CombatantTextInputBridge.owns(this)) return;
        if (event.key() == null || event.key().device() != InputDevice.KEYBOARD) return;
        int key = event.key().physicalKey();
        int collectionBit = UiInputDispatcher.collectionNavigationBit(key);
        if (event.action() == InputAction.RELEASE) {
            if ((collectionKeys & collectionBit) != 0) {
                collectionKeys &= ~collectionBit;
                if (collectionRepeatBit == collectionBit) collectionRepeatBit = 0;
                event.cancel();
            }
            if (key == InputKeys.TAB && tabCaptured) {
                tabCaptured = false;
                event.cancel();
            }
            if (key == InputKeys.ESCAPE && escapeCaptured) {
                escapeCaptured = false;
                event.cancel();
            }
            if (keys != null && keys.remove(key) != null) event.cancel();
            if (editorKeys != null && editorKeys.remove(key) != null) event.cancel();
            return;
        }
        if (event.isCancelled() || event.action() == null || event.modifiers() == null
                || key == InputKeys.UNKNOWN
                || InputKeys.isModifier(event.key())) return;
        // Preserve the physical press owner across a change of focus or editor session.
        if ((collectionKeys & collectionBit) != 0) {
            event.cancel();
            if (event.action() == InputAction.REPEAT && collectionRepeatBit == collectionBit) {
                // The runtime lease, not the current focused control, owns repeat.
                long epoch = collectionRepeatEpoch;
                if (!dispatcher.repeatCollectionNavigation(normalized(event, true), epoch)
                        && collectionRepeatEpoch == epoch) collectionRepeatBit = 0;
            }
            return;
        }
        if (key == InputKeys.TAB && tabCaptured || key == InputKeys.ESCAPE && escapeCaptured) {
            event.cancel();
            return;
        }
        var nativeCapture = editorKeys == null ? null : editorKeys.get(key);
        if (nativeCapture != null) {
            event.cancel();
            if (event.action() == InputAction.REPEAT && nativeCapture.repeatable()
                    && nativeCapture.session() != null && editor == nativeCapture.session()) {
                deliverEditorKey(nativeCapture.session(), normalized(event, true));
            }
            return;
        }
        var captured = keys == null ? null : keys.get(key);
        if (captured != null) {
            event.cancel();
            if (nativeTextTarget == null && event.action() == InputAction.REPEAT) {
                dispatcher.dispatchFocusedTarget(captured, normalized(event, true));
            }
            return;
        }
        var session = editor;
        boolean nativeOwned = nativeTextTarget != null && nativeTextTarget == textTarget;
        if (nativeOwned) {
            var input = normalized(event, event.action() == InputAction.REPEAT);
            // Plain Tab is still document navigation, except while a platform composition is active.
            boolean navigation = key == InputKeys.TAB && !composition.active()
                    && UiInputDispatcher.traversalKey(input);
            if (!navigation) {
                event.cancel();
                if (event.action() == InputAction.PRESS && keyCaptureCount() < MAX_KEY_CAPTURES) {
                    if (editorKeys == null) editorKeys = new Int2ObjectOpenHashMap<>();
                    editorKeys.put(key, new EditorKeyCapture(session, session != null && !composition.active()));
                    if (session != null) deliverEditorKey(session, input);
                }
                return;
            }
            // A Tab repeat that originated elsewhere must not navigate or escape the native route.
            if (event.action() != InputAction.PRESS) { event.cancel(); return; }
        }
        if (key == InputKeys.TAB) {
            // Never adopt a repeat whose original press belonged to another consumer.
            if (event.action() != InputAction.PRESS) return;
            var navigation = normalized(event, false);
            if (UiInputDispatcher.traversalKey(navigation)
                    && (dispatcher.traverseFocus(
                            InputModifierMask.has(navigation.modifiers(), InputModifierMask.SHIFT)) || nativeOwned)) {
                event.cancel();
                if (allowsControl()) tabCaptured = true;
            }
            return;
        }
        if (key == InputKeys.ESCAPE) {
            if (event.action() == InputAction.PRESS && UiInputDispatcher.unmodifiedKey(normalized(event, false))
                    && dispatcher.cancelInteraction()) {
                event.cancel();
                if (allowsControl()) escapeCaptured = true;
            }
            return;
        }
        if (event.action() == InputAction.REPEAT) return;
        if (keyCaptureCount() >= MAX_KEY_CAPTURES) return;
        var press = normalized(event, false);
        if (collectionBit != 0 && dispatcher.pressCollectionNavigation(press)) {
            event.cancel();
            if (allowsControl()) {
                collectionKeys |= collectionBit;
                collectionRepeatBit = collectionBit;
                collectionRepeatEpoch = dispatcher.collectionPressEpoch();
            }
            return;
        }
        var target = dispatcher.pressFocusedKey(press);
        if (target != null) {
            event.cancel();
            if (!allowsControl()) return;
            if (keys == null) keys = new Int2ObjectOpenHashMap<>();
            keys.put(key, target);
        }
    }

    private int keyCaptureCount() {
        return (keys == null ? 0 : keys.size()) + (editorKeys == null ? 0 : editorKeys.size())
                + Integer.bitCount(collectionKeys);
    }

    private void deliverEditorKey(UiTextEditorSession session, UiKeyboardEvent event) {
        var target = textTarget;
        if (openingEditor || target == null || nativeTextTarget != target || editor != session || !ownsTextTarget(target.origin())
                || textTarget != target || editor != session) return;
        cancelNativePointerSelection();
        if (deliverVisualEditorKey(target, session, event)) return;
        if (textTarget != target || editor != session || nativeTextTarget != target) return;
        try {
            var result = session.handleKey(event, composition.active(), ClipboardUtil::tryCopy, ClipboardUtil::get);
            if (result != null && textTarget == target && editor == session) editorResult = result;
        } finally { retireEditorView(target, session); }
    }

    /** Plain arrows and Home/End use the current shaped line; word shortcuts remain logical.
     * Missing or zero-width geometry falls back to the shared buffer navigation. Once a
     * geometry mutation is attempted, a stale lease never retries through another route. */
    private boolean deliverVisualEditorKey(UiInputDispatcher.FocusedTarget target,
            UiTextEditorSession session, UiKeyboardEvent event) {
        int key = event.physicalKey(), modifiers = event.modifiers();
        boolean boundary = key == InputKeys.HOME || key == InputKeys.END;
        if (!boundary && key != InputKeys.LEFT && key != InputKeys.RIGHT) return false;
        if (composition.active() || InputModifierMask.has(modifiers, InputModifierMask.SHORTCUT
                | InputModifierMask.CONTROL | InputModifierMask.ALT | InputModifierMask.SUPER)) return false;
        var viewport = editorViewport;
        if (viewport == null) return false;
        var presentation = textEditorPresentation(target.origin());
        if (presentation == null || !presentation.editing() || composition.active()
                || editorViewport != viewport || editor != session || textTarget != target
                || nativeTextTarget != target) return true;
        var geometry = viewport.pointerLayout(presentation);
        if (geometry == null) return false;
        int direction = key == InputKeys.LEFT || key == InputKeys.HOME ? -1 : 1;
        boolean extend = InputModifierMask.has(modifiers, InputModifierMask.SHIFT);
        var hit = viewport.visualHit(geometry, presentation, direction, boundary, extend);
        if (hit == null) return false;
        UiTextEditorSession.Snapshot moved;
        try {
            moved = session.moveFromGeometry(presentation.draft(), hit.offset(), extend,
                    () -> editorViewport == viewport && editor == session && textTarget == target
                            && nativeTextTarget == target && !composition.active()
                            && viewport.current(geometry, presentation));
        } finally { retireEditorView(target, session); }
        if (moved != null && editorViewport == viewport && editor == session && textTarget == target
                && nativeTextTarget == target && !composition.active()) {
            if (moved != presentation.draft() || viewport.leadingAffinity(presentation) != hit.leadingAffinity()) {
                viewport.moved(moved, hit.leadingAffinity());
            }
        }
        return true;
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
        if (claimingTextArea || openingEditor) return false;
        claimingTextArea = true;
        try {
            synchronize();
            if (!allowsControl() || x1 < x0 || y1 < y0) return false;
            var target = textTarget;
            if (target == null) target = dispatcher.captureFocusedTarget(true);
            if (target == null) return false;
            textTarget = target;
            CombatantTextInputBridge.focus(this, x0, y0, x1, y1);
            if (!ownsTextTarget(target.origin()) || textTarget != target) {
                if (textTarget == target) releaseText();
                return false;
            }
            // Exactly one automatic attempt per text lease, never per frame. A rejected or
            // terminal native session keeps its route marker until focus loss or explicit reopen.
            if (nativeTextTarget != target) {
                var spec = target.route().nativeTextEditor();
                if (!ownsTextTarget(target.origin()) || textTarget != target) return false;
                if (spec != null) openNativeSetting(target, spec);
            }
            return textTarget == target && ownsTextTarget(target.origin()) && textTarget == target;
        } finally { claimingTextArea = false; }
    }

    private UiInputDispatcher.FocusedTarget requireTextLease(UiNode origin) {
        if (openingEditor) throw new IllegalStateException("Native text editor admission in progress");
        synchronize();
        var target = textTarget;
        if (target == null || target.origin() != origin || !ownsTextTarget(origin) || textTarget != target) {
            throw new IllegalStateException("No current UI text lease");
        }
        return target;
    }

    private boolean takeNativeText(UiInputDispatcher.FocusedTarget target) {
        if (textTarget != target || !ownsTextTarget(target.origin()) || textTarget != target) return false;
        if (nativeTextTarget != target) {
            // Fence the old route before cancel() can invoke a binding observer or pump a receipt.
            nativeTextTarget = target;
            composition = UiTextComposition.EMPTY;
            target.route().cancel();
        }
        return nativeTextTarget == target && textTarget == target && ownsTextTarget(target.origin())
                && nativeTextTarget == target && textTarget == target;
    }

    private void installEditor(UiTextEditorSession session, UiSettingBinding.Result rejection) {
        if (editorStateTracker != null) editorStateTracker.reset();
        // First admission may complete during the initiating press; replacement never inherits it.
        if (nativePointer != null && (nativePointer.session != null || editor != null)) cancelNativePointerSelection();
        editorViewport = null;
        editor = session;
        editorResult = rejection;
        terminalPresentation = null;
        composition = UiTextComposition.EMPTY;
    }

    /** Opens a non-sensitive, unbound native draft. Native ownership cancels the previous
     * route before installation. It is not a second model or a script callback. */
    public UiTextEditorSession openTextEditor(UiNode origin, String acceptedText, long sourceRevision,
            int maxUtf16Units, int maxHistoryEntries, int maxHistoryUtf16Units) {
        requireThread();
        var target = requireTextLease(origin);
        openingEditor = true;
        try {
            var previous = editor;
            if (previous != null && !previous.retired()) throw new IllegalStateException("UI text editor already open");
            var session = new UiTextEditorSession(acceptedText, sourceRevision, maxUtf16Units,
                    maxHistoryEntries, maxHistoryUtf16Units,
                    () -> nativeTextTarget == target && textTarget == target && ownsTextTarget(origin)
                            && nativeTextTarget == target && textTarget == target);
            boolean installed = false;
            try {
                if (!takeNativeText(target) || editor != previous || !session.isOpen()
                        || editor != previous || textTarget != target || nativeTextTarget != target) {
                    throw new IllegalStateException("UI text lease changed");
                }
                installEditor(session, null);
                installed = true;
                return session;
            } finally { if (!installed) session.close(); }
        } finally { openingEditor = false; }
    }

    /** Explicit open/reopen of a mounted scalar binding. A failed admission does not resume JS. */
    public UiTextEditorSession openSettingTextEditor(UiNode origin, UiActionRegistry registry,
            UiSettingBinding<?> binding, int maxUtf16Units,
            int maxHistoryEntries, int maxHistoryUtf16Units) {
        requireThread();
        var target = requireTextLease(origin);
        var spec = new UiNativeTextEditorSpec(registry, binding, maxUtf16Units,
                maxHistoryEntries, maxHistoryUtf16Units);
        var session = openNativeSetting(target, spec);
        if (session == null) throw new IllegalStateException("No current writable text binding");
        return session;
    }

    private UiTextEditorSession openNativeSetting(UiInputDispatcher.FocusedTarget target, UiNativeTextEditorSpec spec) {
        if (openingEditor) return null;
        openingEditor = true;
        try {
            var previous = editor;
            if (previous != null && !previous.retired()) throw new IllegalStateException("UI text editor already open");
            if (!takeNativeText(target) || editor != previous) return null;
            var origin = target.origin();
            var opened = UiTextEditorSession.tryOpenSetting(spec, target.capture(), origin, target.action(),
                    () -> nativeTextTarget == target && textTarget == target && ownsTextTarget(origin)
                            && nativeTextTarget == target && textTarget == target);
            var session = opened.session();
            boolean installed = false;
            try {
                if (editor != previous || textTarget != target || nativeTextTarget != target
                        || !ownsTextTarget(origin) || editor != previous || textTarget != target
                        || nativeTextTarget != target) return null;
                if (session != null && (!session.isOpen() || editor != previous || textTarget != target
                        || nativeTextTarget != target)) return null;
                installEditor(session, opened.rejection());
                installed = true;
                return session;
            } finally { if (!installed && session != null) session.close(); }
        } finally { openingEditor = false; }
    }

    /** Returns the native draft only to the exact focused text origin. */
    public UiTextEditorSession textEditor(UiNode origin) {
        requireThread();
        var target = textTarget;
        var session = editor;
        if (openingEditor || target == null || nativeTextTarget != target || target.origin() != origin || session == null) return null;
        boolean admitted;
        try { admitted = session.allowsDraftAccess(); }
        finally { retireEditorView(target, session); }
        return admitted && editor == session && textTarget == target ? session : null;
    }

    /** Last native transaction/retirement status, scoped to the current text lease. */
    public UiSettingBinding.Result textEditorResult(UiNode origin) {
        requireThread();
        var target = textTarget;
        if (target == null || target.origin() != origin || !ownsTextTarget(origin) || textTarget != target) return null;
        retireEditorView(target, editor);
        return editorResult;
    }

    /** Owner-only presentation of the exact native editor lease. Null denotes an absent
     * editor or transiently inadmissible read; terminal sessions expose status only. */
    public UiTextEditorPresentation textEditorPresentation(UiNode origin) {
        requireThread();
        if (readingPresentation) return null;
        readingPresentation = true;
        try {
            synchronize();
            var target = textTarget;
            var session = editor;
            if (openingEditor || target == null || nativeTextTarget != target || target.origin() != origin
                    || !ownsTextTarget(origin) || textTarget != target || nativeTextTarget != target
                    || editor != session) return null;
            if (session == null) return terminalView();
            var observedComposition = composition;
            var observedResult = editorResult;
            UiTextEditorPresentation presentation;
            try { presentation = session.presentation(observedComposition, observedResult); }
            finally { retireEditorView(target, session); }
            if (textTarget != target || editor != session) return null;
            if (session.retired()) return terminalView();
            return composition == observedComposition && editorResult == observedResult ? presentation : null;
        } finally { readingPresentation = false; }
    }

    /** Terminal ownership remains exclusive, but no host-owned draft/geometry reference survives.
     * Direct session commits and closes publish the same result as keyboard-driven completion. */
    private void retireEditorView(UiInputDispatcher.FocusedTarget target, UiTextEditorSession session) {
        if (target == null || session == null || textTarget != target || editor != session || !session.retired()) return;
        editorResult = session.terminalResult();
        clearEditorView();
    }

    private void clearEditorView() {
        cancelNativePointerSelection();
        composition = UiTextComposition.EMPTY;
        if (editorStateTracker != null) editorStateTracker.forgetDraft();
        editorViewport = null;
    }

    private UiTextEditorPresentation terminalView() {
        clearEditorView();
        var previous = terminalPresentation;
        if (previous != null && previous.result() == editorResult) return previous;
        return terminalPresentation = new UiTextEditorPresentation(null, UiTextComposition.EMPTY, editorResult);
    }

    /** Text-free tracked metadata, sampled under the same lease and permission fence as
     * native presentation. Allocates a tracker only for consumers that request it. */
    public UiTextEditorState textEditorState(UiNode origin) {
        var presentation = textEditorPresentation(origin);
        if (presentation == null) return null;
        if (editorStateTracker == null) editorStateTracker = new UiTextEditorState.Tracker();
        return editorStateTracker.sample(presentation,
                editorViewport != null && editorViewport.leadingAffinity(presentation));
    }

    /** The presenter shapes this exact run using the active native text backend. */
    public UiTextEditorGeometry.TextRun textEditorTextRun(UiNode origin) {
        var presentation = textEditorPresentation(origin);
        if (presentation == null || !presentation.editing()) return null;
        if (editorViewport == null) editorViewport = new UiTextEditorGeometry.Viewport();
        return editorViewport.textRun(presentation);
    }

    /** Publishes native geometry for the exact run; stale layout work is rejected. All distances
     * use logical viewport pixels, not framebuffer or platform IME rectangle coordinates. */
    public UiTextEditorGeometry layoutTextEditor(UiNode origin, UiTextEditorGeometry.TextRun run,
            RuntimeTextLayout.CaretLayout carets, float viewportWidth, float caretWidth) {
        return origin == null ? null : layoutTextEditor(origin, run, carets, origin.bounds().x(), viewportWidth, caretWidth);
    }

    /** Explicit logical content origin, including padding. Pointer input is in the same space. */
    public UiTextEditorGeometry layoutTextEditor(UiNode origin, UiTextEditorGeometry.TextRun run,
            RuntimeTextLayout.CaretLayout carets, float viewportX, float viewportWidth, float caretWidth) {
        if (!Float.isFinite(viewportX)) return null;
        var presentation = textEditorPresentation(origin);
        var viewport = editorViewport;
        if (presentation == null || !presentation.editing() || viewport == null) return null;
        var geometry = viewport.layout(presentation, run, carets, viewportWidth, caretWidth);
        if (geometry != null) editorViewportX = viewportX;
        return geometry;
    }

    /** Native presenter pointer ingress. The caller converts the hit to viewport-local X.
     * A stale geometry or active composition cannot mutate the draft or another editor. */
    public boolean moveTextEditorCaret(UiNode origin, UiTextEditorGeometry geometry, float viewportX, boolean extend) {
        var presentation = textEditorPresentation(origin);
        var viewport = editorViewport;
        var target = textTarget;
        var session = editor;
        if (presentation == null || !presentation.editing() || presentation.composition().active()
                || viewport == null || target == null || session == null || !viewport.current(geometry, presentation)) return false;
        var hit = geometry.hit(viewportX);
        if (hit == null) return false;
        UiTextEditorSession.Snapshot moved;
        try {
            moved = session.moveFromGeometry(presentation.draft(), hit.offset(), extend,
                    () -> editorViewport == viewport && editor == session && textTarget == target
                            && nativeTextTarget == target && !composition.active()
                            && viewport.current(geometry, presentation));
        } finally { retireEditorView(target, session); }
        if (moved == null || editorViewport != viewport || editor != session || textTarget != target) return false;
        viewport.moved(moved, hit.leadingAffinity());
        return true;
    }

    /** The snapshot belongs to the current text lease, not to the document or script store. */
    public UiTextComposition textComposition(UiNode origin) {
        requireThread();
        var target = textTarget;
        if (target == null || target.origin() != origin || !ownsTextTarget(origin) || textTarget != target) {
            return UiTextComposition.EMPTY;
        }
        var session = editor;
        if (nativeTextTarget == target) {
            boolean admitted;
            try { admitted = !openingEditor && session != null && session.allowsDraftAccess(); }
            finally { retireEditorView(target, session); }
            if (!admitted || textTarget != target || editor != session) return UiTextComposition.EMPTY;
        }
        return composition;
    }

    @Override public void updateComposition(TextCompositionEvent event) {
        if (Thread.currentThread() != thread || closed) return;
        synchronize();
        var target = textTarget;
        if (target == null || !ownsTextTarget(target.origin()) || textTarget != target) return;
        var session = editor;
        boolean live;
        try { live = nativeTextTarget != target || !openingEditor && session != null && session.allowsDraftAccess(); }
        finally { retireEditorView(target, session); }
        if (!live || textTarget != target || editor != session) return;
        var next = UiTextComposition.from(event);
        if (!composition.sameContent(next)) composition = next;
        if (composition.active()) cancelNativePointerSelection();
    }

    @Override public boolean insertText(String text) {
        if (Thread.currentThread() != thread || closed) return false;
        synchronize();
        var target = textTarget;
        if (target == null || !ownsTextTarget(target.origin()) || textTarget != target) return false;
        composition = UiTextComposition.EMPTY;
        cancelNativePointerSelection();
        var session = editor;
        if (nativeTextTarget == target) {
            // Consume even during admission, after a failed open, or after a terminal session.
            if (!openingEditor && session != null) {
                try { session.acceptCommittedText(text); }
                finally { retireEditorView(target, session); }
            }
            return true;
        }
        if (text == null || text.isEmpty() || text.length() > UiControlEvent.Text.MAX_UTF16_UNITS) return false;
        return dispatcher.dispatchFocusedTarget(target, new UiControlEvent.Text(text));
    }

    void focusChanged() {
        pruneNativePointer();
        var target = textTarget;
        if (target != null && (!dispatcher.currentFocusedTarget(target) || !target.route().textEnabled())
                && textTarget == target) releaseText();
        retireEditorView(textTarget, editor);
    }

    void documentReleased() {
        discardNativePointer();
        clearKeys();
        releaseText();
    }

    private void clearKeys() {
        tabCaptured = escapeCaptured = false;
        collectionKeys = collectionRepeatBit = 0;
        collectionRepeatEpoch = 0;
        if (keys != null) keys.clear();
        if (editorKeys != null) editorKeys.clear();
    }

    private void releaseText() {
        cancelNativePointerSelection();
        composition = UiTextComposition.EMPTY;
        textTarget = null;
        nativeTextTarget = null;
        var session = editor;
        editor = null;
        editorResult = null;
        terminalPresentation = null;
        editorViewport = null;
        if (editorStateTracker != null) editorStateTracker.reset();
        if (session != null) session.close();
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
            editorKeys = null;
            editorStateTracker = null;
            ErrorHandler.unregister(this);
        }
    }
}
