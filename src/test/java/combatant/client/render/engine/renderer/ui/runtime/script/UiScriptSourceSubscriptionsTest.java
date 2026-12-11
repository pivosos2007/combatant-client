/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptSourceSubscriptionsTest {
    private static final UiScriptDataStore.Schema SCHEMA = new UiScriptDataStore.Schema(
            new UiScriptDataStore.Field("a", UiScriptDataStore.Kind.INT),
            new UiScriptDataStore.Field("b", UiScriptDataStore.Kind.INT),
            new UiScriptDataStore.Field("c", UiScriptDataStore.Kind.INT));

    private static OwnerScope scope(Class<?> type, OwnerScope.Lifetime lifetime) {
        return new OwnerScope(type, lifetime, () -> true);
    }

    private static UiScriptDataStore.Snapshot set(UiScriptSources.Registration source, int field, int value) {
        try (var update = source.begin(source.view().snapshot().revision())) {
            update.setInt(field, value);
            return update.commit();
        }
    }

    @Test
    void onlyChangedFieldsInvalidateAndUnchangedTransactionsDoNot() {
        try (var root = scope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT);
             var provider = scope(getClass(), OwnerScope.Lifetime.FEATURE);
             var document = scope(getClass(), OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(root);
            var source = UiScriptSources.register(provider, SCHEMA);
            var initial = source.view().snapshot();
            var a = source.view().subscribe(document, initial, 0, 0);
            var b = source.view().subscribe(document, initial, 1);
            var both = source.view().subscribe(document, initial, 1, 0);
            var empty = source.view().subscribe(document, initial);
            var first = set(source, 0, 1);
            assertTrue(a.isDirty()); assertFalse(b.isDirty()); assertTrue(both.isDirty()); assertFalse(empty.isDirty());
            a.replace(first, 0); both.replace(first, 0, 1);
            assertSame(first, set(source, 0, 1));
            try (var update = source.begin(first.revision())) {
                update.setInt(0, 2); update.setInt(0, 1);
                assertSame(first, update.commit());
            }
            assertFalse(a.isDirty()); assertFalse(both.isDirty());
            try (var update = source.begin(first.revision())) { update.setInt(0, 3); }
            assertFalse(a.isDirty());
            try (var update = source.begin(first.revision())) {
                update.remove(0); update.setNull(1); update.commit();
            }
            assertTrue(a.isDirty()); assertTrue(b.isDirty()); assertTrue(both.isDirty()); assertFalse(empty.isDirty());
        }
    }

    @Test
    void replacementUsesAcceptedSnapshotAndDoesNotLoseChangesDuringEvaluation() {
        try (var root = scope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT);
             var provider = scope(getClass(), OwnerScope.Lifetime.FEATURE);
             var document = scope(getClass(), OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(root);
            var source = UiScriptSources.register(provider, SCHEMA);
            var observed = source.view().snapshot();
            var subscription = source.view().subscribe(document, observed, 0);
            var first = set(source, 1, 7);
            assertFalse(subscription.isDirty());
            subscription.replace(observed, 1);
            assertTrue(subscription.isDirty());
            subscription.replace(first, 1);
            assertFalse(subscription.isDirty());
            set(source, 0, 9);
            assertFalse(subscription.isDirty());
            assertThrows(IllegalArgumentException.class, () -> subscription.replace(observed, 0));
            assertThrows(IndexOutOfBoundsException.class, () -> subscription.replace(first, 3));
            try (var foreign = new UiScriptDataStore(SCHEMA)) {
                assertThrows(IllegalArgumentException.class, () -> subscription.replace(foreign.snapshot(), 0));
            }
            var latest = set(source, 1, 8);
            assertTrue(subscription.isDirty());
            subscription.replace(latest, 2);
            assertFalse(subscription.isDirty());
            set(source, 1, 9);
            assertFalse(subscription.isDirty());
            set(source, 2, 1);
            assertTrue(subscription.isDirty());
        }
    }

    @Test
    void retirementAndDocumentDisposalDetachAllFieldLinks() {
        try (var root = scope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT);
             var provider = scope(getClass(), OwnerScope.Lifetime.FEATURE);
             var doc = scope(getClass(), OwnerScope.Lifetime.DOCUMENT);
             var other = scope(getClass(), OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(root);
            var source = UiScriptSources.register(provider, SCHEMA);
            var initial = source.view().snapshot();
            var a = source.view().subscribe(doc, initial, 0, 1);
            var b = source.view().subscribe(other, initial, 0);
            var empty = source.view().subscribe(other, initial);
            var c = source.view().subscribe(doc, initial, 0);
            a.close(); doc.close();
            set(source, 0, 1);
            assertFalse(a.isDirty()); assertFalse(c.isDirty()); assertTrue(b.isDirty());
            b.replace(source.view().snapshot(), 0);
            provider.close();
            assertTrue(b.isDirty()); assertTrue(empty.isDirty());
            assertThrows(IllegalStateException.class, () -> b.replace(initial, 0));
            try (var replacement = scope(getClass(), OwnerScope.Lifetime.FEATURE)) {
                var next = UiScriptSources.register(replacement, SCHEMA);
                assertThrows(IllegalArgumentException.class, () -> next.view().subscribe(other, initial, 0));
                var nextSubscription = next.view().subscribe(other, next.view().snapshot(), 0);
                set(next, 0, 1);
                assertTrue(nextSubscription.isDirty());
                assertTrue(b.isDirty());
            }
            other.close();
            assertFalse(b.isDirty()); assertFalse(empty.isDirty());
        }
    }

    @Test
    void inactiveSourceRejectsPublicationAndObservedUnavailabilityStaysDirty() {
        var enabled = new AtomicBoolean(true);
        try (var root = scope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT);
             var provider = new OwnerScope(getClass(), OwnerScope.Lifetime.FEATURE, enabled::get);
             var doc = scope(getClass(), OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(root);
            var source = UiScriptSources.register(provider, SCHEMA);
            var initial = source.view().snapshot();
            var subscription = source.view().subscribe(doc, initial, 0);
            try (var update = source.begin(0)) {
                update.setInt(0, 7);
                enabled.set(false);
                assertThrows(IllegalStateException.class, update::commit);
                enabled.set(true);
            }
            assertSame(initial, source.view().snapshot());
            assertFalse(subscription.isDirty());
            enabled.set(false);
            assertTrue(subscription.isDirty());
            enabled.set(true);
            assertTrue(subscription.isDirty());
            subscription.replace(initial, 0);
            assertFalse(subscription.isDirty());
        }
    }

    @Test
    void inactiveConsumerRetainsPendingChangesAndThreadChecksApply() throws InterruptedException {
        var enabled = new AtomicBoolean(true);
        try (var root = scope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT);
             var provider = scope(getClass(), OwnerScope.Lifetime.FEATURE);
             var doc = new OwnerScope(getClass(), OwnerScope.Lifetime.DOCUMENT, enabled::get)) {
            new UiScriptSources().start(root);
            var source = UiScriptSources.register(provider, SCHEMA);
            var initial = source.view().snapshot();
            var subscription = source.view().subscribe(doc, initial, 0);
            enabled.set(false);
            set(source, 0, 1);
            assertFalse(subscription.isDirty());
            enabled.set(true);
            assertTrue(subscription.isDirty());
            var error = new AtomicReference<Throwable>();
            Thread worker = new Thread(() -> {
                try {
                    assertThrows(IllegalStateException.class, subscription::isDirty);
                    assertThrows(IllegalStateException.class, () -> subscription.replace(initial, 0));
                    assertThrows(IllegalStateException.class, subscription::close);
                } catch (Throwable failure) { error.set(failure); }
            });
            worker.start(); worker.join();
            assertNull(error.get());
        }
    }

    private static List<UiScriptDependencies.Dependency> tracked(Object... paths) {
        return UiScriptDependencies.parse(List.of(paths));
    }

    private static UiScriptDependencies.Inputs inputs(UiScriptDataStore.Snapshot props, double time, float width) {
        return new UiScriptDependencies.Inputs(1, time, 0, width, 20, props);
    }

    @Test
    void compiledReadSetIsSchemaLocalAndDeduplicatesNestedPaths() {
        var paths = tracked(List.of("value", List.of("props", "c", "nested")),
                List.of("has", List.of("props", "a")), List.of("keys", List.of("props", "c")),
                List.of("value", List.of("props", "unknown")), List.of("value", List.of("time")));
        var compiled = UiScriptDependencies.fieldReadSet(SCHEMA, paths);
        assertArrayEquals(new int[]{0, 2}, compiled.fields);
        assertSame(compiled, UiScriptDependencies.fieldReadSet(SCHEMA, paths));
        assertEquals(1, compiled.context.size());
        var reversed = new UiScriptDataStore.Schema(schemaField("b"), schemaField("c"), schemaField("a"));
        assertArrayEquals(new int[]{1, 2}, UiScriptDependencies.fieldReadSet(reversed, paths).fields);
        assertArrayEquals(new int[]{0, 1, 2}, UiScriptDependencies.fieldReadSet(SCHEMA, null).fields);
        assertArrayEquals(new int[]{0, 1, 2}, UiScriptDependencies.fieldReadSet(SCHEMA,
                tracked(List.of("keys", List.of("props")))).fields);
        assertArrayEquals(new int[]{0, 1, 2}, UiScriptDependencies.fieldReadSet(SCHEMA,
                tracked(List.of("value", List.of()))).fields);
        assertArrayEquals(new int[0], UiScriptDependencies.fieldReadSet(SCHEMA, List.of()).fields);
    }

    private static UiScriptDataStore.Field schemaField(String name) {
        return new UiScriptDataStore.Field(name, UiScriptDataStore.Kind.INT);
    }

    @Test
    void compiledComparisonRetainsExactFallbackAndContextChecks() {
        var paths = tracked(List.of("value", List.of("props", "a")), List.of("value", List.of("width")),
                List.of("value", List.of("time")));
        try (var root = scope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT);
             var provider = scope(getClass(), OwnerScope.Lifetime.FEATURE)) {
            new UiScriptSources().start(root);
            var source = UiScriptSources.register(provider, SCHEMA);
            var first = set(source, 0, 7);
            var unrelated = set(source, 1, 2);
            var baseline = inputs(first, 1, 10);
            assertTrue(UiScriptDependencies.equivalent(paths, baseline, inputs(unrelated, 1, 10)));
            assertFalse(UiScriptDependencies.equivalent(paths, baseline, inputs(unrelated, 2, 10)));
            assertFalse(UiScriptDependencies.equivalent(paths, baseline, inputs(unrelated, 1, 11)));
            var changed = set(source, 0, 8);
            assertFalse(UiScriptDependencies.equivalent(paths, baseline, inputs(changed, 1, 10)));
            var restored = set(source, 0, 7);
            assertTrue(UiScriptDependencies.equivalent(paths, baseline, inputs(restored, 1, 10)));
            try (var foreign = new UiScriptDataStore(SCHEMA)) {
                try (var update = foreign.begin(0)) {
                    update.setInt(0, 9); update.commit();
                }
                assertFalse(UiScriptDependencies.equivalent(paths, baseline, inputs(foreign.snapshot(), 1, 10)));
            }
        }
    }

    @Test
    void trackedReplacementUsesTheEvaluatedSnapshotAndBranchReadSet() {
        try (var root = scope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT);
             var provider = scope(getClass(), OwnerScope.Lifetime.FEATURE);
             var doc = scope(getClass(), OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(root);
            var source = UiScriptSources.register(provider, SCHEMA);
            var a = tracked(List.of("value", List.of("props", "a")));
            var b = tracked(List.of("has", List.of("props", "b")));
            var observed = source.view().snapshot();
            var subscription = source.view().subscribeTracked(doc, observed, a);
            var newer = set(source, 1, 5);
            assertFalse(subscription.isDirty());
            subscription.replaceTracked(observed, b);
            assertTrue(subscription.isDirty());
            subscription.replaceTracked(newer, b);
            assertFalse(subscription.isDirty());
            set(source, 0, 3);
            assertFalse(subscription.isDirty());
            try (var update = source.begin(source.view().snapshot().revision())) {
                update.remove(1); update.commit();
            }
            assertTrue(subscription.isDirty());
            var broad = source.view().subscribeTracked(doc, source.view().snapshot(), null);
            var clockOnly = source.view().subscribeTracked(doc, source.view().snapshot(),
                    tracked(List.of("value", List.of("time"))));
            set(source, 2, 3);
            assertTrue(broad.isDirty()); assertFalse(clockOnly.isDirty());
            provider.close();
            assertTrue(clockOnly.isDirty());
        }
    }


    @Test
    void runtimeManagedLinksCanRetireWithoutClosingTheirDocumentOwner() {
        try (var root = scope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT);
             var provider = scope(getClass(), OwnerScope.Lifetime.FEATURE);
             var document = scope(getClass(), OwnerScope.Lifetime.DOCUMENT)) {
            new UiScriptSources().start(root);
            var source = UiScriptSources.register(provider, SCHEMA);
            var initial = source.view().snapshot();
            var runtime = source.view().subscribeRuntime(document, initial, new int[]{0});
            var independent = source.view().subscribe(document, initial, 0);
            runtime.close();
            set(source, 0, 1);
            assertFalse(runtime.isDirty());
            assertTrue(independent.isDirty());
            var current = source.view().snapshot();
            try (var rebound = source.view().subscribeRuntime(document, current, new int[]{1})) {
                set(source, 0, 2);
                assertFalse(rebound.isDirty());
                set(source, 1, 1);
                assertTrue(rebound.isDirty());
            }
            assertTrue(document.isActive());
        }
    }

}
