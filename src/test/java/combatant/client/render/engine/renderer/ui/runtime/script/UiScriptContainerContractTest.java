/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiContainer;
import combatant.client.render.engine.renderer.ui.runtime.core.UiFlow;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntimeException;
import combatant.client.render.engine.renderer.ui.runtime.core.UiStack;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptContainerContractTest {
    private static final String KEY = "container:🟩";
    private static final UiProps PASSIVE = new UiProps(Map.of("interactive", false, "pointerEvents", "none"));
    private static final UiComponent<String> LABEL = ((UiComponent<String>) value ->
            UiNodeSpec.text("text", value, UiStyle.DEFAULT)).named("Label", value -> value);

    private static UiNodeSpec shell(String key, UiNodeType type) {
        return new UiNodeSpec(key, type, PASSIVE, UiStyle.DEFAULT, "", List.of());
    }

    @Test
    void javaContainerFamiliesComposeWithoutChangingChildOwnership() {
        UiFlow<UiFlow.State> flow = state -> shell(state.key(), state.direction().nodeType());
        UiContainer<UiFlow.State> container = flow;
        UiComponent<UiFlow.State> component = container;
        UiStack<UiContainer.State> stack = state -> shell(state.key(), UiNodeType.STACK);
        var a = LABEL.render("a");
        var b = LABEL.render("b");
        var mutable = new ArrayList<>(List.of(a, b));
        var state = new UiFlow.State(KEY, UiFlow.Direction.ROW, mutable);
        mutable.clear();
        var row = component.render(state);
        assertEquals(UiNodeType.ROW, row.type());
        assertSame(a, row.children().get(0));
        assertSame(b, row.children().get(1));
        assertThrows(UnsupportedOperationException.class, () -> state.children().clear());
        var column = component.render(new UiFlow.State("column", UiFlow.Direction.COLUMN, List.of(b, a)));
        assertEquals(UiNodeType.COLUMN, column.type());
        assertSame(b, column.children().get(0));
        var nested = stack.named("Stack", UiContainer.State::key)
                .render(new UiContainer.State("outer", List.of(row, column)));
        assertEquals(UiNodeType.STACK, nested.type());
        assertEquals("@component:5:Stack:5:outer:", nested.key());
        assertSame(row, nested.children().get(0));
        assertSame(column, nested.children().get(1));
    }

    @Test
    void shellCannotReplaceChildrenActionsOrInputOwner() {
        var state = new UiContainer.State(KEY, List.of(LABEL.render("a")));
        var invalid = List.of(
                shell("wrong", UiNodeType.PANEL), shell(KEY, UiNodeType.ROW),
                UiNodeSpec.panel(KEY, UiStyle.DEFAULT),
                new UiNodeSpec(KEY, UiNodeType.PANEL, PASSIVE, UiStyle.DEFAULT, "", List.of(LABEL.render("extra"))),
                new UiNodeSpec(KEY, UiNodeType.PANEL, PASSIVE, UiStyle.DEFAULT, "",
                        Map.of("click", "test:steal"), Map.of(), List.of()),
                new UiNodeSpec(KEY, UiNodeType.PANEL, PASSIVE.withPatch(Map.of("disabled", true)), UiStyle.DEFAULT, "", List.of()),
                new UiNodeSpec(KEY, UiNodeType.PANEL, PASSIVE.withPatch(Map.of("stateValues", Map.of("disabled", true))),
                        UiStyle.DEFAULT, "", List.of()));
        for (var root : invalid) {
            UiContainer<UiContainer.State> component = value -> root;
            assertThrows(UiRuntimeException.class, () -> component.render(state));
        }
        var calls = new AtomicInteger();
        UiContainer<UiContainer.State> panel = value -> {
            calls.incrementAndGet();
            return shell(value.key(), UiNodeType.PANEL);
        };
        var first = LABEL.render("a");
        var otherInner = LABEL.wrap((value, root) -> UiNodeSpec.panel("inner", UiStyle.DEFAULT, root))
                .named("Label", value -> "a").render("b");
        assertThrows(UiRuntimeException.class, () -> panel.render(new UiContainer.State(KEY, List.of(first, otherInner))));
        assertThrows(UiRuntimeException.class, () -> panel.render(new UiContainer.State(KEY, List.of(first, first))));
        var plain = UiNodeSpec.text("same", "text", UiStyle.DEFAULT);
        assertThrows(UiRuntimeException.class, () -> panel.render(new UiContainer.State(KEY, List.of(plain, plain))));
        assertEquals(0, calls.get(), "reject duplicate content before evaluating presentation");
    }

    private static UiScriptModule module(String source) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/container-contract.js");
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(entry, source)), entry);
    }

    private static UiScriptRenderContext context(UiProps props) {
        return new UiScriptRenderContext(1, 0, 0, 100, 100, props);
    }

    @Test
    void scriptShellAndJavaChildrenShareOneNativeTreeAcrossReorder() throws Exception {
        var module = module("""
                const Shell = ui.component('JsShell', {}, (props, scope) => {
                  if ('children' in props || 'slots' in props) throw new Error('Java content crossed into V8');
                  return ui.node(props.containerType, {key:scope.key, interactive:false,
                    pointerEvents:'none', style:{padding:props.pad}, meta:{exact:String(props.exact)}});
                });
                export function render(ctx) { return Shell(ctx.props); }
                """);
        var childModule = module("""
                const Action = ui.component('JsAction', {}, (props, scope) =>
                  ui.button({key:scope.key, onClick:props.action, text:props.label}));
                export function render(ctx) { return Action(ctx.props); }
                """);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance(); var childInstance = engine.openInstance()) {
            UiFlow<UiFlow.State> flow = UiScriptContainers.flow(UiScriptComponent.bind(instance, module),
                    state -> context(new UiProps(Map.of("pad", 7, "exact", Long.MAX_VALUE))));
            var action = UiScriptComponent.bind(childInstance, childModule).render(context(new UiProps(Map.of(
                    "key", "action", "action", "test:activate", "label", "Run"))));
            var nativeLabel = LABEL.render("native");
            var first = flow.render(new UiFlow.State(KEY, UiFlow.Direction.ROW, List.of(nativeLabel, action)));
            assertEquals("@component:7:JsShell:" + KEY.length() + ":" + KEY + ":", first.key());
            assertEquals("9223372036854775807", first.metadata().get("exact"));
            assertFalse(first.isDetachedSnapshot(), "mixed tree must not claim deep detachment");
            assertSame(action, first.children().get(1));
            assertEquals("test:activate", action.events().get("click"));
            var reconciler = new UiReconciler();
            var mounted = reconciler.reconcile(null, first);
            var labelNode = mounted.children().get(0);
            var actionNode = mounted.children().get(1);
            var second = flow.render(new UiFlow.State(KEY, UiFlow.Direction.ROW, List.of(action, nativeLabel)));
            assertEquals(first.key(), second.key());
            var updated = reconciler.reconcile(mounted, second);
            assertSame(actionNode, updated.children().get(0));
            assertSame(labelNode, updated.children().get(1));
            assertEquals("test:activate", second.children().get(0).events().get("click"));
            var detached = flow.render(new UiFlow.State(KEY, UiFlow.Direction.COLUMN, List.of(action)));
            assertTrue(detached.isDetachedSnapshot());
            assertEquals(UiNodeType.COLUMN, detached.type());
            assertSame(action, detached.children().get(0));
            UiStack<UiContainer.State> stack = UiScriptContainers.stack(UiScriptComponent.bind(instance, module),
                    state -> context(new UiProps(Map.of("pad", 1, "exact", 42))));
            assertEquals(UiNodeType.STACK, stack.render(new UiContainer.State(KEY, List.of())).type());
            UiContainer<UiContainer.State> conflict = UiScriptContainers.panel(UiScriptComponent.bind(instance, module),
                    state -> context(UiProps.of("children", List.of())));
            assertThrows(IllegalArgumentException.class, () -> conflict.render(new UiContainer.State(KEY, List.of())));
        }
    }

    @Test
    void wrongScriptShellIsRejectedBeforeHostComposition() throws Exception {
        var module = module("""
                export function render(ctx) {
                  return ui.panel({key:ctx.props.key, interactive:false, pointerEvents:'none',
                    children:ui.text('unexpected')});
                }
                """);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            UiContainer<UiContainer.State> panel = UiScriptContainers.panel(UiScriptComponent.bind(instance, module),
                    state -> context(UiProps.EMPTY));
            assertThrows(UiRuntimeException.class, () -> panel.render(new UiContainer.State(KEY, List.of(LABEL.render("a")))));
        }
    }
}
