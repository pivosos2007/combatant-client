/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRef;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiControlEvent;
import combatant.client.render.engine.renderer.ui.runtime.input.UiControlLifecycle;
import combatant.client.render.engine.renderer.ui.runtime.input.UiNativeTextEditorSpec;
import combatant.client.render.engine.renderer.ui.runtime.input.UiKeyboardEvent;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.logging.DebugLog;
import net.minecraft.util.Util;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime.SettingEditReceipt;
import combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime.SettingEditStatus;
import combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime.SettingEditTicket;

/**
 * Native owner-side ingress for a mounted scalar control. One captured registration handles
 * both input and its eventual worker command. Ordered input waits in a bounded owner-local FIFO;
 * at most one callback is admitted to the existing V8 lane at a time. Mount once per identity.
 */
public final class UiScriptSettingInput implements UiControlLifecycle {
    /** Native host policy for routing the primary authored action. CLICK preserves existing buttons. */
    public enum InputMode {
        CLICK(false, false, false), CLICK_AND_KEYBOARD(false, true, false),
        DRAG(true, false, false), DRAG_AND_KEYBOARD(true, true, false), TEXT(false, true, true),
        NATIVE_TEXT(false, true, true);

        private final boolean drag, keyboard, text;
        InputMode(boolean drag, boolean keyboard, boolean text) {
            this.drag = drag; this.keyboard = keyboard; this.text = text;
        }
    }

    private final InputMode mode;
    private final String controlKey;
    private final long componentId;
    private static final int MAX_QUEUED_EVENTS = 32;
    private final Thread ownerThread = Thread.currentThread();
    private CachedUiScriptRuntime cached;
    private String key;
    private UiScriptModuleHandle handle;
    private UiRuntime runtime;
    private UiSettingBinding<?> binding;
    private UiNativeTextEditorSpec nativeEditor;
    private OwnerScope owner;
    private UiScriptSettingState stateProjection;
    private SettingEditTicket ticket;
    private Queued activeEvent;
    private ArrayDeque<Queued> queued;
    private Queued dragBegin;
    private Queued dragPreview;
    private boolean dragEndQueued;
    private boolean cancelled;
    private long cancellationEpoch;
    private long ownedEditId, ownedSequence, deliveringOwnedId;
    private Queued ownedEvent;
    private UiScriptModule ticketModule;
    private SettingEditReceipt lastReceipt;
    private UiScriptModule receiptModule;
    private SettingEditStatus lastAdmission;
    private boolean handling;
    private boolean polling;
    private long frame;
    private long lastAcceptedMs;

    private UiScriptSettingInput(CachedUiScriptRuntime cached, String key, UiScriptModuleHandle handle,
            UiRuntime runtime, UiSettingBinding<?> binding, UiComponentIdentity component, OwnerScope owner, InputMode mode) {
        this.mode = Objects.requireNonNull(mode);
        this.controlKey = component.localKey();
        this.componentId = component.instanceId();
        this.cached = Objects.requireNonNull(cached);
        this.key = key;
        this.handle = Objects.requireNonNull(handle);
        this.runtime = Objects.requireNonNull(runtime);
        this.binding = Objects.requireNonNull(binding);
        this.owner = Objects.requireNonNull(owner);
        if (mode == InputMode.NATIVE_TEXT) {
            nativeEditor = UiNativeTextEditorSpec.forScalar(runtime.actions(), binding,
                    UiControlEvent.Text.MAX_UTF16_UNITS, 64, 262_144);
        }
    }

    /**
     * Host registration for an existing committed component. Authored references select this local
     * name through the existing lexical registry. The default receives ordinary pointer clicks.
     * Use the explicit mode for captured primary-button drag and/or focused keyboard input.
     */
    public static UiScriptSettingInput mount(CachedUiScriptRuntime cached, String key,
            UiScriptModuleHandle handle, UiRuntime runtime, UiComponentIdentity component,
            String name, UiSettingBinding<?> binding, Consumer<UiSettingEditCommand.Reply> replies) {
        return mount(cached, key, handle, runtime, component, name, binding, InputMode.CLICK, replies);
    }

    public static UiScriptSettingInput mount(CachedUiScriptRuntime cached, String key,
            UiScriptModuleHandle handle, UiRuntime runtime, UiComponentIdentity component,
            String name, UiSettingBinding<?> binding, InputMode mode, Consumer<UiSettingEditCommand.Reply> replies) {
        return mount(cached, key, handle, runtime, component, name, binding, mode, replies, false);
    }

    static UiScriptSettingInput mount(CachedUiScriptRuntime cached, String key,
            UiScriptModuleHandle handle, UiRuntime runtime, UiComponentIdentity component,
            String name, UiSettingBinding<?> binding, InputMode mode, Consumer<UiSettingEditCommand.Reply> replies,
            boolean multipleActions) {
        Objects.requireNonNull(component);
        if (multipleActions && mode != InputMode.CLICK) throw new IllegalArgumentException("Composite activation requires CLICK mode");
        var owner = component.owner();
        Objects.requireNonNull(replies);
        var route = new UiScriptSettingInput(cached, key, handle, runtime, binding, component, owner, mode);
        binding.registerMountedCommands(runtime.actions(), component, name, reply -> {
            route.publishReply(reply);
            if (owner.isActive()) replies.accept(reply);
        }, UiControlEvent.class, route::onControl, route::allowsCommand,
                ref -> multipleActions ? validArgument(ref.argument()) : ref.argument().isEmpty());
        owner.own(route::retire);
        runtime.actions().scoped(owner).attachMountedControl(component, name, route);
        return route;
    }

    /**
     * Lazily exposes this mounted binding through the existing tracked-source pipeline. Mount the
     * source once and reuse the returned view; pass it to a consumer's bakeTrackedSource call.
     * The producer and consumer can have different owners. The view becomes unavailable on retire.
     * Previously executed commands are not replayed into a newly requested projection.
     */
    public UiScriptSources.ReadView stateView() {
        checkThread();
        if (owner == null || !owner.isActive()) return null;
        if (stateProjection == null) stateProjection = new UiScriptSettingState(owner, binding);
        return stateProjection.view();
    }

    @Override public boolean dragEnabled() { return mode.drag; }
    @Override public boolean keyboardEnabled() { return mode.keyboard; }
    @Override public boolean activationEnabled() { return mode == InputMode.CLICK; }
    @Override public boolean textEnabled() { return mode.text; }
    @Override public UiNativeTextEditorSpec nativeTextEditor() { checkThread(); return nativeEditor; }
    @Override public boolean canBeginDrag() {
        checkThread();
        return mode.drag && cached != null && !cancelled && !handling && !polling
                && ticket == null && dragBegin == null && queuedCount() == 0;
    }
    @Override public void cancel() { cancelGesture(); }

    /** The dispatcher retains only active sessions; retired or fully drained routes need no pump. */
    @Override public boolean pump() {
        checkThread();
        if (cached == null) return false;
        poll();
        return cached != null && (ticket != null || queuedCount() != 0 || dragBegin != null || ownedEditId != 0L);
    }

    private void publishReply(UiSettingEditCommand.Reply reply) {
        if (reply.sequence() == reply.acceptedThrough()
                && reply.result() != UiSettingBinding.Result.OUT_OF_ORDER
                && reply.result() != UiSettingBinding.Result.BUSY) {
            ownedSequence = reply.acceptedThrough();
            switch (reply.result()) {
                case BEGUN -> { ownedEditId = reply.editId(); ownedEvent = activeEvent; }
                case COMMITTED, CANCELLED, NO_PREVIEW -> { ownedEditId = 0L; ownedEvent = null; }
                case PREVIEWED -> {
                    if (activeEvent != null && activeEvent.event instanceof UiControlEvent.Drag) dragPreview = activeEvent;
                    if (deliveringOwnedId != 0L) ownedEditId = deliveringOwnedId;
                }
                default -> {
                    // Preserve the exact old draft identity if cancellation ran from a model
                    // observer during execution and could not yet abandon it.
                    if (deliveringOwnedId != 0L) ownedEditId = deliveringOwnedId;
                }
            }
        }
        deliveringOwnedId = 0L;
        // A synchronous model observer may cancel while a command is executing. Its accepted
        // write is not rolled back; any still-open draft is abandoned after execute returns.
        if (cancelled) abandonOwnedEdit();
        if (stateProjection == null) return;
        try {
            stateProjection.publishReply(reply);
        } catch (RuntimeException failure) {
            FailureBoundary.requireRecoverable(failure);
            // The command has already executed; a projection failure must not turn its native
            // receipt into an uncertain write or cause a second setter invocation.
            DebugLog.error("[UI Scripts] Setting state publication failed", failure);
        }
    }

    private record Queued(UiNode origin, UiActionRegistry.CapturedAction capture, String action,
                          UiScriptModule module, long sourceGeneration, long inputEpoch, long focusEpoch, UiBounds viewport, UiBounds target,
                          UiControlEvent event, long timeMs) { }

    /** Argument is an opaque presentation intent, not a model key or write capability. */
    static boolean validArgument(String argument) {
        if (argument.isEmpty() || argument.length() > 512 || argument.charAt(argument.length() - 1) <= 0x20) return false;
        for (int i = 0; i < argument.length(); i++) if (Character.isISOControl(argument.charAt(i))) return false;
        return true;
    }

    private static String actionReference(UiActionRef ref) {
        return ref.argument().isEmpty() ? ref.key() : ref.key() + ":" + ref.argument();
    }

    private boolean onControl(UiActionContext context, UiControlEvent event) {
        checkThread();
        if (cached == null) return false;
        if (event instanceof UiControlEvent.Focus focus) {
            if (!focus.focused()) { cancelGesture(); return true; }
            return runtime.input().state().focusedNode() == context.node();
        }
        // Native text owns semantic input; pointer geometry is supplied by the native presenter.
        if (mode == InputMode.NATIVE_TEXT || !runtime.input().controlScriptInputActive(context.node())) return true;
        if (handling || polling || cancelled) return false;
        if (event instanceof UiPointerEvent pointer && pointer.button() != 0
                || event instanceof UiKeyboardEvent && !mode.keyboard
                || event instanceof UiControlEvent.Activate && !activationEnabled()
                || event instanceof UiControlEvent.Text && !mode.text) return false;
        handling = true;
        try {
            var document = runtime;
            var dispatcher = document.input();
            long inputEpoch = dispatcher.controlOwnershipEpoch(), focusEpoch = dispatcher.controlFocusEpoch();
            if (!dispatcher.controlInputActive() || !dispatcher.controlScriptInputActive(context.node())
                    || cached == null || runtime != document || inputEpoch != dispatcher.controlOwnershipEpoch()) return false;
            var origin = context.node();
            String action = actionReference(context.ref());
            if (origin == null || !action.equals(origin.events().get("click"))) return false;
            var actions = runtime.actions();
            var capture = actions.capture(action, origin);
            if (capture == null) return false;
            // Do not admit a gesture whose registration changed during owner receipt delivery.
            long epoch = cancellationEpoch;
            poll();
            if (cached == null || cancelled || epoch != cancellationEpoch || !actions.isCurrent(capture, origin)
                    || !dispatcher.controlInputActive() || !dispatcher.controlScriptInputActive(origin)
                    || cached == null || runtime != document || inputEpoch != dispatcher.controlOwnershipEpoch()
                    || focusedInput(event) && focusEpoch != dispatcher.controlFocusEpoch()) return false;
            var root = runtime.root();
            if (root == null || !origin.isInputEligible(root)) return false;
            if (focusedInput(event) && runtime.input().state().focusedNode() != origin) return false;
            if (event instanceof UiControlEvent.Text && !dispatcher.controlTextInputActive(origin)) return false;
            if (cached == null || runtime != document || !dispatcher.controlScriptInputActive(origin)
                    || inputEpoch != dispatcher.controlOwnershipEpoch()
                    || focusedInput(event) && focusEpoch != dispatcher.controlFocusEpoch()) return false;
            var module = handle.module();
            var next = new Queued(origin, capture, action, module, module == null ? -1L : module.sources().generation(),
                    inputEpoch, focusEpoch, root.bounds(), origin.bounds(), event, Util.getMillis());
            if (event instanceof UiControlEvent.Drag drag) {
                if (drag.phase() == UiControlEvent.Phase.BEGIN) {
                    if (dragBegin != null || ticket != null || queuedCount() != 0) {
                        lastAdmission = SettingEditStatus.BUSY;
                        return true;
                    }
                    abandonOwnedEdit();
                    dragBegin = next;
                    dragPreview = null;
                    dragEndQueued = false;
                } else {
                    if (dragBegin == null || dragEndQueued || dragBegin.origin != origin
                            || dragBegin.module != next.module || dragBegin.sourceGeneration != next.sourceGeneration
                            || !dragBegin.action.equals(action)
                            || ((UiControlEvent.Drag) dragBegin.event).button() != drag.button()
                            || !actions.isCurrent(dragBegin.capture, origin)) return false;
                    if (drag.phase() == UiControlEvent.Phase.END) dragEndQueued = true;
                }
            } else if (dragBegin != null) {
                lastAdmission = SettingEditStatus.BUSY;
                return true;
            }
            if (ticket == null && queuedCount() == 0) admit(next);
            else {
                if (queuedCount() == MAX_QUEUED_EVENTS) {
                    // Never drop a terminal event and later commit an older preview. Fail the
                    // gesture closed, including any outstanding callback.
                    lastAdmission = SettingEditStatus.BACKPRESSURE;
                    cancelGesture();
                } else {
                    if (queued == null) queued = new ArrayDeque<>();
                    queued.addLast(next);
                }
            }
            return true;
        } finally { handling = false; }
    }

    private static boolean focusedInput(UiControlEvent event) {
        return event instanceof UiKeyboardEvent || event instanceof UiControlEvent.Text
                || event instanceof UiControlEvent.Activate;
    }

    private boolean current(Queued input) {
        var document = runtime;
        var scope = owner;
        if (cached == null || document == null || scope == null || !scope.isActive()) return false;
        var dispatcher = document.input();
        if (mode == InputMode.NATIVE_TEXT || !dispatcher.controlInputActive()
                || !dispatcher.controlScriptInputActive(input.origin)
                || input.event instanceof UiControlEvent.Text && !dispatcher.controlTextInputActive(input.origin)) return false;
        return cached != null && runtime == document && owner == scope
                && dispatcher.controlOwnershipEpoch() == input.inputEpoch
                && handle.module() == input.module
                && (input.module == null || input.module.sources().generation() == input.sourceGeneration)
                && document.actions().isCurrent(input.capture, input.origin)
                && input.action.equals(input.origin.events().get("click"))
                && (!focusedInput(input.event) || dispatcher.controlFocusEpoch() == input.focusEpoch
                        && dispatcher.state().focusedNode() == input.origin)
                && dispatcher.controlScriptInputActive(input.origin);
    }

    private void admit(Queued next) {
        if (!current(next)) {
            lastAdmission = SettingEditStatus.STALE;
            cancelGesture();
            return;
        }
        double delta = lastAcceptedMs == 0L ? 0.0 : Math.max(0L, next.timeMs - lastAcceptedMs) / 1000.0;
        var projected = projectEvent(controlKey, componentId, frame, next.timeMs / 1000.0, delta, next.viewport, next.target,
                next.action, next.event, receiptModule == next.module ? lastReceipt : null);
        if (projected == null) {
            lastAdmission = SettingEditStatus.UNAVAILABLE;
            cancelGesture();
            return;
        }
        long epoch = cancellationEpoch;
        var submission = cached.submitSettingEdit(key, handle, next.origin, next.action, binding, projected);
        if (cached == null) return;
        lastAdmission = submission.status();
        ticket = submission.ticket();
        if (ticket != null) {
            ticketModule = next.module;
            activeEvent = next;
            frame++;
            lastAcceptedMs = next.timeMs;
            // Availability callbacks can synchronously cancel during native admission.
            if (epoch != cancellationEpoch) cancelled = true;
        } else cancelGesture(); // admission failed: no replay, no later terminal commit
    }

    /** Executed synchronously immediately before UiSettingBinding.execute, including when the
     * cached document itself pumps a receipt before this route is polled. */
    private boolean allowsCommand(UiSettingEditCommand command) {
        var event = activeEvent;
        var observedTicket = ticket;
        if (cancelled || observedTicket == null || event == null || !current(event)
                || cancelled || ticket != observedTicket || activeEvent != event) return false;
        long editId = switch (command) {
            case UiSettingEditCommand.Begin ignored -> 0L;
            case UiSettingEditCommand.Apply ignored -> 0L;
            case UiSettingEditCommand.Preview preview -> preview.editId();
            case UiSettingEditCommand.Commit commit -> commit.editId();
            case UiSettingEditCommand.Cancel cancel -> cancel.editId();
        };
        if (command instanceof UiSettingEditCommand.Apply) {
            // Atomic activation is not a shortcut around drag's final-preview contract and
            // may not consume an edit belonging to an earlier gesture.
            if (ownedEditId != 0L || activeEvent.event instanceof UiControlEvent.Drag) return false;
        } else if (!(command instanceof UiSettingEditCommand.Begin) && (ownedEditId == 0L || ownedEditId != editId
                || ownedSequence == Long.MAX_VALUE || command.sequence() != ownedSequence + 1L)) return false;
        if (activeEvent.event instanceof UiControlEvent.Drag drag) {
            boolean phaseAllowed = switch (drag.phase()) {
                case BEGIN -> command instanceof UiSettingEditCommand.Begin;
                case UPDATE -> command instanceof UiSettingEditCommand.Preview;
                // The host sends a final UPDATE at the release position before END. Never
                // commit a preview for an older position if that update was omitted or lost.
                case END -> command instanceof UiSettingEditCommand.Cancel
                        || command instanceof UiSettingEditCommand.Commit && dragPreview != null
                        && dragPreview.target.equals(activeEvent.target)
                        && ((UiControlEvent.Drag) dragPreview.event).x() == drag.x()
                        && ((UiControlEvent.Drag) dragPreview.event).y() == drag.y();
            };
            if (!phaseAllowed) return false;
        }
        deliveringOwnedId = ownedEditId;
        return true;
    }

    /** Owner lifecycle hook: call before/when focus, capture, visibility or ownership is lost.
     * It does not depend on a still-input-eligible node and never waits for V8. A write already
     * executed before cancellation is not rolled back. No stale pending command is replayed. */
    public void cancelGesture() {
        checkThread();
        cancellationEpoch++;
        cancelled = ticket != null;
        if (queued != null) queued.clear();
        dragBegin = null;
        dragPreview = null;
        dragEndQueued = false;
        abandonOwnedEdit();
    }

    private void abandonOwnedEdit() {
        if (binding != null && ownedEditId != 0L) binding.abandonCommands(ownedSequence, ownedEditId);
        ownedEditId = ownedSequence = 0L;
        ownedEvent = null;
    }

    public int queuedCount() {
        checkThread();
        return queued == null ? 0 : queued.size();
    }

    /** Owner-only pump. A terminal receipt is returned even if the next FIFO input is admitted
     * in this turn. Call again on later owner turns; no script callback runs on this thread. */
    public SettingEditReceipt poll() {
        checkThread();
        if (cached == null || polling) return lastReceipt;
        polling = true;
        try {
            if (ticket == null) {
                if ((dragBegin != null && !current(dragBegin)) || (ownedEvent != null && !current(ownedEvent))) cancelGesture();
                return lastReceipt;
            }
            if (!cancelled && activeEvent != null && !current(activeEvent)) cancelGesture();
            var receipt = cached.pollSettingEdit(ticket);
            if (cached == null) return lastReceipt;
            if (receipt.status() == SettingEditStatus.PENDING) return receipt;
            var completed = activeEvent;
            ticket = null;
            activeEvent = null;
            deliveringOwnedId = 0L;
            lastReceipt = receipt;
            receiptModule = ticketModule;
            ticketModule = null;
            boolean success = receipt.status() == SettingEditStatus.DELIVERED && receipt.reply() != null
                    && switch (receipt.reply().result()) {
                        case BEGUN, PREVIEWED, COMMITTED, CANCELLED -> true;
                        default -> false;
                    };
            boolean drag = completed != null && completed.event instanceof UiControlEvent.Drag;
            if (cancelled || !success && (drag || receipt.status() != SettingEditStatus.NO_COMMAND)) {
                cancelGesture();
                return receipt;
            }
            if (drag && ((UiControlEvent.Drag) completed.event).phase() == UiControlEvent.Phase.END) {
                dragBegin = null;
                dragPreview = null;
                dragEndQueued = false;
                abandonOwnedEdit();
            }
            if (queuedCount() != 0) admit(queued.removeFirst());
            return receipt;
        } finally { polling = false; }
    }

    /** Admission is separate from semantic completion. Null means no gesture was admitted or rejected yet. */
    public SettingEditStatus lastAdmission() {
        checkThread();
        return lastAdmission;
    }

    void retire() {
        checkThread();
        cancelGesture();
        if (ticket != null) lastReceipt = new SettingEditReceipt(SettingEditStatus.RETIRED, null);
        ticket = null;
        activeEvent = null;
        queued = null;
        ticketModule = null;
        receiptModule = null;
        cached = null;
        key = null;
        handle = null;
        runtime = null;
        binding = null;
        nativeEditor = null;
        owner = null;
        var projection = stateProjection;
        stateProjection = null;
        lastAdmission = SettingEditStatus.RETIRED;
        if (projection != null) projection.close();
    }

    private void checkThread() {
        if (Thread.currentThread() != ownerThread) throw new IllegalStateException("UI input owner thread required");
    }

    /** Package-local pure projection; all values are scalar or immutable records of scalars. */
    static UiScriptRenderContext projectEvent(String controlKey, long componentId, long frame, double time, double delta,
            UiBounds viewport, UiBounds target, String action, UiControlEvent event, SettingEditReceipt previous) {
        if (!validBounds(viewport) || !validBounds(target)) return null;
        var props = new LinkedHashMap<String, Object>();
        Map<String, Object> input;
        if (event instanceof UiPointerEvent pointer) {
            input = pointerFields("pointerClick", action, target, pointer.x(), pointer.y(), pointer.button());
        } else if (event instanceof UiControlEvent.Drag drag) {
            String type = switch (drag.phase()) {
                case BEGIN -> "dragBegin";
                case UPDATE -> "dragUpdate";
                case END -> "dragEnd";
            };
            input = pointerFields(type, action, target, drag.x(), drag.y(), drag.button());
        } else if (event instanceof UiControlEvent.Activate activation) {
            input = Map.of("type", "activate", "action", action, "physicalKey", activation.physicalKey(),
                    "shortcutKey", activation.shortcutKey(), "modifiers", activation.modifiers(),
                    "width", target.width(), "height", target.height());
        } else if (event instanceof UiKeyboardEvent keyboard) {
            input = Map.of("type", "keyDown", "action", action, "physicalKey", keyboard.physicalKey(),
                    "shortcutKey", keyboard.shortcutKey(), "modifiers", keyboard.modifiers(), "repeat", keyboard.repeat(),
                    "width", target.width(), "height", target.height());
        } else if (event instanceof UiControlEvent.Text text) {
            input = Map.of("type", "textInput", "action", action, "text", text.text());
        } else return null; // focus is owner-local; loss is cancellation, not a script write
        if (input == null) return null;
        props.put("controlKey", controlKey);
        props.put("componentId", componentId);
        props.put("event", input);
        if (previous != null && previous.status() != SettingEditStatus.PENDING) {
            var reply = previous.reply();
            var receipt = new LinkedHashMap<String, Object>();
            receipt.put("status", previous.status().name());
            if (reply != null) {
                receipt.put("bindingId", reply.bindingId());
                receipt.put("sequence", reply.sequence());
                receipt.put("acceptedThrough", reply.acceptedThrough());
                receipt.put("result", reply.result().name());
                receipt.put("editId", reply.editId());
            }
            props.put("previousReceipt", Map.copyOf(receipt));
        }
        return new UiScriptRenderContext(frame, time, delta, viewport.width(), viewport.height(), new UiProps(props));
    }

    private static Map<String, Object> pointerFields(String type, String action, UiBounds target,
            float x, float y, int button) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || button < 0) return null;
        float localX = x - target.x(), localY = y - target.y();
        if (!Float.isFinite(localX) || !Float.isFinite(localY)) return null;
        return Map.of("type", type, "action", action, "button", button, "x", x, "y", y,
                "localX", localX, "localY", localY, "width", target.width(), "height", target.height());
    }

    private static boolean validBounds(UiBounds bounds) {
        return Float.isFinite(bounds.x()) && Float.isFinite(bounds.y())
                && Float.isFinite(bounds.width()) && Float.isFinite(bounds.height())
                && bounds.width() >= 0.0f && bounds.height() >= 0.0f;
    }
}
