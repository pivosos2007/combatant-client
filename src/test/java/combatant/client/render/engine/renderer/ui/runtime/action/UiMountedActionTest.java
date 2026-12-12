/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.action;

import combatant.client.config.values.NumberValue;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.renderer.ui.runtime.script.UiMountedState;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptSources;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiMountedActionTest {
    private static final String A = "@component:6:Toggle:1:a:";
    private static final String B = "@component:6:Toggle:1:b:";
    private static final String INNER = "@component:5:Inner:1:x:";
    private static final String CLICK = "@mounted.toggle";
    private static final UiPointerEvent LEFT = new UiPointerEvent(10, 10, 0);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> COUNTER =
            UiComponentIdentity.longState(0);
    private static final UiMountedState.Definition STATE = new UiMountedState.Definition(
            new UiMountedState.LongField("counter", COUNTER));

    private static UiNodeSpec control(String key, String action) {
        return new UiNodeSpec(key, UiNodeType.BUTTON, UiProps.EMPTY, UiStyle.DEFAULT, "",
                Map.of("click", action), Map.of(), List.of());
    }

    private static UiActionContext event(UiNode node) { return new UiActionContext(node, null, LEFT); }

    private static UiActionRegistry.RegistrationScope scope(UiRuntime runtime, UiComponentIdentity identity) {
        return runtime.actions().scoped(identity.owner());
    }

    private static void register(UiRuntime runtime, UiComponentIdentity identity, AtomicInteger counter) {
        scope(runtime, identity).registerMounted(identity, "toggle", UiPointerEvent.class,
                ref -> ref.argument().isEmpty(), (context, pointer) -> {
                    counter.incrementAndGet();
                    return true;
                });
    }

    @Test void identicalLocalNamesResolveToDifferentMountedInstances() {
        var runtime = new UiRuntime();
        try {
            var first = control(A, CLICK);
            var second = control(B, CLICK);
            runtime.setTree(UiNodeSpec.root(first, second));
            var a = runtime.root().children().get(0);
            var b = runtime.root().children().get(1);
            var callsA = new AtomicInteger();
            var callsB = new AtomicInteger();
            register(runtime, a.componentIdentities().getFirst(), callsA);
            register(runtime, b.componentIdentities().getFirst(), callsB);
            var captured = runtime.actions().capture(CLICK, a);
            assertNotNull(captured);
            assertNull(runtime.actions().capture(CLICK));
            assertFalse(runtime.actions().isCurrent(captured, b));
            assertFalse(runtime.actions().dispatchCaptured(captured, event(b)));
            assertTrue(runtime.actions().dispatchCaptured(captured, event(a)));
            assertTrue(runtime.actions().dispatch(CLICK, event(b)));
            runtime.setTree(UiNodeSpec.root(second, first));
            assertSame(a, runtime.root().children().get(1));
            assertTrue(runtime.actions().isCurrent(captured, a));
            assertTrue(runtime.actions().dispatchCaptured(captured, event(a)));
            assertEquals(2, callsA.get());
            assertEquals(1, callsB.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void lexicalDepthCountsCollapsedWrappersAndNativeAncestorsWithoutFallback() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.node(A + INNER, UiNodeType.COLUMN, UiStyle.DEFAULT,
                    control("native-child", CLICK)));
            var root = runtime.root();
            var child = root.children().getFirst();
            var outer = root.componentIdentities().get(0);
            var inner = root.componentIdentities().get(1);
            var outerCalls = new AtomicInteger();
            var innerCalls = new AtomicInteger();
            register(runtime, outer, outerCalls);
            // An unregistered inner slot must not accidentally invoke the outer handler.
            assertFalse(runtime.actions().dispatch(CLICK, event(child)));
            register(runtime, inner, innerCalls);
            assertTrue(runtime.actions().dispatch(CLICK, event(child)));
            assertTrue(runtime.actions().dispatch("@mounted.1.toggle", event(child)));
            assertFalse(runtime.actions().dispatch("@mounted.2.toggle", event(child)));
            assertFalse(runtime.actions().dispatch("@mounted.01.toggle", event(child)));
            assertFalse(runtime.actions().dispatch("@mounted.0.toggle", event(child)));
            assertFalse(runtime.actions().dispatch("@mounted.256.toggle", event(child)));
            var capture = runtime.actions().capture(CLICK, child);
            scope(runtime, inner).unregisterMounted(inner, "toggle");
            assertFalse(runtime.actions().isCurrent(capture));
            assertFalse(runtime.actions().dispatch(CLICK, event(child)));
            assertFalse(runtime.actions().dispatchCaptured(capture, event(child)));
            assertEquals(1, innerCalls.get());
            assertEquals(1, outerCalls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void reservedKeysCannotBypassLexicalResolutionOrTypedValidation() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control(A, CLICK));
            var node = runtime.root();
            var identity = node.componentIdentities().getFirst();
            var actions = runtime.actions();
            var calls = new AtomicInteger();
            var registrations = scope(runtime, identity);
            registrations.registerMounted(identity, "toggle", UiPointerEvent.class,
                    ref -> ref.argument().equals("true"), (context, pointer) -> {
                        assertEquals("@mounted", context.ref().namespace());
                        assertEquals("true", context.ref().argument());
                        assertSame(LEFT, pointer);
                        calls.incrementAndGet();
                        return true;
                    });
            var privateKey = "@mounted$" + identity.instanceId() + ".toggle";
            assertThrows(IllegalArgumentException.class, () -> actions.register(privateKey, ctx -> true));
            assertThrows(IllegalArgumentException.class, () -> actions.register(CLICK, ctx -> true));
            assertThrows(IllegalArgumentException.class, () -> registrations.register(CLICK, ctx -> true));
            assertThrows(IllegalArgumentException.class, () -> registrations.unregister(privateKey));
            assertThrows(IllegalArgumentException.class, () -> registrations.registerMounted(identity, "bad.name",
                    UiPointerEvent.class, ref -> true, (context, pointer) -> true));
            assertFalse(actions.dispatch(privateKey + ":true", event(node)));
            assertFalse(actions.dispatch(CLICK + ":true", new UiActionContext(null, null, LEFT)));
            assertFalse(actions.dispatch(CLICK + ":true", new UiActionContext(node, null, "invalid")));
            assertFalse(actions.dispatch(CLICK + ":false", event(node)));
            assertTrue(actions.dispatch(CLICK + ":true", event(node)));
            assertEquals(1, calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void pointerPressSurvivesCompatibleCommitButNotRegistrationReplacement() {
        var runtime = new UiRuntime();
        try {
            var spec = control(A, CLICK);
            runtime.setTree(spec);
            var node = runtime.root();
            node.setBounds(new UiBounds(0, 0, 100, 100));
            var identity = node.componentIdentities().getFirst();
            var calls = new AtomicInteger();
            register(runtime, identity, calls);
            assertTrue(runtime.input().pointerDown(node, LEFT));
            runtime.setTree(spec);
            assertSame(node, runtime.root());
            assertSame(node, runtime.input().state().pressedNode());
            assertTrue(runtime.input().pointerUp(node, LEFT));
            assertEquals(1, calls.get());
            assertTrue(runtime.input().pointerDown(node, LEFT));
            var replacement = new AtomicInteger();
            register(runtime, identity, replacement);
            assertFalse(runtime.input().pointerUp(node, LEFT));
            assertNull(runtime.input().state().pressedNode());
            assertEquals(0, replacement.get());
            assertTrue(runtime.input().pointerDown(node, LEFT));
            assertTrue(runtime.input().pointerUp(node, LEFT));
            assertEquals(1, replacement.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void retiredOrDisabledOriginsAndForeignScopesCannotUseMountedCaptures() {
        var runtime = new UiRuntime();
        var other = new UiRuntime();
        try {
            runtime.setTree(control(A, CLICK));
            other.setTree(control(A, CLICK));
            var old = runtime.root();
            var identity = old.componentIdentities().getFirst();
            var foreign = other.root().componentIdentities().getFirst();
            var calls = new AtomicInteger();
            register(runtime, identity, calls);
            register(other, foreign, calls);
            assertThrows(IllegalArgumentException.class, () -> scope(runtime, identity).registerMounted(foreign,
                    "toggle", UiPointerEvent.class, ref -> true, (context, pointer) -> true));
            var captured = runtime.actions().capture(CLICK, old);
            assertFalse(other.actions().dispatchCaptured(captured, event(other.root())));
            assertFalse(runtime.actions().dispatch(CLICK, event(other.root())));
            old.state().setDisabled(true);
            assertFalse(runtime.actions().dispatchCaptured(captured, event(old)));
            old.state().setDisabled(false);
            runtime.setTree(null);
            assertFalse(identity.isMounted());
            assertFalse(runtime.actions().isCurrent(captured));
            runtime.setTree(control(A, CLICK));
            var next = runtime.root();
            register(runtime, next.componentIdentities().getFirst(), calls);
            assertFalse(runtime.actions().dispatchCaptured(captured, event(next)));
            assertTrue(runtime.actions().dispatch(CLICK, event(next)));
            assertEquals(1, calls.get());
        } finally { other.releaseDocument(); runtime.releaseDocument(); }
    }

    @Test void validatorCannotDispatchAfterSynchronousReplacement() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control(A, CLICK));
            var node = runtime.root();
            var identity = node.componentIdentities().getFirst();
            var calls = new AtomicInteger();
            var registration = scope(runtime, identity);
            registration.registerMounted(identity, "toggle", UiPointerEvent.class, ref -> {
                register(runtime, identity, calls);
                return true;
            }, (context, pointer) -> { fail("retired registration invoked"); return false; });
            assertFalse(runtime.actions().dispatch(CLICK, event(node)));
            assertEquals(0, calls.get());
            assertTrue(runtime.actions().dispatch(CLICK, event(node)));
            assertEquals(1, calls.get());
        } finally { runtime.releaseDocument(); }
    }

    @Test void mountedPointerActionWritesExistingTypedCellAndRejectsStaleRevision() {
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true)) {
            new UiScriptSources().start(services);
            var runtime = new UiRuntime();
            try {
                runtime.setTree(control(A, CLICK));
                var node = runtime.root();
                var identity = node.componentIdentities().getFirst();
                var binding = STATE.bind(identity);
                var observed = binding.view().snapshot();
                var action = CLICK + ":" + observed.revision();
                scope(runtime, identity).registerMounted(identity, "toggle", UiPointerEvent.class,
                        ref -> ref.argument().equals(Long.toString(observed.revision())),
                        (context, pointer) -> binding.writeLong(binding.instanceId(), observed.revision(), 0,
                                9007199254740993L) == UiMountedState.WriteResult.APPLIED);
                runtime.setTree(control(A, action));
                node.setBounds(new UiBounds(0, 0, 100, 100));
                assertTrue(runtime.input().pointerDown(node, LEFT));
                assertTrue(runtime.input().pointerUp(node, LEFT));
                assertEquals(9007199254740993L, identity.state(COUNTER).get());
                assertEquals(9007199254740993L, binding.view().snapshot().getLong(0));
                assertFalse(runtime.actions().dispatch(action, event(node)));
                assertEquals(0L, observed.getLong(0));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void mountedOwnerCanUseExistingAuthoritativeScalarEditLifecycle() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(control(A, CLICK));
            var node = runtime.root();
            var identity = node.componentIdentities().getFirst();
            var model = new NumberValue<>("size", 2, 0, 10);
            var binding = UiSettingBinding.open(identity.owner(), model, Integer.class, () -> true, () -> true);
            var edit = new AtomicReference<UiSettingBinding.Edit>();
            scope(runtime, identity).registerMounted(identity, "toggle", UiPointerEvent.class,
                    ref -> List.of("begin", "preview", "commit", "cancel").contains(ref.argument()),
                    (context, pointer) -> switch (context.ref().argument()) {
                        case "begin" -> {
                            edit.set(binding.begin(model.revision()));
                            yield edit.get() != null;
                        }
                        case "preview" -> binding.preview(edit.get(), 20) == UiSettingBinding.Result.PREVIEWED;
                        case "commit" -> binding.commit(edit.get()) == UiSettingBinding.Result.COMMITTED;
                        case "cancel" -> binding.cancel(edit.get()) == UiSettingBinding.Result.CANCELLED;
                        default -> false;
                    });
            assertTrue(runtime.actions().dispatch(CLICK + ":begin", event(node)));
            assertTrue(runtime.actions().dispatch(CLICK + ":preview", event(node)));
            assertEquals(2, model.get().intValue());
            assertTrue(runtime.actions().dispatch(CLICK + ":cancel", event(node)));
            assertFalse(runtime.actions().dispatch(CLICK + ":commit", event(node)));
            assertTrue(runtime.actions().dispatch(CLICK + ":begin", event(node)));
            assertTrue(runtime.actions().dispatch(CLICK + ":preview", event(node)));
            assertTrue(runtime.actions().dispatch(CLICK + ":commit", event(node)));
            assertEquals(10, model.get().intValue());
            assertFalse(runtime.actions().dispatch(CLICK + ":commit", event(node)));
            assertTrue(runtime.actions().dispatch(CLICK + ":begin", event(node)));
            assertTrue(runtime.actions().dispatch(CLICK + ":preview", event(node)));
            var capture = runtime.actions().capture(CLICK + ":commit", node);
            runtime.setTree(null);
            assertNull(binding.read());
            assertFalse(runtime.actions().dispatchCaptured(capture, event(node)));
            assertEquals(1L, model.revision());
        } finally { runtime.releaseDocument(); }
    }
}
