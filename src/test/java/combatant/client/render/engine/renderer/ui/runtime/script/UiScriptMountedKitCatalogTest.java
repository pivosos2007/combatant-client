/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;
import combatant.client.config.values.OptionGroupTestSupport;

import combatant.client.config.values.BooleanGroupValue;
import combatant.client.config.values.BooleanValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingBinding;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.renderer.ui.runtime.script.CachedUiScriptRuntime.SettingEditStatus;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises real authored kit modules through the cached document, not detached helper mocks. */
// todo UiScriptMountedKitCatalogTest > actualMountedKitsUseFreshStateAndRetireReplacedOwnersAcrossDocuments() FAILED
//    java.lang.IllegalStateException at UiScriptMountedKitCatalogTest.java:170 > Test process encountered an unexpected problem.
//   > Could not complete execution for Gradle Test Executor 2.
//      > Out of stack space.
class UiScriptMountedKitCatalogTest {
    private static final String FLAG_ACTION = "@mounted.1.settingEdit:toggle";
    private static final String OPTION_ACTION = "@mounted.1.settingEdit:a";

    private static UiScriptModuleHandle handle() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/mounted-kit-catalog.js");
        var sources = new LinkedHashMap<UiScriptModuleId, String>();
        for (String file : List.of("setting-control.js", "actions.js", "settings.js", "control.js", "interaction.js", "collection.js")) {
            try (var stream = Objects.requireNonNull(UiScriptMountedKitCatalogTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file), file)) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        sources.put(entry, """
                import { ui } from '../api/ui.js';
                import { control } from '../api/control.js';
                import { settingControl } from '../api/setting-control.js';
                const Kit = control.defineButton('TestCatalogCheckbox', 'checkbox', {
                  present: props => ({style:{width:80,height:20},children:ui.text(props.label)})
                });
                const Flag = settingControl.defineToggle(1, {}, (props, scope, member) =>
                  Kit({key:'toggle',label:'flag',...member}));
                const Group = settingControl.defineGroup(1, {}, (props, scope, member) =>
                  Kit({key:member.key,label:member.reason ?? member.key,
                    selected:member.selected,disabled:member.disabled,onClick:member.onClick}));
                const reasons = {HOST_READ_ONLY:'Host restriction',MODEL_READ_ONLY:'Model restriction',
                  GROUP_READ_ONLY:'Group restriction'};
                export function render(ctx) {
                  return ui.column({key:'root',style:{width:100,height:100},children:[
                    ctx.props.application?.show === true ? Flag({key:'flag',state:ctx.props.flag}) : null,
                    Group({key:'options',state:ctx.props.options,options:['a','b','c'],reasons})]});
                }
                export function settingEdit(ctx) {
                  switch (ctx.props.controlKey) {
                    case 'flag': return settingControl.toggleBoolean(ctx.props);
                    case 'options': return settingControl.toggleGroupOption(ctx.props);
                    default: return null;
                  }
                }
                """);
        var handle = new UiScriptModuleHandle(entry);
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED,
                handle.reload(new UiScriptModuleLoader.SourceSet(sources)));
        return handle;
    }

    private static TextRenderer text() {
        return (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            case "toString" -> "TestTextRenderer";
                            default -> throw new AssertionError(method);
                        };
                    }
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
    }

    private static <T> T await(Supplier<T> poll) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        do {
            T result = poll.get();
            if (result != null) return result;
            Thread.sleep(2);
        } while (System.nanoTime() < deadline);
        return fail("Timed out waiting for mounted kit catalog");
    }

    private static UiRuntime bake(CachedUiScriptRuntime cached, UiScriptModuleHandle handle,
                                  String key, TextRenderer text) {
        var runtime = cached.bakeSettingControls(handle, handle.module(), key,
                100, 100, text, 0, 0, 100, 100, null, null);
        var progress = cached.ownerProgress(key);
        return runtime != null && progress != null && progress.applied() != null
                && progress.applied().equals(progress.acknowledged()) ? runtime : null;
    }

    private static boolean selected(UiNode node) {
        return Boolean.TRUE.equals(((Map<?, ?>) node.props().get("stateValues")).get("selected"));
    }

    private static UiNode member(UiRuntime runtime, int shell, int member) {
        if (runtime == null || runtime.root() == null || runtime.root().children().size() <= shell) return null;
        var children = runtime.root().children().get(shell).children();
        return children.size() <= member ? null : children.get(member);
    }

    private static void click(UiRuntime runtime, UiNode node) {
        var bounds = node.bounds();
        assertTrue(bounds.width() > 0 && bounds.height() > 0, "kit must be laid out");
        var event = new UiPointerEvent(bounds.x() + bounds.width() * 0.5f,
                bounds.y() + bounds.height() * 0.5f, 0);
        assertTrue(runtime.input().pointerDown(runtime.root(), event));
        assertTrue(runtime.input().pointerUp(runtime.root(), event));
    }

    private static UiScriptSettingInput route(UiRuntime runtime, UiNode node, String action) {
        var capture = runtime.actions().capture(action, node);
        assertNotNull(capture);
        return assertInstanceOf(UiScriptSettingInput.class, runtime.actions().controlLifecycle(capture, node));
    }

    private static void activate(UiRuntime runtime, UiNode node, String action,
                                 List<UiSettingEditCommand.Reply> replies) throws InterruptedException {
        var route = route(runtime, node, action);
        int before = replies.size();
        await(() -> {
            click(runtime, node);
            // A definitely rejected initial admission may be retried while the worker clears
            // its owner-ack flag. Never retry a pending or delivered command.
            if (route.lastAdmission() == SettingEditStatus.STALE) return null;
            assertEquals(SettingEditStatus.PENDING, route.lastAdmission());
            return Boolean.TRUE;
        });
        await(() -> {
            runtime.input().pumpControls();
            var receipt = route.poll();
            if (receipt != null && receipt.status() != SettingEditStatus.PENDING) {
                assertEquals(SettingEditStatus.DELIVERED, receipt.status(), () -> "Setting edit receipt: " + receipt);
            }
            return replies.size() > before ? Boolean.TRUE : null;
        });
        assertEquals(before + 1, replies.size());
        assertEquals(UiSettingBinding.Result.COMMITTED, replies.getLast().result());
    }

    @Test void actualMountedKitsUseFreshStateAndRetireReplacedOwnersAcrossDocuments() throws Exception {
        var handle = handle();
        var text = text();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var owner = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, () -> true);
             var otherSourceOwner = new OwnerScope(String.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            new UiScriptSources().start(services);
            var cached = new CachedUiScriptRuntime(CachedUiScriptRuntime.Reporter.NOOP, true, owner);
            try {
                var flag = new BooleanValue("flag", false);
                var otherFlag = new BooleanValue("flag", true);
                var group = new BooleanGroupValue("options", List.of(
                        BooleanGroupValue.Member.of("a", false),
                        BooleanGroupValue.Member.of("b", true),
                        BooleanGroupValue.Member.of("c", false)));
                var otherGroup = new BooleanGroupValue("options", List.of(
                        BooleanGroupValue.Member.of("a", true),
                        BooleanGroupValue.Member.of("b", false),
                        BooleanGroupValue.Member.of("c", false)));
                var flagReplies = new ArrayList<UiSettingEditCommand.Reply>();
                var groupReplies = new ArrayList<UiSettingEditCommand.Reply>();
                var app = UiScriptSources.register(owner, new UiScriptDataStore.Schema(
                        new UiScriptDataStore.Field("show", UiScriptDataStore.Kind.BOOLEAN)));
                var otherApp = UiScriptSources.register(otherSourceOwner, new UiScriptDataStore.Schema(
                        new UiScriptDataStore.Field("show", UiScriptDataStore.Kind.BOOLEAN)));
                try (var update = app.begin(app.view().snapshot().revision())) {
                    update.setBoolean(0, true); update.commit();
                }
                try (var update = otherApp.begin(otherApp.view().snapshot().revision())) {
                    update.setBoolean(0, true); update.commit();
                }
                var mode = UiScriptSettingInput.InputMode.CLICK;
                var catalog = UiScriptSettingControls.open(owner, cached, "kit-first", handle,
                        Map.of("flag", new UiScriptSettingControls.Declaration<>(flag, Boolean.class,
                                        () -> true, () -> true, mode, flagReplies::add),
                                "options", new UiScriptSettingControls.BooleanGroupDeclaration(group,
                                        () -> true, () -> true, key -> !"b".equals(key), mode, groupReplies::add)),
                        Map.of("application", app.view()));
                var otherCatalog = UiScriptSettingControls.open(owner, cached, "kit-second", handle,
                        Map.of("flag", new UiScriptSettingControls.Declaration<>(otherFlag, Boolean.class,
                                        () -> true, () -> true, mode, ignored -> fail("Foreign flag write")),
                                "options", new UiScriptSettingControls.BooleanGroupDeclaration(otherGroup,
                                        () -> true, () -> true, key -> !"b".equals(key), mode, ignored -> fail("Foreign group write"))),
                        Map.of("application", otherApp.view()));
                var first = await(() -> {
                    var next = bake(cached, handle, "kit-first", text);
                    return member(next, 0, 0) != null && member(next, 1, 2) != null
                            && catalog.stateView("flag") != null && catalog.stateView("options") != null ? next : null;
                });
                var second = await(() -> {
                    var next = bake(cached, handle, "kit-second", text);
                    return member(next, 0, 0) != null && member(next, 1, 2) != null
                            && otherCatalog.stateView("flag") != null && otherCatalog.stateView("options") != null ? next : null;
                });
                assertNotSame(first, second);
                var oldFlagNode = member(first, 0, 0);
                var oldFlagCapture = first.actions().capture(FLAG_ACTION, oldFlagNode);
                assertNotNull(oldFlagCapture);
                var oldFlagView = catalog.stateView("flag");
                var oldBinding = oldFlagView.snapshot().get("bindingId");
                assertNotEquals(oldBinding, otherCatalog.stateView("flag").snapshot().get("bindingId"));
                assertFalse(selected(oldFlagNode));
                assertTrue(selected(member(second, 0, 0)));
                var a = member(first, 1, 0);
                var b = member(first, 1, 1);
                assertFalse(selected(a));
                assertTrue(selected(b));
                assertEquals(Boolean.TRUE, b.props().get("disabled"));
                assertNull(first.actions().capture("@mounted.1.settingEdit:b", b));
                assertSame(route(first, a, OPTION_ACTION),
                        route(first, member(first, 1, 2), "@mounted.1.settingEdit:c"));

                // No visual bake after the external write: the helper must use the callback's
                // current committed value, not the last rendered false selection.
                flag.set(true);
                activate(first, oldFlagNode, FLAG_ACTION, flagReplies);
                assertFalse(flag.get());
                assertEquals(2L, flag.revision());
                assertTrue(otherFlag.get());
                assertEquals(0L, otherFlag.revision());

                // Permission is enforced by the same native binding for all group members.
                var previousPublication = cached.ownerProgress("kit-first").applied();
                await(() -> {
                    var next = bake(cached, handle, "kit-first", text);
                    return next != null && !previousPublication.equals(cached.ownerProgress("kit-first").applied())
                            ? next : null;
                });
                a = member(first, 1, 0);
                activate(first, a, OPTION_ACTION, groupReplies);
                assertEquals(Map.of("a", true, "b", true, "c", false), OptionGroupTestSupport.selectedMap(group));
                assertEquals(1L, group.revision());
                assertEquals(Map.of("a", true, "b", false, "c", false), OptionGroupTestSupport.selectedMap(otherGroup));
                assertEquals(0L, otherGroup.revision());
                await(() -> {
                    var next = bake(cached, handle, "kit-first", text);
                    var node = member(next, 1, 0);
                    return node != null && selected(node) ? next : null;
                });

                // Retire the entire setting owner, not just its child. A fresh mount gets a
                // different binding even though the declaration key is the same.
                try (var update = app.begin(app.view().snapshot().revision())) {
                    update.setBoolean(0, false); update.commit();
                }
                await(() -> {
                    var next = bake(cached, handle, "kit-first", text);
                    return next != null && next.root().children().size() == 1
                            && catalog.stateView("flag") == null ? next : null;
                });
                assertNull(oldFlagView.snapshot());
                assertFalse(first.actions().isCurrent(oldFlagCapture, oldFlagNode));
                try (var update = app.begin(app.view().snapshot().revision())) {
                    update.setBoolean(0, true); update.commit();
                }
                await(() -> {
                    var next = bake(cached, handle, "kit-first", text);
                    return member(next, 0, 0) != null && next.root().children().size() == 2
                            && catalog.stateView("flag") != null ? next : null;
                });
                var replacement = member(first, 0, 0);
                assertNotSame(oldFlagNode, replacement);
                assertNotEquals(oldBinding, catalog.stateView("flag").snapshot().get("bindingId"));
                assertFalse(first.actions().isCurrent(oldFlagCapture, oldFlagNode));
                activate(first, replacement, FLAG_ACTION, flagReplies);
                assertTrue(flag.get());
                assertEquals(3L, flag.revision());
                assertTrue(otherFlag.get());
                assertEquals(0L, otherFlag.revision());
            } finally { cached.reset(); }
        }
    }
}
