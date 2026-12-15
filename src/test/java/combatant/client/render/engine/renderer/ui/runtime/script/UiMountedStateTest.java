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

    @Test void callbackFreeAdmissionRejectsUnprojectedNativeChanges() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(row(A, UiNodeType.ROW));
                var c = component(runtime.root());
                var view = STATE.bind(c).view();
                var first = view.snapshot();
                assertTrue(view.isPublished(first));
                assertTrue(view.acceptsPublishedMountedPublication(first, reads("count"), false));
                c.state(LONG).set(42);
                assertFalse(view.isPublished(first));
                assertFalse(view.acceptsPublishedMountedPublication(first, reads("count"), true));
                assertFalse(view.acceptsPublishedMountedPublication(first, reads("count"), false));
                // Returning to the original value before refresh must not create a new store revision.
                c.state(LONG).set(INITIAL);
                assertSame(first, view.snapshot());
                assertTrue(view.isPublished(first));
                c.state(DOUBLE).set(.5);
                assertFalse(view.isPublished(first));
                var second = view.snapshot();
                assertNotSame(first, second);
                assertTrue(view.acceptsPublishedMountedPublication(first, reads("count"), false));
                assertFalse(view.acceptsPublishedMountedPublication(first, reads("amount"), false));
                assertFalse(view.acceptsPublishedMountedPublication(first, reads("count"), true));
                assertTrue(view.isPublished(second));
                runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.LOCALE, Locale.JAPAN));
                assertFalse(view.isPublished(second));
                assertFalse(view.acceptsPublishedMountedPublication(second, reads("locale"), false));
                var third = view.snapshot();
                assertTrue(view.isPublished(third));
                assertFalse(view.acceptsPublishedMountedPublication(second, reads("locale"), false));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void staleNativeProjectionVetoesRemovalWithoutRetiringComponent() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var original = UiNodeSpec.root(row(A, UiNodeType.ROW), row(B, UiNodeType.ROW));
                runtime.setTree(original);
                var root = runtime.root();
                var child = root.children().getFirst();
                var c = component(child);
                var binding = STATE.bind(c);
                var scope = c.owner();
                var projections = List.of(new UiScriptScalarMount.SourceProjection("left", List.of(A), binding.view()));
                var capture = UiScriptScalarMount.captureSources(runtime, projections);
                assertNotNull(capture);
                assertTrue(capture.snapshotsStillPublished());
                long tree = runtime.treeRevision(), tape = runtime.renderProgramRevision();
                c.state(LONG).set(42);
                var replacement = UiNodeSpec.root(row(B, UiNodeType.ROW));
                assertFalse(runtime.trySetTree(replacement, capture::snapshotsStillPublished));
                assertSame(root, runtime.root());
                assertSame(child, root.children().getFirst());
                assertSame(c, component(child));
                assertTrue(scope.isActive());
                assertEquals(tree, runtime.treeRevision());
                assertEquals(tape, runtime.renderProgramRevision());
                assertEquals(42, binding.view().snapshot().getLong(0));
                var fresh = UiScriptScalarMount.captureSources(runtime, projections);
                assertNotNull(fresh);
                assertTrue(runtime.trySetTree(replacement, fresh::snapshotsStillPublished));
                assertFalse(scope.isActive());
                assertNull(binding.view().snapshot());
            } finally { runtime.releaseDocument(); }
        }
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

    @Test void typedBatchPublishesOneRevisionAndRejectsPartialEdits() {
        try (var services = sources(); var subscriber = new OwnerScope(UiMountedStateTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var reconciler = new UiReconciler();
            var root = reconciler.reconcile(null, row(A, UiNodeType.ROW));
            try {
                var c = component(root);
                var binding = STATE.bind(c);
                var view = binding.view();
                var before = view.snapshot();
                long id = binding.instanceId(), rev = before.revision();
                var count = new UiMountedState.LongEdit(0, Long.MAX_VALUE);
                var amount = new UiMountedState.DoubleEdit(1, -0.0);
                var flag = new UiMountedState.BooleanEdit(2, false);
                try (var subscription = view.subscribeTracked(subscriber, before, reads("count", "amount", "enabled"))) {
                    assertEquals(STALE, binding.writeBatch(id + 1, rev, List.of(count, amount, flag)));
                    assertEquals(WRONG_TYPE, binding.writeBatch(id, rev, List.of(count, new UiMountedState.LongEdit(1, 7))));
                    assertEquals(READ_ONLY, binding.writeBatch(id, rev, List.of(count, new UiMountedState.BooleanEdit(4, true))));
                    assertEquals(UNKNOWN_FIELD, binding.writeBatch(id, rev, List.of(count, new UiMountedState.LongEdit(99, 7))));
                    assertThrows(IllegalArgumentException.class, () -> binding.writeBatch(id, rev, List.of(count, count)));
                    assertSame(before, view.snapshot());
                    assertEquals(INITIAL, c.state(LONG).get());
                    assertFalse(subscription.isDirty());
                    assertEquals(APPLIED, binding.writeBatch(id, rev, List.of(count, amount, flag)));
                    var after = view.snapshot();
                    assertEquals(rev + 1, after.revision());
                    assertEquals(3, after.changedCount());
                    assertEquals(Long.MAX_VALUE, after.getLong(0));
                    assertEquals(Double.doubleToRawLongBits(-0.0), Double.doubleToRawLongBits(after.getDouble(1)));
                    assertFalse(after.getBoolean(2));
                    assertEquals(INITIAL, before.getLong(0));
                    assertTrue(before.getBoolean(2));
                    assertTrue(subscription.isDirty());
                    subscription.replaceTracked(after, reads("count", "amount", "enabled"));
                    assertEquals(STALE, binding.writeBatch(id, rev, List.of(count)));
                    assertEquals(UNCHANGED, binding.writeBatch(id, after.revision(), List.of(count, amount, flag)));
                    assertEquals(UNCHANGED, binding.writeBatch(id, after.revision(), List.of()));
                    assertSame(after, view.snapshot());
                    assertFalse(subscription.isDirty());
                }
            } finally { reconciler.reconcile(root, null); }
        }
    }

    @Test void typedBatchRejectsAliasesAndRetiredBindings() {
        try (var services = sources()) {
            var reconciler = new UiReconciler();
            var root = reconciler.reconcile(null, row(A, UiNodeType.ROW));
            try {
                var c = component(root);
                var definition = new UiMountedState.Definition(new UiMountedState.LongField("a", LONG),
                        new UiMountedState.LongField("alias", LONG));
                var binding = definition.bind(c);
                var before = binding.view().snapshot();
                long id = binding.instanceId(), rev = before.revision();
                var first = new UiMountedState.LongEdit(0, 17);
                var second = new UiMountedState.LongEdit(1, 18);
                assertThrows(IllegalArgumentException.class, () -> binding.writeBatch(id, rev, List.of(first, second)));
                assertThrows(IllegalArgumentException.class, () -> binding.writeBatch(id, rev, List.of(first, second, first)));
                assertSame(before, binding.view().snapshot());
                assertEquals(INITIAL, c.state(LONG).get());
                assertEquals(APPLIED, binding.writeBatch(id, rev, List.of(first)));
                var after = binding.view().snapshot();
                assertEquals(17, after.getLong(0));
                assertEquals(17, after.getLong(1));
                reconciler.reconcile(root, null);
                assertEquals(INACTIVE, binding.writeBatch(id, after.revision(), List.of(first)));
                root = null;
            } finally { if (root != null) reconciler.reconcile(root, null); }
        }
    }

    @Test void narrowPrimitiveCellsPreserveTypesAndAtomicMixedEdits() {
        try (var services = sources(); var subscriber = new OwnerScope(UiMountedStateTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var reconciler = new UiReconciler();
            var root = reconciler.reconcile(null, row(A, UiNodeType.ROW));
            try {
                var c = component(root);
                var integer = UiComponentIdentity.intState(Integer.MIN_VALUE);
                var fraction = UiComponentIdentity.floatState(0f);
                var definition = new UiMountedState.Definition(
                        new UiMountedState.IntField("index", integer),
                        new UiMountedState.FloatField("fraction", fraction),
                        new UiMountedState.LongField("count", LONG),
                        new UiMountedState.DoubleField("amount", DOUBLE),
                        new UiMountedState.BooleanField("enabled", FLAG));
                var binding = definition.bind(c);
                var view = binding.view();
                var before = view.snapshot();
                long id = binding.instanceId(), rev = before.revision();
                assertEquals(Integer.MIN_VALUE, before.getInt(0));
                assertEquals(0f, before.getFloat(1));
                try (var subscription = view.subscribeTracked(subscriber, before, reads("index", "fraction"))) {
                    assertEquals(WRONG_TYPE, binding.writeLong(id, rev, 0, 7));
                    assertEquals(WRONG_TYPE, binding.writeDouble(id, rev, 1, 7));
                    assertEquals(WRONG_TYPE, binding.writeInt(id, rev, 2, 7));
                    assertEquals(WRONG_TYPE, binding.writeFloat(id, rev, 3, 7));
                    assertEquals(WRONG_TYPE, binding.writeBatch(id, rev, List.of(
                            new UiMountedState.IntEdit(0, 7), new UiMountedState.DoubleEdit(1, 1))));
                    assertSame(before, view.snapshot());
                    assertFalse(subscription.isDirty());
                    var edits = List.of(new UiMountedState.IntEdit(0, Integer.MAX_VALUE),
                            new UiMountedState.FloatEdit(1, -0f), new UiMountedState.LongEdit(2, Long.MAX_VALUE),
                            new UiMountedState.DoubleEdit(3, .25), new UiMountedState.BooleanEdit(4, false));
                    assertEquals(APPLIED, binding.writeBatch(id, rev, edits));
                    var after = view.snapshot();
                    assertEquals(rev + 1, after.revision());
                    assertEquals(5, after.changedCount());
                    assertEquals(Integer.MAX_VALUE, after.getInt(0));
                    assertEquals(Float.floatToRawIntBits(-0f), Float.floatToRawIntBits(after.getFloat(1)));
                    assertEquals(Long.MAX_VALUE, after.getLong(2));
                    assertEquals(.25, after.getDouble(3));
                    assertFalse(after.getBoolean(4));
                    assertEquals(Integer.MIN_VALUE, before.getInt(0));
                    assertTrue(subscription.isDirty());
                    subscription.replaceTracked(after, reads("index", "fraction"));
                    assertEquals(STALE, binding.writeInt(id, rev, 0, 7));
                    assertEquals(UNCHANGED, binding.writeBatch(id, after.revision(), edits));
                    assertSame(after, view.snapshot());
                    assertFalse(subscription.isDirty());
                    assertEquals(APPLIED, binding.writeInt(id, after.revision(), 0, 7));
                    var next = view.snapshot();
                    assertEquals(7, c.state(integer).get());
                    assertEquals(7, next.getInt(0));
                    assertEquals(APPLIED, binding.writeFloat(id, next.revision(), 1, .5f));
                    var last = view.snapshot();
                    assertEquals(.5f, c.state(fraction).get());
                    assertEquals(.5f, last.getFloat(1));
                    subscription.replaceTracked(last, reads("index", "fraction"));
                    assertTrue(c.state(fraction).set(Float.intBitsToFloat(0x7fc00001)));
                    var nan = view.snapshot();
                    assertEquals(0x7fc00001, Float.floatToRawIntBits(nan.getFloat(1)));
                    assertTrue(subscription.isDirty());
                    assertFalse(c.state(fraction).set(Float.intBitsToFloat(0x7fc00001)));
                    assertSame(nan, view.snapshot());
                }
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
