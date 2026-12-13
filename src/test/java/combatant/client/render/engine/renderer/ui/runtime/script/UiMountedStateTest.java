/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiMountedState.WriteResult.*;
import static org.junit.jupiter.api.Assertions.*;

class UiMountedStateTest {
    private static final String A = "@component:3:Row:1:a:";
    private static final String B = "@component:3:Row:1:b:";
    private static final String INNER = "@component:5:Inner:1:i:";
    private static final long INITIAL = 9007199254740993L;
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> LONG = UiComponentIdentity.longState(INITIAL);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> DOUBLE = UiComponentIdentity.doubleState(0.0);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.BooleanCell> FLAG = UiComponentIdentity.booleanState(true);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> UNRELATED = UiComponentIdentity.longState(0);
    private static final UiMountedState.Definition STATE = new UiMountedState.Definition(
            new UiMountedState.LongField("count", LONG),
            new UiMountedState.DoubleField("amount", DOUBLE),
            new UiMountedState.BooleanField("enabled", FLAG),
            new UiMountedState.EnvironmentField("locale", UiMountedState.EnvironmentValue.LOCALE),
            new UiMountedState.EnvironmentField("motion", UiMountedState.EnvironmentValue.REDUCED_MOTION));

    private static OwnerScope sources() {
        var owner = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
        new UiScriptSources().start(owner);
        return owner;
    }

    private static UiNodeSpec row(String key, UiNodeType type) {
        return UiNodeSpec.node(key, type, UiStyle.DEFAULT);
    }

    private static UiComponentIdentity component(UiNode node) {
        return node.componentIdentities().getFirst();
    }

    private static List<UiScriptDependencies.Dependency> reads(String... fields) {
        return java.util.Arrays.stream(fields).map(field -> new UiScriptDependencies.Dependency("value", List.of("props", field))).toList();
    }

    @Test void cannotBindProvisionalIdentity() {
        try (var services = sources()) {
            var reconciler = new UiReconciler();
            UiNode root;
            try (var tx = reconciler.begin(null, row(A, UiNodeType.ROW))) {
                root = tx.root();
                assertThrows(IllegalStateException.class, () -> STATE.bind(component(root)));
                tx.commit();
            }
            assertEquals(INITIAL, STATE.bind(component(root)).view().snapshot().getLong(0));
            reconciler.reconcile(root, null);
        }
    }

    @Test void sameTypeInstancesHaveIndependentStateAcrossReorderAndRootReplacement() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(UiNodeSpec.root(row(A, UiNodeType.ROW), row(B, UiNodeType.ROW)));
                var a = component(runtime.root().children().get(0));
                var b = component(runtime.root().children().get(1));
                var av = STATE.bind(a);
                var bv = STATE.bind(b);
                assertNotSame(av.view(), bv.view());
                assertNull(UiScriptSources.find(UiComponentIdentity.class));
                assertEquals(APPLIED, av.writeLong(a.instanceId(), av.view().snapshot().revision(), 0, 42));
                runtime.setTree(UiNodeSpec.root(row(B, UiNodeType.ROW), row(A, UiNodeType.COLUMN)));
                assertSame(a, component(runtime.root().children().get(1)));
                assertSame(b, component(runtime.root().children().get(0)));
                assertSame(av, STATE.bind(a));
                assertEquals(42, av.view().snapshot().getLong(0));
                assertEquals(INITIAL, bv.view().snapshot().getLong(0));
                assertEquals(42, a.state(LONG).get());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void subscriptionsRefreshNativeCellsAndReplaceBranchReadSets() {
        try (var services = sources(); var subscriber = new OwnerScope(UiMountedStateTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var reconciler = new UiReconciler();
            var root = reconciler.reconcile(null, row(A, UiNodeType.ROW));
            try {
                var c = component(root);
                var view = STATE.bind(c).view();
                var first = view.snapshot();
                try (var subscription = view.subscribeTracked(subscriber, first, reads("count"))) {
                    c.state(UNRELATED).set(1);
                    assertFalse(subscription.isDirty());
                    assertSame(first, view.snapshot());
                    c.state(DOUBLE).set(-0.0);
                    assertFalse(subscription.isDirty());
                    var second = view.snapshot();
                    assertNotSame(first, second);
                    assertTrue(view.acceptsMountedPublication(first, reads("count")));
                    c.state(LONG).set(17);
                    assertTrue(subscription.isDirty());
                    assertFalse(view.acceptsMountedPublication(first, reads("count")));
                    var third = view.snapshot();
                    subscription.replaceTracked(third, reads("enabled"));
                    c.state(LONG).set(18);
                    assertFalse(subscription.isDirty());
                    c.state(FLAG).set(false);
                    assertTrue(subscription.isDirty());
                    assertFalse(view.acceptsMountedPublication(third, null));
                    assertFalse(view.acceptsMountedPublication(second, reads("enabled")));
                }
            } finally { reconciler.reconcile(root, null); }
        }
    }

    @Test void nativeWritesCheckRevisionIdentityFieldAndType() {
        try (var services = sources()) {
            var reconciler = new UiReconciler();
            var root = reconciler.reconcile(null, row(A, UiNodeType.ROW));
            try {
                var c = component(root);
                var b = STATE.bind(c);
                long id = b.instanceId(), rev = b.view().snapshot().revision();
                assertEquals(STALE, b.writeLong(id + 1, rev, 0, 12));
                assertEquals(WRONG_TYPE, b.writeBoolean(id, rev, 0, false));
                assertEquals(READ_ONLY, b.writeBoolean(id, rev, 4, true));
                assertEquals(UNKNOWN_FIELD, b.writeLong(id, rev, 99, 12));
                assertEquals(UNCHANGED, b.writeLong(id, rev, 0, INITIAL));
                assertEquals(rev, b.view().snapshot().revision());
                assertEquals(APPLIED, b.writeLong(id, rev, 0, Long.MAX_VALUE));
                assertEquals(STALE, b.writeLong(id, rev, 0, 11));
                assertEquals(Long.MAX_VALUE, c.state(LONG).get());
                rev = b.view().snapshot().revision();
                assertEquals(APPLIED, b.writeDouble(id, rev, 1, -0.0));
                assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits(b.view().snapshot().getDouble(1)));
                rev = b.view().snapshot().revision();
                assertEquals(APPLIED, b.writeBoolean(id, rev, 2, false));
                assertFalse(c.state(FLAG).get());
            } finally { reconciler.reconcile(root, null); }
        }
    }

    @Test void nestedComponentsProjectTheirOwnEffectiveEnvironment() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(row(A + INNER, UiNodeType.ROW));
                var outer = runtime.root().componentIdentities().get(0);
                var inner = runtime.root().componentIdentities().get(1);
                runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.LOCALE, Locale.ENGLISH));
                runtime.setComponentEnvironment(inner, UiEnvironment.EMPTY.with(UiEnvironment.LOCALE, Locale.FRENCH)
                        .with(UiEnvironment.REDUCED_MOTION, true));
                var a = STATE.bind(outer).view();
                var b = STATE.bind(inner).view();
                var old = a.snapshot();
                assertEquals("en", old.get("locale"));
                assertEquals("fr", b.snapshot().get("locale"));
                assertFalse(old.getBoolean(4));
                assertTrue(b.snapshot().getBoolean(4));
                runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.LOCALE, Locale.GERMAN));
                assertEquals("de", a.snapshot().get("locale"));
                assertEquals("fr", b.snapshot().get("locale"));
                assertTrue(a.acceptsMountedPublication(old, reads("count")));
                assertFalse(a.acceptsMountedPublication(old, reads("locale")));
            } finally { runtime.releaseDocument(); }
        }
    }

    private record Edit(long instance, long revision, int field, long value) { }

    @Test void scopedActionWritesAndRetiredCaptureCannotReachRemountedIdentity() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(row(A, UiNodeType.ROW));
                var c = component(runtime.root());
                var binding = STATE.bind(c);
                var view = binding.view();
                var observed = view.snapshot();
                runtime.actions().scoped(c.owner()).registerTyped("row.edit", Edit.class, ref -> true,
                        (context, event) -> binding.writeLong(event.instance(), event.revision(), event.field(), event.value()) == APPLIED);
                var capture = runtime.actions().capture("row.edit");
                assertNotNull(capture);
                var edit = new Edit(c.instanceId(), observed.revision(), 0, 55);
                assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(runtime.root(), null, edit)));
                assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(runtime.root(), null, edit)));
                assertEquals(55, c.state(LONG).get());
                runtime.setTree(null);
                assertNull(view.snapshot());
                assertFalse(view.acceptsMountedPublication(observed, reads("count")));
                assertEquals(INACTIVE, binding.writeLong(edit.instance(), edit.revision(), 0, 1));
                runtime.setTree(row(A, UiNodeType.ROW));
                var next = component(runtime.root());
                assertNotEquals(c.instanceId(), next.instanceId());
                assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(runtime.root(), null, edit)));
                assertEquals(INITIAL, STATE.bind(next).view().snapshot().getLong(0));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void registryRetirementDoesNotReviveReadViewAndSnapshotsRemainDetached() {
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, row(A, UiNodeType.ROW));
        UiMountedState.Binding binding;
        UiScriptDataStore.Snapshot old;
        try (var services = sources()) {
            binding = STATE.bind(component(root));
            old = binding.view().snapshot();
        }
        try (var services = sources()) {
            assertSame(binding, STATE.bind(component(root)));
            assertNull(binding.view().snapshot());
            assertEquals(INITIAL, old.getLong(0));
            assertEquals(INACTIVE, binding.writeLong(binding.instanceId(), old.revision(), 0, 12));
            reconciler.reconcile(root, null);
            root = reconciler.reconcile(null, row(A, UiNodeType.ROW));
            assertNotSame(binding.view(), STATE.bind(component(root)).view());
            assertEquals(INITIAL, STATE.bind(component(root)).view().snapshot().getLong(0));
        } finally { reconciler.reconcile(root, null); }
    }

    private static UiScriptRenderContext context(UiScriptDataStore.Snapshot snapshot, long frame) {
        return new UiScriptRenderContext(frame, 0, 0, 100, 100, UiProps.fromDetachedSnapshot(snapshot));
    }

    @Test void actualJavetOwnerPublicationUsesMountedTypedSnapshotsAndRejectsLateFields() throws Exception {
        try (var services = sources(); var engine = new JavetUiEngine(); var first = engine.openInstance(); var second = engine.openInstance()) {
            var r = new UiReconciler();
            var root = r.reconcile(null, UiNodeSpec.root(row(A, UiNodeType.ROW), row(B, UiNodeType.ROW)));
            try {
                var a = STATE.bind(component(root.children().get(0)));
                var b = STATE.bind(component(root.children().get(1)));
                var id = UiScriptModuleId.of("combatant:test/mounted-state.js");
                var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(id, """
                        export function render(ctx) {
                          return ui.button({key:'out', text:ctx.props.enabled ? String(ctx.props.count) : 'off'});
                        }
                        """)), id);
                var observedA = a.view().snapshot();
                var observedB = b.view().snapshot();
                var resultA = first.renderForOwner(module, context(observedA, 1), true);
                var resultB = second.renderForOwner(module, context(observedB, 1), true);
                assertTrue(resultA.success(), () -> String.valueOf(resultA.error()));
                assertTrue(resultB.success(), () -> String.valueOf(resultB.error()));
                assertEquals(Long.toString(INITIAL), resultA.root().props().string("text", ""));
                assertEquals(Long.toString(INITIAL), resultB.root().props().string("text", ""));
                assertEquals(APPLIED, a.writeLong(a.instanceId(), observedA.revision(), 0, 88));
                assertFalse(a.view().acceptsMountedPublication(observedA, resultA.dependencies()));
                assertTrue(b.view().acceptsMountedPublication(observedB, resultB.dependencies()));
                assertFalse(first.completeOwnerRender(resultA, false));
                assertTrue(second.completeOwnerRender(resultB, true));
                var current = a.view().snapshot();
                var retry = first.renderForOwner(module, context(current, 2), true);
                assertTrue(retry.success(), () -> String.valueOf(retry.error()));
                assertEquals("88", retry.root().props().string("text", ""));
                assertTrue(a.view().acceptsMountedPublication(current, retry.dependencies()));
                assertTrue(first.completeOwnerRender(retry, true));
            } finally { r.reconcile(root, null); }
        }
    }
}
