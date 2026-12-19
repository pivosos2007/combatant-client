/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.config.values.NumberValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.renderer.ui.runtime.input.UiControlEvent;
import combatant.client.render.engine.renderer.ui.runtime.input.UiKeyboardEvent;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.text.TextRenderer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.BEGUN;
import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.PREVIEWED;
import static combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding.Result.COMMITTED;
import static combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime.SettingEditStatus.*;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptSettingInputTest {
    private static final String CLICK = "@mounted.edit";
    private static final UiPointerEvent LEFT = new UiPointerEvent(10, 10, 0);
    private static final UiBounds VIEWPORT = new UiBounds(0, 0, 100, 100);

    @Test void pointerProjectionUsesLogicalCoordinatesAndExactReceiptFields() {
        var previous = new CachedUiScriptRuntime.SettingEditReceipt(DELIVERED,
                new UiSettingEditCommand.Reply(Long.MAX_VALUE, 9007199254740993L,
                        9007199254740993L, BEGUN, 9007199254740993L));
        var context = UiScriptSettingInput.projectEvent("a", 9007199254740993L, 7, 1, 0.02, VIEWPORT,
                new UiBounds(5, 6, 70, 80), "@mounted.1.edit", LEFT, previous);
        assertNotNull(context);
        assertEquals(7, context.frame());
        assertEquals("a", context.props().get("controlKey"));
        assertEquals(9007199254740993L, context.props().get("componentId"));
        assertEquals(100.0f, context.width());
        var event = (Map<?, ?>) context.props().get("event");
        assertEquals("pointerClick", event.get("type"));
        assertEquals("@mounted.1.edit", event.get("action"));
        assertEquals(0, event.get("button"));
        assertEquals(10.0f, event.get("x"));
        assertEquals(5.0f, event.get("localX"));
        assertEquals(4.0f, event.get("localY"));
        assertEquals(70.0f, event.get("width"));
        var receipt = (Map<?, ?>) context.props().get("previousReceipt");
        assertEquals(Long.MAX_VALUE, receipt.get("bindingId"));
        assertEquals(9007199254740993L, receipt.get("sequence"));
        assertEquals("DELIVERED", receipt.get("status"));
        assertEquals("BEGUN", receipt.get("result"));
        assertNull(context.props().get("bindingId")); // 004 injects authoritative correlation later.
        assertNull(UiScriptSettingInput.projectEvent("a", 9007199254740993L, 0, 0, 0, VIEWPORT, VIEWPORT, CLICK,
                new UiPointerEvent(Float.NaN, 0, 0), null));
        assertNull(UiScriptSettingInput.projectEvent("a", 9007199254740993L, 0, 0, 0, VIEWPORT, VIEWPORT, CLICK,
                new UiPointerEvent(0, 0, -1), null));
        assertNull(UiScriptSettingInput.projectEvent("a", 9007199254740993L, 0, 0, 0, VIEWPORT,
                new UiBounds(0, 0, -1, 1), CLICK, LEFT, null));
        var failed = UiScriptSettingInput.projectEvent("a", 9007199254740993L, 8, 2, 1, VIEWPORT, VIEWPORT, CLICK, LEFT,
                new CachedUiScriptRuntime.SettingEditReceipt(STALE, null));
        assertEquals(Map.of("status", "STALE"), failed.props().get("previousReceipt"));
    }

    private static UiNodeSpec control() {
        return new UiNodeSpec("@component:6:Editor:1:a:", UiNodeType.BUTTON, UiProps.EMPTY,
                UiStyle.DEFAULT, "", Map.of("click", CLICK), Map.of(), List.of());
    }

    @Test void oneRegistrationReceivesBothInputAndCommandsAndRejectsRetiredCapture() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control());
            var node = runtime.root();
            node.setBounds(VIEWPORT);
            var component = node.componentIdentities().getFirst();
            var model = new NumberValue<>("size", 2, 0, 10);
            var binding = UiSettingBinding.open(component.owner(), model, Integer.class, () -> true, () -> true);
            var events = new ArrayList<UiPointerEvent>();
            var replies = new ArrayList<UiSettingEditCommand.Reply>();
            binding.registerMountedCommands(runtime.actions(), component, "edit", replies::add,
                    UiPointerEvent.class, (ctx, pointer) -> { events.add(pointer); return true; });
            var capture = runtime.actions().capture(CLICK, node);
            assertNotNull(capture);
            assertTrue(runtime.input().pointerDown(node, LEFT));
            assertTrue(runtime.input().pointerUp(node, LEFT));
            assertEquals(List.of(LEFT), events);
            assertTrue(replies.isEmpty());
            assertFalse(runtime.actions().dispatch(CLICK, new UiActionContext(node, null, "invalid")));
            assertFalse(runtime.actions().dispatch(CLICK + ":injected", new UiActionContext(node, null, LEFT)));
            long id = binding.readCommands().bindingId();
            var command = new UiSettingEditCommand.Begin(id, 1, 0);
            assertEquals(BEGUN, binding.dispatchMountedCommand(runtime.actions(), capture, node, command).result());
            assertEquals(1, events.size());
            assertEquals(1, replies.size());
            assertTrue(runtime.input().pointerDown(node, LEFT));
            binding.registerMountedCommands(runtime.actions(), component, "edit", replies::add);
            assertFalse(runtime.input().pointerUp(node, LEFT));
            assertNull(binding.dispatchMountedCommand(runtime.actions(), capture, node,
                    new UiSettingEditCommand.Commit(id, 2, 1)));
            assertEquals(1L, binding.readCommands().acceptedThrough());
        } finally { runtime.releaseDocument(); }
    }

    @Test void mountedPointerWithoutCachedStateRejectsWithoutMutationAndRetiresWithOwner() {
        var runtime = new UiRuntime();
        var cached = new CachedUiScriptRuntime();
        try {
            runtime.setTree(control());
            var node = runtime.root();
            node.setBounds(VIEWPORT);
            var component = node.componentIdentities().getFirst();
            var model = new NumberValue<>("size", 2, 0, 10);
            var binding = UiSettingBinding.open(component.owner(), model, Integer.class, () -> true, () -> true);
            var handle = new UiScriptModuleHandle(UiScriptModuleId.of("combatant:test/pointer_missing.js"));
            var route = UiScriptSettingInput.mount(cached, "missing", handle, runtime, component,
                    "edit", binding, reply -> fail("Unexpected model operation"));
            assertNull(route.lastAdmission());
            assertTrue(runtime.input().pointerDown(node, LEFT));
            assertTrue(runtime.input().pointerUp(node, LEFT));
            assertEquals(RETIRED, route.lastAdmission());
            assertNull(route.poll());
            assertEquals(0L, model.revision());
            runtime.releaseDocument();
            assertEquals(RETIRED, route.lastAdmission());
            assertNull(binding.read());
        } finally { runtime.releaseDocument(); cached.reset(); }
    }

    @Test void capturedPointerRoundTripThroughCachedLaneAndPreviousSemanticReceipt() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/pointer_edit.js");
        var handle = new UiScriptModuleHandle(id);
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(id, """
                const Editor = ui.component('Editor', {}, (props, scope) =>
                    ui.button({key:scope.key,text:'',onClick:'@mounted.edit'}));
                export function render(ctx) { return Editor({key:'a'}); }
                export function settingEdit(ctx) {
                    const p = ctx.props, e = p.event, r = p.previousReceipt;
                    if (p.controlKey !== 'a' || !(p.componentId > 0) ||
                        e.type !== 'pointerClick' || e.button !== 0 || e.localX !== 10 || e.localY !== 10)
                        throw new Error('invalid pointer projection');
                    if (!r) return ['begin',p.bindingId,p.sequence,p.revision];
                    if (r.status !== 'DELIVERED' || r.bindingId !== p.bindingId || r.acceptedThrough + 1 !== p.sequence)
                        throw new Error('invalid previous receipt');
                    if (r.result === 'BEGUN') return ['preview',p.bindingId,p.sequence,p.editId,'i64',9007199254740993n];
                    if (r.result === 'PREVIEWED') return ['commit',p.bindingId,p.sequence,p.editId];
                    return null;
                }
                """));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(sources));
        var cached = new CachedUiScriptRuntime();
        // Layout-only fixture: no actual GPU/font draw calls are made.
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try {
            UiRuntime runtime = await(() -> {
                var result = cached.bake(handle, handle.module(), "editor", 1, 100, 100,
                        text, 0, 0, 100, 100, Map::of);
                var progress = cached.ownerProgress("editor");
                return result != null && progress != null && progress.applied() != null
                        && progress.applied().equals(progress.acknowledged()) ? result : null;
            });
            var node = runtime.root();
            node.setBounds(VIEWPORT);
            var component = node.componentIdentities().getFirst();
            var model = new NumberValue<>("wide", 9007199254740992L, Long.MIN_VALUE, Long.MAX_VALUE);
            var binding = UiSettingBinding.open(component.owner(), model, Long.class, () -> true, () -> true);
            var replies = new ArrayList<UiSettingEditCommand.Reply>();
            var route = UiScriptSettingInput.mount(cached, "editor", handle, runtime, component,
                    "edit", binding, replies::add);
            for (var expected : List.of(BEGUN, PREVIEWED, COMMITTED)) {
                // The worker publishes the acknowledged token just before clearing its
                // awaiting-owner flag. A definitely rejected initial gesture may be repeated
                // by the test; no admitted or uncertain command is ever replayed.
                await(() -> {
                    assertTrue(runtime.input().pointerDown(node, LEFT));
                    assertTrue(runtime.input().pointerUp(node, LEFT));
                    if (expected == BEGUN && route.lastAdmission() == STALE) return null;
                    assertEquals(PENDING, route.lastAdmission());
                    return Boolean.TRUE;
                });
                var receipt = await(() -> {
                    var result = route.poll();
                    return result != null && result.status() != PENDING ? result : null;
                });
                assertEquals(DELIVERED, receipt.status());
                assertEquals(expected, receipt.reply().result());
                assertSame(receipt, route.poll());
                if (expected != COMMITTED) assertEquals(9007199254740992L, model.get().longValue());
            }
            assertEquals(9007199254740993L, model.get().longValue());
            assertEquals(1L, model.revision());
            assertEquals(3, replies.size());
            assertEquals(3L, binding.readCommands().acceptedThrough());
        } finally { cached.reset(); }
    }

    @Test void guardedCommitRechecksCancellationAfterAvailabilityCallbackBeforeSetter() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control());
            var node = runtime.root();
            var identity = node.componentIdentities().getFirst();
            var model = new NumberValue<>("size", 2, 0, 100);
            var permitted = new AtomicBoolean(true);
            var revokeOnRead = new AtomicBoolean(false);
            var binding = UiSettingBinding.open(identity.owner(), model, Integer.class, () -> {
                if (revokeOnRead.get()) permitted.set(false);
                return true;
            }, () -> true);
            long id = binding.readCommands().bindingId();
            binding.registerMountedCommands(runtime.actions(), identity, "edit", ignored -> {},
                    UiControlEvent.class, (ctx, event) -> true, command -> permitted.get());
            var capture = runtime.actions().capture(CLICK, node);
            assertNotNull(capture);
            assertEquals(BEGUN, binding.dispatchMountedCommand(runtime.actions(), capture, node,
                    new UiSettingEditCommand.Begin(id, 1, 0)).result());
            assertEquals(PREVIEWED, binding.dispatchMountedCommand(runtime.actions(), capture, node,
                    new UiSettingEditCommand.Preview(id, 2, 1, new UiSettingEditCommand.Int32(80))).result());
            revokeOnRead.set(true);
            var reply = binding.dispatchMountedCommand(runtime.actions(), capture, node,
                    new UiSettingEditCommand.Commit(id, 3, 1));
            assertNotNull(reply);
            assertEquals(UiSettingBinding.Result.CANCELLED, reply.result());
            assertEquals(3L, reply.acceptedThrough());
            assertFalse(binding.read().editing());
            assertEquals(2, model.get().intValue());
            assertEquals(0L, model.revision());
        } finally { runtime.releaseDocument(); }
    }

    @Test void typedDragAndKeyboardProjectionKeepLogicalCoordinatesAndKeyIdentity() {
        var drag = new UiControlEvent.Drag(UiControlEvent.Phase.END, 22, 30, 1);
        var projected = UiScriptSettingInput.projectEvent("a", 9007199254740993L, 2, 1, 0, VIEWPORT,
                new UiBounds(10, 20, 40, 50), CLICK, drag, null);
        assertEquals(Map.of("type", "dragEnd", "action", CLICK, "button", 1,
                "x", 22.0f, "y", 30.0f, "localX", 12.0f, "localY", 10.0f,
                "width", 40.0f, "height", 50.0f), projected.props().get("event"));
        var keyboard = UiScriptSettingInput.projectEvent("a", 9007199254740993L, 3, 1, 0, VIEWPORT, VIEWPORT,
                CLICK, new UiKeyboardEvent(65, 30, 2), null);
        var keys = (Map<?, ?>) keyboard.props().get("event");
        assertEquals("keyDown", keys.get("type"));
        assertEquals(65, keys.get("physicalKey"));
        assertEquals(30, keys.get("shortcutKey"));
        assertEquals(false, keys.get("repeat"));
        assertEquals(2, keys.get("modifiers"));
        var repeated = UiScriptSettingInput.projectEvent("a", 1L, 4, 1, 0, VIEWPORT, VIEWPORT,
                CLICK, new UiKeyboardEvent(65, 30, 2, true), null);
        assertEquals(true, ((Map<?, ?>) repeated.props().get("event")).get("repeat"));
        var text = UiScriptSettingInput.projectEvent("a", 1L, 5, 1, 0, VIEWPORT, VIEWPORT,
                CLICK, new UiControlEvent.Text("a\uD83D\uDE00é"), null);
        assertEquals(Map.of("type", "textInput", "action", CLICK, "text", "a\uD83D\uDE00é"), text.props().get("event"));
        assertThrows(IllegalArgumentException.class, () -> new UiControlEvent.Text(""));
        assertThrows(IllegalArgumentException.class, () -> new UiControlEvent.Text("x".repeat(16_385)));
        assertNull(UiScriptSettingInput.projectEvent("a", 9007199254740993L, 0, 0, 0, VIEWPORT, VIEWPORT,
                CLICK, new UiControlEvent.Focus(false), null));
        assertThrows(IllegalArgumentException.class, () -> new UiControlEvent.Drag(
                UiControlEvent.Phase.UPDATE, Float.NaN, 0, 0));
    }

    @Test void atomicActivationReadsCurrentModelNotLastRenderAndRejectsStaleWorkerResult() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/atomic_click.js");
        var handle = new UiScriptModuleHandle(id);
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(id, """
                const Editor = ui.component('Editor', {}, (props, scope) =>
                    ui.button({key:scope.key,text:'',onClick:'@mounted.edit'}));
                export function render(ctx) { return Editor({key:'a'}); }
                export function settingEdit(ctx) {
                    const p = ctx.props;
                    if (p.editing || !p.writable || p.display !== p.committed || p.editId !== 0)
                        throw new Error('inconsistent authoritative view');
                    return ['apply',p.bindingId,p.sequence,p.revision,'i32',p.committed + 1];
                }
                """));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(sources));
        var cached = new CachedUiScriptRuntime(CachedUiScriptRuntime.Reporter.NOOP, true);
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        var release = new CountDownLatch(1);
        try {
            UiRuntime runtime = await(() -> {
                var result = cached.bake(handle, handle.module(), "editor", 1, 100, 100,
                        text, 0, 0, 100, 100, Map::of);
                var progress = cached.ownerProgress("editor");
                return result != null && progress != null && progress.applied() != null
                        && progress.applied().equals(progress.acknowledged()) ? result : null;
            });
            var node = runtime.root();
            node.setBounds(VIEWPORT);
            var model = new NumberValue<>("size", 2, 0, 100);
            var component = node.componentIdentities().getFirst();
            var binding = UiSettingBinding.open(component.owner(), model, Integer.class, () -> true, () -> true);
            var replies = new ArrayList<UiSettingEditCommand.Reply>();
            var route = UiScriptSettingInput.mount(cached, "editor", handle, runtime, component,
                    "edit", binding, replies::add);
            model.set(41); // no visual publication between this external write and activation
            assertTrue(runtime.input().pointerDown(node, LEFT));
            assertTrue(runtime.input().pointerUp(node, LEFT));
            await(() -> { runtime.input().pumpControls(); return replies.size() == 1 ? Boolean.TRUE : null; });
            assertEquals(COMMITTED, replies.getFirst().result());
            assertEquals(42, model.get().intValue());
            assertFalse(binding.read().editing());
            var started = new CountDownLatch(1);
            assertTrue(UiScriptWorkerPool.submit(UiScriptWorkerPool.interactiveLane(), () -> block(started, release)));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            assertTrue(runtime.input().pointerDown(node, LEFT));
            assertTrue(runtime.input().pointerUp(node, LEFT));
            assertEquals(PENDING, route.lastAdmission());
            model.set(80);
            release.countDown();
            var rejected = await(() -> {
                var receipt = route.poll();
                return receipt != null && receipt.status() != PENDING ? receipt : null;
            });
            assertEquals(STALE, rejected.status());
            assertEquals(80, model.get().intValue());
            assertEquals(3L, model.revision());
            assertEquals(1, replies.size());
            assertEquals(1L, binding.readCommands().acceptedThrough());
        } finally { release.countDown(); cached.reset(); }
    }

    @Test void dragQueueKeepsEveryPreviewAndEndInOrderAndCancelsLateBegin() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/drag_edit.js");
        var handle = new UiScriptModuleHandle(id);
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(id, """
                const Editor = ui.component('Editor', {}, (props, scope) =>
                    ui.button({key:scope.key,text:'',onClick:'@mounted.edit'}));
                export function render(ctx) { return Editor({key:'a'}); }
                export function settingEdit(ctx) {
                    const p = ctx.props, e = p.event;
                    if (e.type === 'dragBegin') return ['begin',p.bindingId,p.sequence,p.revision];
                    if (e.type === 'dragUpdate') return ['preview',p.bindingId,p.sequence,p.editId,'i32',e.localX];
                    if (e.type === 'dragEnd') return ['commit',p.bindingId,p.sequence,p.editId];
                    return null;
                }
                """));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(sources));
        var cached = new CachedUiScriptRuntime(CachedUiScriptRuntime.Reporter.NOOP, true);
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        int lane = UiScriptWorkerPool.interactiveLane();
        var release = new CountDownLatch(1);
        var releaseLate = new CountDownLatch(1);
        var releaseOverflow = new CountDownLatch(1);
        var releaseHost = new CountDownLatch(1);
        try {
            UiRuntime runtime = await(() -> {
                var result = cached.bake(handle, handle.module(), "editor", 1, 100, 100,
                        text, 0, 0, 100, 100, Map::of);
                var progress = cached.ownerProgress("editor");
                return result != null && progress != null && progress.applied() != null
                        && progress.applied().equals(progress.acknowledged()) ? result : null;
            });
            var node = runtime.root();
            node.setBounds(VIEWPORT);
            var model = new NumberValue<>("size", 2, 0, 100);
            var component = node.componentIdentities().getFirst();
            var binding = UiSettingBinding.open(component.owner(), model, Integer.class, () -> true, () -> true);
            var replies = new ArrayList<UiSettingEditCommand.Reply>();
            var route = UiScriptSettingInput.mount(cached, "editor", handle, runtime, component,
                    "edit", binding, UiScriptSettingInput.InputMode.DRAG_AND_KEYBOARD, replies::add);
            var capture = runtime.actions().capture(CLICK, node);
            // No direct command may bypass the route's actual in-flight callback.
            long bindingId = binding.readCommands().bindingId();
            assertNull(binding.dispatchMountedCommand(runtime.actions(), capture, node,
                    new UiSettingEditCommand.Begin(bindingId, 1, 0)));
            assertEquals(0L, binding.readCommands().acceptedThrough());
            var started = new CountDownLatch(1);
            assertTrue(UiScriptWorkerPool.submit(lane, () -> block(started, release)));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            assertTrue(runtime.input().pointerDown(node, LEFT));
            assertEquals(PENDING, route.lastAdmission());
            assertFalse(runtime.input().pointerUp(node, new UiPointerEvent(12, 10, 1)));
            runtime.input().updateHover(node, 25, 10);
            runtime.input().updateHover(node, 25, 10); // no duplicate preview from stationary hover
            assertTrue(runtime.input().pointerUp(node, new UiPointerEvent(120, 10, 0)));
            assertEquals(3, route.queuedCount());
            // A new physical press must not cancel the previous release's pending commit.
            assertTrue(runtime.input().pointerDown(node, LEFT));
            assertNull(runtime.input().state().pressedNode());
            assertFalse(runtime.input().pointerUp(node, LEFT));
            assertEquals(3, route.queuedCount());
            assertEquals(2, model.get().intValue());
            release.countDown();
            await(() -> {
                runtime.input().pumpControls();
                return replies.size() == 4 ? Boolean.TRUE : null;
            });
            assertEquals(List.of(BEGUN, PREVIEWED, PREVIEWED, COMMITTED),
                    replies.stream().map(UiSettingEditCommand.Reply::result).toList());
            assertEquals(100, model.get().intValue()); // release outside bounds; native normalization
            assertEquals(1L, model.revision());
            assertEquals(0, route.queuedCount());
            assertEquals(4L, binding.readCommands().acceptedThrough());
            var lateStarted = new CountDownLatch(1);
            assertTrue(UiScriptWorkerPool.submit(lane, () -> block(lateStarted, releaseLate)));
            assertTrue(lateStarted.await(5, TimeUnit.SECONDS));
            assertTrue(runtime.input().pointerDown(node, LEFT));
            assertEquals(PENDING, route.lastAdmission());
            runtime.input().updateHover(node, 70, 10);
            assertTrue(runtime.input().pointerUp(node, new UiPointerEvent(80, 10, 0)));
            runtime.input().focus(null); // cancel even after physical release, before owner delivery
            assertEquals(0, route.queuedCount());
            releaseLate.countDown();
            var late = await(() -> {
                // The cached owner may attempt delivery without a route poll first.
                cached.bake(handle, handle.module(), "editor", 1, 100, 100, text, 0, 0, 100, 100, Map::of);
                var result = route.poll();
                return result != null && result.status() != PENDING ? result : null;
            });
            assertNotEquals(DELIVERED, late.status());
            assertEquals(4L, binding.readCommands().acceptedThrough());
            assertFalse(binding.read().editing());
            assertEquals(100, model.get().intValue());
            assertEquals(1L, model.revision());
            assertEquals(4, replies.size());
            runtime.input().pumpControls(); // retire the cancelled dispatcher session
            assertFalse(runtime.actions().dispatch(CLICK, new UiActionContext(node, null, new UiKeyboardEvent(65, 30, 0))));
            var overflowStarted = new CountDownLatch(1);
            assertTrue(UiScriptWorkerPool.submit(lane, () -> block(overflowStarted, releaseOverflow)));
            assertTrue(overflowStarted.await(5, TimeUnit.SECONDS));
            assertTrue(runtime.input().pointerDown(node, LEFT));
            for (int i = 0; i < 32; i++) runtime.input().updateHover(node, i + 20, 10);
            assertEquals(32, route.queuedCount());
            assertTrue(runtime.input().pointerUp(node, new UiPointerEvent(51, 10, 0)));
            assertEquals(BACKPRESSURE, route.lastAdmission());
            assertEquals(0, route.queuedCount());
            releaseOverflow.countDown();
            var overflow = await(() -> {
                var result = route.poll();
                return result != null && result.status() != PENDING ? result : null;
            });
            assertNotEquals(DELIVERED, overflow.status());
            assertEquals(4L, binding.readCommands().acceptedThrough());
            assertFalse(binding.read().editing());
            assertEquals(1L, model.revision());
            assertEquals(4, replies.size());
            runtime.input().pumpControls();
            var active = new AtomicBoolean(true);
            try (var host = runtime.input().attachCombatantInput(component.owner(), active::get)) {
                var hostStarted = new CountDownLatch(1);
                assertTrue(UiScriptWorkerPool.submit(lane, () -> block(hostStarted, releaseHost)));
                assertTrue(hostStarted.await(5, TimeUnit.SECONDS));
                assertTrue(runtime.input().pointerDown(node, LEFT));
                assertEquals(PENDING, route.lastAdmission());
                active.set(false); // owner no longer active, before render-side cancellation
                releaseHost.countDown();
                var rejected = await(() -> {
                    cached.bake(handle, handle.module(), "editor", 1, 100, 100, text, 0, 0, 100, 100, Map::of);
                    var result = route.poll();
                    return result != null && result.status() != PENDING ? result : null;
                });
                assertNotEquals(DELIVERED, rejected.status());
                assertEquals(4L, binding.readCommands().acceptedThrough());
                assertEquals(4, replies.size());
                assertFalse(binding.read().editing());
            }
        } finally {
            release.countDown();
            releaseLate.countDown();
            releaseOverflow.countDown();
            releaseHost.countDown();
            cached.reset();
        }
    }

    @Test void repeatedReceiptPollAfterPostCommitDeliveryFailureNeverReappliesModel() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/receipt_delivery_failure.js");
        var handle = new UiScriptModuleHandle(id);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(
                new UiScriptModuleLoader.SourceSet(Map.of(id, """
                        const Editor = ui.component('Editor', {}, (props, scope) =>
                            ui.button({key:scope.key,text:'',onClick:'@mounted.edit'}));
                        export function render(ctx) { return Editor({key:'a'}); }
                        export function settingEdit(ctx) {
                            const p = ctx.props;
                            return ['apply',p.bindingId,p.sequence,p.revision,'i32',p.committed + 1];
                        }
                        """))));
        var cached = new CachedUiScriptRuntime(CachedUiScriptRuntime.Reporter.NOOP, true);
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try {
            UiRuntime runtime = await(() -> {
                var result = cached.bake(handle, handle.module(), "receipt-failure", 1, 100, 100,
                        text, 0, 0, 100, 100, Map::of);
                var progress = cached.ownerProgress("receipt-failure");
                return result != null && progress != null && progress.applied() != null
                        && progress.applied().equals(progress.acknowledged()) ? result : null;
            });
            var node = runtime.root();
            node.setBounds(VIEWPORT);
            var component = node.componentIdentities().getFirst();
            var model = new NumberValue<>("size", 2, 0, 10);
            var binding = UiSettingBinding.open(component.owner(), model, Integer.class, () -> true, () -> true);
            var deliveries = new AtomicInteger();
            var replies = new ArrayList<UiSettingEditCommand.Reply>();
            binding.registerMountedCommands(runtime.actions(), component, "edit", reply -> {
                deliveries.incrementAndGet();
                replies.add(reply);
                throw new IllegalStateException("receipt delivery failed after commit");
            });
            var submission = cached.submitSettingEdit("receipt-failure", handle, node, CLICK, binding,
                    new UiScriptRenderContext(1, 0, 0, 100, 100, UiProps.EMPTY));
            assertEquals(PENDING, submission.status());
            var ticket = submission.ticket();
            assertNotNull(ticket);
            var receipt = await(() -> {
                var current = cached.pollSettingEdit(ticket);
                return current.status() == PENDING ? null : current;
            });
            assertEquals(FAILED, receipt.status());
            assertNull(receipt.reply());
            assertEquals(3, model.get().intValue());
            assertEquals(1L, model.revision());
            assertEquals(1, deliveries.get());
            assertEquals(1, replies.size());
            assertEquals(COMMITTED, replies.getFirst().result());
            assertSame(receipt, cached.pollSettingEdit(ticket));
            assertSame(receipt, cached.pollSettingEdit(ticket));
            assertEquals(3, model.get().intValue());
            assertEquals(1L, model.revision());
            assertEquals(1, deliveries.get());
            assertEquals(1, replies.size());
        } finally {
            cached.reset();
        }
    }

    private static void block(CountDownLatch started, CountDownLatch release) {
        started.countDown();
        try { release.await(10, TimeUnit.SECONDS); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
    }

    private static <T> T await(Supplier<T> poll) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            T result = poll.get();
            if (result != null) return result;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Timed out waiting for cached UI owner/worker handoff");
    }
}
