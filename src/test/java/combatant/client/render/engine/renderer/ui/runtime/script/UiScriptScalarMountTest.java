/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import combatant.client.runtime.OwnerScope;
import combatant.client.render.engine.text.TextRenderer;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression.*;
import static combatant.client.render.engine.renderer.ui.runtime.script.UiMountedState.WriteResult.APPLIED;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptScalarMountTest {
    private static final String KEY = "@component:3:Row:1:a:";
    private static final String OTHER = "@component:3:Row:1:b:";
    private static final UiMountedState.Definition STATE = new UiMountedState.Definition(
            new UiMountedState.DoubleField("value", UiComponentIdentity.doubleState(.2)),
            new UiMountedState.BooleanField("useNative", UiComponentIdentity.booleanState(true)),
            new UiMountedState.BooleanField("alternate", UiComponentIdentity.booleanState(false)));

    private static Map<String, Object> descriptor(double multiplier) {
        return Map.of("destination", "runtimeOpacity", "inputs", List.of(List.of(0, "scalar")),
                "instructions", List.of(List.of(INPUT, 0, -1, -1, 0, "scalar"),
                        List.of(CONSTANT, -1, -1, -1, multiplier, "scalar"),
                        List.of(MULTIPLY, 0, 1, -1, 0, "scalar")));
    }

    private static UiNodeSpec root(String key, String type, Map<String, Object> meta) {
        return new UiScriptObjectConverter().convert(Map.of("key", key, "type", type,
                "props", Map.of("runtimeOpacity", 1), "meta", meta));
    }

    private static UiScriptRenderResult result(UiNodeSpec root, long revision) {
        return UiScriptRenderResult.ok(root).withPublication(new UiScriptRenderResult.Publication(1, 1, revision - 1, revision));
    }

    private static OwnerScope sources() {
        var owner = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
        new UiScriptSources().start(owner);
        return owner;
    }

    private static UiScriptScalarMount authorizeFixture(UiScriptScalarMount set) {
        if (set != null && set.pending()) assertTrue(set.authorizePendingSnapshot(set.source().snapshot()));
        return set;
    }

    @Test void converterNormalizesOnlyDeclaredSlotAndRejectsBadMetadata() {
        var spec = root(KEY, "shape", Map.of("nativeScalar", descriptor(2)));
        assertInstanceOf(Float.class, spec.props().get("runtimeOpacity"));
        assertEquals(UiScriptScalarDeclaration.decode(descriptor(2)),
                UiScriptScalarDeclaration.decodeMetadata(spec.metadata()));
        assertInstanceOf(Integer.class, root(KEY, "shape", Map.of()).props().get("runtimeOpacity"));
        assertThrows(IllegalArgumentException.class, () -> root(KEY, "shape", Map.of("nativeScalar", "bad")));
        assertThrows(IllegalArgumentException.class, () -> new UiScriptObjectConverter().convert(Map.of(
                "type", "shape", "meta", Map.of("nativeScalar", descriptor(2)))));
        var nested = Map.of("type", "shape", "props", Map.of("runtimeOpacity", 1),
                "meta", Map.of("nativeScalar", descriptor(2)));
        assertThrows(IllegalArgumentException.class, () -> new UiScriptObjectConverter().convert(List.of(nested)));
        assertThrows(IllegalArgumentException.class, () -> new UiScriptObjectConverter().convert(Map.of(
                "type", "panel", "children", List.of(nested))));
    }

    private static Map<String, Object> authoredRow(String key, boolean nativeScalar) {
        return Map.of("key", key, "type", "shape", "props", Map.of("runtimeOpacity", 1),
                "meta", nativeScalar ? Map.of("nativeScalar", descriptor(2)) : Map.of());
    }

    @SafeVarargs
    private static UiNodeSpec nestedDocument(String wrapper, Map<String, Object>... rows) {
        return new UiScriptObjectConverter().convert(Map.of("key", wrapper, "type", "panel", "children", List.of(rows)));
    }

    @Test void decodedNestedSingletonUsesExactMountedSourceAndRetiresAfterAck() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                var target = runtime.root().children().getFirst();
                var mounted = STATE.bind(target.componentIdentities().getFirst());
                var other = STATE.bind(runtime.root().children().get(1).componentIdentities().getFirst());
                var initial = result(nestedDocument("wrapper", authoredRow(OTHER, false), authoredRow(KEY, true)), 1);
                assertInstanceOf(Float.class, initial.root().children().get(1).props().get("runtimeOpacity"));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepare(null, runtime, other.view(), initial, true));
                var mount = authorizeFixture(UiScriptScalarMount.prepare(null, runtime, mounted.view(), initial, true));
                runtime.setTree(initial.root());
                assertTrue(mount.matches(initial.publication(), mounted, UiScriptScalarDeclaration.decode(descriptor(2))));
                var writer = mount.mount(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                assertSame(target, runtime.root().children().get(1));
                assertEquals(.4f, target.props().number("runtimeOpacity", -1));
                assertEquals(1f, runtime.root().children().getFirst().props().number("runtimeOpacity", -1));
                var removal = result(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)), 2);
                var next = authorizeFixture(UiScriptScalarMount.prepare(mount, runtime, mounted.view(), removal, true));
                runtime.setTree(removal.root());
                mount.retireAfterCommit(next, runtime, removal.root());
                assertTrue(writer.isActive());
                next.mount(runtime);
                assertFalse(writer.isActive());
                assertEquals(1f, target.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void detachedNestedIngressRejectsSecondSourceAndReplacedAncestorBeforeTreeMutation() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                var mounted = STATE.bind(runtime.root().children().getFirst().componentIdentities().getFirst());
                long before = runtime.treeRevision();
                var both = result(nestedDocument("wrapper", authoredRow(KEY, true), authoredRow(OTHER, true)), 1);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepare(null, runtime, mounted.view(), both, true));
                var replaced = result(nestedDocument("different", authoredRow(KEY, true)), 2);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepare(null, runtime, mounted.view(), replaced, true));
                var valid = result(nestedDocument("wrapper", authoredRow(KEY, true)), 3);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepare(null, runtime, mounted.view(), valid, false));
                assertEquals(before, runtime.treeRevision());
            } finally { runtime.releaseDocument(); }
        }
    }

    private static UiScriptScalarMount.SourceAuthorization authorize(UiScriptRenderResult result, String key, UiMountedState.Binding owner) {
        return new UiScriptScalarMount.SourceAuthorization(result.publication(), List.of(key), owner.view(), owner.view().snapshot());
    }

    @Test void authorizedDetachedDocumentMountsAndRemovesIndependentSources() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var initial = result(nestedDocument("wrapper", authoredRow(KEY, true), authoredRow(OTHER, true)), 1);
                var sets = UiScriptScalarMount.prepareAuthorizedDocument(List.of(), runtime, initial, true,
                        List.of(authorize(initial, OTHER, bm), authorize(initial, KEY, am)));
                runtime.setTree(initial.root());
                var writers = UiScriptScalarMount.mountDocument(runtime, initial.publication(), sets);
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(.4f, b.props().number("runtimeOpacity", -1));
                var next = result(nestedDocument("wrapper", authoredRow(OTHER, true), authoredRow(KEY, false)), 2);
                var grants = List.of(authorize(next, KEY, am), authorize(next, OTHER, bm));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareAuthorizedDocument(
                        sets, runtime, next, true, List.of(authorize(next, OTHER, bm))));
                var prepared = UiScriptScalarMount.prepareAuthorizedDocument(sets, runtime, next, true, grants);
                runtime.setTree(next.root());
                UiScriptScalarMount.retireDocumentAfterCommit(sets, prepared, runtime, next.root());
                assertTrue(writers.getFirst().getFirst().isActive());
                var after = UiScriptScalarMount.mountDocument(runtime, next.publication(), prepared);
                assertSame(writers.getLast().getFirst(), after.getFirst().getFirst());
                assertTrue(after.getLast().isEmpty());
                assertFalse(writers.getFirst().getFirst().isActive());
                assertEquals(1f, a.props().number("runtimeOpacity", -1));
                assertSame(b, runtime.root().children().getFirst());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void revokedPublicationRollsBackMixedStagedScalarReceipts() {
        guardedMixedScalarAdmission(false);
    }

    @Test void throwingFinalAdmissionRollsBackMixedScalarReceipts() {
        guardedMixedScalarAdmission(true);
    }

    private void guardedMixedScalarAdmission(boolean throwing) {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String third = "@component:3:Row:1:c:";
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false),
                        authoredRow(OTHER, false), authoredRow(third, false)));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().get(1);
                var c = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var cm = STATE.bind(c.componentIdentities().getFirst());
                var initial = result(nestedDocument("wrapper", authoredRow(KEY, true),
                        authoredRow(OTHER, true), authoredRow(third, false)), 1);
                var first = UiScriptScalarMount.prepareAuthorizedDocument(List.of(), runtime, initial, true,
                        List.of(authorize(initial, KEY, am), authorize(initial, OTHER, bm)));
                runtime.setTree(initial.root());
                var writers = UiScriptScalarMount.mountDocument(runtime, initial.publication(), first);
                var oldA = writers.getFirst().getFirst();
                var oldB = writers.getLast().getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                var changed = Map.<String, Object>of("key", KEY, "type", "shape",
                        "props", Map.of("runtimeOpacity", 1), "meta", Map.of("nativeScalar", descriptor(3)));
                var candidate = result(nestedDocument("wrapper", changed, authoredRow(OTHER, false),
                        authoredRow(third, true)), 2);
                var prepared = UiScriptScalarMount.prepareAuthorizedDocument(first, runtime, candidate, true,
                        List.of(authorize(candidate, KEY, am), authorize(candidate, OTHER, bm),
                                authorize(candidate, third, cm)));
                runtime.setTree(candidate.root());
                UiScriptScalarMount.retireDocumentAfterCommit(first, prepared, runtime, candidate.root());
                long tree = runtime.treeRevision();
                var checks = new java.util.concurrent.atomic.AtomicInteger();
                var declaration = UiScriptScalarDeclaration.decode(descriptor(2));
                var injected = new IllegalStateException("injected admission failure");
                var failure = assertThrows(IllegalStateException.class,
                        () -> UiScriptScalarMount.mountDocument(runtime, candidate.publication(), prepared, () -> {
                            checks.incrementAndGet();
                            assertTrue(oldA.isActive());
                            assertTrue(oldB.isActive());
                            // The addition is staged by this point, but is not yet a committed receipt.
                            assertThrows(IllegalArgumentException.class, () -> cm.requireNewDetachedScalar(declaration));
                            if (throwing) throw injected;
                            return false;
                        }));
                if (throwing) assertSame(injected, failure);
                else assertInstanceOf(UiScriptScalarMount.PublicationRevoked.class, failure);
                assertEquals(1, checks.get());
                assertEquals(tree, runtime.treeRevision());
                assertTrue(oldA.isActive());
                assertTrue(oldB.isActive());
                assertDoesNotThrow(() -> cm.requireNewDetachedScalar(declaration));
                assertTrue(prepared.stream().noneMatch(UiScriptScalarMount::settled));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(.4f, b.props().number("runtimeOpacity", -1));
                assertEquals(1f, c.props().number("runtimeOpacity", -1));

                var retry = result(candidate.root(), 3);
                var next = UiScriptScalarMount.prepareAuthorizedDocument(prepared, runtime, retry, true,
                        List.of(authorize(retry, KEY, am), authorize(retry, OTHER, bm), authorize(retry, third, cm)));
                runtime.setTree(retry.root());
                UiScriptScalarMount.retireDocumentAfterCommit(prepared, next, runtime, retry.root());
                UiScriptScalarMount.mountDocument(runtime, retry.publication(), next, () -> true);
                runtime.layout(null, 0, 0, 100, 100);
                assertFalse(oldA.isActive());
                assertFalse(oldB.isActive());
                assertEquals(.6f, a.props().number("runtimeOpacity", -1), 0.00001f);
                assertEquals(1f, b.props().number("runtimeOpacity", -1));
                assertEquals(.4f, c.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void authorizedDetachedDocumentRejectsMissingForeignDuplicateAndStaleSources() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                var am = STATE.bind(runtime.root().children().getFirst().componentIdentities().getFirst());
                var bm = STATE.bind(runtime.root().children().getLast().componentIdentities().getFirst());
                var next = result(nestedDocument("wrapper", authoredRow(KEY, true), authoredRow(OTHER, true)), 1);
                var a = authorize(next, KEY, am);
                var b = authorize(next, OTHER, bm);
                long before = runtime.treeRevision();
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareAuthorizedDocument(
                        List.of(), runtime, next, true, List.of(a)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareAuthorizedDocument(
                        List.of(), runtime, next, true, List.of(a, authorize(next, OTHER, am))));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareAuthorizedDocument(
                        List.of(), runtime, next, true, List.of(a, b, b)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareAuthorizedDocument(
                        List.of(), runtime, result(next.root(), 2), true, List.of(a, b)));
                assertEquals(APPLIED, bm.writeDouble(bm.instanceId(), b.observed().revision(), 0, .45));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareAuthorizedDocument(
                        List.of(), runtime, next, true, List.of(a, b)));
                assertEquals(before, runtime.treeRevision());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void authorizedDetachedDocumentRejectsSourceChangedBetweenPrepareAndAck() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                var am = STATE.bind(runtime.root().children().getFirst().componentIdentities().getFirst());
                var bm = STATE.bind(runtime.root().children().getLast().componentIdentities().getFirst());
                var initial = result(nestedDocument("wrapper", authoredRow(KEY, true), authoredRow(OTHER, true)), 1);
                var a = authorize(initial, KEY, am);
                var b = authorize(initial, OTHER, bm);
                var sets = UiScriptScalarMount.prepareAuthorizedDocument(List.of(), runtime, initial, true, List.of(a, b));
                runtime.setTree(initial.root());
                assertEquals(APPLIED, bm.writeDouble(bm.instanceId(), b.observed().revision(), 0, .45));
                assertThrows(IllegalStateException.class, () -> UiScriptScalarMount.mountDocument(runtime, initial.publication(), sets));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(1f, runtime.root().children().getFirst().props().number("runtimeOpacity", -1));
                assertEquals(1f, runtime.root().children().getLast().props().number("runtimeOpacity", -1));
                assertFalse(sets.getFirst().pending());
                assertFalse(sets.getLast().pending());
                var retry = result(initial.root(), 2);
                var next = UiScriptScalarMount.prepareAuthorizedDocument(sets, runtime, retry, true,
                        List.of(authorize(retry, KEY, am), authorize(retry, OTHER, bm)));
                runtime.setTree(retry.root());
                UiScriptScalarMount.retireDocumentAfterCommit(sets, next, runtime, retry.root());
                assertEquals(2, UiScriptScalarMount.mountDocument(runtime, retry.publication(), next).size());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, runtime.root().children().getFirst().props().number("runtimeOpacity", -1));
                assertEquals(.9f, runtime.root().children().getLast().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void supersededFirstAdmissionCannotConsumeLateAckOnRetainedComponents() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                var left = runtime.root().children().getFirst();
                var right = runtime.root().children().getLast();
                var am = STATE.bind(left.componentIdentities().getFirst());
                var bm = STATE.bind(right.componentIdentities().getFirst());
                var initial = result(nestedDocument("wrapper", authoredRow(KEY, true), authoredRow(OTHER, true)), 1);
                var first = UiScriptScalarMount.prepareAuthorizedDocument(List.of(), runtime, initial, true,
                        List.of(authorize(initial, KEY, am), authorize(initial, OTHER, bm)));
                runtime.setTree(initial.root());
                assertTrue(first.stream().allMatch(UiScriptScalarMount::pending));
                var retry = result(nestedDocument("wrapper", authoredRow(OTHER, true), authoredRow(KEY, true)), 2);
                var next = UiScriptScalarMount.prepareAuthorizedDocument(first, runtime, retry, true,
                        List.of(authorize(retry, KEY, am), authorize(retry, OTHER, bm)));
                runtime.setTree(retry.root());
                UiScriptScalarMount.retireDocumentAfterCommit(first, next, runtime, retry.root());
                assertFalse(first.stream().anyMatch(UiScriptScalarMount::pending));
                assertTrue(next.stream().allMatch(UiScriptScalarMount::pending));
                assertThrows(IllegalStateException.class, () -> UiScriptScalarMount.mountDocument(
                        runtime, initial.publication(), first));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(1f, left.props().number("runtimeOpacity", -1));
                assertEquals(1f, right.props().number("runtimeOpacity", -1));
                assertSame(left, runtime.root().children().getLast());
                assertSame(right, runtime.root().children().getFirst());
                var writers = UiScriptScalarMount.mountDocument(runtime, retry.publication(), next);
                assertEquals(2, writers.size());
                assertTrue(writers.stream().allMatch(group -> group.getFirst().isActive()));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, left.props().number("runtimeOpacity", -1));
                assertEquals(.4f, right.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void admissionIsBoundToExactResultAndRetainsWriterAcrossCompatibleRootReplacement() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(root(KEY, "shape", Map.of()));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var first = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(2))), 1);
                var mount = authorizeFixture(UiScriptScalarMount.prepare(null, runtime, mounted.view(), first, true));
                assertTrue(mount.pending());
                assertFalse(mount.matches(first.publication(), mounted, UiScriptScalarDeclaration.decode(descriptor(3))));
                assertFalse(mount.matches(result(first.root(), 2).publication(), mounted, UiScriptScalarDeclaration.decode(descriptor(2))));
                assertTrue(mount.matches(first.publication(), mounted, UiScriptScalarDeclaration.decode(descriptor(2))));
                // The cached runtime commits the root and waits for ACK before calling mount.
                runtime.setTree(first.root());
                var writer = mount.mount(runtime);
                assertFalse(mount.pending());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                var observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .35));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
                var second = result(root(KEY, "image", Map.of("nativeScalar", descriptor(2))), 2);
                var next = authorizeFixture(UiScriptScalarMount.prepare(mount, runtime, mounted.view(), second, true));
                runtime.setTree(second.root());
                assertFalse(next.pending());
                assertSame(writer, next.mount(runtime));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void replacementWaitsForAckAndRemovalRestoresAuthoredFallback() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(root(KEY, "shape", Map.of()));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var first = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(2))), 1);
                var mount = authorizeFixture(UiScriptScalarMount.prepare(null, runtime, mounted.view(), first, true));
                runtime.setTree(first.root());
                var writer = mount.mount(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                var changed = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(3))), 2);
                var next = authorizeFixture(UiScriptScalarMount.prepare(mount, runtime, mounted.view(), changed, true));
                assertTrue(writer.isActive());
                assertTrue(next.pending());
                runtime.setTree(changed.root());
                mount.retireAfterCommit(next, runtime, changed.root());
                assertTrue(writer.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                var successor = next.mount(runtime);
                assertFalse(writer.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.6f, runtime.root().props().number("runtimeOpacity", -1));
                var removal = result(root(KEY, "shape", Map.of()), 3);
                var removing = authorizeFixture(UiScriptScalarMount.prepare(next, runtime, mounted.view(), removal, true));
                assertTrue(removing.pending());
                assertTrue(successor.isActive());
                runtime.setTree(removal.root());
                next.retireAfterCommit(removing, runtime, removal.root());
                assertTrue(successor.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.6f, runtime.root().props().number("runtimeOpacity", -1));
                assertNull(removing.mount(runtime));
                assertFalse(removing.retainsRoot(runtime));
                assertFalse(successor.isActive());
                var observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .35));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(1f, runtime.root().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void repeatedReplacementDoesNotConsumeRetainedCellsOrSubscriptionCapacity() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(root(KEY, "shape", Map.of()));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                UiScriptScalarMount previous = null;
                combatant.client.render.engine.renderer.ui.runtime.core.UiComponentFloatBinding oldWriter = null;
                for (int i = 0; i < 300; i++) {
                    int factor = i % 2 + 2;
                    var publication = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(factor))), i + 1);
                    var next = authorizeFixture(UiScriptScalarMount.prepare(previous, runtime, mounted.view(), publication, true));
                    runtime.setTree(publication.root());
                    if (previous != null) previous.retireAfterCommit(next, runtime, publication.root());
                    if (oldWriter != null) assertTrue(oldWriter.isActive());
                    var successor = next.mount(runtime);
                    if (oldWriter != null) assertFalse(oldWriter.isActive());
                    oldWriter = successor;
                    runtime.layout(null, 0, 0, 100, 100);
                    assertEquals((float) (.2 * factor), runtime.root().props().number("runtimeOpacity", -1));
                    previous = next;
                }
                runtime.setTree(null);
                assertFalse(oldWriter.isActive());
                assertNull(mounted.view().mountedBinding());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void rejectedAckCarriesLastLiveReceiptIntoNextPublication() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(root(KEY, "shape", Map.of()));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var first = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(2))), 1);
                var active = authorizeFixture(UiScriptScalarMount.prepare(null, runtime, mounted.view(), first, true));
                runtime.setTree(first.root());
                var writer = active.mount(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                var changed = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(3))), 2);
                var rejected = authorizeFixture(UiScriptScalarMount.prepare(active, runtime, mounted.view(), changed, true));
                runtime.setTree(changed.root());
                active.retireAfterCommit(rejected, runtime, changed.root());
                rejected.reject();
                assertThrows(IllegalStateException.class, () -> rejected.mount(runtime));
                var observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .35));
                runtime.layout(null, 0, 0, 100, 100);
                assertTrue(writer.isActive());
                assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
                var retry = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(1))), 3);
                var next = authorizeFixture(UiScriptScalarMount.prepare(rejected, runtime, mounted.view(), retry, true));
                runtime.setTree(retry.root());
                rejected.retireAfterCommit(next, runtime, retry.root());
                assertTrue(writer.isActive());
                var successor = next.mount(runtime);
                assertFalse(writer.isActive());
                assertTrue(successor.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.35f, runtime.root().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void failedAcknowledgedReplacementKeepsOldReceiptUntilLaterPublication() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(root(KEY, "shape", Map.of()));
                var component = runtime.root().componentIdentities().getFirst();
                var mounted = STATE.bind(component);
                var first = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(2))), 1);
                var active = authorizeFixture(UiScriptScalarMount.prepare(null, runtime, mounted.view(), first, true));
                runtime.setTree(first.root());
                var writer = active.mount(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                var changed = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(3))), 2);
                var next = authorizeFixture(UiScriptScalarMount.prepare(active, runtime, mounted.view(), changed, true));
                runtime.setTree(changed.root());
                active.retireAfterCommit(next, runtime, changed.root());
                try (var blocked = new OwnerScope(UiScriptScalarMountTest.class,
                        OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                    var cell = component.state(UiComponentIdentity.doubleState(1));
                    for (int i = 0; i < 255; i++) cell.subscribe(blocked);
                    assertThrows(IllegalStateException.class, () -> next.mount(runtime));
                    assertTrue(writer.isActive());
                    runtime.layout(null, 0, 0, 100, 100);
                    assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                }
                assertThrows(IllegalStateException.class, () -> next.mount(runtime));
                var removal = result(root(KEY, "shape", Map.of()), 3);
                var removing = authorizeFixture(UiScriptScalarMount.prepare(next, runtime, mounted.view(), removal, true));
                runtime.setTree(removal.root());
                next.retireAfterCommit(removing, runtime, removal.root());
                assertTrue(writer.isActive());
                assertNull(removing.mount(runtime));
                assertFalse(writer.isActive());
                assertEquals(1f, runtime.root().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void rejectedRemovalKeepsWriterAndItsLatestValueUntilAcknowledgedRetry() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(root(KEY, "shape", Map.of()));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var first = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(2))), 1);
                var active = authorizeFixture(UiScriptScalarMount.prepare(null, runtime, mounted.view(), first, true));
                runtime.setTree(first.root());
                var writer = active.mount(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                var removal = result(root(KEY, "shape", Map.of()), 2);
                var rejected = authorizeFixture(UiScriptScalarMount.prepare(active, runtime, mounted.view(), removal, true));
                runtime.setTree(removal.root());
                active.retireAfterCommit(rejected, runtime, removal.root());
                rejected.reject();
                assertThrows(IllegalStateException.class, () -> rejected.mount(runtime));
                assertFalse(rejected.matches(removal.publication(), mounted, UiScriptScalarDeclaration.decode(descriptor(2))));
                var observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .35));
                runtime.layout(null, 0, 0, 100, 100);
                assertTrue(writer.isActive());
                assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
                var retry = result(root(KEY, "shape", Map.of()), 3);
                var removing = authorizeFixture(UiScriptScalarMount.prepare(rejected, runtime, mounted.view(), retry, true));
                runtime.setTree(retry.root());
                rejected.retireAfterCommit(removing, runtime, retry.root());
                assertTrue(writer.isActive());
                assertNull(removing.mount(runtime));
                assertFalse(writer.isActive());
                assertEquals(1f, runtime.root().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void removalWithoutFiniteFallbackIsRejectedBeforeTreeMutation() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(root(KEY, "shape", Map.of()));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var first = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(2))), 1);
                var active = authorizeFixture(UiScriptScalarMount.prepare(null, runtime, mounted.view(), first, true));
                runtime.setTree(first.root());
                var writer = active.mount(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                var missing = result(new UiScriptObjectConverter().convert(Map.of("key", KEY, "type", "shape")), 2);
                assertThrows(IllegalArgumentException.class,
                        () -> UiScriptScalarMount.prepare(active, runtime, mounted.view(), missing, true));
                assertTrue(writer.isActive());
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void invalidReplacementPreflightLeavesOldWriterLive() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(root(KEY, "shape", Map.of()));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var first = result(root(KEY, "shape", Map.of("nativeScalar", descriptor(2))), 1);
                var mount = authorizeFixture(UiScriptScalarMount.prepare(null, runtime, mounted.view(), first, true));
                runtime.setTree(first.root());
                var writer = mount.mount(runtime);
                var invalid = Map.of("destination", "runtimeOpacity", "inputs", List.of(List.of(1, "scalar")),
                        "instructions", List.of(List.of(INPUT, 0, -1, -1, 0, "scalar")));
                var bad = result(root(KEY, "shape", Map.of("nativeScalar", invalid)), 2);
                assertThrows(IllegalArgumentException.class,
                        () -> UiScriptScalarMount.prepare(mount, runtime, mounted.view(), bad, true));
                assertTrue(writer.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void directWriterCannotBeAdoptedByAnEqualDetachedPublication() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var declaration = UiScriptScalarDeclaration.decode(descriptor(2));
                runtime.setTree(root(KEY, "shape", Map.of("nativeScalar", descriptor(2))));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var direct = mounted.bindDetachedScalar(runtime, declaration);
                var next = result(root(KEY, "image", Map.of("nativeScalar", descriptor(2))), 1);
                var before = runtime.root();
                assertThrows(IllegalArgumentException.class,
                        () -> UiScriptScalarMount.prepare(null, runtime, mounted.view(), next, true));
                assertSame(before, runtime.root());
                assertTrue(direct.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void ordinaryNativeBindingConflictIsRejectedBeforeScriptTreeReconciliation() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(root(KEY, "shape", Map.of("nativeScalar", descriptor(2))));
                var component = runtime.root().componentIdentities().getFirst();
                var mounted = STATE.bind(component);
                var nativeSource = UiComponentIdentity.doubleState(.7);
                var writer = runtime.bindComponentScalar(component, nativeSource,
                        combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.RUNTIME_OPACITY);
                var next = result(root(KEY, "image", Map.of("nativeScalar", descriptor(2))), 1);
                var before = runtime.root();
                assertThrows(IllegalArgumentException.class,
                        () -> UiScriptScalarMount.prepare(null, runtime, mounted.view(), next, true));
                assertSame(before, runtime.root());
                assertTrue(writer.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.7f, before.props().number("runtimeOpacity", -1));
                writer.close();
                assertTrue(UiScriptScalarMount.prepare(null, runtime, mounted.view(), next, true).pending());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void speculativeForeignAndNonTrackedRootsDoNotAdmit() {
        try (var services = sources()) {
            var runtime = new UiRuntime(); var foreign = new UiRuntime();
            try {
                runtime.setTree(root(KEY, "shape", Map.of()));
                foreign.setTree(root(KEY, "shape", Map.of()));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var spec = root(KEY, "shape", Map.of("nativeScalar", descriptor(2)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepare(null, runtime,
                        mounted.view(), UiScriptRenderResult.ok(spec), true));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepare(null, foreign,
                        mounted.view(), result(spec, 1), true));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepare(null, runtime,
                        mounted.view(), result(spec, 1), false));
                assertNull(UiScriptScalarMount.prepare(null, runtime, mounted.view(), result(root(KEY, "shape", Map.of()), 1), true));
            } finally { foreign.releaseDocument(); runtime.releaseDocument(); }
        }
    }

    private static UiNodeSpec nativeLeaf(String key) {
        return UiNodeSpec.fromDetachedSnapshot(key, UiNodeType.SHAPE,
                UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", 1f, "intrinsicWidth", 1f)),
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
    }

    @Test void retiringMountedSourceRevokesDetachedWritersButKeepsIndependentNativeBindings() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(detachedBranch("document", nativeLeaf(KEY), nativeLeaf(OTHER)));
                var target = runtime.root().children().getFirst();
                var component = target.componentIdentities().getFirst();
                var sourceKey = UiComponentIdentity.doubleState(.2);
                var definition = new UiMountedState.Definition(new UiMountedState.DoubleField("value", sourceKey));
                var mounted = definition.bind(component);
                var previous = UiScriptScalarDeclaration.decode(descriptor(2));
                var next = UiScriptScalarDeclaration.decode(descriptor(3));
                var writer = mounted.bindDetachedScalar(runtime, "fade", previous);
                var independent = runtime.root().children().getLast();
                var independentComponent = independent.componentIdentities().getFirst();
                var nativeKey = UiComponentIdentity.doubleState(.4);
                var nativeWriter = runtime.bindComponentScalar(independentComponent, nativeKey,
                        combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty.RUNTIME_OPACITY);
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, target.props().number("runtimeOpacity", -1));
                try (var reservation = mounted.reserveDetachedReplacement(runtime, "fade", previous, writer, next)) {
                    reservation.prepareCommit();
                    var observed = mounted.view().snapshot();
                    services.close();
                    assertTrue(component.acceptsInput());
                    assertNull(mounted.view().snapshot());
                    assertNull(mounted.view().mountedBinding());
                    assertFalse(writer.isActive());
                    assertFalse(mounted.ownsDetachedScalar(runtime, "fade", previous, writer));
                    assertThrows(IllegalStateException.class, reservation::commit);
                    assertEquals(UiMountedState.WriteResult.INACTIVE,
                            mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .35));
                    assertTrue(nativeWriter.isActive());
                    component.state(sourceKey).set(.35);
                    independentComponent.state(nativeKey).set(.6);
                    runtime.layout(null, 0, 0, 100, 100);
                    assertEquals(.4f, target.props().number("runtimeOpacity", -1));
                    assertEquals(.6f, independent.props().number("runtimeOpacity", -1));
                }
                assertThrows(IllegalStateException.class,
                        () -> mounted.bindDetachedScalar(runtime, "fade", next));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void scopedOutputsArePreservedInsideReconciliationAndRollbackRestoresStorage() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(detachedBranch("document", nativeLeaf(KEY), nativeLeaf(OTHER)));
                var originalRoot = runtime.root();
                var left = originalRoot.children().getFirst();
                var right = originalRoot.children().getLast();
                var lm = STATE.bind(left.componentIdentities().getFirst());
                var rm = STATE.bind(right.componentIdentities().getFirst());
                var lw = lm.bindDetachedScalar(runtime, "fade", UiScriptScalarDeclaration.decode(descriptor(2)));
                var rw = rm.bindDetachedScalar(runtime, "fade", UiScriptScalarDeclaration.decode(descriptor(3)));
                var widthWriter = lm.bindDetachedScalar(runtime, "size", width(24));
                runtime.layout(null, 0, 0, 100, 100);
                var leftStorage = left.props();
                var rightStorage = right.props();
                long revision = runtime.treeRevision();
                long layoutRevision = runtime.layoutRevision();
                long programRevision = runtime.renderProgramRevision();
                var leftSpec = UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.SHAPE,
                        UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", .9f, "intrinsicWidth", 2f)),
                        UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
                var rightSpec = UiNodeSpec.fromDetachedSnapshot(OTHER, UiNodeType.IMAGE,
                        UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", .8f)),
                        UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
                var candidate = detachedBranch("document", rightSpec, leftSpec);
                var reconciler = new combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler();
                try (var transaction = reconciler.begin(originalRoot, candidate)) {
                    var next = transaction.root();
                    assertSame(left, next.children().getLast());
                    assertNotSame(right, next.children().getFirst());
                    assertSame(right.componentIdentities().getFirst(), next.children().getFirst().componentIdentities().getFirst());
                    assertEquals(.4f, left.props().number("runtimeOpacity", -1));
                    assertEquals(.6f, next.children().getFirst().props().number("runtimeOpacity", -1));
                    assertEquals(24f, left.props().number("intrinsicWidth", -1));
                    assertNotSame(leftStorage, left.props());
                    // Closing without commit must restore the exact live storage and child order.
                }
                assertSame(originalRoot, runtime.root());
                assertSame(left, originalRoot.children().getFirst());
                assertSame(right, originalRoot.children().getLast());
                assertSame(leftStorage, left.props());
                assertSame(rightStorage, right.props());
                assertEquals(revision, runtime.treeRevision());
                assertEquals(layoutRevision, runtime.layoutRevision());
                assertEquals(programRevision, runtime.renderProgramRevision());
                assertTrue(widthWriter.isActive());
                assertTrue(lw.isActive());
                assertTrue(rw.isActive());
                assertEquals(.9f, leftSpec.props().number("runtimeOpacity", -1));
                assertEquals(2f, leftSpec.props().number("intrinsicWidth", -1));
                assertEquals(.8f, rightSpec.props().number("runtimeOpacity", -1));

                runtime.setTree(candidate);
                var movedRight = runtime.root().children().getFirst();
                assertEquals(.4f, left.props().number("runtimeOpacity", -1));
                assertEquals(.6f, movedRight.props().number("runtimeOpacity", -1));
                assertEquals(24f, left.props().number("intrinsicWidth", -1));
                assertEquals(APPLIED, rm.writeDouble(rm.instanceId(), rm.view().snapshot().revision(), 0, .3));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.9f, movedRight.props().number("runtimeOpacity", -1));
                assertTrue(rw.isActive());
            } finally { runtime.releaseDocument(); }
        }
    }

    private static UiScriptScalarDeclaration width(double value) {
        return UiScriptScalarDeclaration.decode(widthWire(value));
    }

    private static UiScriptScalarMount.Admission alpha(String localId, UiMountedState.Binding owner,
                                                        UiNode target, double multiplier) {
        return new UiScriptScalarMount.Admission(localId, owner, target,
                UiScriptScalarDeclaration.decode(descriptor(multiplier)));
    }

    private static UiScriptScalarDeclaration.NamedDeclaration namedAlpha(String id, double multiplier) {
        return new UiScriptScalarDeclaration.NamedDeclaration(id, UiScriptScalarDeclaration.decode(descriptor(multiplier)));
    }

    private static UiScriptScalarDeclaration.NamedDeclaration namedWidth(String id, double value) {
        return new UiScriptScalarDeclaration.NamedDeclaration(id, width(value));
    }

    private static Map<String, Object> namedWire(String id, Map<String, Object> declaration) {
        return Map.of("id", id, "declaration", declaration);
    }

    private static Map<String, Object> widthWire(double value) {
        return Map.of("destination", "intrinsicWidth", "inputs", List.of(),
                "instructions", List.of(List.of(CONSTANT, -1, -1, -1, value, "px")));
    }

    private static Map<String, Object> authoredSet(String key, List<Map<String, Object>> declarations) {
        return Map.of("key", key, "type", "shape", "props", Map.of("runtimeOpacity", 1, "intrinsicWidth", 1),
                "meta", declarations.isEmpty() ? Map.of() : Map.of("nativeScalars", declarations));
    }

    @Test void decodedCollectionReordersRetainsReplacesAndRemovesAcrossTwoSources() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredSet(KEY, List.of()), authoredSet(OTHER, List.of())));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var fade = namedWire("fade", descriptor(2));
                var size = namedWire("size", widthWire(24));
                var initial = result(nestedDocument("wrapper", authoredSet(KEY, List.of(fade, size)),
                        authoredSet(OTHER, List.of(fade, size))), 1);
                var first = UiScriptScalarMount.prepareAuthorizedDocument(List.of(), runtime, initial, true,
                        List.of(authorize(initial, KEY, am), authorize(initial, OTHER, bm)));
                runtime.setTree(initial.root());
                var old = UiScriptScalarMount.mountDocument(runtime, initial.publication(), first);
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(24f, a.props().number("intrinsicWidth", -1));
                assertEquals(.4f, b.props().number("runtimeOpacity", -1));

                var reordered = result(nestedDocument("wrapper", authoredSet(OTHER, List.of(size, fade)),
                        authoredSet(KEY, List.of(size, fade))), 2);
                var next = UiScriptScalarMount.prepareAuthorizedDocument(first, runtime, reordered, true,
                        List.of(authorize(reordered, KEY, am), authorize(reordered, OTHER, bm)));
                runtime.setTree(reordered.root());
                UiScriptScalarMount.retireDocumentAfterCommit(first, next, runtime, reordered.root());
                var kept = UiScriptScalarMount.mountDocument(runtime, reordered.publication(), next);
                assertSame(old.get(1).get(1), kept.get(0).get(0));
                assertSame(old.get(1).get(0), kept.get(0).get(1));
                assertSame(old.get(0).get(1), kept.get(1).get(0));
                assertSame(old.get(0).get(0), kept.get(1).get(1));
                assertSame(b, runtime.root().children().getFirst());

                var changed = result(nestedDocument("wrapper", authoredSet(OTHER, List.of(size, fade)),
                        authoredSet(KEY, List.of(namedWire("fade", descriptor(3))))), 3);
                var replacement = UiScriptScalarMount.prepareAuthorizedDocument(next, runtime, changed, true,
                        List.of(authorize(changed, KEY, am), authorize(changed, OTHER, bm)));
                runtime.setTree(changed.root());
                UiScriptScalarMount.retireDocumentAfterCommit(next, replacement, runtime, changed.root());
                assertTrue(old.get(0).get(0).isActive());
                assertTrue(old.get(0).get(1).isActive());
                var after = UiScriptScalarMount.mountDocument(runtime, changed.publication(), replacement);
                assertFalse(old.get(0).get(0).isActive());
                assertFalse(old.get(0).get(1).isActive());
                assertTrue(after.get(1).getFirst().isActive());
                assertSame(kept.getFirst().getFirst(), after.getFirst().getFirst());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.6f, a.props().number("runtimeOpacity", -1));
                assertEquals(1f, a.props().number("intrinsicWidth", -1));
                assertEquals(24f, b.props().number("intrinsicWidth", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void authoredFallbackChangesDoNotReplaceLiveValuesBeforeAckOrDrain() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var fade = namedWire("fade", descriptor(2));
                var size = namedWire("size", widthWire(24));
                var initial = result(new UiScriptObjectConverter().convert(authoredSet(KEY, List.of(fade, size))), 1);
                var first = authorizeFixture(UiScriptScalarMount.prepare(null, runtime, mounted.view(), initial, true));
                runtime.setTree(initial.root());
                var writers = first.mountAll(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(24f, runtime.root().props().number("intrinsicWidth", -1));

                var same = result(new UiScriptObjectConverter().convert(Map.of("key", KEY, "type", "shape",
                        "props", Map.of("runtimeOpacity", .9, "intrinsicWidth", 80),
                        "meta", Map.of("nativeScalars", List.of(size, fade)))), 2);
                var retained = authorizeFixture(UiScriptScalarMount.prepare(first, runtime, mounted.view(), same, true));
                runtime.setTree(same.root());
                first.retireAfterCommit(retained, runtime, same.root());
                assertFalse(retained.pending());
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(24f, runtime.root().props().number("intrinsicWidth", -1));
                assertEquals(List.of(writers.get(1), writers.get(0)), retained.mountAll(runtime));

                var edited = new UiScriptObjectConverter().convert(Map.of("key", KEY, "type", "shape",
                        "props", Map.of("runtimeOpacity", .8, "intrinsicWidth", 60),
                        "meta", Map.of("nativeScalars", List.of(namedWire("fade", descriptor(3))))));
                var rejected = authorizeFixture(UiScriptScalarMount.prepare(retained, runtime, mounted.view(), result(edited, 3), true));
                runtime.setTree(edited);
                retained.retireAfterCommit(rejected, runtime, edited);
                assertTrue(rejected.pending());
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(24f, runtime.root().props().number("intrinsicWidth", -1));
                rejected.reject();
                assertThrows(IllegalStateException.class, () -> rejected.mountAll(runtime));
                assertTrue(writers.stream().allMatch(writer -> writer.isActive()));
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(24f, runtime.root().props().number("intrinsicWidth", -1));

                var retry = authorizeFixture(UiScriptScalarMount.prepare(rejected, runtime, mounted.view(), result(edited, 4), true));
                runtime.setTree(edited);
                rejected.retireAfterCommit(retry, runtime, edited);
                var accepted = retry.mountAll(runtime).getFirst();
                assertTrue(accepted.isActive());
                assertFalse(writers.getFirst().isActive());
                assertFalse(writers.getLast().isActive());
                assertEquals(60f, runtime.root().props().number("intrinsicWidth", -1));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.6f, runtime.root().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void existingSingletonCanJoinACollectionWithoutRebindingItsWriter() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var singleton = result(new UiScriptObjectConverter().convert(Map.of("key", KEY, "type", "shape",
                        "props", Map.of("runtimeOpacity", 1, "intrinsicWidth", 1),
                        "meta", Map.of("nativeScalar", descriptor(2)))), 1);
                var old = authorizeFixture(UiScriptScalarMount.prepare(null, runtime, mounted.view(), singleton, true));
                runtime.setTree(singleton.root());
                var writer = old.mount(runtime);
                var expanded = result(new UiScriptObjectConverter().convert(authoredSet(KEY,
                        List.of(namedWire("nativeScalar", descriptor(2)), namedWire("size", widthWire(24))))), 2);
                var next = authorizeFixture(UiScriptScalarMount.prepare(old, runtime, mounted.view(), expanded, true));
                runtime.setTree(expanded.root());
                old.retireAfterCommit(next, runtime, expanded.root());
                var writers = next.mountAll(runtime);
                assertSame(writer, writers.getFirst());
                assertTrue(writers.getLast().isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(24f, runtime.root().props().number("intrinsicWidth", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void collectionPreflightDoesNotRetireLiveSetWhenLaterDescriptorIsInvalid() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var fade = namedWire("fade", descriptor(2));
                var size = namedWire("size", widthWire(24));
                var first = result(new UiScriptObjectConverter().convert(authoredSet(KEY, List.of(fade, size))), 1);
                var active = authorizeFixture(UiScriptScalarMount.prepare(null, runtime, mounted.view(), first, true));
                runtime.setTree(first.root());
                var writers = active.mountAll(runtime);
                long revision = runtime.treeRevision();
                // Structurally valid descriptor, but field 127 is not in this mounted definition.
                var bad = namedWire("size", Map.of("destination", "intrinsicWidth", "inputs", List.of(List.of(127, "px")),
                        "instructions", List.of(List.of(INPUT, 0, -1, -1, 0, "scalar"))));
                var invalid = result(new UiScriptObjectConverter().convert(authoredSet(KEY,
                        List.of(namedWire("fade", descriptor(3)), bad))), 2);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepare(active, runtime,
                        mounted.view(), invalid, true));
                assertEquals(revision, runtime.treeRevision());
                assertTrue(writers.stream().allMatch(writer -> writer.isActive()));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(24f, runtime.root().props().number("intrinsicWidth", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void rootSetRetainsByLocalIdentityAcrossReorderAndCommitsMixedChangesAfterAck() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var fade = namedAlpha("fade", 2);
                var size = namedWidth("size", 24);
                var initial = result(nativeLeaf(KEY), 1);
                var first = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(), initial, true,
                        List.of(fade, size)));
                runtime.setTree(initial.root());
                var writers = first.mountAll(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(24f, runtime.root().props().number("intrinsicWidth", -1));

                var reordered = result(nativeLeaf(KEY), 2);
                var second = authorizeFixture(UiScriptScalarMount.prepareRootSet(first, runtime, mounted.view(), reordered, true,
                        List.of(size, fade)));
                runtime.setTree(reordered.root());
                first.retireAfterCommit(second, runtime, reordered.root());
                assertFalse(second.pending());
                var ordered = second.mountAll(runtime);
                assertSame(writers.get(1), ordered.get(0));
                assertSame(writers.get(0), ordered.get(1));

                var changed = result(nativeLeaf(KEY), 3);
                var third = authorizeFixture(UiScriptScalarMount.prepareRootSet(second, runtime, mounted.view(), changed, true,
                        List.of(namedAlpha("fade", 3))));
                runtime.setTree(changed.root());
                second.retireAfterCommit(third, runtime, changed.root());
                assertTrue(third.pending());
                assertTrue(writers.get(0).isActive());
                assertTrue(writers.get(1).isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(24f, runtime.root().props().number("intrinsicWidth", -1));
                var replacement = third.mountAll(runtime).getFirst();
                assertFalse(writers.get(0).isActive());
                assertFalse(writers.get(1).isActive());
                assertTrue(replacement.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.6f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(1f, runtime.root().props().number("intrinsicWidth", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void rejectedRootSetCarriesAllLiveReceiptsIntoNextPublication() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var fade = namedAlpha("fade", 2);
                var size = namedWidth("size", 24);
                var initial = result(nativeLeaf(KEY), 1);
                var first = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(), initial, true,
                        List.of(fade, size)));
                runtime.setTree(initial.root());
                var writers = first.mountAll(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                var changed = result(nativeLeaf(KEY), 2);
                var rejected = authorizeFixture(UiScriptScalarMount.prepareRootSet(first, runtime, mounted.view(), changed, true,
                        List.of(namedAlpha("fade", 3))));
                runtime.setTree(changed.root());
                first.retireAfterCommit(rejected, runtime, changed.root());
                rejected.reject();
                assertThrows(IllegalStateException.class, () -> rejected.mountAll(runtime));
                var observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .35));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(24f, runtime.root().props().number("intrinsicWidth", -1));
                var retried = result(nativeLeaf(KEY), 3);
                var next = authorizeFixture(UiScriptScalarMount.prepareRootSet(rejected, runtime, mounted.view(), retried, true,
                        List.of(size, fade)));
                runtime.setTree(retried.root());
                rejected.retireAfterCommit(next, runtime, retried.root());
                assertEquals(List.of(writers.get(1), writers.get(0)), next.mountAll(runtime));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void pendingDocumentAdmissionRequiresAuthorizationForEverySource() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = detachedBranch("document", nativeLeaf(KEY), nativeLeaf(OTHER));
                runtime.setTree(document);
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var initial = result(document, 1);
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, am.view(), initial,
                        true, List.of(KEY), List.of(namedAlpha("fade", 2))));
                var second = UiScriptScalarMount.prepareComponentSet(null, runtime, bm.view(), initial,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 3)));
                assertFalse(second.pendingSnapshotCurrent());
                assertThrows(IllegalStateException.class, () -> UiScriptScalarMount.mountDocument(
                        runtime, initial.publication(), List.of(first, second)));
                assertFalse(first.pending());
                assertFalse(second.pending());
                assertFalse(second.authorizePendingSnapshot(bm.view().snapshot()));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(1f, a.props().number("runtimeOpacity", -1));
                assertEquals(1f, b.props().number("runtimeOpacity", -1));

                var retry = result(document, 2);
                var nextA = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, am.view(), retry,
                        true, List.of(KEY), List.of(namedAlpha("fade", 2))));
                var nextB = authorizeFixture(UiScriptScalarMount.prepareComponentSet(second, runtime, bm.view(), retry,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 3))));
                var writers = UiScriptScalarMount.mountDocument(runtime, retry.publication(), List.of(nextA, nextB));
                var writer = writers.getFirst().getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));

                var replacement = result(document, 3);
                var pending = UiScriptScalarMount.prepareComponentSet(nextA, runtime, am.view(), replacement,
                        true, List.of(KEY), List.of(namedAlpha("fade", 4)));
                runtime.setTree(replacement.root());
                nextA.retireAfterCommit(pending, runtime, replacement.root());
                assertThrows(IllegalStateException.class, () -> pending.mountAll(runtime));
                assertTrue(writer.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void rejectedDocumentCannotReplayUnchangedReceiptButFreshPublicationRetainsWriter() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = detachedBranch("document", nativeLeaf(KEY), nativeLeaf(OTHER));
                runtime.setTree(document);
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var initial = result(document, 1);
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, am.view(), initial,
                        true, List.of(KEY), List.of(namedAlpha("fade", 2))));
                var writer = first.mountAll(runtime).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                var changed = result(document, 2);
                var retained = UiScriptScalarMount.prepareComponentSet(first, runtime, am.view(), changed,
                        true, List.of(KEY), List.of(namedAlpha("fade", 2)));
                var pending = UiScriptScalarMount.prepareComponentSet(null, runtime, bm.view(), changed,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 3)));
                assertFalse(retained.pending());
                runtime.setTree(changed.root());
                first.retireAfterCommit(retained, runtime, changed.root());
                assertThrows(IllegalStateException.class, () -> UiScriptScalarMount.mountDocument(
                        runtime, changed.publication(), List.of(retained, pending)));
                assertFalse(retained.pending());
                assertThrows(IllegalStateException.class, () -> retained.mountAll(runtime));
                assertTrue(writer.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(1f, b.props().number("runtimeOpacity", -1));

                var retry = result(document, 3);
                var nextA = UiScriptScalarMount.prepareComponentSet(retained, runtime, am.view(), retry,
                        true, List.of(KEY), List.of(namedAlpha("fade", 2)));
                var nextB = authorizeFixture(UiScriptScalarMount.prepareComponentSet(pending, runtime, bm.view(), retry,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 3))));
                runtime.setTree(retry.root());
                UiScriptScalarMount.retireDocumentAfterCommit(List.of(retained, pending), List.of(nextA, nextB),
                        runtime, retry.root());
                var writers = UiScriptScalarMount.mountDocument(runtime, retry.publication(), List.of(nextA, nextB));
                assertSame(writer, writers.getFirst().getFirst());
                assertSame(writer, nextA.mountAll(runtime).getFirst());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void singletonSnapshotLeaseRejectsStaleReplacementAndPreservesLiveWriter() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var initial = result(nativeLeaf(KEY), 1);
                var first = UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(), initial, true,
                        List.of(namedAlpha("fade", 2)));
                var observed = mounted.view().snapshot();
                assertTrue(first.authorizePendingSnapshot(observed));
                runtime.setTree(initial.root());
                assertTrue(first.pendingSnapshotCurrent());
                var writer = first.mountAll(runtime).getFirst();
                runtime.layout(null, 0, 0, 100, 100);

                var changed = result(nativeLeaf(KEY), 2);
                var stale = UiScriptScalarMount.prepareRootSet(first, runtime, mounted.view(), changed, true,
                        List.of(namedAlpha("fade", 3)));
                observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .3));
                assertFalse(stale.authorizePendingSnapshot(observed));
                assertFalse(stale.authorizePendingSnapshot(mounted.view().snapshot()));
                assertThrows(IllegalStateException.class, () -> stale.mountAll(runtime));
                assertTrue(writer.isActive());
                var retried = result(nativeLeaf(KEY), 3);
                var next = UiScriptScalarMount.prepareRootSet(first, runtime, mounted.view(), retried, true,
                        List.of(namedAlpha("fade", 3)));
                assertTrue(next.authorizePendingSnapshot(mounted.view().snapshot()));
                runtime.setTree(retried.root());
                first.retireAfterCommit(next, runtime, retried.root());
                observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .35));
                assertFalse(next.pendingSnapshotCurrent());
                assertThrows(IllegalStateException.class, () -> next.mountAll(runtime));
                assertTrue(writer.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void rootSetPreflightRejectsDuplicateIdentityAndDestinationWithoutRetirement() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var fade = namedAlpha("fade", 2);
                var size = namedWidth("size", 24);
                var initial = result(nativeLeaf(KEY), 1);
                var first = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(), initial, true,
                        List.of(fade, size)));
                runtime.setTree(initial.root());
                var writers = first.mountAll(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                var root = runtime.root();
                var changed = result(nativeLeaf(KEY), 2);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareRootSet(first,
                        runtime, mounted.view(), changed, true, List.of(fade, namedWidth("fade", 30))));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareRootSet(first,
                        runtime, mounted.view(), changed, true, List.of(fade, namedAlpha("other", 3))));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareRootSet(first,
                        runtime, mounted.view(), changed, true, List.of(namedWidth("fade", 30))));
                assertSame(root, runtime.root());
                assertTrue(writers.get(0).isActive());
                assertTrue(writers.get(1).isActive());
                assertEquals(writers, first.mountAll(runtime));
            } finally { runtime.releaseDocument(); }
        }
    }

    private static UiNodeSpec detachedBranch(String key, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, UiNodeType.PANEL, UiProps.EMPTY,
                UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of(children));
    }

    @Test void staleMountRetirementDoesNotRestoreFallbackOverSuccessor() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = nativeLeaf(KEY);
                runtime.setTree(document);
                var target = runtime.root();
                var mounted = STATE.bind(target.componentIdentities().getFirst());
                var first = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(),
                        result(document, 1), true, List.of(namedAlpha("fade", 2))));
                var old = first.mountAll(runtime).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, target.props().number("runtimeOpacity", -1));
                var previous = alpha("fade", mounted, target, 2);
                mounted.retireDetachedScalar(previous.descriptor(), old);
                var successor = UiScriptScalarMount.admitAll(runtime, List.of(alpha("fade", mounted, target, 3))).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.6f, target.props().number("runtimeOpacity", -1));

                first.retireAfterCommit(null, runtime, document);
                assertTrue(successor.isActive());
                assertEquals(.6f, target.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void exactInactiveReceiptRetirementStillRestoresAuthoredFallback() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = nativeLeaf(KEY);
                runtime.setTree(document);
                var target = runtime.root();
                var mounted = STATE.bind(target.componentIdentities().getFirst());
                var first = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(),
                        result(document, 1), true, List.of(namedAlpha("fade", 2))));
                var writer = first.mountAll(runtime).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, target.props().number("runtimeOpacity", -1));
                writer.close();
                assertFalse(writer.isActive());

                first.retireAfterCommit(null, runtime, document);
                assertEquals(1f, target.props().number("runtimeOpacity", -1));
                assertTrue(UiScriptScalarMount.admitAll(runtime, List.of(alpha("fade", mounted, target, 3)))
                        .getFirst().isActive());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void staleMountBridgeDoesNotRestoreValueOverSuccessor() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = nativeLeaf(KEY);
                runtime.setTree(document);
                var target = runtime.root();
                var mounted = STATE.bind(target.componentIdentities().getFirst());
                var first = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(),
                        result(document, 1), true, List.of(namedAlpha("fade", 2))));
                var old = first.mountAll(runtime).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, target.props().number("runtimeOpacity", -1));
                var update = result(document, 2);
                var next = authorizeFixture(UiScriptScalarMount.prepareRootSet(first, runtime, mounted.view(),
                        update, true, List.of(namedAlpha("fade", 4))));
                var previous = alpha("fade", mounted, target, 2);
                mounted.retireDetachedScalar(previous.descriptor(), old);
                var successor = UiScriptScalarMount.admitAll(runtime, List.of(alpha("fade", mounted, target, 3))).getFirst();
                runtime.setTree(update.root());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.6f, target.props().number("runtimeOpacity", -1));

                first.retireAfterCommit(next, runtime, update.root());
                assertEquals(.6f, target.props().number("runtimeOpacity", -1));
                assertThrows(IllegalArgumentException.class, () -> next.mountAll(runtime));
                assertTrue(successor.isActive());
                assertEquals(.6f, target.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void documentSetsCommitMixedChangesInOneAcknowledgedBatch() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = detachedBranch("document", nativeLeaf(KEY), nativeLeaf(OTHER));
                var initial = result(document, 1);
                runtime.setTree(document);
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, am.view(), initial,
                        true, List.of(KEY), List.of(namedAlpha("fade", 2), namedWidth("size", 24))));
                var second = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, bm.view(), initial,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 3))));
                var before = UiScriptScalarMount.mountDocument(runtime, initial.publication(), List.of(first, second));
                runtime.layout(null, 0, 0, 100, 100);
                var reordered = result(detachedBranch("document", nativeLeaf(OTHER), nativeLeaf(KEY)), 2);
                var nextA = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, am.view(), reordered,
                        true, List.of(KEY), List.of(namedAlpha("fade", 4))));
                var nextB = authorizeFixture(UiScriptScalarMount.prepareComponentSet(second, runtime, bm.view(), reordered,
                        true, List.of(OTHER), List.of(namedWidth("size", 48), namedAlpha("fade", 3))));
                runtime.setTree(reordered.root());
                first.retireAfterCommit(nextA, runtime, reordered.root());
                second.retireAfterCommit(nextB, runtime, reordered.root());
                var after = UiScriptScalarMount.mountDocument(runtime, reordered.publication(), List.of(nextB, nextA));
                assertSame(before.get(1).getFirst(), after.getFirst().getLast());
                assertFalse(before.getFirst().getFirst().isActive());
                assertFalse(before.getFirst().getLast().isActive());
                assertTrue(after.getLast().getFirst().isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.8f, a.props().number("runtimeOpacity", -1));
                assertEquals(1f, a.props().number("intrinsicWidth", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                assertEquals(48f, b.props().number("intrinsicWidth", -1));
                assertFalse(nextA.pending());
                assertFalse(nextB.pending());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void documentSetsRejectMixedAckAndDuplicateOwnersWithoutConsumingPendingSets() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = detachedBranch("document", nativeLeaf(KEY), nativeLeaf(OTHER));
                var initial = result(document, 1);
                runtime.setTree(document);
                var am = STATE.bind(runtime.root().children().getFirst().componentIdentities().getFirst());
                var bm = STATE.bind(runtime.root().children().getLast().componentIdentities().getFirst());
                var a = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, am.view(), initial,
                        true, List.of(KEY), List.of(namedAlpha("fade", 2))));
                var b = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, bm.view(), result(document, 2),
                        true, List.of(OTHER), List.of(namedAlpha("fade", 3))));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.mountDocument(
                        runtime, initial.publication(), List.of(a, b)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.mountDocument(
                        runtime, initial.publication(), List.of(a, a)));
                assertTrue(a.pending());
                assertTrue(b.pending());
                var same = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, bm.view(), initial,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 3))));
                assertEquals(2, UiScriptScalarMount.mountDocument(runtime, initial.publication(), List.of(a, same)).size());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void scalarPreflightCountsConcurrentSuccessorsBeforeTreeMutation() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = detachedBranch("document", nativeLeaf(KEY), nativeLeaf(OTHER));
                var initial = result(document, 1);
                runtime.setTree(document);
                var a = runtime.root().children().getFirst();
                var component = a.componentIdentities().getFirst();
                var mounted = STATE.bind(component);
                var fade = namedAlpha("fade", 2);
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime,
                        mounted.view(), initial, true, List.of(KEY), List.of(fade)));
                var writer = first.mountAll(runtime).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                long tree = runtime.treeRevision();
                var candidate = result(detachedBranch("document", nativeLeaf(OTHER), nativeLeaf(KEY)), 2);
                var requested = List.of(namedAlpha("fade", 3), namedWidth("size", 48));
                try (var blocked = new OwnerScope(UiScriptScalarMountTest.class,
                        OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                    var cell = component.state(UiComponentIdentity.doubleState(1));
                    for (int i = 0; i < 254; i++) cell.subscribe(blocked);
                    assertTrue(component.hasStateSubscriptionCapacity(1));
                    assertFalse(component.hasStateSubscriptionCapacity(2));
                    assertThrows(UiMountedState.ScalarCapacityDeferred.class, () ->
                            UiScriptScalarMount.prepareComponentSet(first, runtime, mounted.view(), candidate,
                                    true, List.of(KEY), requested));
                    assertEquals(tree, runtime.treeRevision());
                    assertSame(a, runtime.root().children().getFirst());
                    assertTrue(writer.isActive());
                    assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                    assertEquals(1f, a.props().number("intrinsicWidth", -1));
                    assertTrue(component.hasStateSubscriptionCapacity(1));
                    cell.subscribe(blocked);
                    assertFalse(component.hasStateSubscriptionCapacity(1));
                    var unchanged = UiScriptScalarMount.prepareComponentSet(first, runtime, mounted.view(),
                            candidate, true, List.of(KEY), List.of(fade));
                    assertFalse(unchanged.pending());
                    var removal = UiScriptScalarMount.prepareComponentSet(first, runtime, mounted.view(),
                            candidate, true, List.of(KEY), List.of());
                    assertTrue(removal.pending());
                    assertTrue(writer.isActive());
                }
                // No source write is needed after the consumer releases subscription capacity.
                var next = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, mounted.view(),
                        candidate, true, List.of(KEY), requested));
                runtime.setTree(candidate.root());
                first.retireAfterCommit(next, runtime, candidate.root());
                assertEquals(2, next.mountAll(runtime).size());
                runtime.layout(null, 0, 0, 100, 100);
                assertSame(a, runtime.root().children().getLast());
                assertFalse(writer.isActive());
                assertEquals(.6f, a.props().number("runtimeOpacity", -1));
                assertEquals(48f, a.props().number("intrinsicWidth", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void reservedDocumentRejectsOnlyCandidateReceiptsAndCanRetry() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = detachedBranch("document", nativeLeaf(KEY), nativeLeaf(OTHER));
                runtime.setTree(document);
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var initial = result(document, 1);
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, am.view(), initial,
                        true, List.of(KEY), List.of(namedAlpha("fade", 2), namedWidth("size", 24))));
                var second = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, bm.view(), initial,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 3))));
                var old = UiScriptScalarMount.mountDocument(runtime, initial.publication(), List.of(first, second));
                runtime.layout(null, 0, 0, 100, 100);
                long tree = runtime.treeRevision();
                for (int i = 0; i < 4; i++) {
                    var update = result(document, 2 + i);
                    var nextA = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, am.view(), update,
                            true, List.of(KEY), List.of(namedAlpha("fade", 4))));
                    var nextB = authorizeFixture(UiScriptScalarMount.prepareComponentSet(second, runtime, bm.view(), update,
                            true, List.of(OTHER), List.of(namedAlpha("fade", 5), namedWidth("size", 48))));
                    try (var reserved = UiScriptScalarMount.reserveDocument(runtime, update.publication(), List.of(nextA, nextB))) {
                        assertTrue(first.settled());
                        assertTrue(second.settled());
                        assertTrue(nextA.pending());
                        assertTrue(nextB.pending());
                        if (i == 1) {
                            assertThrows(UiScriptScalarMount.PublicationRevoked.class, () -> reserved.commit(() -> false));
                            assertThrows(IllegalStateException.class, () -> reserved.commit(() -> true));
                        } else if (i == 2) {
                            // Explicit candidate revocation must not be bypassed by its old reservation.
                            nextB.reject();
                            assertThrows(UiScriptScalarMount.PublicationRevoked.class, () -> reserved.commit(() -> true));
                        } else if (i == 3) {
                            // Even a positive predicate must not grant a candidate it just revoked.
                            assertThrows(UiScriptScalarMount.PublicationRevoked.class, () -> reserved.commit(() -> {
                                nextB.reject();
                                return true;
                            }));
                        }
                    }
                    assertFalse(nextA.pending());
                    assertFalse(nextA.settled());
                    assertFalse(nextB.pending());
                    assertFalse(nextB.settled());
                    assertTrue(first.settled());
                    assertTrue(second.settled());
                    assertTrue(am.ownsDetachedScalar(runtime, "fade", namedAlpha("fade", 2).descriptor(), old.getFirst().getFirst()));
                    for (var group : old) for (var writer : group) assertTrue(writer.isActive());
                    runtime.layout(null, 0, 0, 100, 100);
                    assertEquals(tree, runtime.treeRevision());
                    assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                    assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                    assertEquals(24f, a.props().number("intrinsicWidth", -1));
                    assertEquals(1f, b.props().number("intrinsicWidth", -1));
                }
                var update = result(document, 6);
                var nextA = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, am.view(), update,
                        true, List.of(KEY), List.of(namedAlpha("fade", 4))));
                var nextB = authorizeFixture(UiScriptScalarMount.prepareComponentSet(second, runtime, bm.view(), update,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 5), namedWidth("size", 48))));
                runtime.setTree(update.root());
                first.retireAfterCommit(nextA, runtime, update.root());
                second.retireAfterCommit(nextB, runtime, update.root());
                var accepted = UiScriptScalarMount.mountDocument(runtime, update.publication(), List.of(nextA, nextB));
                for (var group : old) for (var writer : group) assertFalse(writer.isActive());
                for (var group : accepted) for (var writer : group) assertTrue(writer.isActive());
                assertTrue(nextA.settled());
                assertTrue(nextB.settled());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.8f, a.props().number("runtimeOpacity", -1));
                assertEquals(1f, b.props().number("runtimeOpacity", -1));
                assertEquals(1f, a.props().number("intrinsicWidth", -1));
                assertEquals(48f, b.props().number("intrinsicWidth", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void candidateTargetCheckVetoesRetiredOwnerBeforeNativePublication() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = detachedBranch("document", nativeLeaf(KEY), nativeLeaf(OTHER));
                var initial = result(document, 1);
                runtime.setTree(document);
                var root = runtime.root();
                var a = root.children().getFirst();
                var b = root.children().getLast();
                var identity = a.componentIdentities().getFirst();
                var am = STATE.bind(identity);
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, am.view(), initial,
                        true, List.of(KEY), List.of(namedAlpha("fade", 2))));
                var writer = first.mountAll(runtime).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                var oldProps = a.props();
                var revision = runtime.treeRevision();
                var closes = new java.util.concurrent.atomic.AtomicInteger();
                identity.owner().own(closes::incrementAndGet);
                var reordered = result(detachedBranch("document", nativeLeaf(OTHER), nativeLeaf(KEY)), 2);
                var next = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, am.view(), reordered,
                        true, List.of(KEY), List.of(namedAlpha("fade", 3))));
                // A foreign candidate root cannot borrow the prepared set from the old tree.
                var foreign = detachedBranch("foreign", nativeLeaf(KEY), nativeLeaf(OTHER));
                assertTrue(UiScriptScalarMount.canDeferDocumentReceipts(runtime, foreign, List.of(first), List.of()));
                var directReplacement = detachedBranch("document",
                        nativeLeaf(KEY + "@component:3:Row:1:c:"), nativeLeaf(OTHER));
                assertFalse(UiScriptScalarMount.canDeferDocumentReceipts(runtime, directReplacement,
                        List.of(first), List.of()));
                assertFalse(runtime.trySetTreeCandidate(foreign, candidate -> {
                    assertNotSame(root, candidate);
                    assertSame(root, runtime.root());
                    return UiScriptScalarMount.candidateTargetsCurrent(runtime, candidate, List.of(next));
                }));
                assertSame(root, runtime.root());
                assertEquals(List.of(a, b), root.children());
                assertSame(oldProps, a.props());
                assertEquals(revision, runtime.treeRevision());
                assertEquals(0, closes.get());
                assertTrue(writer.isActive());
                assertTrue(next.pending());
                assertTrue(runtime.trySetTreeCandidate(reordered.root(), candidate ->
                        UiScriptScalarMount.candidateTargetsCurrent(runtime, candidate, List.of(next))));
                assertEquals(List.of(b, a), root.children());
                assertEquals(0, closes.get());
                assertTrue(writer.isActive());
                first.retireAfterCommit(next, runtime, reordered.root());
                var successor = next.mountAll(runtime).getFirst();
                assertFalse(writer.isActive());
                assertTrue(successor.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.6f, a.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void replacedAncestorRetiresDescendantOnlyAfterScalarTransferCommits() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String outer = "@component:3:Row:1:c:";
                String oldKey = outer + "@component:3:Row:1:d:";
                String newKey = outer + "@component:3:Row:1:e:";
                var document = detachedBranch("document", detachedBranch(oldKey, nativeLeaf(KEY)), nativeLeaf(OTHER));
                runtime.setTree(document);
                var root = runtime.root();
                var branch = root.children().getFirst();
                var retainedPrefix = branch.componentIdentities().getFirst();
                var retiredSuffix = branch.componentIdentities().getLast();
                var child = branch.children().getFirst();
                var sibling = root.children().getLast();
                var childIdentity = child.componentIdentities().getFirst();
                var cm = STATE.bind(childIdentity);
                var sm = STATE.bind(sibling.componentIdentities().getFirst());
                var initial = result(document, 1);
                var childSet = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, cm.view(), initial,
                        true, List.of(oldKey, KEY), List.of(namedAlpha("fade", 2))));
                var siblingSet = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, sm.view(), initial,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 3))));
                var previous = List.of(childSet, siblingSet);
                var receipts = UiScriptScalarMount.mountDocument(runtime, initial.publication(), previous);
                var childWriter = receipts.getFirst().getFirst();
                var siblingWriter = receipts.getLast().getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                var storage = child.props();
                long tree = runtime.treeRevision();
                long program = runtime.renderProgramRevision();
                var closes = new java.util.concurrent.atomic.AtomicInteger();
                childIdentity.owner().own(closes::incrementAndGet);
                for (int attempt = 0; attempt < 2; attempt++) {
                    boolean accept = attempt == 1;
                    var candidate = result(detachedBranch("document", nativeLeaf(OTHER),
                            detachedBranch(newKey, nativeLeaf(KEY))), 2 + attempt);
                    var next = authorizeFixture(UiScriptScalarMount.prepareComponentSet(siblingSet, runtime, sm.view(),
                            candidate, true, List.of(OTHER), List.of(namedAlpha("fade", 4))));
                    assertTrue(UiScriptScalarMount.canCommitRetainedDocument(runtime, candidate.root(), previous, List.of(next)));
                    try (var prepared = UiScriptScalarMount.reserveDocument(runtime, candidate.publication(), List.of(next))) {
                        assertEquals(accept, runtime.trySetTreeWithPreparedScalars(candidate.root(), ignored -> true,
                                actual -> prepared.commitCandidate(actual, () -> {
                                    assertSame(retainedPrefix, actual.children().getLast().componentIdentities().getFirst());
                                    assertTrue(childWriter.isActive());
                                    assertEquals(0, closes.get());
                                    return accept;
                                })));
                    }
                    if (!accept) {
                        assertSame(branch, root.children().getFirst());
                        assertSame(child, branch.children().getFirst());
                        assertSame(storage, child.props());
                        assertEquals(tree, runtime.treeRevision());
                        assertEquals(program, runtime.renderProgramRevision());
                        assertTrue(childWriter.isActive());
                        assertTrue(siblingWriter.isActive());
                        assertTrue(retiredSuffix.isMounted());
                        assertEquals(0, closes.get());
                    } else {
                        UiScriptScalarMount.forgetTransferredDocument(previous);
                        assertSame(root, runtime.root());
                        assertSame(sibling, root.children().getFirst());
                        var replacement = root.children().getLast();
                        assertNotSame(branch, replacement);
                        assertSame(retainedPrefix, replacement.componentIdentities().getFirst());
                        assertNotSame(child, replacement.children().getFirst());
                        assertFalse(retiredSuffix.isMounted());
                        assertFalse(childIdentity.isMounted());
                        assertFalse(childWriter.isActive());
                        assertFalse(siblingWriter.isActive());
                        assertEquals(1, closes.get());
                        assertTrue(next.settled());
                        runtime.layout(null, 0, 0, 100, 100);
                        assertEquals(.8f, sibling.props().number("runtimeOpacity", -1));
                    }
                }
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void sameKeyPrimitiveReplacementKeepsUnchangedReceiptThroughCandidateVeto() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = nativeLeaf(KEY);
                runtime.setTree(document);
                var oldRoot = runtime.root();
                var identity = oldRoot.componentIdentities().getFirst();
                var mounted = STATE.bind(identity);
                var first = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(),
                        result(document, 1), true, List.of(namedAlpha("fade", 2))));
                var writer = first.mountAll(runtime).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                var storage = oldRoot.props();
                long tree = runtime.treeRevision(), program = runtime.renderProgramRevision();
                var closes = new java.util.concurrent.atomic.AtomicInteger();
                identity.owner().own(closes::incrementAndGet);
                var replacement = UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.PANEL,
                        UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", 1f)),
                        UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
                for (int attempt = 0; attempt < 2; attempt++) {
                    boolean accept = attempt == 1;
                    var update = result(replacement, 2 + attempt);
                    var next = authorizeFixture(UiScriptScalarMount.prepareRootSet(first, runtime, mounted.view(),
                            update, true, List.of(namedAlpha("fade", 2))));
                    assertTrue(UiScriptScalarMount.canDeferDocumentReceipts(runtime, replacement,
                            List.of(first), List.of(next)));
                    assertFalse(UiScriptScalarMount.canDeferDocumentReceipts(runtime, replacement,
                            List.of(first), List.of()));
                    assertEquals(accept, runtime.trySetTreeCandidate(replacement, actual -> {
                        assertSame(oldRoot, runtime.root());
                        assertNotSame(oldRoot, actual);
                        assertSame(identity, actual.componentIdentities().getFirst());
                        assertEquals(.4f, actual.props().number("runtimeOpacity", -1));
                        assertTrue(writer.isActive());
                        assertEquals(0, closes.get());
                        assertTrue(UiScriptScalarMount.candidateTargetsCurrent(runtime, actual, List.of(next)));
                        return accept;
                    }));
                    if (!accept) {
                        assertSame(oldRoot, runtime.root());
                        assertSame(storage, oldRoot.props());
                        assertEquals(tree, runtime.treeRevision());
                        assertEquals(program, runtime.renderProgramRevision());
                    } else {
                        first.retireAfterCommit(next, runtime, replacement);
                        assertNotSame(oldRoot, runtime.root());
                        assertSame(identity, runtime.root().componentIdentities().getFirst());
                        assertSame(writer, next.mountAll(runtime).getFirst());
                        assertTrue(writer.isActive());
                        assertEquals(0, closes.get());
                        assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(),
                                mounted.view().snapshot().revision(), 0, .35));
                        runtime.layout(null, 0, 0, 100, 100);
                        assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
                        assertEquals(.4f, storage.number("runtimeOpacity", -1));
                    }
                }
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void directSemanticSuffixReplacementRetiresOnlyItsExactWriterOwner() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String suffix = "@component:3:Row:1:c:";
                String oldKey = KEY + suffix;
                String newKey = KEY + "@component:3:Row:1:d:" + suffix;
                var document = detachedBranch("document", nativeLeaf(oldKey), nativeLeaf(OTHER));
                runtime.setTree(document);
                var root = runtime.root();
                var old = root.children().getFirst();
                var sibling = root.children().getLast();
                var outer = old.componentIdentities().getFirst();
                var inner = old.componentIdentities().getLast();
                var im = STATE.bind(inner);
                var sm = STATE.bind(sibling.componentIdentities().getFirst());
                var initial = result(document, 1);
                var retiring = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, im.view(),
                        initial, true, List.of(oldKey), List.of(namedAlpha("fade", 2))));
                var surviving = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, sm.view(),
                        initial, true, List.of(OTHER), List.of(namedAlpha("fade", 3))));
                var previous = List.of(retiring, surviving);
                var receipts = UiScriptScalarMount.mountDocument(runtime, initial.publication(), previous);
                var retiringWriter = receipts.getFirst().getFirst();
                var siblingWriter = receipts.getLast().getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                var storage = old.props();
                long tree = runtime.treeRevision(), program = runtime.renderProgramRevision();
                var closes = new java.util.concurrent.atomic.AtomicInteger();
                inner.owner().own(closes::incrementAndGet);
                var replacement = detachedBranch("document", nativeLeaf(newKey), nativeLeaf(OTHER));
                assertTrue(UiComponentIdentity.retainsInstance(newKey, old.componentIdentities(), outer.instanceId()));
                assertFalse(UiComponentIdentity.retainsInstance(newKey, old.componentIdentities(), inner.instanceId()));
                assertTrue(UiComponentIdentity.retainsInstance(oldKey + suffix, old.componentIdentities(), inner.instanceId()));
                assertTrue(UiScriptScalarMount.canDeferDocumentReceipts(runtime, replacement,
                        List.of(retiring), List.of()));
                for (int attempt = 0; attempt < 2; attempt++) {
                    boolean accept = attempt == 1;
                    var update = result(replacement, 2 + attempt);
                    var next = authorizeFixture(UiScriptScalarMount.prepareComponentSet(surviving, runtime, sm.view(),
                            update, true, List.of(OTHER), List.of(namedAlpha("fade", 4))));
                    assertTrue(UiScriptScalarMount.canCommitRetainedDocument(runtime, replacement, previous, List.of(next)));
                    try (var prepared = UiScriptScalarMount.reserveDocument(runtime, update.publication(), List.of(next))) {
                        assertEquals(accept, runtime.trySetTreeWithPreparedScalars(replacement, actual -> true,
                                actual -> prepared.commitCandidate(actual, () -> {
                                    assertSame(outer, actual.children().getFirst().componentIdentities().getFirst());
                                    assertTrue(inner.isMounted());
                                    assertTrue(retiringWriter.isActive());
                                    assertEquals(0, closes.get());
                                    return accept;
                                })));
                    }
                    if (!accept) {
                        assertSame(old, root.children().getFirst());
                        assertSame(storage, old.props());
                        assertEquals(tree, runtime.treeRevision());
                        assertEquals(program, runtime.renderProgramRevision());
                        assertTrue(retiringWriter.isActive());
                        assertTrue(siblingWriter.isActive());
                        assertEquals(0, closes.get());
                    } else {
                        UiScriptScalarMount.forgetTransferredDocument(previous);
                        assertNotSame(old, root.children().getFirst());
                        assertSame(outer, root.children().getFirst().componentIdentities().getFirst());
                        assertTrue(outer.isMounted());
                        assertFalse(inner.isMounted());
                        assertFalse(retiringWriter.isActive());
                        assertFalse(siblingWriter.isActive());
                        assertEquals(1, closes.get());
                        assertSame(sibling, root.children().getLast());
                        runtime.layout(null, 0, 0, 100, 100);
                        assertEquals(.8f, sibling.props().number("runtimeOpacity", -1));
                    }
                }
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void semanticDocumentRootRetainsOuterScalarAndRetiresOnlyInnerScope() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String oldKey = KEY + "@component:3:Row:1:c:";
                String newKey = KEY + "@component:3:Row:1:d:";
                var original = nativeLeaf(oldKey);
                runtime.setTree(original);
                var oldRoot = runtime.root();
                var outer = oldRoot.componentIdentities().getFirst();
                var inner = oldRoot.componentIdentities().getLast();
                var mounted = STATE.bind(outer);
                var retiredSource = STATE.bind(inner);
                var initial = result(original, 1);
                var first = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(),
                        initial, true, List.of(namedAlpha("fade", 2))));
                var writer = first.mountAll(runtime).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                var storage = oldRoot.props();
                long tree = runtime.treeRevision();
                var closes = new java.util.concurrent.atomic.AtomicInteger();
                inner.owner().own(closes::incrementAndGet);
                var replacement = nativeLeaf(newKey);
                var update = result(replacement, 2);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareRootSet(
                        null, runtime, retiredSource.view(), update, true, List.of(namedAlpha("fade", 2))));
                for (int attempt = 0; attempt < 2; attempt++) {
                    boolean accept = attempt == 1;
                    var candidate = result(replacement, 3 + attempt);
                    var next = UiScriptScalarMount.prepareRootSet(first, runtime, mounted.view(), candidate,
                            true, List.of(namedAlpha("fade", 2)));
                    assertTrue(next.settled());
                    assertTrue(UiScriptScalarMount.canDeferDocumentReceipts(runtime, replacement,
                            List.of(first), List.of(next)));
                    assertEquals(accept, runtime.trySetTreeCandidate(replacement, actual -> {
                        assertNotSame(oldRoot, actual);
                        assertSame(outer, actual.componentIdentities().getFirst());
                        assertNotSame(inner, actual.componentIdentities().getLast());
                        assertTrue(inner.isMounted());
                        assertTrue(writer.isActive());
                        assertEquals(.4f, actual.props().number("runtimeOpacity", -1));
                        assertTrue(UiScriptScalarMount.candidateTargetsCurrent(runtime, actual, List.of(next)));
                        return accept;
                    }));
                    if (!accept) {
                        assertSame(oldRoot, runtime.root());
                        assertSame(storage, oldRoot.props());
                        assertEquals(tree, runtime.treeRevision());
                        assertTrue(inner.isMounted());
                        assertEquals(0, closes.get());
                        assertTrue(writer.isActive());
                    } else {
                        UiScriptScalarMount.retireDocumentAfterCommit(List.of(first), List.of(next), runtime, replacement);
                        assertSame(outer, runtime.root().componentIdentities().getFirst());
                        assertFalse(inner.isMounted());
                        assertEquals(1, closes.get());
                        assertTrue(writer.isActive());
                        assertSame(writer, next.mountAll(runtime).getFirst());
                        assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(),
                                mounted.view().snapshot().revision(), 0, .35));
                        runtime.layout(null, 0, 0, 100, 100);
                        assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
                        assertEquals(.4f, storage.number("runtimeOpacity", -1));
                    }
                }
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void semanticRootFirstAdmissionCannotMountOutsideTerminalJournal() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String oldKey = KEY + "@component:3:Row:1:c:";
                String newKey = KEY + "@component:3:Row:1:d:";
                runtime.setTree(nativeLeaf(oldKey));
                var oldRoot = runtime.root();
                var outer = oldRoot.componentIdentities().getFirst();
                var inner = oldRoot.componentIdentities().getLast();
                var mounted = STATE.bind(outer);
                var replacement = nativeLeaf(newKey);
                var denied = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(),
                        result(replacement, 1), true, List.of(namedAlpha("fade", 2))));
                assertTrue(denied.requiresSemanticTransfer());
                assertThrows(IllegalStateException.class, () -> denied.mountAll(runtime));
                assertSame(oldRoot, runtime.root());
                assertTrue(inner.isMounted());

                var update = result(replacement, 2);
                var next = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(),
                        update, true, List.of(namedAlpha("fade", 2))));
                assertTrue(UiScriptScalarMount.canCommitRetainedDocument(runtime, replacement,
                        List.of(), List.of(next)));
                try (var prepared = UiScriptScalarMount.reserveDocument(runtime, update.publication(), List.of(next))) {
                    assertThrows(IllegalStateException.class, () -> prepared.commit(() -> true));
                    assertSame(oldRoot, runtime.root());
                    assertTrue(runtime.trySetTreeWithPreparedScalars(replacement,
                            actual -> actual.componentIdentities().getFirst() == outer,
                            actual -> prepared.commitCandidate(actual, () -> true)));
                }
                assertTrue(next.settled());
                assertSame(outer, runtime.root().componentIdentities().getFirst());
                assertFalse(inner.isMounted());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void semanticRootTransfersChangedWriterAndRemovalOnlyForRetainedOwner() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String oldKey = KEY + "@component:3:Row:1:c:";
                String newKey = KEY + "@component:3:Row:1:d:";
                var document = nativeLeaf(oldKey);
                runtime.setTree(document);
                var oldRoot = runtime.root();
                var identity = oldRoot.componentIdentities().getFirst();
                var mounted = STATE.bind(identity);
                var retiredIdentity = oldRoot.componentIdentities().getLast();
                var retiredSource = STATE.bind(retiredIdentity);
                var initial = result(document, 1);
                var first = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(),
                        initial, true, List.of(namedAlpha("fade", 2), namedWidth("size", 24))));
                var old = first.mountAll(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                var storage = oldRoot.props();
                long tree = runtime.treeRevision(), program = runtime.renderProgramRevision();
                var closes = new java.util.concurrent.atomic.AtomicInteger();
                identity.owner().own(closes::incrementAndGet);
                var replacement = UiNodeSpec.fromDetachedSnapshot(newKey, UiNodeType.IMAGE,
                        UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", .75f, "intrinsicWidth", 8f)),
                        UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareRootSet(null,
                        runtime, retiredSource.view(), result(replacement, 2), true, List.of(namedAlpha("fade", 4))));
                for (int attempt = 0; attempt < 2; attempt++) {
                    boolean accept = attempt == 1;
                    var update = result(replacement, 2 + attempt);
                    var next = authorizeFixture(UiScriptScalarMount.prepareRootSet(first, runtime, mounted.view(),
                            update, true, List.of(namedAlpha("fade", 4))));
                    assertTrue(UiScriptScalarMount.canCommitRetainedDocument(runtime, replacement,
                            List.of(first), List.of(next)));
                    assertFalse(UiScriptScalarMount.canDeferDocumentReceipts(runtime, replacement,
                            List.of(first), List.of(next)));
                    try (var prepared = UiScriptScalarMount.reserveDocument(runtime, update.publication(), List.of(next))) {
                        assertEquals(accept, runtime.trySetTreeWithPreparedScalars(replacement, actual -> {
                            assertSame(oldRoot, runtime.root());
                            assertNotSame(oldRoot, actual);
                            assertSame(identity, actual.componentIdentities().getFirst());
                            assertEquals(.4f, actual.props().number("runtimeOpacity", -1));
                            assertEquals(24f, actual.props().number("intrinsicWidth", -1));
                            return true;
                        }, actual -> prepared.commitCandidate(actual, () -> {
                            assertTrue(runtime.isPreparedScalarCommitCurrent(actual, tree));
                            assertFalse(runtime.isPreparedScalarCommitCurrent(oldRoot, tree));
                            assertSame(oldRoot, runtime.root());
                            assertSame(storage, oldRoot.props());
                            assertTrue(runtime.isScalarReservationTargetCurrent(oldRoot, identity.instanceId()));
                            assertFalse(runtime.isScalarReservationTargetCurrent(oldRoot, retiredIdentity.instanceId()));
                            assertTrue(retiredIdentity.isMounted());
                            assertEquals(24f, oldRoot.props().number("intrinsicWidth", -1));
                            assertEquals(8f, actual.props().number("intrinsicWidth", -1));
                            for (var writer : old) assertTrue(writer.isActive());
                            return accept;
                        })));
                    }
                    if (!accept) {
                        assertSame(oldRoot, runtime.root());
                        assertSame(storage, oldRoot.props());
                        assertEquals(tree, runtime.treeRevision());
                        assertEquals(program, runtime.renderProgramRevision());
                        assertEquals(.4f, oldRoot.props().number("runtimeOpacity", -1));
                        assertEquals(24f, oldRoot.props().number("intrinsicWidth", -1));
                        for (var writer : old) assertTrue(writer.isActive());
                        assertFalse(next.settled());
                        assertTrue(retiredIdentity.isMounted());
                    } else {
                        UiScriptScalarMount.forgetTransferredDocument(List.of(first));
                        assertNotSame(oldRoot, runtime.root());
                        assertSame(identity, runtime.root().componentIdentities().getFirst());
                        assertTrue(next.settled());
                        assertFalse(retiredIdentity.isMounted());
                        assertTrue(runtime.treeRevision() > tree);
                        for (var writer : old) assertFalse(writer.isActive());
                        assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                        assertEquals(8f, runtime.root().props().number("intrinsicWidth", -1));
                        runtime.layout(null, 0, 0, 100, 100);
                        assertEquals(.8f, runtime.root().props().number("runtimeOpacity", -1));
                        assertEquals(8f, runtime.root().props().number("intrinsicWidth", -1));
                    }
                    assertTrue(identity.isMounted());
                    assertEquals(0, closes.get());
                }
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void replacementDocumentRootTransfersChangedWriterAndRemovalOnlyAfterFinalAdmission() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = nativeLeaf(KEY);
                runtime.setTree(document);
                var oldRoot = runtime.root();
                var identity = oldRoot.componentIdentities().getFirst();
                var mounted = STATE.bind(identity);
                var initial = result(document, 1);
                var first = authorizeFixture(UiScriptScalarMount.prepareRootSet(null, runtime, mounted.view(),
                        initial, true, List.of(namedAlpha("fade", 2), namedWidth("size", 24))));
                var old = first.mountAll(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                var storage = oldRoot.props();
                long tree = runtime.treeRevision(), program = runtime.renderProgramRevision();
                var closes = new java.util.concurrent.atomic.AtomicInteger();
                identity.owner().own(closes::incrementAndGet);
                var replacement = UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.IMAGE,
                        UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", .75f, "intrinsicWidth", 8f)),
                        UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
                for (int attempt = 0; attempt < 2; attempt++) {
                    boolean accept = attempt == 1;
                    var update = result(replacement, 2 + attempt);
                    var next = authorizeFixture(UiScriptScalarMount.prepareRootSet(first, runtime, mounted.view(),
                            update, true, List.of(namedAlpha("fade", 4))));
                    assertTrue(UiScriptScalarMount.canCommitRetainedDocument(runtime, replacement,
                            List.of(first), List.of(next)));
                    assertFalse(UiScriptScalarMount.canDeferDocumentReceipts(runtime, replacement,
                            List.of(first), List.of(next)));
                    try (var prepared = UiScriptScalarMount.reserveDocument(runtime, update.publication(), List.of(next))) {
                        assertEquals(accept, runtime.trySetTreeWithPreparedScalars(replacement, actual -> {
                            assertSame(oldRoot, runtime.root());
                            assertNotSame(oldRoot, actual);
                            assertSame(identity, actual.componentIdentities().getFirst());
                            assertEquals(.4f, actual.props().number("runtimeOpacity", -1));
                            assertEquals(24f, actual.props().number("intrinsicWidth", -1));
                            return true;
                        }, actual -> prepared.commitCandidate(actual, () -> {
                            assertTrue(runtime.isPreparedScalarCommitCurrent(actual, tree));
                            assertFalse(runtime.isPreparedScalarCommitCurrent(oldRoot, tree));
                            assertSame(oldRoot, runtime.root());
                            assertSame(storage, oldRoot.props());
                            assertEquals(24f, oldRoot.props().number("intrinsicWidth", -1));
                            assertEquals(8f, actual.props().number("intrinsicWidth", -1));
                            for (var writer : old) assertTrue(writer.isActive());
                            return accept;
                        })));
                    }
                    if (!accept) {
                        assertSame(oldRoot, runtime.root());
                        assertSame(storage, oldRoot.props());
                        assertEquals(tree, runtime.treeRevision());
                        assertEquals(program, runtime.renderProgramRevision());
                        assertEquals(.4f, oldRoot.props().number("runtimeOpacity", -1));
                        assertEquals(24f, oldRoot.props().number("intrinsicWidth", -1));
                        for (var writer : old) assertTrue(writer.isActive());
                        assertFalse(next.settled());
                    } else {
                        UiScriptScalarMount.forgetTransferredDocument(List.of(first));
                        assertNotSame(oldRoot, runtime.root());
                        assertSame(identity, runtime.root().componentIdentities().getFirst());
                        assertTrue(next.settled());
                        assertTrue(runtime.treeRevision() > tree);
                        for (var writer : old) assertFalse(writer.isActive());
                        assertEquals(.4f, runtime.root().props().number("runtimeOpacity", -1));
                        assertEquals(8f, runtime.root().props().number("intrinsicWidth", -1));
                        runtime.layout(null, 0, 0, 100, 100);
                        assertEquals(.8f, runtime.root().props().number("runtimeOpacity", -1));
                        assertEquals(8f, runtime.root().props().number("intrinsicWidth", -1));
                    }
                    assertTrue(identity.isMounted());
                    assertEquals(0, closes.get());
                }
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void nestedSemanticLeafTransfersExactSourceAndReceiptsAcrossTwoPublications() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String oldKey = KEY + "@component:3:Row:1:c:";
                String newKey = KEY + "@component:3:Row:1:d:";
                String lastKey = KEY + "@component:3:Row:1:e:";
                runtime.setTree(nestedDocument("wrapper", authoredSet(oldKey, List.of()), authoredSet(OTHER, List.of())));
                var root = runtime.root();
                var original = root.children().getFirst();
                var sibling = root.children().getLast();
                var outer = original.componentIdentities().getFirst();
                var inner = original.componentIdentities().getLast();
                var owner = STATE.bind(outer);
                var innerOwner = STATE.bind(inner);
                var definition = new UiScriptScalarMount.SourceDefinition("row", List.of(oldKey),
                        outer.componentType(), outer.localKey(), STATE);
                var definitions = List.of(definition);
                var projections = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions);
                assertEquals(1, projections.size());
                assertSame(owner.view(), projections.getFirst().source());
                var initial = result(nestedDocument("wrapper", authoredSet(oldKey, List.of(
                        namedWire("fade", descriptor(2)), namedWire("size", widthWire(24)))),
                        authoredSet(OTHER, List.of())), 1);
                var captured = UiScriptScalarMount.captureSources(runtime, projections);
                var first = UiScriptScalarMount.prepareAuthorizedDocument(List.of(), runtime, initial, true,
                        captured.authorize(initial.publication()));
                runtime.setTree(initial.root());
                var writers = UiScriptScalarMount.mountDocument(runtime, initial.publication(), first).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                var storage = original.props();
                long tree = runtime.treeRevision();
                var replacement = nestedDocument("wrapper", authoredSet(OTHER, List.of()),
                        authoredSet(newKey, List.of(namedWire("fade", descriptor(4)))));
                var foreign = result(replacement, 2);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareAuthorizedDocument(
                        first, runtime, foreign, true, List.of(authorize(foreign, oldKey, innerOwner))));
                var replacedAncestor = result(nestedDocument("different", authoredSet(newKey,
                        List.of(namedWire("fade", descriptor(4))))), 3);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareAuthorizedDocument(
                        first, runtime, replacedAncestor, true, captured.authorize(replacedAncestor.publication())));
                List<UiScriptScalarMount> accepted = List.of();
                for (int attempt = 0; attempt < 2; attempt++) {
                    boolean accept = attempt == 1;
                    var update = result(replacement, 4 + attempt);
                    var capture = UiScriptScalarMount.captureSources(runtime, projections);
                    var next = UiScriptScalarMount.prepareAuthorizedDocument(first, runtime, update, true,
                            capture.authorize(update.publication()));
                    assertTrue(UiScriptScalarMount.canCommitRetainedDocument(runtime, replacement, first, next));
                    try (var prepared = UiScriptScalarMount.reserveDocument(runtime, update.publication(), next)) {
                        assertEquals(accept, runtime.trySetTreeWithPreparedScalars(replacement,
                                candidate -> capture.snapshotsStillPublished(),
                                candidate -> prepared.commitCandidate(candidate, () -> accept)));
                    }
                    if (!accept) {
                        assertSame(original, root.children().getFirst());
                        assertSame(storage, original.props());
                        assertEquals(tree, runtime.treeRevision());
                        assertTrue(inner.isMounted());
                        for (var writer : writers) assertTrue(writer.isActive());
                    } else {
                        UiScriptScalarMount.forgetTransferredDocument(first);
                        accepted = next;
                        assertSame(sibling, root.children().getFirst());
                        assertSame(outer, root.children().getLast().componentIdentities().getFirst());
                        assertFalse(inner.isMounted());
                        for (var writer : writers) assertFalse(writer.isActive());
                        assertTrue(capture.currentAfterCommit(runtime));
                        assertTrue(capture.snapshotsStillPublishedAfterCommit(runtime));
                    }
                }
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.8f, root.children().getLast().props().number("runtimeOpacity", -1));
                assertEquals(1f, root.children().getLast().props().number("intrinsicWidth", -1));
                assertEquals(projections, UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions));
                var removedDefinition = new UiScriptScalarMount.SourceDefinition("oldInner", List.of(oldKey),
                        "Row", "c", STATE);
                assertEquals(List.of(), UiScriptScalarMount.resolveSourceDefinitions(runtime, List.of(removedDefinition)));
                var live = UiScriptScalarMount.mountDocument(runtime, accepted.getFirst().publication(), accepted)
                        .getFirst().getFirst();
                var refresh = UiScriptScalarMount.captureSources(runtime, projections);
                var unchanged = result(nestedDocument("wrapper", authoredSet(lastKey,
                        List.of(namedWire("fade", descriptor(4)))), authoredSet(OTHER, List.of())), 6);
                var grants = refresh.authorize(unchanged.publication());
                assertEquals(List.of(newKey), grants.getFirst().path());
                var next = UiScriptScalarMount.prepareAuthorizedDocument(accepted, runtime, unchanged, true, grants);
                assertTrue(UiScriptScalarMount.canDeferDocumentReceipts(runtime, unchanged.root(), accepted, next));
                assertTrue(runtime.trySetTreeCandidate(unchanged.root(), candidate ->
                        UiScriptScalarMount.candidateTargetsCurrent(runtime, candidate, next)));
                UiScriptScalarMount.retireDocumentAfterCommit(accepted, next, runtime, unchanged.root());
                var kept = UiScriptScalarMount.mountDocument(runtime, unchanged.publication(), next).getFirst().getFirst();
                assertSame(live, kept);
                assertTrue(kept.isActive());
                assertSame(outer, root.children().getFirst().componentIdentities().getFirst());
                assertEquals(APPLIED, owner.writeDouble(owner.instanceId(), owner.view().snapshot().revision(), 0, .15));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.6f, root.children().getFirst().props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void nestedPrimitiveReplacementTransfersChangedWriterAndRemovalAcrossReorder() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var siblingSpec = nativeLeaf(OTHER);
                var document = detachedBranch("document", nativeLeaf(KEY), siblingSpec);
                runtime.setTree(document);
                var root = runtime.root();
                var oldRoot = root.children().getFirst();
                var sibling = root.children().getLast();
                var identity = oldRoot.componentIdentities().getFirst();
                var mounted = STATE.bind(identity);
                var initial = result(document, 1);
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, mounted.view(),
                        initial, true, List.of(KEY), List.of(namedAlpha("fade", 2), namedWidth("size", 24))));
                var old = first.mountAll(runtime);
                runtime.layout(null, 0, 0, 100, 100);
                var storage = oldRoot.props();
                long tree = runtime.treeRevision(), program = runtime.renderProgramRevision();
                var closes = new java.util.concurrent.atomic.AtomicInteger();
                identity.owner().own(closes::incrementAndGet);
                var replacementLeaf = UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.IMAGE,
                        UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", .75f, "intrinsicWidth", 8f)),
                        UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
                var replacement = detachedBranch("document", siblingSpec, replacementLeaf);
                for (int attempt = 0; attempt < 2; attempt++) {
                    boolean accept = attempt == 1;
                    var update = result(replacement, 2 + attempt);
                    var next = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, mounted.view(),
                            update, true, List.of(KEY), List.of(namedAlpha("fade", 4))));
                    assertTrue(UiScriptScalarMount.canCommitRetainedDocument(runtime, replacement,
                            List.of(first), List.of(next)));
                    assertFalse(UiScriptScalarMount.canDeferDocumentReceipts(runtime, replacement,
                            List.of(first), List.of(next)));
                    try (var prepared = UiScriptScalarMount.reserveDocument(runtime, update.publication(), List.of(next))) {
                        assertEquals(accept, runtime.trySetTreeWithPreparedScalars(replacement, actual -> {
                            assertSame(root, actual);
                            assertSame(sibling, actual.children().getFirst());
                            var target = actual.children().getLast();
                            assertNotSame(oldRoot, target);
                            assertFalse(root.children().contains(oldRoot));
                            assertSame(identity, target.componentIdentities().getFirst());
                            assertEquals(.4f, target.props().number("runtimeOpacity", -1));
                            assertEquals(24f, target.props().number("intrinsicWidth", -1));
                            assertFalse(runtime.isScalarReservationTargetCurrent(oldRoot, identity.instanceId()));
                            return true;
                        }, actual -> prepared.commitCandidate(actual, () -> {
                            assertTrue(runtime.isPreparedScalarCommitCurrent(actual, tree));
                            assertFalse(runtime.isPreparedScalarCommitCurrent(oldRoot, tree));
                            assertSame(root, runtime.root());
                            assertTrue(runtime.isScalarReservationTargetCurrent(oldRoot, identity.instanceId()));
                            assertSame(storage, oldRoot.props());
                            assertEquals(24f, oldRoot.props().number("intrinsicWidth", -1));
                            assertEquals(8f, actual.children().getLast().props().number("intrinsicWidth", -1));
                            for (var writer : old) assertTrue(writer.isActive());
                            return accept;
                        })));
                    }
                    if (!accept) {
                        assertSame(root, runtime.root());
                        assertSame(oldRoot, root.children().getFirst());
                        assertSame(sibling, root.children().getLast());
                        assertTrue(runtime.isScalarReservationTargetCurrent(oldRoot, identity.instanceId()));
                        assertSame(storage, oldRoot.props());
                        assertEquals(tree, runtime.treeRevision());
                        assertEquals(program, runtime.renderProgramRevision());
                        assertEquals(.4f, oldRoot.props().number("runtimeOpacity", -1));
                        assertEquals(24f, oldRoot.props().number("intrinsicWidth", -1));
                        for (var writer : old) assertTrue(writer.isActive());
                        assertFalse(next.settled());
                    } else {
                        UiScriptScalarMount.forgetTransferredDocument(List.of(first));
                        assertSame(root, runtime.root());
                        assertSame(sibling, root.children().getFirst());
                        var target = root.children().getLast();
                        assertNotSame(oldRoot, target);
                        assertFalse(runtime.isScalarReservationTargetCurrent(oldRoot, identity.instanceId()));
                        assertSame(identity, target.componentIdentities().getFirst());
                        assertTrue(next.settled());
                        assertTrue(runtime.treeRevision() > tree);
                        for (var writer : old) assertFalse(writer.isActive());
                        assertEquals(.4f, target.props().number("runtimeOpacity", -1));
                        assertEquals(8f, target.props().number("intrinsicWidth", -1));
                        runtime.layout(null, 0, 0, 100, 100);
                        assertEquals(.8f, target.props().number("runtimeOpacity", -1));
                        assertEquals(8f, target.props().number("intrinsicWidth", -1));
                    }
                    assertTrue(identity.isMounted());
                    assertEquals(0, closes.get());
                }
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void reservedDocumentTransfersAgainstCandidateStorageOrRollsBackNativeJournal() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = detachedBranch("document", nativeLeaf(KEY), nativeLeaf(OTHER));
                var initial = result(document, 1);
                runtime.setTree(document);
                var root = runtime.root();
                var a = root.children().getFirst();
                var b = root.children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, am.view(), initial,
                        true, List.of(KEY), List.of(namedAlpha("fade", 2), namedWidth("size", 24))));
                var second = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, bm.view(), initial,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 3))));
                var old = UiScriptScalarMount.mountDocument(runtime, initial.publication(), List.of(first, second));
                runtime.layout(null, 0, 0, 100, 100);
                var storage = a.props();
                var previousRevision = runtime.treeRevision();
                var previousProgram = runtime.renderProgramRevision();
                var changedA = UiNodeSpec.fromDetachedSnapshot(KEY, UiNodeType.SHAPE,
                        UiProps.fromDetachedSnapshot(Map.of("runtimeOpacity", .75f, "intrinsicWidth", 2f)),
                        UiStyle.DEFAULT, "", null, Map.of(), Map.of(), List.of());
                for (int attempt = 0; attempt < 3; attempt++) {
                    final int pass = attempt;
                    var update = result(detachedBranch("document", nativeLeaf(OTHER), changedA), 2 + attempt);
                    var nextA = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, am.view(), update,
                            true, List.of(KEY), List.of(namedAlpha("fade", 4))));
                    var nextB = authorizeFixture(UiScriptScalarMount.prepareComponentSet(second, runtime, bm.view(), update,
                            true, List.of(OTHER), List.of(namedAlpha("fade", 5), namedWidth("size", 48))));
                    try (var prepared = UiScriptScalarMount.reserveDocument(runtime, update.publication(), List.of(nextA, nextB))) {
                        assertFalse(runtime.isPreparedScalarCommitCurrent(root, previousRevision));
                        boolean published = runtime.trySetTreeWithPreparedScalars(update.root(), candidate -> pass != 0,
                                candidate -> {
                                    assertSame(root, candidate);
                                    assertTrue(runtime.isPreparedScalarCommitCurrent(candidate, previousRevision));
                                    assertEquals(List.of(b, a), candidate.children());
                                    assertNotSame(storage, a.props());
                                    return prepared.commitCandidate(candidate, () -> pass == 2);
                                });
                        assertEquals(pass == 2, published);
                    }
                    assertFalse(runtime.isPreparedScalarCommitCurrent(root, previousRevision));
                    runtime.layout(null, 0, 0, 100, 100);
                    if (pass != 2) {
                        assertEquals(List.of(a, b), root.children());
                        assertSame(storage, a.props());
                        assertEquals(previousRevision, runtime.treeRevision());
                        assertEquals(previousProgram, runtime.renderProgramRevision());
                        assertFalse(nextA.settled());
                        assertFalse(nextB.settled());
                        for (var group : old) for (var writer : group) assertTrue(writer.isActive());
                        assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                        assertEquals(24f, a.props().number("intrinsicWidth", -1));
                        assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                        assertEquals(1f, b.props().number("intrinsicWidth", -1));
                    } else {
                        assertEquals(List.of(b, a), root.children());
                        assertTrue(runtime.treeRevision() > previousRevision);
                        assertTrue(nextA.settled());
                        assertTrue(nextB.settled());
                        for (var group : old) for (var writer : group) assertFalse(writer.isActive());
                        assertEquals(.8f, a.props().number("runtimeOpacity", -1));
                        assertEquals(2f, a.props().number("intrinsicWidth", -1));
                        assertEquals(1f, b.props().number("runtimeOpacity", -1));
                        assertEquals(48f, b.props().number("intrinsicWidth", -1));
                    }
                }
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void scalarRemovalFromSkippedSnapshotRestoresFallbackOnlyOnCommit() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = nativeLeaf(KEY);
                runtime.setTree(document);
                var root = runtime.root();
                var mounted = STATE.bind(root.componentIdentities().getFirst());
                var initial = result(document, 1);
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, mounted.view(),
                        initial, true, List.of(), List.of(namedWidth("size", 24))));
                var writer = first.mountAll(runtime).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                var storage = root.props();
                long tree = runtime.treeRevision();
                long layout = runtime.layoutRevision();
                long program = runtime.renderProgramRevision();
                assertEquals(24f, root.props().number("intrinsicWidth", -1));
                for (int attempt = 0; attempt < 2; attempt++) {
                    boolean accept = attempt == 1;
                    var next = result(document, 2 + attempt);
                    var removed = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, mounted.view(),
                            next, true, List.of(), List.of()));
                    assertTrue(UiScriptScalarMount.canCommitRetainedDocument(runtime, next.root(),
                            List.of(first), List.of(removed)));
                    try (var prepared = UiScriptScalarMount.reserveDocument(runtime, next.publication(), List.of(removed))) {
                        boolean published = runtime.trySetTreeWithPreparedScalars(next.root(), candidate -> true,
                                candidate -> prepared.commitCandidate(candidate, () -> {
                                    assertSame(root, candidate);
                                    assertTrue(writer.isActive());
                                    assertEquals(1f, candidate.props().number("intrinsicWidth", -1));
                                    assertNotSame(storage, candidate.props());
                                    return accept;
                                }));
                        assertEquals(accept, published);
                    }
                    assertSame(root, runtime.root());
                    assertEquals(program, runtime.renderProgramRevision());
                    if (!accept) {
                        assertTrue(writer.isActive());
                        assertSame(storage, root.props());
                        assertEquals(24f, root.props().number("intrinsicWidth", -1));
                        assertEquals(tree, runtime.treeRevision());
                        assertEquals(layout, runtime.layoutRevision());
                    } else {
                        UiScriptScalarMount.forgetTransferredDocument(List.of(first));
                        assertFalse(writer.isActive());
                        assertTrue(removed.settled());
                        assertNotSame(storage, root.props());
                        assertEquals(1f, root.props().number("intrinsicWidth", -1));
                        assertTrue(runtime.treeRevision() > tree);
                        assertTrue(runtime.layoutRevision() > layout);
                        runtime.layout(null, 0, 0, 100, 100);
                        assertEquals(1f, root.props().number("intrinsicWidth", -1));
                    }
                }
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void documentSetReservationFailurePreservesEarlierOwnersAndCanRetryOnNextPublication() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var document = detachedBranch("document", nativeLeaf(KEY), nativeLeaf(OTHER));
                var initial = result(document, 1);
                runtime.setTree(document);
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bc = b.componentIdentities().getFirst();
                var bm = STATE.bind(bc);
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, am.view(), initial,
                        true, List.of(KEY), List.of(namedAlpha("fade", 2))));
                var second = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, bm.view(), initial,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 3))));
                var before = UiScriptScalarMount.mountDocument(runtime, initial.publication(), List.of(first, second));
                runtime.layout(null, 0, 0, 100, 100);
                var update = result(document, 2);
                var nextA = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, am.view(), update,
                        true, List.of(KEY), List.of(namedAlpha("fade", 4), namedWidth("size", 48))));
                var nextB = authorizeFixture(UiScriptScalarMount.prepareComponentSet(second, runtime, bm.view(), update,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 5))));
                runtime.setTree(update.root());
                first.retireAfterCommit(nextA, runtime, update.root());
                second.retireAfterCommit(nextB, runtime, update.root());
                try (var blocked = new OwnerScope(UiScriptScalarMountTest.class,
                        OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                    var cell = bc.state(UiComponentIdentity.doubleState(1));
                    for (int i = 0; i < 255; i++) cell.subscribe(blocked);
                    assertThrows(IllegalStateException.class, () -> UiScriptScalarMount.mountDocument(
                            runtime, update.publication(), List.of(nextA, nextB)));
                    assertTrue(before.getFirst().getFirst().isActive());
                    assertTrue(before.getLast().getFirst().isActive());
                    assertFalse(nextA.pending());
                    assertFalse(nextB.pending());
                    runtime.layout(null, 0, 0, 100, 100);
                    assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                    assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                    assertEquals(1f, a.props().number("intrinsicWidth", -1));
                }
                var retry = result(document, 3);
                var retryA = authorizeFixture(UiScriptScalarMount.prepareComponentSet(nextA, runtime, am.view(), retry,
                        true, List.of(KEY), List.of(namedAlpha("fade", 4), namedWidth("size", 48))));
                var retryB = authorizeFixture(UiScriptScalarMount.prepareComponentSet(nextB, runtime, bm.view(), retry,
                        true, List.of(OTHER), List.of(namedAlpha("fade", 5))));
                runtime.setTree(retry.root());
                nextA.retireAfterCommit(retryA, runtime, retry.root());
                nextB.retireAfterCommit(retryB, runtime, retry.root());
                assertEquals(2, UiScriptScalarMount.mountDocument(runtime, retry.publication(), List.of(retryA, retryB)).size());
                assertFalse(before.getFirst().getFirst().isActive());
                assertFalse(before.getLast().getFirst().isActive());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void nestedSetsResolveFullKeyedPathsAndRetainAcrossParentReorder() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String leaf = KEY + "@component:5:Inner:1:x:";
                var left = detachedBranch("left", nativeLeaf(leaf));
                var right = detachedBranch("right", nativeLeaf(leaf));
                var initial = result(detachedBranch("document", left, right), 1);
                runtime.setTree(initial.root());
                var a = runtime.root().children().getFirst().children().getFirst();
                var b = runtime.root().children().getLast().children().getFirst();
                var am = STATE.bind(a.componentIdentities().getLast());
                var bm = STATE.bind(b.componentIdentities().getLast());
                var aPath = List.of("left", leaf);
                var bPath = List.of("right", leaf);
                var fade = namedAlpha("fade", 2);
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, am.view(), initial,
                        true, aPath, List.of(fade, namedWidth("size", 24))));
                var other = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, bm.view(), initial,
                        true, bPath, List.of(namedAlpha("fade", 3))));
                var writers = first.mountAll(runtime);
                var otherWriter = other.mountAll(runtime).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));

                var reordered = result(detachedBranch("document", right, left), 2);
                var next = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, am.view(), reordered,
                        true, aPath, List.of(namedWidth("size", 24), fade)));
                var otherNext = authorizeFixture(UiScriptScalarMount.prepareComponentSet(other, runtime, bm.view(), reordered,
                        true, bPath, List.of(namedAlpha("fade", 3))));
                runtime.setTree(reordered.root());
                first.retireAfterCommit(next, runtime, reordered.root());
                other.retireAfterCommit(otherNext, runtime, reordered.root());
                assertEquals(List.of(writers.get(1), writers.get(0)), next.mountAll(runtime));
                assertSame(otherWriter, otherNext.mountAll(runtime).getFirst());
                assertSame(a, runtime.root().children().getLast().children().getFirst());
                assertSame(b, runtime.root().children().getFirst().children().getFirst());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void nestedPathRejectsForeignSourceAmbiguityAndChangedReceiptAddress() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String leaf = KEY + "@component:5:Inner:1:x:";
                var left = detachedBranch("left", nativeLeaf(leaf));
                var right = detachedBranch("right", nativeLeaf(leaf));
                var initial = result(detachedBranch("document", left, right), 1);
                runtime.setTree(initial.root());
                var a = runtime.root().children().getFirst().children().getFirst();
                var mounted = STATE.bind(a.componentIdentities().getLast());
                var path = List.of("left", leaf);
                var declarations = List.of(namedAlpha("fade", 2));
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, mounted.view(), initial,
                        true, path, declarations));
                var writer = first.mountAll(runtime).getFirst();
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareComponentSet(null,
                        runtime, mounted.view(), initial, true, List.of("right", leaf), declarations));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareComponentSet(first,
                        runtime, mounted.view(), initial, true, List.of("right", leaf), declarations));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareComponentSet(null,
                        runtime, mounted.view(), initial, true, List.of("left", KEY), declarations));
                var ambiguous = result(detachedBranch("document", detachedBranch("left", nativeLeaf(leaf),
                        nativeLeaf(KEY + "@component:5:Inner:1:y:")), right), 2);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.prepareComponentSet(first,
                        runtime, mounted.view(), ambiguous, true, path, declarations));
                assertTrue(writer.isActive());
                assertSame(writer, first.mountAll(runtime).getFirst());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void recycledNestedComponentCannotConsumeAnOldPendingMount() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String leaf = KEY + "@component:5:Inner:1:x:";
                var branch = detachedBranch("left", nativeLeaf(leaf));
                var initial = result(detachedBranch("document", branch), 1);
                runtime.setTree(initial.root());
                var a = runtime.root().children().getFirst().children().getFirst();
                var mounted = STATE.bind(a.componentIdentities().getLast());
                var path = List.of("left", leaf);
                var declarations = List.of(namedAlpha("fade", 2));
                var first = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, mounted.view(), initial,
                        true, path, declarations));
                var writer = first.mountAll(runtime).getFirst();
                var pending = authorizeFixture(UiScriptScalarMount.prepareComponentSet(first, runtime, mounted.view(),
                        result(initial.root(), 2), true, path, List.of(namedAlpha("fade", 3))));
                runtime.setTree(detachedBranch("document"));
                assertFalse(writer.isActive());
                runtime.setTree(initial.root());
                var recycled = runtime.root().children().getFirst().children().getFirst();
                var newOwner = STATE.bind(recycled.componentIdentities().getLast());
                assertNotEquals(mounted.instanceId(), newOwner.instanceId());
                assertThrows(IllegalStateException.class, () -> pending.mountAll(runtime));
                var fresh = authorizeFixture(UiScriptScalarMount.prepareComponentSet(null, runtime, newOwner.view(),
                        result(initial.root(), 3), true, path, declarations));
                assertTrue(fresh.mountAll(runtime).getFirst().isActive());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void nativeBatchAdmitsMultipleDestinationsAndIndependentNestedOwners() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String inner = "@component:5:Inner:1:x:";
                var left = nativeLeaf(KEY + inner);
                var right = nativeLeaf(OTHER + inner);
                runtime.setTree(UiNodeSpec.root(left, right));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getLast());
                var bm = STATE.bind(b.componentIdentities().getLast());
                var writers = UiScriptScalarMount.admitAll(runtime, List.of(alpha("fade", am, a, 2),
                        new UiScriptScalarMount.Admission("size", am, a, width(24)), alpha("fade", bm, b, 3)));
                assertEquals(3, writers.size());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(24f, a.props().number("intrinsicWidth", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                runtime.setTree(UiNodeSpec.root(right, left));
                assertSame(a, runtime.root().children().getLast());
                var observed = am.view().snapshot();
                assertEquals(APPLIED, am.writeDouble(am.instanceId(), observed.revision(), 0, .35));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.7f, a.props().number("runtimeOpacity", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                runtime.setTree(UiNodeSpec.root(right));
                assertFalse(writers.get(0).isActive());
                assertFalse(writers.get(1).isActive());
                assertTrue(writers.get(2).isActive());
                assertThrows(IllegalArgumentException.class,
                        () -> UiScriptScalarMount.admitAll(runtime, List.of(alpha("fade", am, a, 2))));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void nativeBatchPreflightsWholeSetAndRejectsSharedRootOrDuplicateLocalIdentity() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY + "@component:5:Inner:1:x:"));
                var root = runtime.root();
                var outer = STATE.bind(root.componentIdentities().getFirst());
                var inner = STATE.bind(root.componentIdentities().getLast());
                var alpha = alpha("fade", outer, root, 2);
                var size = new UiScriptScalarMount.Admission("fade", outer, root, width(24));
                assertThrows(IllegalArgumentException.class,
                        () -> UiScriptScalarMount.admitAll(runtime, List.of(alpha, size)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.admitAll(runtime,
                        List.of(alpha, alpha("other", inner, root, 3))));
                var bad = UiScriptScalarDeclaration.decode(Map.of("destination", "intrinsicWidth",
                        "inputs", List.of(List.of(1, "px")),
                        "instructions", List.of(List.of(INPUT, 0, -1, -1, 0, "scalar"))));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.admitAll(runtime,
                        List.of(alpha, new UiScriptScalarMount.Admission("invalid", inner, root, bad))));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(1f, root.props().number("runtimeOpacity", -1));
                assertEquals(1f, root.props().number("intrinsicWidth", -1));
                var writer = UiScriptScalarMount.admitAll(runtime, List.of(alpha)).getFirst();
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.admitAll(runtime,
                        List.of(new UiScriptScalarMount.Admission("size", inner, root, width(24)), alpha)));
                assertTrue(writer.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, root.props().number("runtimeOpacity", -1));
                assertEquals(1f, root.props().number("intrinsicWidth", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void nativeIdentityCannotBeReusedAcrossBatchesUntilItsExactWriterRetires() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var target = runtime.root();
                var mounted = STATE.bind(target.componentIdentities().getFirst());
                var fade = alpha("shared", mounted, target, 2);
                var size = new UiScriptScalarMount.Admission("shared", mounted, target, width(24));
                var first = UiScriptScalarMount.admitAll(runtime, List.of(fade)).getFirst();
                assertThrows(IllegalArgumentException.class,
                        () -> UiScriptScalarMount.admitAll(runtime, List.of(size)));
                assertThrows(IllegalArgumentException.class,
                        () -> mounted.bindDetachedScalar(runtime, fade.descriptor()));
                runtime.layout(null, 0, 0, 100, 100);
                assertTrue(first.isActive());
                assertEquals(.4f, target.props().number("runtimeOpacity", -1));
                assertEquals(1f, target.props().number("intrinsicWidth", -1));
                mounted.retireDetachedScalar(fade.descriptor(), first);
                assertFalse(first.isActive());
                var successor = UiScriptScalarMount.admitAll(runtime, List.of(size)).getFirst();
                mounted.retireDetachedScalar(fade.descriptor(), first);
                assertTrue(successor.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(24f, target.props().number("intrinsicWidth", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void nativeBatchRollsBackNewWritersWhenLaterSubscriptionCapacityIsExhausted() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(UiNodeSpec.root(nativeLeaf(KEY), nativeLeaf(OTHER)));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bc = b.componentIdentities().getFirst();
                var bm = STATE.bind(bc);
                var stable = UiScriptScalarMount.admitAll(runtime, List.of(
                        new UiScriptScalarMount.Admission("size", am, a, width(24)))).getFirst();
                var aRequest = alpha("fade", am, a, 2);
                var bRequest = alpha("fade", bm, b, 3);
                try (var blocked = new OwnerScope(UiScriptScalarMountTest.class,
                        OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                    var cell = bc.state(UiComponentIdentity.doubleState(1));
                    for (int i = 0; i < 256; i++) cell.subscribe(blocked);
                    for (int i = 0; i < 300; i++) {
                        assertThrows(IllegalStateException.class, () -> UiScriptScalarMount.admitAll(runtime,
                                List.of(aRequest, bRequest)));
                    }
                    runtime.layout(null, 0, 0, 100, 100);
                    assertTrue(stable.isActive());
                    assertEquals(24f, a.props().number("intrinsicWidth", -1));
                    assertEquals(1f, a.props().number("runtimeOpacity", -1));
                    assertEquals(1f, b.props().number("runtimeOpacity", -1));
                }
                assertEquals(2, UiScriptScalarMount.admitAll(runtime, List.of(aRequest, bRequest)).size());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void nativeBatchRetainsExactWritersAcrossReorderAndAddsNewDestinations() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var left = nativeLeaf(KEY);
                var right = nativeLeaf(OTHER);
                runtime.setTree(UiNodeSpec.root(left, right));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var fadeA = alpha("fade", am, a, 2);
                var fadeB = alpha("fade", bm, b, 3);
                var old = UiScriptScalarMount.admitAll(runtime, List.of(fadeA, fadeB));
                var receipts = List.of(new UiScriptScalarMount.Retained(fadeA, old.getFirst()),
                        new UiScriptScalarMount.Retained(fadeB, old.getLast()));
                runtime.layout(null, 0, 0, 100, 100);
                runtime.setTree(UiNodeSpec.root(right, left));
                var size = new UiScriptScalarMount.Admission("size", am, a, width(24));
                var next = UiScriptScalarMount.retainAndAdmitAll(runtime, List.of(fadeB, size, fadeA), receipts);
                assertSame(old.getLast(), next.getFirst());
                assertSame(old.getFirst(), next.getLast());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                assertEquals(24f, a.props().number("intrinsicWidth", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void retainedBatchRejectsStaleChangedAndMissingReceiptsWithoutRetiringLiveWriter() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var target = runtime.root();
                var mounted = STATE.bind(target.componentIdentities().getFirst());
                var fade = alpha("fade", mounted, target, 2);
                var first = UiScriptScalarMount.admitAll(runtime, List.of(fade)).getFirst();
                var stale = new UiScriptScalarMount.Retained(fade, first);
                mounted.retireDetachedScalar(fade.descriptor(), first);
                var current = UiScriptScalarMount.admitAll(runtime, List.of(fade)).getFirst();
                var receipt = new UiScriptScalarMount.Retained(fade, current);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.retainAndAdmitAll(
                        runtime, List.of(fade), List.of(stale)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.retainAndAdmitAll(
                        runtime, List.of(alpha("fade", mounted, target, 3)), List.of(receipt)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.retainAndAdmitAll(
                        runtime, List.of(), List.of(receipt)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.retainAndAdmitAll(
                        runtime, List.of(fade), List.of(receipt, receipt)));
                assertTrue(current.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, target.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void retainedBatchFailureRollsBackOnlyNewWriters() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(UiNodeSpec.root(nativeLeaf(KEY), nativeLeaf(OTHER)));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bc = b.componentIdentities().getFirst();
                var bm = STATE.bind(bc);
                var fade = alpha("fade", am, a, 2);
                var stable = UiScriptScalarMount.admitAll(runtime, List.of(fade)).getFirst();
                var receipt = new UiScriptScalarMount.Retained(fade, stable);
                var size = new UiScriptScalarMount.Admission("size", am, a, width(24));
                var next = List.of(size, fade, alpha("fade", bm, b, 3));
                try (var blocked = new OwnerScope(UiScriptScalarMountTest.class,
                        OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                    var cell = bc.state(UiComponentIdentity.doubleState(1));
                    for (int i = 0; i < 256; i++) cell.subscribe(blocked);
                    assertThrows(IllegalStateException.class, () -> UiScriptScalarMount.retainAndAdmitAll(
                            runtime, next, List.of(receipt)));
                    runtime.layout(null, 0, 0, 100, 100);
                    assertTrue(stable.isActive());
                    assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                    assertEquals(1f, a.props().number("intrinsicWidth", -1));
                    assertEquals(1f, b.props().number("runtimeOpacity", -1));
                }
                var writers = UiScriptScalarMount.retainAndAdmitAll(runtime, next, List.of(receipt));
                assertSame(stable, writers.get(1));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(24f, a.props().number("intrinsicWidth", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void batchRemovalRestoresAuthoredFallbackAfterIndependentAddition() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(UiNodeSpec.root(nativeLeaf(KEY), nativeLeaf(OTHER)));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var fade = alpha("fade", am, a, 2);
                var size = new UiScriptScalarMount.Admission("size", am, a, width(24));
                var before = UiScriptScalarMount.admitAll(runtime, List.of(fade, size));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                var removal = new UiScriptScalarMount.Removal(
                        new UiScriptScalarMount.Retained(fade, before.getFirst()), 1f);
                var retained = new UiScriptScalarMount.Retained(size, before.getLast());
                var next = UiScriptScalarMount.reconcileAll(runtime,
                        List.of(alpha("fade", bm, b, 3), size), List.of(retained), List.of(removal));
                assertFalse(before.getFirst().isActive());
                assertSame(before.getLast(), next.getLast());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(1f, a.props().number("runtimeOpacity", -1));
                assertEquals(24f, a.props().number("intrinsicWidth", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                var successor = UiScriptScalarMount.admitAll(runtime, List.of(fade)).getFirst();
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.reconcileAll(
                        runtime, List.of(), List.of(), List.of(removal)));
                assertTrue(successor.isActive());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void failedAdditionPreservesRemovedWriterAndDoesNotRestoreFallbackEarly() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(UiNodeSpec.root(nativeLeaf(KEY), nativeLeaf(OTHER)));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bc = b.componentIdentities().getFirst();
                var bm = STATE.bind(bc);
                var fade = alpha("fade", am, a, 2);
                var writer = UiScriptScalarMount.admitAll(runtime, List.of(fade)).getFirst();
                runtime.layout(null, 0, 0, 100, 100);
                var removal = new UiScriptScalarMount.Removal(new UiScriptScalarMount.Retained(fade, writer), 1f);
                var size = new UiScriptScalarMount.Admission("size", am, a, width(24));
                var next = List.of(size, alpha("fade", bm, b, 3));
                try (var blocked = new OwnerScope(UiScriptScalarMountTest.class,
                        OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                    var cell = bc.state(UiComponentIdentity.doubleState(1));
                    for (int i = 0; i < 256; i++) cell.subscribe(blocked);
                    assertThrows(IllegalStateException.class, () -> UiScriptScalarMount.reconcileAll(
                            runtime, next, List.of(), List.of(removal)));
                    runtime.layout(null, 0, 0, 100, 100);
                    assertTrue(writer.isActive());
                    assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                    assertEquals(1f, a.props().number("intrinsicWidth", -1));
                    assertEquals(1f, b.props().number("runtimeOpacity", -1));
                }
                assertEquals(2, UiScriptScalarMount.reconcileAll(runtime, next, List.of(), List.of(removal)).size());
                assertFalse(writer.isActive());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void duplicateRemovalAndOverlappingReplacementRejectBeforeMutation() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var target = runtime.root();
                var mounted = STATE.bind(target.componentIdentities().getFirst());
                var fade = alpha("fade", mounted, target, 2);
                var writer = UiScriptScalarMount.admitAll(runtime, List.of(fade)).getFirst();
                var receipt = new UiScriptScalarMount.Retained(fade, writer);
                var removal = new UiScriptScalarMount.Removal(receipt, 1f);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.reconcileAll(
                        runtime, List.of(), List.of(), List.of(removal, removal)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.reconcileAll(
                        runtime, List.of(fade), List.of(receipt), List.of(removal)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.reconcileAll(
                        runtime, List.of(alpha("other", mounted, target, 3)), List.of(), List.of(removal)));
                assertThrows(IllegalArgumentException.class, () -> new UiScriptScalarMount.Removal(receipt, Float.NaN));
                assertTrue(writer.isActive());
                assertTrue(UiScriptScalarMount.reconcileAll(runtime, List.of(), List.of(), List.of(removal)).isEmpty());
                assertFalse(writer.isActive());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void reservedSuccessorDoesNotPublishBeforeTransferAndCanBeCancelled() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var target = runtime.root();
                var mounted = STATE.bind(target.componentIdentities().getFirst());
                var original = width(24);
                var writer = mounted.bindDetachedScalar(runtime, "size", original);
                runtime.layout(null, 0, 0, 100, 100);
                try (var staging = new OwnerScope(UiScriptScalarMountTest.class,
                        OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                    var reserved = writer.reserveScopedReplacement(width(48).program(), List.of(), staging);
                    assertTrue(writer.isActive());
                    assertFalse(reserved.isActive());
                    assertFalse(reserved.publish());
                    runtime.layout(null, 0, 0, 100, 100);
                    assertEquals(24f, target.props().number("intrinsicWidth", -1));
                    assertThrows(IllegalStateException.class,
                            () -> writer.reserveScopedReplacement(width(64).program(), List.of(), staging));
                }
                assertTrue(writer.isActive());
                assertEquals(24f, target.props().number("intrinsicWidth", -1));
                var next = mounted.replaceDetachedScalar(runtime, "size", original, writer, width(48));
                assertFalse(writer.isActive());
                assertTrue(next.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(48f, target.props().number("intrinsicWidth", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void exhaustedReplacementReservationPreservesExactOldWriter() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var target = runtime.root();
                var component = target.componentIdentities().getFirst();
                var mounted = STATE.bind(component);
                var previous = UiScriptScalarDeclaration.decode(descriptor(2));
                var successor = UiScriptScalarDeclaration.decode(descriptor(3));
                var writer = mounted.bindDetachedScalar(runtime, "fade", previous);
                runtime.layout(null, 0, 0, 100, 100);
                try (var blocked = new OwnerScope(UiScriptScalarMountTest.class,
                        OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                    var cell = component.state(UiComponentIdentity.doubleState(1));
                    for (int i = 0; i < 255; i++) cell.subscribe(blocked);
                    assertThrows(IllegalStateException.class,
                            () -> mounted.replaceDetachedScalar(runtime, "fade", previous, writer, successor));
                    assertTrue(writer.isActive());
                    assertTrue(mounted.ownsDetachedScalar(runtime, "fade", previous, writer));
                    var observed = mounted.view().snapshot();
                    assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .35));
                    runtime.layout(null, 0, 0, 100, 100);
                    assertEquals(.7f, target.props().number("runtimeOpacity", -1));
                }
                var next = mounted.replaceDetachedScalar(runtime, "fade", previous, writer, successor);
                assertTrue(mounted.ownsDetachedScalar(runtime, "fade", successor, next));
                assertThrows(IllegalArgumentException.class,
                        () -> mounted.replaceDetachedScalar(runtime, "fade", previous, writer, successor));
                mounted.retireDetachedScalar(previous, writer);
                assertTrue(next.isActive());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void retirementCancelsUncommittedSuccessor() {
        try (var services = sources(); var staging = new OwnerScope(UiScriptScalarMountTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var writer = mounted.bindDetachedScalar(runtime, "size", width(24));
                var reserved = writer.reserveScopedReplacement(width(48).program(), List.of(), staging);
                runtime.setTree(null);
                assertFalse(writer.isActive());
                assertFalse(reserved.isActive());
                assertThrows(IllegalStateException.class, () -> writer.commitReservedReplacement(reserved));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void batchReplacementTransfersTwoWritersAndCommitsIndependentChanges() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(UiNodeSpec.root(nativeLeaf(KEY), nativeLeaf(OTHER)));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var fadeA = alpha("fade", am, a, 2);
                var fadeB = alpha("fade", bm, b, 3);
                var sizeA = new UiScriptScalarMount.Admission("size", am, a, width(24));
                var before = UiScriptScalarMount.admitAll(runtime, List.of(fadeA, fadeB, sizeA));
                runtime.layout(null, 0, 0, 100, 100);
                var nextA = alpha("fade", am, a, 3);
                var nextB = alpha("fade", bm, b, 4);
                var sizeB = new UiScriptScalarMount.Admission("size", bm, b, width(48));
                var remove = new UiScriptScalarMount.Removal(
                        new UiScriptScalarMount.Retained(sizeA, before.get(2)), 1f);
                var replacements = List.of(
                        new UiScriptScalarMount.Replacement(new UiScriptScalarMount.Retained(fadeA, before.get(0))),
                        new UiScriptScalarMount.Replacement(new UiScriptScalarMount.Retained(fadeB, before.get(1))));
                var requests = List.of(nextB, sizeB, nextA);
                // Abort mixed additions, replacements and removals without publishing any output.
                // Repeated aborts must release both the destination and subscription reservations.
                for (int i = 0; i < 300; i++) {
                    try (var batch = UiScriptScalarMount.reserveAll(runtime, requests, List.of(), List.of(remove), replacements)) {
                        for (var writer : before) assertTrue(writer.isActive());
                        if ((i & 1) == 0) {
                            assertThrows(UiScriptScalarMount.PublicationRevoked.class, () -> batch.commit(() -> false));
                            assertThrows(IllegalStateException.class, () -> batch.commit(() -> true));
                        }
                    }
                }
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                assertEquals(24f, a.props().number("intrinsicWidth", -1));
                assertEquals(1f, b.props().number("intrinsicWidth", -1));
                for (var writer : before) assertTrue(writer.isActive());
                assertTrue(am.ownsDetachedScalar(runtime, "fade", fadeA.descriptor(), before.getFirst()));
                assertTrue(bm.ownsDetachedScalar(runtime, "fade", fadeB.descriptor(), before.get(1)));
                assertTrue(am.ownsDetachedScalar(runtime, "size", sizeA.descriptor(), before.getLast()));
                // Inject a late component revision change into the last replacement after every
                // transfer was prepared. This intentionally violates the pure-predicate contract
                // to exercise the defensive whole-batch validation before the first transfer.
                try (var batch = UiScriptScalarMount.reserveAll(runtime, requests, List.of(), List.of(remove), replacements)) {
                    assertThrows(IllegalStateException.class, () -> batch.commit(() -> {
                        assertEquals(APPLIED, am.writeBoolean(am.instanceId(), am.view().snapshot().revision(), 2, true));
                        return true;
                    }));
                    assertThrows(IllegalStateException.class, () -> batch.commit(() -> true));
                }
                for (var writer : before) assertTrue(writer.isActive());
                assertTrue(am.ownsDetachedScalar(runtime, "fade", fadeA.descriptor(), before.getFirst()));
                assertTrue(bm.ownsDetachedScalar(runtime, "fade", fadeB.descriptor(), before.get(1)));
                assertTrue(am.ownsDetachedScalar(runtime, "size", sizeA.descriptor(), before.getLast()));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                assertEquals(24f, a.props().number("intrinsicWidth", -1));
                assertEquals(1f, b.props().number("intrinsicWidth", -1));
                var after = UiScriptScalarMount.reconcileAll(runtime, requests, List.of(), List.of(remove), replacements);
                for (var writer : before) assertFalse(writer.isActive());
                for (var writer : after) assertTrue(writer.isActive());
                assertTrue(bm.ownsDetachedScalar(runtime, "fade", nextB.descriptor(), after.getFirst()));
                assertTrue(am.ownsDetachedScalar(runtime, "fade", nextA.descriptor(), after.getLast()));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.6f, a.props().number("runtimeOpacity", -1));
                assertEquals(.8f, b.props().number("runtimeOpacity", -1));
                assertEquals(1f, a.props().number("intrinsicWidth", -1));
                assertEquals(48f, b.props().number("intrinsicWidth", -1));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.reconcileAll(
                        runtime, requests, List.of(), List.of(), replacements));
                for (var writer : after) assertTrue(writer.isActive());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void laterReplacementReservationFailureKeepsAllOldReceiptsAndCancelsNewWork() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(UiNodeSpec.root(nativeLeaf(KEY), nativeLeaf(OTHER)));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bc = b.componentIdentities().getFirst();
                var bm = STATE.bind(bc);
                var fadeA = alpha("fade", am, a, 2);
                var fadeB = alpha("fade", bm, b, 3);
                var sizeB = new UiScriptScalarMount.Admission("size", bm, b, width(24));
                var before = UiScriptScalarMount.admitAll(runtime, List.of(fadeA, fadeB, sizeB));
                runtime.layout(null, 0, 0, 100, 100);
                var requests = List.of(alpha("fade", am, a, 3),
                        new UiScriptScalarMount.Admission("size", am, a, width(48)), alpha("fade", bm, b, 4));
                var remove = new UiScriptScalarMount.Removal(
                        new UiScriptScalarMount.Retained(sizeB, before.get(2)), 1f);
                var replacements = List.of(
                        new UiScriptScalarMount.Replacement(new UiScriptScalarMount.Retained(fadeA, before.get(0))),
                        new UiScriptScalarMount.Replacement(new UiScriptScalarMount.Retained(fadeB, before.get(1))));
                try (var blocked = new OwnerScope(UiScriptScalarMountTest.class,
                        OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                    var cell = bc.state(UiComponentIdentity.doubleState(1));
                    for (int i = 0; i < 254; i++) cell.subscribe(blocked);
                    // The two existing writers already occupy two subscription slots.
                    assertThrows(IllegalStateException.class, () -> UiScriptScalarMount.reconcileAll(
                            runtime, requests, List.of(), List.of(remove), replacements));
                    for (var writer : before) assertTrue(writer.isActive());
                    assertTrue(am.ownsDetachedScalar(runtime, "fade", fadeA.descriptor(), before.getFirst()));
                    assertTrue(bm.ownsDetachedScalar(runtime, "fade", fadeB.descriptor(), before.get(1)));
                    runtime.layout(null, 0, 0, 100, 100);
                    assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                    assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                    assertEquals(1f, a.props().number("intrinsicWidth", -1));
                    assertEquals(24f, b.props().number("intrinsicWidth", -1));
                }
                assertEquals(3, UiScriptScalarMount.reconcileAll(runtime, requests, List.of(),
                        List.of(remove), replacements).size());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void invalidInitialOutputRollsBackWholeScalarBatchBeforeWriterTransfer() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(UiNodeSpec.root(nativeLeaf(KEY), nativeLeaf(OTHER)));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var fadeA = alpha("fade", am, a, 2);
                var fadeB = alpha("fade", bm, b, 3);
                var sizeB = new UiScriptScalarMount.Admission("size", bm, b, width(24));
                var before = UiScriptScalarMount.admitAll(runtime, List.of(fadeA, fadeB, sizeB));
                runtime.layout(null, 0, 0, 100, 100);
                var replacements = List.of(
                        new UiScriptScalarMount.Replacement(new UiScriptScalarMount.Retained(fadeA, before.getFirst())),
                        new UiScriptScalarMount.Replacement(new UiScriptScalarMount.Retained(fadeB, before.get(1))));
                var removal = new UiScriptScalarMount.Removal(
                        new UiScriptScalarMount.Retained(sizeB, before.getLast()), 1f);
                // The second replacement has a finite double result outside float range.
                var invalid = List.of(alpha("fade", am, a, 4),
                        new UiScriptScalarMount.Admission("size", am, a, width(48)),
                        alpha("fade", bm, b, Double.MAX_VALUE));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.reconcileAll(
                        runtime, invalid, List.of(), List.of(removal), replacements));
                for (var writer : before) assertTrue(writer.isActive());
                assertTrue(am.ownsDetachedScalar(runtime, "fade", fadeA.descriptor(), before.getFirst()));
                assertTrue(bm.ownsDetachedScalar(runtime, "fade", fadeB.descriptor(), before.get(1)));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, a.props().number("runtimeOpacity", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
                assertEquals(1f, a.props().number("intrinsicWidth", -1));
                assertEquals(24f, b.props().number("intrinsicWidth", -1));
                var retry = List.of(alpha("fade", am, a, 4),
                        new UiScriptScalarMount.Admission("size", am, a, width(48)), alpha("fade", bm, b, 5));
                assertEquals(3, UiScriptScalarMount.reconcileAll(runtime, retry, List.of(),
                        List.of(removal), replacements).size());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.8f, a.props().number("runtimeOpacity", -1));
                assertEquals(1f, b.props().number("runtimeOpacity", -1));
                assertEquals(48f, a.props().number("intrinsicWidth", -1));
                assertEquals(1f, b.props().number("intrinsicWidth", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void invalidProspectiveScalarRejectsReorderedDocumentBeforeTreeMutation() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredSet(KEY, List.of()), authoredSet(OTHER, List.of())));
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var fade = namedWire("fade", descriptor(2));
                var initial = result(nestedDocument("wrapper", authoredSet(KEY, List.of(fade)),
                        authoredSet(OTHER, List.of(fade))), 1);
                var first = UiScriptScalarMount.prepareAuthorizedDocument(List.of(), runtime, initial, true,
                        List.of(authorize(initial, KEY, am), authorize(initial, OTHER, bm)));
                runtime.setTree(initial.root());
                var writers = UiScriptScalarMount.mountDocument(runtime, initial.publication(), first);
                runtime.layout(null, 0, 0, 100, 100);
                long tree = runtime.treeRevision();
                var changed = namedWire("fade", descriptor(3));
                var divide = namedWire("fade", Map.of("destination", "runtimeOpacity",
                        "inputs", List.of(List.of(0, "scalar")),
                        "instructions", List.of(List.of(CONSTANT, -1, -1, -1, .2, "scalar"),
                                List.of(INPUT, 0, -1, -1, 0, "scalar"),
                                List.of(DIVIDE, 0, 1, -1, 0, "scalar"))));
                var candidate = result(nestedDocument("wrapper", authoredSet(OTHER, List.of(changed)),
                        authoredSet(KEY, List.of(divide))), 2);
                assertEquals(APPLIED, am.writeDouble(am.instanceId(), am.view().snapshot().revision(), 0, 0));
                runtime.layout(null, 0, 0, 100, 100);
                assertThrows(UiMountedState.InitialScalarOutputRejected.class, () ->
                        UiScriptScalarMount.prepareAuthorizedDocument(first, runtime, candidate, true,
                                List.of(authorize(candidate, KEY, am), authorize(candidate, OTHER, bm))));
                assertEquals(tree, runtime.treeRevision());
                assertSame(a, runtime.root().children().getFirst());
                assertSame(b, runtime.root().children().getLast());
                assertTrue(writers.getFirst().getFirst().isActive());
                assertTrue(writers.getLast().getFirst().isActive());
                assertEquals(0f, a.props().number("runtimeOpacity", -1));
                assertEquals(.4f, b.props().number("runtimeOpacity", -1));

                // Recovery of a native-only input permits a fresh preparation of the same declarations.
                assertEquals(APPLIED, am.writeDouble(am.instanceId(), am.view().snapshot().revision(), 0, .4));
                var retry = result(candidate.root(), 3);
                var next = UiScriptScalarMount.prepareAuthorizedDocument(first, runtime, retry, true,
                        List.of(authorize(retry, KEY, am), authorize(retry, OTHER, bm)));
                runtime.setTree(retry.root());
                UiScriptScalarMount.retireDocumentAfterCommit(first, next, runtime, retry.root());
                UiScriptScalarMount.mountDocument(runtime, retry.publication(), next);
                runtime.layout(null, 0, 0, 100, 100);
                assertSame(b, runtime.root().children().getFirst());
                assertFalse(writers.getFirst().getFirst().isActive());
                assertFalse(writers.getLast().getFirst().isActive());
                assertEquals(.5f, a.props().number("runtimeOpacity", -1));
                assertEquals(.6f, b.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void invalidFirstScalarOutputDoesNotAcquireDestination() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nativeLeaf(KEY));
                var target = runtime.root();
                var mounted = STATE.bind(target.componentIdentities().getFirst());
                var invalid = UiScriptScalarDeclaration.decode(Map.of("destination", "runtimeOpacity",
                        "inputs", List.of(List.of(0, "scalar")),
                        "instructions", List.of(List.of(INPUT, 0, -1, -1, 0, "scalar"),
                                List.of(CONSTANT, -1, -1, -1, 0, "scalar"),
                                List.of(DIVIDE, 0, 1, -1, 0, "scalar"))));
                assertThrows(IllegalArgumentException.class, () -> mounted.bindDetachedScalar(runtime, "fade", invalid));
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(1f, target.props().number("runtimeOpacity", -1));
                var writer = mounted.bindDetachedScalar(runtime, "fade", UiScriptScalarDeclaration.decode(descriptor(2)));
                assertTrue(writer.isActive());
                runtime.layout(null, 0, 0, 100, 100);
                assertEquals(.4f, target.props().number("runtimeOpacity", -1));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void ordinaryMountedProjectionDoesNotGrantNativeScalarAuthority() {
        try (var services = sources()) {
            var schema = new UiScriptDataStore.Schema(new UiScriptDataStore.Field("page", UiScriptDataStore.Kind.LONG));
            var registration = UiScriptSources.registerMounted(services, schema, (source, previous) -> { });
            try {
                var view = registration.view();
                assertNotNull(view.snapshot());
                assertNull(view.mountedBinding());
                try (var update = registration.begin(view.snapshot().revision())) {
                    update.setLong(0, 7L);
                    update.commit();
                }
                assertEquals(7L, view.snapshot().get("page"));
                assertThrows(NullPointerException.class, () -> UiScriptSources.registerMounted(
                        services, schema, (source, previous) -> { }, null));
            } finally { registration.close(); }
        }
    }

    private static UiNodeSpec virtualScalarTree(UiVirtualViewport.Window window, boolean nativeRows) {
        var rows = new ArrayList<UiNodeSpec>();
        if (window != null) {
            for (int i = 0; i < window.size(); i++) {
                String key = window.keyAt(i);
                rows.add(root(key, "shape", nativeRows && (KEY.equals(key) || OTHER.equals(key))
                        ? Map.of("nativeScalar", descriptor(2)) : Map.of()));
            }
        }
        var scroll = UiNodeSpec.fromDetachedSnapshot("list", UiNodeType.SCROLL, UiProps.EMPTY,
                UiStyle.builder().overflow(UiOverflow.SCROLL_Y).build(), "", null, Map.of(), Map.of(), rows);
        return detachedBranch("root", scroll);
    }

    @Test void virtualWindowEvictionRetiresOnlyDisplacedMountedScalarOwners() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(virtualScalarTree(null, false));
                var scroll = runtime.root().children().getFirst();
                scroll.setBounds(new UiBounds(0, 0, 100, 40));
                var viewport = scroll.state().virtualViewport(false);
                viewport.replace(new String[]{KEY, OTHER, "row:c", "row:d"},
                        new float[]{20, 20, 20, 20}, 0, false, 40);
                var binding = new UiVirtualWindowBinding(runtime, scroll, 0);
                var first = binding.sample();
                assertEquals(2, first.size());
                binding.publish(first, virtualScalarTree(first, false));
                var definitions = List.of(
                        new UiScriptScalarMount.SourceDefinition("left", List.of("list", KEY), "Row", "a", STATE),
                        new UiScriptScalarMount.SourceDefinition("right", List.of("list", OTHER), "Row", "b", STATE));
                var projections = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions);
                assertEquals(2, projections.size());
                var capture = UiScriptScalarMount.captureSources(runtime, projections);
                var initial = result(virtualScalarTree(first, true), 1);
                var sets = UiScriptScalarMount.prepareAuthorizedDocument(List.of(), runtime, initial, true,
                        capture.authorize(initial.publication()));
                binding.publish(first, initial.root());
                var writers = UiScriptScalarMount.mountDocument(runtime, initial.publication(), sets);
                var left = writers.getFirst().getFirst();
                var right = writers.getLast().getFirst();
                assertTrue(left.isActive());
                assertTrue(right.isActive());
                scroll.state().setScroll(0, 20);
                var next = binding.sample();
                assertNotSame(first, next);
                assertFalse(binding.accepts(first, initial.root()));
                assertEquals(OTHER, next.keyAt(0));
                var moved = result(virtualScalarTree(next, true), 2);
                var current = UiScriptScalarMount.captureSources(runtime, projections);
                var prepared = UiScriptScalarMount.prepareAuthorizedDocument(sets, runtime, moved, true,
                        current.authorize(moved.publication()));
                assertTrue(left.isActive());
                binding.publish(next, moved.root());
                UiScriptScalarMount.retireDocumentAfterCommit(sets, prepared, runtime, moved.root());
                assertFalse(left.isActive());
                assertNull(projections.getFirst().source().snapshot());
                assertTrue(current.currentAfterCommit(runtime));
                assertSame(right, UiScriptScalarMount.mountDocument(runtime, moved.publication(), prepared)
                        .getFirst().getFirst());
                assertTrue(right.isActive());
                assertEquals(List.of(projections.getLast()), UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void virtualRowRuleFollowsOnlyMaterializedRowsAndKeepsRetainedSources() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                String third = "@component:3:Row:1:c:";
                var rule = new UiScriptScalarMount.VirtualRowSource("row:", "Row", STATE);
                runtime.setTree(virtualScalarTree(null, false));
                var scroll = runtime.root().children().getFirst();
                scroll.setBounds(new UiBounds(0, 0, 100, 40));
                var viewport = scroll.state().virtualViewport(false);
                viewport.replace(new String[]{KEY, OTHER, third, "plain"},
                        new float[]{20, 20, 20, 20}, 0, false, 40);
                var window = new UiVirtualWindowBinding(runtime, scroll, 0);
                assertTrue(UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(rule)).isEmpty());
                var first = window.sample();
                window.publish(first, virtualScalarTree(first, false));
                var original = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(rule));
                assertEquals(List.of("row:" + KEY, "row:" + OTHER),
                        original.stream().map(UiScriptScalarMount.SourceProjection::prop).toList());
                var captured = UiScriptScalarMount.captureSources(runtime, original);
                assertEquals(2, captured.props().size());
                var oldLeft = original.getFirst().source();
                var retained = original.getLast().source();
                scroll.state().setScroll(0, 20);
                var next = window.sample();
                assertFalse(window.accepts(first, virtualScalarTree(first, false)));
                window.publish(next, virtualScalarTree(next, false));
                assertNull(oldLeft.snapshot());
                assertTrue(captured.currentAfterCommit(runtime));
                var moved = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(rule));
                assertEquals(List.of("row:" + OTHER, "row:" + third),
                        moved.stream().map(UiScriptScalarMount.SourceProjection::prop).toList());
                assertSame(retained, moved.getFirst().source());
                assertNotSame(oldLeft, moved.getLast().source());
                scroll.state().setScroll(0, 0);
                var back = window.sample();
                window.publish(back, virtualScalarTree(back, false));
                var restored = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(rule));
                assertNotSame(oldLeft, restored.getFirst().source());
                assertSame(retained, restored.getLast().source());
                assertNull(moved.getLast().source().snapshot());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void virtualRowRuleRejectsDuplicateProjectionAndForeignOwner() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            var foreign = new UiRuntime();
            try {
                runtime.setTree(virtualScalarTree(null, false));
                foreign.setTree(virtualScalarTree(null, false));
                var scroll = runtime.root().children().getFirst();
                scroll.setBounds(new UiBounds(0, 0, 100, 40));
                scroll.state().virtualViewport(false).replace(new String[]{KEY, OTHER},
                        new float[]{20, 20}, 0, false, 40);
                var window = new UiVirtualWindowBinding(runtime, scroll, 0);
                var ticket = window.sample();
                window.publish(ticket, virtualScalarTree(ticket, false));
                var rule = new UiScriptScalarMount.VirtualRowSource("row:", "Row", STATE);
                var original = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(rule));
                scroll.state().existingVirtualViewport().stageReplacement(new String[]{OTHER, KEY},
                        new float[]{20, 20}, 0, true);
                var reordered = window.sample();
                assertEquals(OTHER, reordered.keyAt(0));
                window.publish(reordered, virtualScalarTree(reordered, false));
                assertEquals(original, UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(rule)));
                var duplicate = new UiScriptScalarMount.SourceDefinition("row:" + KEY,
                        List.of("list", KEY), "Row", "a", STATE);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.resolveVirtualSourceDefinitions(
                        runtime, scroll, List.of(duplicate), List.of(rule)));
                var foreignScroll = foreign.root().children().getFirst();
                foreignScroll.state().virtualViewport(false).replace(new String[]{KEY}, new float[]{20}, 0, false, 40);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.resolveVirtualSourceDefinitions(
                        runtime, foreignScroll, List.of(), List.of(rule)));
                var otherType = new UiScriptScalarMount.VirtualRowSource("row:", "Unrelated", STATE);
                assertTrue(UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(otherType)).isEmpty());
            } finally { runtime.releaseDocument(); foreign.releaseDocument(); }
        }
    }

    private static final String VIRTUAL_DETAIL = "@component:6:Detail:1:x:";

    private static UiNodeSpec nestedVirtualScalarTree(UiVirtualViewport.Window window, boolean nativeDetails) {
        var rows = new ArrayList<UiNodeSpec>();
        if (window != null) {
            for (int i = 0; i < window.size(); i++) {
                String key = window.keyAt(i);
                // The same nested semantic key also occurs under an unrelated branch.
                var unrelated = detachedBranch("other", root(VIRTUAL_DETAIL, "shape", Map.of()));
                rows.add(KEY.equals(key) || OTHER.equals(key)
                        ? detachedBranch(key, detachedBranch("content", root(VIRTUAL_DETAIL, "shape",
                                nativeDetails ? Map.of("nativeScalar", descriptor(2)) : Map.of())), unrelated)
                        : detachedBranch(key, unrelated));
            }
        }
        var scroll = UiNodeSpec.fromDetachedSnapshot("list", UiNodeType.SCROLL, UiProps.EMPTY,
                UiStyle.builder().overflow(UiOverflow.SCROLL_Y).build(), "", null, Map.of(), Map.of(), rows);
        return detachedBranch("root", scroll);
    }

    @Test void nestedVirtualRowRuleAdmitsOnlyExactDescendantsAndRetiresEvictedWriters() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedVirtualScalarTree(null, false));
                var scroll = runtime.root().children().getFirst();
                scroll.setBounds(new UiBounds(0, 0, 100, 40));
                scroll.state().virtualViewport(false).replace(new String[]{KEY, OTHER, "row:c"},
                        new float[]{20, 20, 20}, 0, false, 40);
                var window = new UiVirtualWindowBinding(runtime, scroll, 0);
                var rule = new UiScriptScalarMount.VirtualRowSource("detail:", "Detail", STATE,
                        List.of("content", VIRTUAL_DETAIL));
                var first = window.sample();
                window.publish(first, nestedVirtualScalarTree(first, false));
                var projections = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(rule));
                assertEquals(List.of("detail:" + KEY, "detail:" + OTHER),
                        projections.stream().map(UiScriptScalarMount.SourceProjection::prop).toList());
                assertEquals(List.of("list", KEY, "content", VIRTUAL_DETAIL), projections.getFirst().path());
                var leftView = projections.getFirst().source();
                var rightView = projections.getLast().source();
                assertNotSame(leftView, rightView);
                var initial = result(nestedVirtualScalarTree(first, true), 1);
                var capture = UiScriptScalarMount.captureSources(runtime, projections);
                var sets = UiScriptScalarMount.prepareAuthorizedDocument(List.of(), runtime, initial, true,
                        capture.authorize(initial.publication()));
                window.publish(first, initial.root());
                var writers = UiScriptScalarMount.mountDocument(runtime, initial.publication(), sets);
                var left = writers.getFirst().getFirst();
                var right = writers.getLast().getFirst();
                assertTrue(left.isActive());
                assertTrue(right.isActive());
                scroll.state().setScroll(0, 20);
                var next = window.sample();
                assertEquals(OTHER, next.keyAt(0));
                var moved = result(nestedVirtualScalarTree(next, true), 2);
                var current = UiScriptScalarMount.captureSources(runtime, projections);
                var prepared = UiScriptScalarMount.prepareAuthorizedDocument(sets, runtime, moved, true,
                        current.authorize(moved.publication()));
                window.publish(next, moved.root());
                UiScriptScalarMount.retireDocumentAfterCommit(sets, prepared, runtime, moved.root());
                assertFalse(left.isActive());
                assertNull(leftView.snapshot());
                assertTrue(current.currentAfterCommit(runtime));
                assertSame(right, UiScriptScalarMount.mountDocument(runtime, moved.publication(), prepared)
                        .getFirst().getFirst());
                var remaining = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(rule));
                assertEquals(List.of(projections.getLast()), remaining);
                assertSame(rightView, remaining.getFirst().source());
                scroll.state().setScroll(0, 0);
                var back = window.sample();
                window.publish(back, nestedVirtualScalarTree(back, false));
                var restored = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(rule));
                assertNotSame(leftView, restored.getFirst().source());
                assertSame(rightView, restored.getLast().source());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void nestedVirtualRowRuleRejectsDuplicateAuthorizationAndRequiresKeyedPath() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedVirtualScalarTree(null, false));
                var scroll = runtime.root().children().getFirst();
                scroll.setBounds(new UiBounds(0, 0, 100, 40));
                scroll.state().virtualViewport(false).replace(new String[]{KEY, OTHER},
                        new float[]{20, 20}, 0, false, 40);
                var window = new UiVirtualWindowBinding(runtime, scroll, 0);
                var first = window.sample();
                window.publish(first, nestedVirtualScalarTree(first, false));
                var rule = new UiScriptScalarMount.VirtualRowSource("detail:", "Detail", STATE,
                        List.of("content", VIRTUAL_DETAIL));
                var duplicate = new UiScriptScalarMount.SourceDefinition("different-prop",
                        List.of("list", KEY, "content", VIRTUAL_DETAIL), "Detail", "x", STATE);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.resolveVirtualSourceDefinitions(
                        runtime, scroll, List.of(duplicate), List.of(rule)));
                assertThrows(IllegalArgumentException.class, () -> new UiScriptScalarMount.VirtualRowSource(
                        "detail:", "Detail", STATE, List.of("", VIRTUAL_DETAIL)));
                var missing = new UiScriptScalarMount.VirtualRowSource("detail:", "Detail", STATE,
                        List.of("missing", VIRTUAL_DETAIL));
                assertTrue(UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(missing)).isEmpty());
                var wrong = new UiScriptScalarMount.VirtualRowSource("detail:", "Row", STATE,
                        List.of("content", VIRTUAL_DETAIL));
                assertTrue(UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(wrong)).isEmpty());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void virtualRuleSetPreflightsConflictsAndResolvesIndependentPathsInStableOrder() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedVirtualScalarTree(null, false));
                var scroll = runtime.root().children().getFirst();
                scroll.setBounds(new UiBounds(0, 0, 100, 40));
                scroll.state().virtualViewport(false).replace(new String[]{KEY, OTHER, "row:c"},
                        new float[]{20, 20, 20}, 0, false, 40);
                var window = new UiVirtualWindowBinding(runtime, scroll, 0);
                var detail = new UiScriptScalarMount.VirtualRowSource("detail:", "Detail", STATE,
                        List.of("content", VIRTUAL_DETAIL));
                var other = new UiScriptScalarMount.VirtualRowSource("other:", "Detail", STATE,
                        List.of("other", VIRTUAL_DETAIL));
                var duplicatePath = new UiScriptScalarMount.VirtualRowSource("duplicate:", "Detail", STATE,
                        detail.relativePath());
                var duplicatePrefix = new UiScriptScalarMount.VirtualRowSource("detail:", "Detail", STATE,
                        other.relativePath());
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.resolveVirtualSourceDefinitions(
                        runtime, scroll, List.of(), List.of(detail, duplicatePath)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.resolveVirtualSourceDefinitions(
                        runtime, scroll, List.of(), List.of(detail, duplicatePrefix)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.resolveVirtualSourceDefinitions(
                        runtime, scroll, List.of(), List.of()));
                assertTrue(UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(detail, other)).isEmpty());
                var first = window.sample();
                window.publish(first, nestedVirtualScalarTree(first, false));
                // Even when every rule selects a missing branch, expansion work is bounded.
                var excessive = new ArrayList<UiScriptScalarMount.VirtualRowSource>();
                for (int i = 0; i < 2049; i++) {
                    excessive.add(new UiScriptScalarMount.VirtualRowSource("missing:" + i + ":", "Detail", STATE,
                            List.of("missing:" + i)));
                }
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.resolveVirtualSourceDefinitions(
                        runtime, scroll, List.of(), excessive));
                var fixed = new UiScriptScalarMount.SourceDefinition("fixed", List.of("list", KEY, "other", VIRTUAL_DETAIL),
                        "Detail", "x", STATE);
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.resolveVirtualSourceDefinitions(
                        runtime, scroll, List.of(fixed), List.of(detail, other)));
                var rules = List.of(detail, other);
                var original = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), rules);
                assertEquals(List.of("detail:" + KEY, "detail:" + OTHER, "other:" + KEY, "other:" + OTHER),
                        original.stream().map(UiScriptScalarMount.SourceProjection::prop).toList());
                assertEquals(4, UiScriptScalarMount.captureSources(runtime, original).props().size());
                assertEquals(original, UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), List.of(other, detail)));
                assertNotSame(original.getFirst().source(), original.get(2).source());
                scroll.state().setScroll(0, 20);
                var next = window.sample();
                window.publish(next, nestedVirtualScalarTree(next, false));
                var moved = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), rules);
                assertEquals(List.of("detail:" + OTHER, "other:" + OTHER, "other:row:c"),
                        moved.stream().map(UiScriptScalarMount.SourceProjection::prop).toList());
                assertSame(original.get(1).source(), moved.getFirst().source());
                assertSame(original.getLast().source(), moved.get(1).source());
                assertNull(original.getFirst().source().snapshot());
                assertNull(original.get(2).source().snapshot());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void authoritativeWindowLeaseRejectsDirtyAndSupersededScalarPublications() {
        try (var services = sources(); var producer = new OwnerScope(UiScriptScalarMountTest.class,
                OwnerScope.Lifetime.FEATURE, () -> true); var document = new OwnerScope(UiRuntime.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var runtime = new UiRuntime();
            try {
                var schema = new UiScriptDataStore.Schema(
                        new UiScriptDataStore.Field("rows", UiScriptDataStore.Kind.VALUE),
                        new UiScriptDataStore.Field("unrelated", UiScriptDataStore.Kind.INT));
                var registration = UiScriptSources.register(producer, schema);
                try (var update = registration.begin(0)) {
                    update.setValue(0, List.of(KEY, OTHER));
                    update.setInt(1, 0);
                    update.commit();
                }
                runtime.setTree(virtualScalarTree(null, false));
                var scroll = runtime.root().children().getFirst();
                scroll.setBounds(new UiBounds(0, 0, 100, 40));
                scroll.state().virtualViewport(false).replace(new String[0], new float[0], 0, false, 40);
                var window = new UiVirtualWindowBinding(runtime, scroll, 0);
                var definition = new UiVirtualCollectionSource(registration.view(), 0, new int[0], new int[0], observed -> {
                    var keys = observed.orderedCollection(0).stream().map(String.class::cast).toArray(String[]::new);
                    float[] estimates = new float[keys.length];
                    java.util.Arrays.fill(estimates, 20);
                    return new UiVirtualCollectionSource.Index(keys, estimates, 0, true);
                });
                try (var binding = definition.bind(document, window)) {
                    assertTrue(binding.synchronize());
                    var first = window.sample();
                    assertFalse(binding.acceptsScalarPublication(first));
                    var projected = binding.project(first);
                    assertTrue(binding.acceptsScalarPublication(first));
                    window.publish(first, virtualScalarTree(first, false));
                    binding.observePublication();
                    assertSame(projected, binding.project(first));
                    assertTrue(binding.acceptsScalarPublication(first));
                    try (var update = registration.begin(registration.view().snapshot().revision())) {
                        update.setInt(1, 1);
                        update.commit();
                    }
                    assertTrue(binding.acceptsScalarPublication(first));
                    assertTrue(binding.synchronize());
                    assertSame(first, window.sample());
                    try (var update = registration.begin(registration.view().snapshot().revision())) {
                        update.setValue(0, List.of(OTHER));
                        update.commit();
                    }
                    // The lane may already have ACKed first, but the collection lease is dirty.
                    assertFalse(binding.acceptsScalarPublication(first));
                    assertTrue(binding.synchronize());
                    var second = window.sample();
                    assertNotSame(first, second);
                    assertFalse(binding.acceptsScalarPublication(second));
                    binding.project(second);
                    assertTrue(binding.acceptsScalarPublication(second));
                    assertFalse(binding.acceptsScalarPublication(first));
                    window.publish(second, virtualScalarTree(second, false));
                    binding.observePublication();
                    assertTrue(binding.acceptsScalarPublication(second));
                    producer.close();
                    assertFalse(binding.acceptsScalarPublication(second));
                } finally { window.release(); }
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void cachedAuthoritativeVirtualRowsUseCollectionAndMountedSourceInOnePublication() throws Exception {
        cachedAuthoritativeVirtualRows(false, false, false);
    }

    @Test void cachedVirtualCandidateSurvivesScalarCapacityDeferral() throws Exception {
        cachedAuthoritativeVirtualRows(true, false, false);
    }

    @Test void cachedVirtualStaleNativeAckPreservesCommittedWindow() throws Exception {
        cachedAuthoritativeVirtualRows(false, true, false);
    }

    @Test void cachedRejectedVirtualPublicationPreservesAnimationAndComponentScope() throws Exception {
        cachedAuthoritativeVirtualRows(false, false, true);
    }

    @Test void cachedVirtualUnchangedScalarDeclarationsStillRequireCurrentSourceAck() throws Exception {
        cachedAuthoritativeVirtualRows(false, true, false, false);
    }

    @Test void nativeAdmissionVetoRestoresTopologyAndPreservesMountedOwner() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                var root = runtime.root();
                var left = root.children().getFirst();
                var right = root.children().getLast();
                var identity = left.componentIdentities().getFirst();
                var mounted = STATE.bind(identity);
                var capture = UiScriptScalarMount.captureSources(runtime, List.of(
                        new UiScriptScalarMount.SourceProjection("left", List.of(KEY), mounted.view())));
                assertNotNull(capture);
                var scope = identity.owner();
                var closes = new java.util.concurrent.atomic.AtomicInteger();
                scope.own(closes::incrementAndGet);
                long revision = runtime.treeRevision();
                long layout = runtime.layoutRevision();
                long program = runtime.renderProgramRevision();
                var oldProps = left.props();
                var rightProps = right.props();
                var changed = new java.util.LinkedHashMap<>(authoredRow(OTHER, false));
                changed.put("props", Map.of("runtimeOpacity", .75f, "disabled", true));
                var next = nestedDocument("wrapper", changed);
                assertFalse(runtime.trySetTree(next, () -> false));
                assertSame(root, runtime.root());
                assertEquals(List.of(left, right), root.children());
                assertSame(root, left.parent());
                assertSame(oldProps, left.props());
                assertSame(rightProps, right.props());
                assertFalse(right.state().disabled());
                assertSame(identity, left.componentIdentities().getFirst());
                assertEquals(revision, runtime.treeRevision());
                assertEquals(layout, runtime.layoutRevision());
                assertEquals(program, runtime.renderProgramRevision());
                assertTrue(scope.isActive());
                assertEquals(0, closes.get());
                assertTrue(capture.current(runtime));
                assertTrue(capture.snapshotsStillPublished());
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), mounted.view().snapshot().revision(), 0, .35));
                assertFalse(capture.snapshotsStillPublished());
                assertFalse(runtime.trySetTree(next, capture::snapshotsStillPublished));
                assertEquals(List.of(left, right), root.children());
                assertEquals(0, closes.get());
                assertTrue(runtime.trySetTree(next, () -> true));
                assertEquals(List.of(right), root.children());
                assertTrue(right.state().disabled());
                assertEquals(1, closes.get());
                assertFalse(scope.isActive());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void nativeAdmissionVetoPreservesStagedVirtualIndexAndPreviousRows() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(virtualScalarTree(null, false));
                var scroll = runtime.root().children().getFirst();
                scroll.setBounds(new UiBounds(0, 0, 100, 40));
                var viewport = scroll.state().virtualViewport(false);
                viewport.replace(new String[]{KEY, OTHER}, new float[]{20, 20}, 0, false, 40);
                var binding = new UiVirtualWindowBinding(runtime, scroll, 0);
                var first = binding.sample();
                binding.publish(first, virtualScalarTree(first, false));
                var left = scroll.children().getFirst();
                var right = scroll.children().getLast();
                var identity = left.componentIdentities().getFirst();
                var scope = identity.owner();
                var closes = new java.util.concurrent.atomic.AtomicInteger();
                scope.own(closes::incrementAndGet);
                long generation = viewport.generation();
                long revision = runtime.treeRevision();
                long layout = runtime.layoutRevision();
                long program = runtime.renderProgramRevision();
                long staged = viewport.stageReplacement(new String[]{OTHER, "row:c"},
                        new float[]{20, 20}, 0, true);
                var next = binding.sample();
                assertFalse(binding.tryPublish(next, virtualScalarTree(next, false), () -> false));
                assertEquals(generation, viewport.generation());
                assertEquals(staged, viewport.pendingGeneration());
                assertEquals(revision, runtime.treeRevision());
                assertEquals(layout, runtime.layoutRevision());
                assertEquals(program, runtime.renderProgramRevision());
                assertEquals(List.of(left, right), scroll.children());
                assertTrue(scope.isActive());
                assertEquals(0, closes.get());
                assertSame(next, binding.sample());
                assertTrue(binding.tryPublish(next, virtualScalarTree(next, false), () -> true));
                assertEquals(staged, viewport.generation());
                assertEquals(0L, viewport.pendingGeneration());
                assertSame(right, scroll.children().getFirst());
                assertFalse(scope.isActive());
                assertEquals(1, closes.get());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void settledProjectionReadSetsIgnoreNativeOnlyChangesWithoutWeakeningExactGrants() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                var left = STATE.bind(runtime.root().children().getFirst().componentIdentities().getFirst());
                var right = STATE.bind(runtime.root().children().getLast().componentIdentities().getFirst());
                var capture = UiScriptScalarMount.captureSources(runtime, List.of(
                        new UiScriptScalarMount.SourceProjection("left", List.of(KEY), left.view()),
                        new UiScriptScalarMount.SourceProjection("right", List.of(OTHER), right.view())));
                assertNotNull(capture);
                var reads = List.of(new UiScriptDependencies.Dependency("value", List.of("props", "left", "alternate")),
                        new UiScriptDependencies.Dependency("value", List.of("props", "right", "useNative")));
                assertTrue(capture.current(runtime));
                assertTrue(capture.snapshotsStillPublishedAfterCommit(runtime));
                assertEquals(APPLIED, left.writeDouble(left.instanceId(), left.view().snapshot().revision(), 0, .35));
                assertFalse(capture.snapshotsStillPublishedAfterCommit(runtime));
                assertEquals(APPLIED, right.writeDouble(right.instanceId(), right.view().snapshot().revision(), 0, .45));
                assertFalse(capture.current(runtime));
                assertFalse(capture.currentAfterCommit(runtime));
                assertTrue(capture.currentAfterCommit(runtime, reads));
                assertFalse(capture.currentAfterCommit(runtime, List.of(
                        new UiScriptDependencies.Dependency("value", List.of("props", "left")))));
                assertFalse(capture.currentAfterCommit(runtime, List.of(
                        new UiScriptDependencies.Dependency("value", List.of("props")))));
                assertEquals(APPLIED, right.writeBoolean(right.instanceId(), right.view().snapshot().revision(), 1, false));
                assertFalse(capture.currentAfterCommit(runtime, reads));
                assertTrue(capture.currentAfterCommit(runtime, List.of(
                        new UiScriptDependencies.Dependency("value", List.of("props", "left", "alternate")))));
                assertEquals(APPLIED, left.writeBoolean(left.instanceId(), left.view().snapshot().revision(), 2, true));
                assertFalse(capture.currentAfterCommit(runtime, reads));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void cachedSingletonWithoutScalarReceiptsRequiresCurrentReadSet() throws Exception {
        cachedSingletonReadSetAdmission(false);
    }

    @Test void cachedSingletonWithSettledWriterRequiresCurrentReadSet() throws Exception {
        cachedSingletonReadSetAdmission(true);
    }

    private void cachedSingletonReadSetAdmission(boolean nativeWriter) throws Exception {
        var id = UiScriptModuleId.of("combatant:test/singleton_read_set_admission.js");
        var handle = new UiScriptModuleHandle(id);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(id, """
                const Row = ui.component('Row', {}, (props, scope) => ui.node('shape', {
                    key: scope.key, style:{width:props.alternate ? 20 : 10},
                    props:{runtimeOpacity:1}, meta:props.useNative && %s ? {nativeScalar:{
                        destination:'runtimeOpacity', inputs:[[0,'scalar']],
                        instructions:[[0,0,-1,-1,0,'scalar'],[1,-1,-1,-1,2,'scalar'],[6,0,1,-1,0,'scalar']]
                    }} : {}
                }));
                export function render(ctx) {
                    return Row({key:'a', useNative:ctx.props.useNative === true,
                        alternate:ctx.props.alternate === true});
                }
                export function animationExchange(buffer) { }
                """.formatted(nativeWriter)));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try (var services = sources(); var owner = new OwnerScope(UiScriptScalarMountTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                var runtime = await(() -> {
                    var next = cached.bake(handle, handle.module(), "read-set", 1, 100, 100,
                            text, 0, 0, 100, 100, Map::of);
                    var progress = cached.ownerProgress("read-set");
                    return next != null && progress != null && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) ? next : null;
                });
                var root = runtime.root();
                var component = root.componentIdentities().getFirst();
                var mounted = STATE.bind(component);
                var bootstrap = cached.ownerProgress("read-set").applied();
                Supplier<UiRuntime> pump = () -> cached.bakeTrackedSource(handle, handle.module(), "read-set",
                        100, 100, text, 0, 0, 100, 100, mounted.view(), null, null);
                var admitted = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("read-set");
                    return progress.applied() != null && !bootstrap.equals(progress.applied())
                            && progress.applied().equals(progress.acknowledged()) && !progress.scalarAdmissionPending()
                            ? progress.applied() : null;
                });
                var state = cachedStateForFixture(cached, "read-set");
                var descriptor = UiScriptScalarDeclaration.decode(descriptor(2));
                var writer = nativeWriter ? cached.bindMountedScalar("read-set", handle, admitted, mounted, descriptor) : null;
                long admittedRevision = runtime.treeRevision();
                var admittedAnimation = cached.openAnimationSession("read-set", handle, 4, 4, 2, 4096, 4096);
                var admittedEndpoint = admittedAnimation.endpoint();
                var linked = handle.module();
                long catalogGeneration = linked.sources().generation();
                var unrelated = UiScriptModuleId.of("combatant:test/unrelated_animation_catalog.js");
                assertEquals(UiScriptModuleHandle.ReloadResult.UNCHANGED, handle.reload(
                        new UiScriptModuleLoader.SourceSet(Map.of(id, linked.source(), unrelated, "export const value = 2;"))));
                assertSame(linked, handle.module());
                assertNotEquals(catalogGeneration, linked.sources().generation());
                assertTrue(admittedAnimation.isCurrent());
                assertFalse(admittedEndpoint.isClosed());
                assertEquals(APPLIED, mounted.writeBoolean(mounted.instanceId(), mounted.view().snapshot().revision(), 2, true));
                var unchanged = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("read-set");
                    return fixtureField(state, "pendingNativeCommit") != null
                            && !admitted.equals(progress.decoded()) ? progress.decoded() : null;
                });
                assertEquals(admitted, cached.ownerProgress("read-set").applied());
                assertEquals(admittedRevision, runtime.treeRevision());
                if (nativeWriter) {
                    assertTrue(writer.isActive());
                    runtime.render(null);
                    assertEquals(.4f, root.props().number("runtimeOpacity", -1));
                }
                await(() -> unchanged.equals(cached.ownerProgress("read-set").ready())
                        && !((Boolean) fixtureField(state, "awaitingOwner")) ? unchanged : null);
                assertEquals(admitted, cached.ownerProgress("read-set").acknowledged());
                assertTrue(admittedAnimation.isCurrent());
                assertFalse(admittedEndpoint.isClosed());
                assertSame(admittedAnimation, fixtureField(state, "animationSession"));
                // value is not read by JS; a settled writer, if present, owns this dependency.
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), mounted.view().snapshot().revision(), 0, .35));
                if (nativeWriter) {
                    runtime.render(null);
                    assertTrue(writer.isActive());
                    assertEquals(.7f, root.props().number("runtimeOpacity", -1));
                    assertEquals(admittedRevision, runtime.treeRevision());
                }
                await(() -> {
                    pump.get();
                    return unchanged.equals(fixtureField(state, "sourceAcknowledgedPublication"))
                            && !cached.ownerProgress("read-set").scalarAdmissionPending() ? Boolean.TRUE : null;
                });
                assertFalse(cached.ownerProgress("read-set").scalarAdmissionPending());
                assertFalse(admittedAnimation.isCurrent());
                assertTrue(admittedEndpoint.isClosed());
                assertEquals(Boolean.FALSE, fixtureField(state, "sourceAdmissionRejected"));
                assertEquals(unchanged, fixtureField(state, "sourceAcknowledgedPublication"));
                if (nativeWriter) {
                    assertSame(writer, cached.bindMountedScalar("read-set", handle, unchanged, mounted, descriptor));
                    runtime.render(null);
                    assertEquals(.7f, root.props().number("runtimeOpacity", -1));
                }
                long predecessorRevision = runtime.treeRevision();
                var predecessorAnimation = cached.openAnimationSession("read-set", handle, 4, 4, 2, 4096, 4096);
                var predecessorEndpoint = predecessorAnimation.endpoint();
                assertEquals(APPLIED, mounted.writeBoolean(mounted.instanceId(), mounted.view().snapshot().revision(), 2, false));
                var stale = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("read-set");
                    return fixtureField(state, "pendingNativeCommit") != null
                            && !unchanged.equals(progress.decoded()) ? progress.decoded() : null;
                });
                assertEquals(unchanged, cached.ownerProgress("read-set").applied());
                assertEquals(predecessorRevision, runtime.treeRevision());
                await(() -> stale.equals(cached.ownerProgress("read-set").ready())
                        && !((Boolean) fixtureField(state, "awaitingOwner")) ? stale : null);
                assertTrue(predecessorAnimation.isCurrent());
                assertFalse(predecessorEndpoint.isClosed());
                assertSame(predecessorAnimation, fixtureField(state, "animationSession"));
                var epoch = fixtureField(state, "bindingEpoch");
                var subscription = fixtureField(state, "sourceSubscription");
                assertEquals(APPLIED, mounted.writeBoolean(mounted.instanceId(), mounted.view().snapshot().revision(), 2, true));
                pump.get();
                assertEquals(Boolean.FALSE, fixtureField(state, "sourceAdmissionRejected"));
                assertEquals(epoch, fixtureField(state, "bindingEpoch"));
                assertEquals(unchanged, cached.ownerProgress("read-set").acknowledged());
                assertTrue(predecessorAnimation.isCurrent());
                assertFalse(predecessorEndpoint.isClosed());
                assertSame(predecessorAnimation, fixtureField(state, "animationSession"));
                assertEquals(predecessorRevision, runtime.treeRevision());
                assertSame(subscription, fixtureField(state, "sourceSubscription"));
                assertEquals(unchanged, fixtureField(state, "sourceAcknowledgedPublication"));
                assertSame(root, runtime.root());
                assertSame(component, root.componentIdentities().getFirst());
                if (nativeWriter) {
                    assertTrue(writer.isActive());
                    runtime.render(null);
                    assertEquals(.7f, root.props().number("runtimeOpacity", -1));
                } else assertTrue(((List<?>) fixtureField(state, "scalarMounts")).isEmpty());
                assertNotEquals(stale, cached.ownerProgress("read-set").acknowledged());
                var recovered = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("read-set");
                    return !((Boolean) fixtureField(state, "awaitingOwner")) && progress.ready() == null
                            && fixtureField(state, "pendingNativeCommit") == null
                            && progress.applied() != null && !stale.equals(progress.applied())
                            && progress.applied() == fixtureField(state, "sourceAcknowledgedPublication")
                            && progress.applied().equals(progress.acknowledged()) && !progress.scalarAdmissionPending()
                            && Boolean.FALSE.equals(fixtureField(state, "sourceAdmissionRejected")) ? progress.applied() : null;
                });
                assertEquals(recovered, fixtureField(state, "sourceAcknowledgedPublication"));
                if (nativeWriter) assertSame(writer, cached.bindMountedScalar("read-set", handle, recovered, mounted, descriptor));
                else assertTrue(((List<?>) fixtureField(state, "scalarMounts")).isEmpty());
                if (recovered == unchanged) {
                    assertTrue(predecessorAnimation.isCurrent());
                    assertFalse(predecessorEndpoint.isClosed());
                } else {
                    assertFalse(predecessorAnimation.isCurrent());
                    assertTrue(predecessorEndpoint.isClosed());
                }
                predecessorAnimation.close();
            } finally { cached.reset(); }
        }
    }

    @Test void cachedScalarFreeProjectionKeepsExactCaptureAcrossAck() throws Exception {
        cachedProjectionKeepsExactCaptureAcrossAck(false);
    }

    @Test void cachedRetainedScalarSetsKeepReceiptsAcrossAckAndReorder() throws Exception {
        cachedProjectionKeepsExactCaptureAcrossAck(true);
    }

    private void cachedProjectionKeepsExactCaptureAcrossAck(boolean nativeWriters) throws Exception {
        var id = UiScriptModuleId.of("combatant:test/scalar_capture_ack.js");
        var handle = new UiScriptModuleHandle(id);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(id, """
                const Row = ui.component('Row', {}, (props, scope) => ui.node('shape', {
                    key:scope.key, props:{label:props.label,runtimeOpacity:1},
                    meta:props.useNative && %s ? {nativeScalar:{
                        destination:'runtimeOpacity',inputs:[[0,'scalar']],
                        instructions:[[0,0,-1,-1,0,'scalar'],[1,-1,-1,-1,2,'scalar'],[6,0,1,-1,0,'scalar']]
                    }} : {}
                }));
                export function render(ctx) {
                    const children = [
                        Row({key:'a',useNative:ctx.props.left?.useNative === true,
                            label:ctx.props.left?.alternate ? 'left-new' : 'left-old'}),
                        Row({key:'b',useNative:ctx.props.right?.useNative === true,
                            label:ctx.props.right?.alternate ? 'right-new' : 'right-old'})
                    ];
                    if (ctx.props.left?.alternate && ctx.props.right?.alternate) children.reverse();
                    return {type:'panel',key:'wrapper',children};
                }
                """.formatted(nativeWriters)));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try (var services = sources(); var owner = new OwnerScope(UiScriptScalarMountTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                var runtime = await(() -> cached.bake(handle, handle.module(), "capture-ack", 1, 100, 100,
                        text, 0, 0, 100, 100, Map::of));
                var left = runtime.root().children().getFirst();
                var right = runtime.root().children().getLast();
                var lm = STATE.bind(left.componentIdentities().getFirst());
                var rm = STATE.bind(right.componentIdentities().getFirst());
                var projections = List.of(new UiScriptScalarMount.SourceProjection("left", List.of(KEY), lm.view()),
                        new UiScriptScalarMount.SourceProjection("right", List.of(OTHER), rm.view()));
                Supplier<UiRuntime> pump = () -> cached.bakeTrackedMountedSources(handle, handle.module(), "capture-ack",
                        100, 100, text, 0, 0, 100, 100, projections);
                var bootstrap = cached.ownerProgress("capture-ack").applied();
                var predecessor = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("capture-ack");
                    return progress.applied() != null && !bootstrap.equals(progress.applied())
                            && progress.applied().equals(progress.acknowledged()) && !progress.scalarAdmissionPending()
                            ? progress.applied() : null;
                });
                var state = cachedStateForFixture(cached, "capture-ack");
                long revision = runtime.treeRevision();
                var leftWriter = nativeWriters ? capturedWriter(state, runtime, lm.view()) : null;
                var rightWriter = nativeWriters ? capturedWriter(state, runtime, rm.view()) : null;
                if (nativeWriters) {
                    assertNotSame(leftWriter, rightWriter);
                    runtime.render(null);
                    assertEquals(.4f, left.props().number("runtimeOpacity", -1));
                    assertEquals(.4f, right.props().number("runtimeOpacity", -1));
                }
                assertEquals(APPLIED, lm.writeBoolean(lm.instanceId(), lm.view().snapshot().revision(), 2, true));
                var candidate = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("capture-ack");
                    return fixtureField(state, "pendingNativeCommit") != null
                            && !predecessor.equals(progress.decoded()) ? progress.decoded() : null;
                });
                assertNull(fixtureField(state, "requestedScalarCapture"));
                assertNotNull(fixtureField(fixtureField(state, "pendingNativeCommit"), "sourceCapture"));
                await(() -> candidate.equals(cached.ownerProgress("capture-ack").ready())
                        && !((Boolean) fixtureField(state, "awaitingOwner")) ? candidate : null);
                assertEquals(predecessor, cached.ownerProgress("capture-ack").acknowledged());
                assertEquals(predecessor, cached.ownerProgress("capture-ack").applied());
                assertEquals(revision, runtime.treeRevision());
                if (nativeWriters) {
                    assertEquals(APPLIED, rm.writeDouble(rm.instanceId(), rm.view().snapshot().revision(), 0, .35));
                    runtime.render(null);
                    assertTrue(leftWriter.isActive());
                    assertTrue(rightWriter.isActive());
                    assertEquals(.7f, right.props().number("runtimeOpacity", -1));
                    assertEquals(revision, runtime.treeRevision());
                }
                // The second projection changes after lane readiness.
                assertEquals(APPLIED, rm.writeBoolean(rm.instanceId(), rm.view().snapshot().revision(), 2, true));
                pump.get();
                assertEquals(Boolean.FALSE, fixtureField(state, "sourceAdmissionRejected"));
                assertEquals(predecessor, cached.ownerProgress("capture-ack").acknowledged());
                assertEquals(revision, runtime.treeRevision());
                assertSame(left, runtime.root().children().getFirst());
                assertSame(right, runtime.root().children().getLast());
                assertEquals("left-old", left.props().get("label"));
                assertEquals("right-old", right.props().get("label"));
                if (nativeWriters) {
                    runtime.render(null);
                    assertTrue(leftWriter.isActive());
                    assertTrue(rightWriter.isActive());
                    assertEquals(.4f, left.props().number("runtimeOpacity", -1));
                    assertEquals(.7f, right.props().number("runtimeOpacity", -1));
                }
                await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("capture-ack");
                    return progress.applied() != null && !candidate.equals(progress.applied())
                            && progress.applied().equals(progress.acknowledged()) && !progress.scalarAdmissionPending()
                            && "left-new".equals(left.props().get("label"))
                            && "right-new".equals(right.props().get("label")) ? Boolean.TRUE : null;
                });
                assertSame(right, runtime.root().children().getFirst());
                assertSame(left, runtime.root().children().getLast());
                if (nativeWriters) {
                    assertSame(leftWriter, capturedWriter(state, runtime, lm.view()));
                    assertSame(rightWriter, capturedWriter(state, runtime, rm.view()));
                    runtime.render(null);
                    assertEquals(.4f, left.props().number("runtimeOpacity", -1));
                    assertEquals(.7f, right.props().number("runtimeOpacity", -1));
                }
            } finally { cached.reset(); }
        }
    }

    private static combatant.client.render.engine.renderer.ui.runtime.core.UiComponentFloatBinding capturedWriter(
            Object state, UiRuntime runtime, UiScriptSources.ReadView source) {
        return ((List<?>) fixtureField(state, "scalarMounts")).stream()
                .map(UiScriptScalarMount.class::cast).filter(set -> set.source() == source)
                .findFirst().orElseThrow().settledSingletonWriter(runtime);
    }

    @Test void cachedVirtualWithoutScalarReceiptsRejectsSupersededAck() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/virtual_without_scalar_receipts.js");
        var handle = new UiScriptModuleHandle(id);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(id, """
                export function render(ctx) {
                    return {type:'panel', key:'root', children:[{type:'scroll', key:'list',
                        style:{width:100,height:40,overflow:'scroll-y'},
                        children:(ctx.props.rows ?? []).map(key => ({type:'panel',key,style:{height:20}}))
                    }]};
                }
                """));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try (var services = sources(); var producer = new OwnerScope(UiScriptScalarMountTest.class,
                OwnerScope.Lifetime.FEATURE, () -> true); var owner = new OwnerScope(UiRuntime.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var schema = new UiScriptDataStore.Schema(new UiScriptDataStore.Field("rows", UiScriptDataStore.Kind.VALUE));
            var registration = UiScriptSources.register(producer, schema);
            try (var update = registration.begin(0)) {
                update.setValue(0, List.of("a", "b"));
                update.commit();
            }
            var collection = new UiVirtualCollectionSource(registration.view(), 0, new int[0], new int[0], observed -> {
                var keys = observed.orderedCollection(0).stream().map(String.class::cast).toArray(String[]::new);
                float[] estimates = new float[keys.length];
                java.util.Arrays.fill(estimates, 20);
                return new UiVirtualCollectionSource.Index(keys, estimates, 0, true);
            });
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                var runtime = await(() -> {
                    var next = cached.bakeTracked(handle, handle.module(), "plain-virtual", 100, 40,
                            text, 0, 0, 100, 40, Map::of);
                    var progress = cached.ownerProgress("plain-virtual");
                    return next != null && progress != null && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) ? next : null;
                });
                var scroll = runtime.root().children().getFirst();
                scroll.state().virtualViewport(false).replace(new String[0], new float[0], 0, false, 40);
                Supplier<UiRuntime> pump = () -> cached.bakeTrackedVirtualSource(handle, handle.module(),
                        "plain-virtual", 100, 40, text, 0, 0, 100, 40, scroll, 0, collection);
                var state = cachedStateForFixture(cached, "plain-virtual");
                var viewport = scroll.state().existingVirtualViewport();
                var predecessor = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("plain-virtual");
                    return progress.applied() != null && progress.applied().equals(progress.acknowledged())
                            && !progress.scalarAdmissionPending()
                            && scroll.children().stream().map(UiNode::key).toList().equals(List.of("a", "b"))
                            ? progress.applied() : null;
                });
                var first = scroll.children().getFirst();
                var retained = scroll.children().getLast();
                var committedWindow = fixtureField(state, "committedWindow");
                assertNotNull(committedWindow);
                long indexGeneration = viewport.generation();
                long treeRevision = runtime.treeRevision();
                try (var update = registration.begin(registration.view().snapshot().revision())) {
                    update.setValue(0, List.of("b", "c"));
                    update.commit();
                }
                var pending = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("plain-virtual");
                    return fixtureField(state, "pendingNativeCommit") != null
                            && !predecessor.equals(progress.decoded()) ? progress.decoded() : null;
                });
                assertTrue(((List<?>) fixtureField(state, "scalarMounts")).isEmpty());
                assertEquals(predecessor, cached.ownerProgress("plain-virtual").applied());
                assertEquals(indexGeneration, viewport.generation());
                assertNotEquals(0L, viewport.pendingGeneration());
                assertEquals(treeRevision, runtime.treeRevision());
                assertSame(first, scroll.children().getFirst());
                assertSame(retained, scroll.children().getLast());
                await(() -> pending.equals(cached.ownerProgress("plain-virtual").ready())
                        && !((Boolean) fixtureField(state, "awaitingOwner")) ? pending : null);
                assertEquals(predecessor, cached.ownerProgress("plain-virtual").acknowledged());
                try (var update = registration.begin(registration.view().snapshot().revision())) {
                    update.setValue(0, List.of("b", "d"));
                    update.commit();
                }
                // The authoritative collection supersedes the ready candidate before native publication.
                pump.get();
                assertEquals(Boolean.FALSE, fixtureField(state, "sourceAdmissionRejected"));
                assertEquals(predecessor, cached.ownerProgress("plain-virtual").acknowledged());
                assertSame(committedWindow, fixtureField(state, "committedWindow"));
                assertSame(scroll, runtime.root().children().getFirst());
                assertEquals(indexGeneration, viewport.generation());
                assertEquals(treeRevision, runtime.treeRevision());
                assertSame(first, scroll.children().getFirst());
                assertSame(retained, scroll.children().getLast());
                assertNotEquals(pending, cached.ownerProgress("plain-virtual").acknowledged());
                var recovered = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("plain-virtual");
                    if (progress.applied() == null || pending.equals(progress.applied())
                            || !progress.applied().equals(progress.acknowledged()) || progress.scalarAdmissionPending()
                            || !Boolean.FALSE.equals(fixtureField(state, "sourceAdmissionRejected"))) return null;
                    return scroll.children().stream().map(UiNode::key).toList().equals(List.of("b", "d"))
                            ? progress.applied() : null;
                });
                assertNotEquals(pending, recovered);
                assertSame(retained, scroll.children().getFirst());
                assertNotEquals(indexGeneration, viewport.generation());
                assertTrue(((List<?>) fixtureField(state, "scalarMounts")).isEmpty());
                try (var session = cached.openAnimationSession("plain-virtual", handle, 4, 4, 2, 4096, 4096)) {
                    assertEquals(recovered, session.publication());
                }
            } finally { cached.reset(); }
        }
    }

    private void cachedAuthoritativeVirtualRows(boolean deferReplacement, boolean staleAfterAck,
            boolean rejectReplacement) throws Exception {
        cachedAuthoritativeVirtualRows(deferReplacement, staleAfterAck, rejectReplacement, true);
    }

    private void cachedAuthoritativeVirtualRows(boolean deferReplacement, boolean staleAfterAck,
            boolean rejectReplacement, boolean changeDeclarations) throws Exception {
        var id = UiScriptModuleId.of("combatant:test/authoritative_virtual_native_scalar.js");
        var handle = new UiScriptModuleHandle(id);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(id, """
                export function animationExchange() {}
                const meta = (enabled, alternate = false) => enabled ? {nativeScalar: {
                    destination:'runtimeOpacity', inputs:[[0,'scalar']],
                    instructions:[[0,0,-1,-1,0,'scalar'],[1,-1,-1,-1,alternate ? 1 : 2,'scalar'],[6,0,1,-1,0,'scalar']]
                }} : {};
                const Detail = ui.component('Detail', {}, (props, scope) => ui.node('shape', {
                    key: scope.key, style:{height:10}, props:{runtimeOpacity:1}, meta:meta(props.useNative)
                }));
                const Row = ui.component('Row', {}, (props, scope) => ui.node('panel', {
                    key: scope.key, style:{height:20, marginTop:props.invalid ? 1 : 0},
                    props:{runtimeOpacity:1}, meta:meta(props.useNative, props.alternate),
                    children:[Detail({key:'x', useNative:props.detailNative})]
                }));
                export function render(ctx) {
                    return {type:'panel', key:'root', children:[{type:'scroll', key:'list',
                        style:{width:100,height:40,overflow:'scroll-y'},
                        children:(ctx.props.rows ?? []).map(key => Row({key,
                            alternate:%s && key === 'b' && ctx.props.rows[0] === 'b',
                            invalid:%s && key === 'c',
                            useNative:ctx.props['row:@component:3:Row:'+key.length+':'+key+':']?.useNative === true,
                            detailNative:ctx.props['detail:@component:3:Row:'+key.length+':'+key+':']?.useNative === true}))
                    }]};
                }
                """.formatted(deferReplacement || staleAfterAck && changeDeclarations, rejectReplacement)));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try (var services = sources(); var producer = new OwnerScope(UiScriptScalarMountTest.class,
                OwnerScope.Lifetime.FEATURE, () -> true); var owner = new OwnerScope(UiRuntime.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var schema = new UiScriptDataStore.Schema(new UiScriptDataStore.Field("rows", UiScriptDataStore.Kind.VALUE));
            var registration = UiScriptSources.register(producer, schema);
            try (var update = registration.begin(0)) {
                update.setValue(0, List.of("a", "b", "c"));
                update.commit();
            }
            UiVirtualCollectionSource.IndexFactory index = observed -> {
                var keys = observed.orderedCollection(0).stream().map(String.class::cast)
                        .map(key -> "@component:3:Row:" + key.length() + ":" + key + ":").toArray(String[]::new);
                float[] estimates = new float[keys.length];
                java.util.Arrays.fill(estimates, 20);
                return new UiVirtualCollectionSource.Index(keys, estimates, 0, true);
            };
            var collection = new UiVirtualCollectionSource(registration.view(), 0, new int[0], new int[0], index);
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                var runtime = await(() -> {
                    var next = cached.bakeTracked(handle, handle.module(), "collection", 100, 40,
                            text, 0, 0, 100, 40, Map::of);
                    var progress = cached.ownerProgress("collection");
                    return next != null && progress != null && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) ? next : null;
                });
                var scroll = runtime.root().children().getFirst();
                scroll.state().virtualViewport(false).replace(new String[0], new float[0], 0, false, 40);
                var row = new UiScriptScalarMount.VirtualRowSource("row:", "Row", STATE);
                var detail = new UiScriptScalarMount.VirtualRowSource("detail:", "Detail", STATE, List.of(VIRTUAL_DETAIL));
                var rules = List.of(row, detail);
                Supplier<UiRuntime> pump = () -> cached.bakeTrackedDeclaredVirtualRowsSource(handle, handle.module(),
                        "collection", 100, 40, text, 0, 0, 100, 40, List.of(), rules, scroll, 0, collection);
                await(() -> {
                    var next = pump.get();
                    var progress = cached.ownerProgress("collection");
                    if (next == null || progress == null || progress.applied() == null
                            || !progress.applied().equals(progress.acknowledged()) || progress.scalarAdmissionPending()) return null;
                    next.render(null);
                    return scroll.children().size() == 2
                            && KEY.equals(scroll.children().getFirst().key())
                            && scroll.children().getFirst().props().number("runtimeOpacity", -1) == .4f
                            && scroll.children().getLast().props().number("runtimeOpacity", -1) == .4f
                            && scroll.children().getFirst().children().getFirst().props().number("runtimeOpacity", -1) == .4f
                            && scroll.children().getLast().children().getFirst().props().number("runtimeOpacity", -1) == .4f ? next : null;
                });
                var initial = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), rules);
                assertEquals(4, initial.size());
                var retained = initial.getLast().source(); // row:b, after detail:a/detail:b/row:a
                var retired = initial.get(2).source();
                var retainedDetail = initial.get(1).source();
                var retiredDetail = initial.getFirst().source();
                assertNotSame(retained, retainedDetail);
                var mounted = retained.mountedBinding();
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), retained.snapshot().revision(), 0, .35));
                runtime.render(null);
                assertEquals(.7f, scroll.children().getLast().props().number("runtimeOpacity", -1));
                assertEquals(.4f, scroll.children().getLast().children().getFirst().props().number("runtimeOpacity", -1));
                var viewport = scroll.state().existingVirtualViewport();
                long originalGeneration = viewport.generation();
                var originalPublication = cached.ownerProgress("collection").applied();
                var originalFirst = scroll.children().getFirst();
                var originalLast = scroll.children().getLast();
                if (rejectReplacement) {
                    var originalRoot = runtime.root();
                    long originalTreeRevision = runtime.treeRevision();
                    var ownerState = cachedStateForFixture(cached, "collection");
                    var closes = new java.util.concurrent.atomic.AtomicInteger();
                    var effect = originalFirst.componentIdentities().getFirst()
                            .state(UiComponentIdentity.effectState());
                    assertTrue(effect.update(1, scope -> scope.own(closes::incrementAndGet)));
                    try (var session = cached.openAnimationSession("collection", handle, 4, 4, 2, 4096, 4096)) {
                        var endpoint = session.endpoint();
                        try (var update = registration.begin(registration.view().snapshot().revision())) {
                            update.setValue(0, List.of("b", "c"));
                            update.commit();
                        }
                        // The row margin is valid UI style but invalid for an indexed window.
                        // Wait for the owner's negative decision, not just worker decode.
                        await(() -> {
                            try { pump.get(); }
                            catch (IllegalArgumentException rejection) {
                                assertEquals("Virtual result does not match the live requested window", rejection.getMessage());
                                return Boolean.TRUE;
                            }
                            return fixtureField(ownerState, "failedModule") == handle.module() ? Boolean.TRUE : null;
                        });
                        await(() -> !((Boolean) fixtureField(ownerState, "awaitingOwner")) ? Boolean.TRUE : null);
                        var progress = cached.ownerProgress("collection");
                        assertNotEquals(originalPublication, progress.decoded());
                        assertEquals(originalPublication, progress.applied());
                        assertEquals(originalPublication, progress.acknowledged());
                        assertSame(originalRoot, runtime.root());
                        assertEquals(originalTreeRevision, runtime.treeRevision());
                        assertEquals(originalGeneration, viewport.generation());
                        assertSame(originalFirst, scroll.children().getFirst());
                        assertSame(originalLast, scroll.children().getLast());
                        assertNotNull(retired.snapshot());
                        assertEquals(0, closes.get());
                        assertFalse(effect.update(1, scope -> fail("Retained effect restarted")));
                        assertSame(endpoint, session.endpoint());
                        assertTrue(session.isCurrent());
                        runtime.render(null);
                        assertEquals(.7f, originalLast.props().number("runtimeOpacity", -1));
                    }
                    return;
                }
                long candidateGeneration = 0;
                try (var blocked = new OwnerScope(UiScriptScalarMountTest.class,
                        OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                    if (deferReplacement) {
                        var component = originalLast.componentIdentities().getFirst();
                        var cell = component.state(UiComponentIdentity.doubleState(1));
                        for (int i = 0; i < 255; i++) cell.subscribe(blocked);
                    }
                    try (var update = registration.begin(registration.view().snapshot().revision())) {
                        update.setValue(0, List.of("b", "c"));
                        update.commit();
                    }
                    if (deferReplacement) {
                        Supplier<UiRuntime> retryPump = () -> {
                            try { return pump.get(); }
                            catch (UiMountedState.ScalarCapacityDeferred expected) { return runtime; }
                        };
                        candidateGeneration = await(() -> {
                            retryPump.get();
                            long pending = viewport.pendingGeneration();
                            return pending != 0 ? pending : null;
                        });
                        final long expectedGeneration = candidateGeneration;
                        var firstAttempt = await(() -> {
                            retryPump.get();
                            var progress = cached.ownerProgress("collection");
                            assertEquals(expectedGeneration, viewport.pendingGeneration());
                            assertEquals(originalGeneration, viewport.generation());
                            assertEquals(originalPublication, progress.applied());
                            return progress.decoded() != null && !originalPublication.equals(progress.decoded())
                                    ? progress.decoded() : null;
                        });
                        // A second decoded publication proves the first negative owner decision
                        // was consumed and a retry was dispatched while capacity was still exhausted.
                        await(() -> {
                            retryPump.get();
                            var progress = cached.ownerProgress("collection");
                            assertEquals(expectedGeneration, viewport.pendingGeneration());
                            assertEquals(originalGeneration, viewport.generation());
                            assertEquals(originalPublication, progress.applied());
                            return progress.decoded() != null && !firstAttempt.equals(progress.decoded())
                                    ? progress.decoded() : null;
                        });
                        assertSame(originalFirst, scroll.children().getFirst());
                        assertSame(originalLast, scroll.children().getLast());
                        assertNotNull(retired.snapshot());
                        assertEquals(.7f, originalLast.props().number("runtimeOpacity", -1));
                    }
                }
                long collectionRevision = registration.view().snapshot().revision();
                combatant.client.render.engine.renderer.ui.runtime.core.UiComponentFloatBinding disposedRowWriter = null;
                combatant.client.render.engine.renderer.ui.runtime.core.UiComponentFloatBinding disposedDetailWriter = null;
                combatant.client.render.engine.renderer.ui.runtime.core.UiComponentFloatBinding predecessorRetainedWriter = null;
                combatant.client.render.engine.renderer.ui.runtime.core.UiComponentFloatBinding predecessorDetailWriter = null;
                var disposalCount = new java.util.concurrent.atomic.AtomicInteger();
                if (staleAfterAck) {
                    var ownerState = cachedStateForFixture(cached, "collection");
                    long originalRevision = runtime.treeRevision();
                    long originalLayout = runtime.layoutRevision();
                    long originalProgram = runtime.renderProgramRevision();
                    var firstStorage = originalFirst.props();
                    var lastStorage = originalLast.props();
                    var retiredWriter = capturedWriter(ownerState, runtime, retired);
                    var retiredDetailWriter = capturedWriter(ownerState, runtime, retiredDetail);
                    var retainedWriter = capturedWriter(ownerState, runtime, retained);
                    var retainedDetailWriter = capturedWriter(ownerState, runtime, retainedDetail);
                    disposedRowWriter = retiredWriter;
                    disposedDetailWriter = retiredDetailWriter;
                    predecessorRetainedWriter = retainedWriter;
                    predecessorDetailWriter = retainedDetailWriter;
                    originalFirst.componentIdentities().getFirst().owner().own(disposalCount::incrementAndGet);
                    var pending = await(() -> {
                        pump.get();
                        var progress = cached.ownerProgress("collection");
                        return fixtureField(ownerState, "pendingNativeCommit") != null
                                && progress.decoded() != null && !originalPublication.equals(progress.decoded())
                                ? progress.decoded() : null;
                    });
                    await(() -> pending.equals(cached.ownerProgress("collection").ready())
                            && !((Boolean) fixtureField(ownerState, "awaitingOwner")) ? pending : null);
                    assertEquals(originalPublication, cached.ownerProgress("collection").acknowledged());
                    var sets = (List<?>) fixtureField(ownerState, "scalarMounts");
                    assertFalse(sets.isEmpty());
                    assertTrue(sets.stream().map(UiScriptScalarMount.class::cast)
                            .allMatch(UiScriptScalarMount::settled));
                    assertEquals(originalPublication, cached.ownerProgress("collection").applied());
                    assertEquals(originalGeneration, viewport.generation());
                    long stagedGeneration = viewport.pendingGeneration();
                    assertNotEquals(0L, stagedGeneration);
                    assertEquals(originalRevision, runtime.treeRevision());
                    assertEquals(originalLayout, runtime.layoutRevision());
                    assertEquals(originalProgram, runtime.renderProgramRevision());
                    assertSame(originalFirst, scroll.children().getFirst());
                    assertSame(originalLast, scroll.children().getLast());
                    assertSame(firstStorage, originalFirst.props());
                    assertSame(lastStorage, originalLast.props());
                    assertNotNull(retired.snapshot());
                    assertNotNull(retiredDetail.snapshot());
                    assertTrue(retiredWriter.isActive());
                    assertTrue(retiredDetailWriter.isActive());
                    assertTrue(retainedWriter.isActive());
                    assertTrue(retainedDetailWriter.isActive());
                    assertEquals(0, disposalCount.get());
                    var committedWindow = fixtureField(ownerState, "committedWindow");
                    assertNotNull(committedWindow);
                    var epoch = fixtureField(ownerState, "bindingEpoch");
                    var previousProjections = fixtureField(ownerState, "scalarSources");
                    var previousDefinitionTree = fixtureField(ownerState, "scalarDefinitionTree");
                    var previousDefinitionWindow = fixtureField(ownerState, "scalarDefinitionWindow");
                    assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), retained.snapshot().revision(), 0, .45));
                    // Revoke the grant after the ACK but before the terminal native journal.
                    // The changed-declaration case exercises a replacement on b while a and
                    // its nested detail must not be retired until the index actually commits.
                    if (!changeDeclarations) {
                        assertEquals(APPLIED, mounted.writeBoolean(mounted.instanceId(), retained.snapshot().revision(), 1, false));
                    }
                    pump.get();
                    if (!changeDeclarations) {
                        assertEquals(APPLIED, mounted.writeBoolean(mounted.instanceId(), retained.snapshot().revision(), 1, true));
                    }
                    assertNull(fixtureField(ownerState, "pendingNativeCommit"));
                    assertFalse(cached.ownerProgress("collection").scalarAdmissionPending());
                    assertEquals(Boolean.FALSE, fixtureField(ownerState, "sourceAdmissionRejected"));
                    assertEquals(originalPublication, cached.ownerProgress("collection").acknowledged());
                    assertNotEquals(pending, cached.ownerProgress("collection").applied());
                    assertEquals(epoch, fixtureField(ownerState, "bindingEpoch"));
                    assertEquals(originalRevision, runtime.treeRevision());
                    assertEquals(originalLayout, runtime.layoutRevision());
                    assertEquals(originalProgram, runtime.renderProgramRevision());
                    assertSame(originalFirst, scroll.children().getFirst());
                    assertSame(originalLast, scroll.children().getLast());
                    assertSame(firstStorage, originalFirst.props());
                    assertSame(lastStorage, originalLast.props());
                    assertNotNull(retired.snapshot());
                    assertNotNull(retiredDetail.snapshot());
                    assertTrue(retiredWriter.isActive());
                    assertTrue(retiredDetailWriter.isActive());
                    assertTrue(retainedWriter.isActive());
                    assertTrue(retainedDetailWriter.isActive());
                    assertEquals(0, disposalCount.get());
                    assertSame(committedWindow, fixtureField(ownerState, "committedWindow"));
                    assertSame(handle.module(), fixtureField(ownerState, "treeModule"));
                    assertEquals(originalGeneration, viewport.generation());
                    assertEquals(stagedGeneration, viewport.pendingGeneration());
                    assertEquals(collectionRevision, registration.view().snapshot().revision());
                    runtime.render(null);
                    assertEquals(.9f, originalLast.props().number("runtimeOpacity", -1));
                    // Do not expand row source definitions using the uncommitted candidate.
                    var rejectedEpoch = fixtureField(ownerState, "bindingEpoch");
                    pump.get();
                    assertSame(previousProjections, fixtureField(ownerState, "scalarSources"));
                    assertEquals(previousDefinitionTree, fixtureField(ownerState, "scalarDefinitionTree"));
                    assertSame(previousDefinitionWindow, fixtureField(ownerState, "scalarDefinitionWindow"));
                    assertEquals(rejectedEpoch, fixtureField(ownerState, "bindingEpoch"));
                }
                await(() -> {
                    var next = pump.get();
                    var progress = cached.ownerProgress("collection");
                    if (next == null || progress == null || progress.applied() == null
                            || !progress.applied().equals(progress.acknowledged()) || progress.scalarAdmissionPending()) return null;
                    next.render(null);
                    return scroll.children().size() == 2
                            && OTHER.equals(scroll.children().getFirst().key())
                            && scroll.children().getFirst().props().number("runtimeOpacity", -1)
                                    == (staleAfterAck ? (changeDeclarations ? .45f : .9f) : deferReplacement ? .35f : .7f)
                            && scroll.children().getLast().props().number("runtimeOpacity", -1) == .4f
                            && scroll.children().getFirst().children().getFirst().props().number("runtimeOpacity", -1) == .4f
                            && scroll.children().getLast().children().getFirst().props().number("runtimeOpacity", -1) == .4f ? next : null;
                });
                if (deferReplacement) {
                    assertEquals(candidateGeneration, viewport.generation());
                    assertEquals(0L, viewport.pendingGeneration());
                    assertEquals(collectionRevision, registration.view().snapshot().revision());
                    assertSame(originalLast, scroll.children().getFirst());
                }
                assertNull(retired.snapshot());
                assertNull(retiredDetail.snapshot());
                if (staleAfterAck) {
                    assertEquals(1, disposalCount.get());
                    assertFalse(disposedRowWriter.isActive());
                    assertFalse(disposedDetailWriter.isActive());
                    assertEquals(!changeDeclarations, predecessorRetainedWriter.isActive());
                    assertTrue(predecessorDetailWriter.isActive());
                    assertSame(originalLast, scroll.children().getFirst());
                    assertNotEquals(originalGeneration, viewport.generation());
                    assertEquals(0L, viewport.pendingGeneration());
                }
                var moved = UiScriptScalarMount.resolveVirtualSourceDefinitions(runtime, scroll, List.of(), rules);
                assertEquals(4, moved.size());
                assertSame(retained, moved.get(2).source());
                assertSame(retainedDetail, moved.getFirst().source());
                assertNotSame(retired, moved.getLast().source());
                assertThrows(IllegalArgumentException.class, () -> cached.bakeTrackedDeclaredVirtualRowsSource(handle,
                        handle.module(), "collection", 100, 40, text, 0, 0, 100, 40, List.of(), List.of(row), scroll, 0, collection));
                var replacement = new UiVirtualCollectionSource(registration.view(), 0, new int[0], new int[0], index);
                assertThrows(IllegalArgumentException.class, () -> cached.bakeTrackedDeclaredVirtualRowsSource(handle,
                        handle.module(), "collection", 100, 40, text, 0, 0, 100, 40, List.of(), rules, scroll, 0, replacement));
                assertThrows(IllegalArgumentException.class, () -> cached.bakeTrackedVirtualSource(handle,
                        handle.module(), "collection", 100, 40, text, 0, 0, 100, 40, scroll, 0, collection));
            } finally { cached.reset(); }
        }
    }

    @Test void virtualProjectionMergesDataWithoutOverwritingMountedCapabilities() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false)));
                var mounted = STATE.bind(runtime.root().children().getFirst().componentIdentities().getFirst());
                var capture = UiScriptScalarMount.captureSources(runtime, List.of(
                        new UiScriptScalarMount.SourceProjection("left", List.of(KEY), mounted.view())));
                var schema = new UiScriptDataStore.Schema(new UiScriptDataStore.Field("page", UiScriptDataStore.Kind.LONG));
                var source = UiScriptSources.registerMounted(services, schema, (registration, previous) -> { });
                try (var update = source.begin(source.view().snapshot().revision())) {
                    update.setLong(0, 3L);
                    update.commit();
                }
                var window = source.view().snapshot();
                var merged = capture.withWindowSnapshot(window);
                assertEquals(3L, merged.get("page"));
                assertSame(capture.props().get("left"), merged.get("left"));
                assertThrows(UnsupportedOperationException.class, () -> merged.put("left", Map.of()));
                var collision = UiScriptScalarMount.captureSources(runtime, List.of(
                        new UiScriptScalarMount.SourceProjection("page", List.of(KEY), mounted.view())));
                assertThrows(IllegalArgumentException.class, () -> collision.withWindowSnapshot(window));
                assertSame(window, UiScriptScalarMount.captureSources(runtime, List.of()).withWindowSnapshot(window));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void declaredSourcesResolveCommittedIdentitiesAndSurviveKeyedReorder() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var definitions = List.of(
                        new UiScriptScalarMount.SourceDefinition("left", List.of(KEY), "Row", "a", STATE),
                        new UiScriptScalarMount.SourceDefinition("right", List.of(OTHER), "Row", "b", STATE));
                assertNull(UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions));
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                assertNull(UiScriptScalarMount.resolveSourceDefinitions(runtime, List.of(
                        definitions.getFirst(), new UiScriptScalarMount.SourceDefinition("right", List.of(OTHER), "Row", "a", STATE))));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.resolveSourceDefinitions(runtime,
                        List.of(definitions.getFirst(), definitions.getFirst())));
                var first = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions);
                assertNotNull(first);
                assertNotSame(first.getFirst().source(), first.getLast().source());
                runtime.setTree(nestedDocument("wrapper", authoredRow(OTHER, false), authoredRow(KEY, false)));
                var reordered = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions);
                assertEquals(first, reordered);
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false)));
                assertNull(first.getLast().source().snapshot());
                var remaining = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions);
                assertEquals(List.of(first.getFirst()), remaining);
                runtime.setTree(nestedDocument("wrapper"));
                assertTrue(UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions).isEmpty());
                assertTrue(UiScriptScalarMount.captureSources(runtime, List.of()).props().isEmpty());
                assertNull(first.getFirst().source().snapshot());
                runtime.setTree(nestedDocument("wrapper", authoredRow(OTHER, false), authoredRow(KEY, false)));
                var remounted = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions);
                assertNotSame(first.getFirst().source(), remounted.getFirst().source());
                assertNotSame(first.getLast().source(), remounted.getLast().source());
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void structuralDisposalDoesNotInvalidateRetainedSnapshotAfterCommit() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                var definitions = List.of(
                        new UiScriptScalarMount.SourceDefinition("left", List.of(KEY), "Row", "a", STATE),
                        new UiScriptScalarMount.SourceDefinition("right", List.of(OTHER), "Row", "b", STATE));
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                var first = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions);
                var capture = UiScriptScalarMount.captureSources(runtime, first);
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false)));
                assertFalse(capture.current(runtime));
                assertTrue(capture.currentAfterCommit(runtime));
                assertTrue(capture.snapshotsStillPublishedAfterCommit(runtime));
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                assertFalse(capture.snapshotsStillPublishedAfterCommit(runtime));
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false)));
                assertTrue(capture.snapshotsStillPublishedAfterCommit(runtime));
                var left = first.getFirst().source().mountedBinding();
                assertEquals(APPLIED, left.writeDouble(left.instanceId(), left.view().snapshot().revision(), 0, .35));
                assertFalse(capture.currentAfterCommit(runtime));
                assertFalse(capture.snapshotsStillPublishedAfterCommit(runtime));
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                var next = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions);
                assertSame(first.getFirst().source(), next.getFirst().source());
                assertNotSame(first.getLast().source(), next.getLast().source());
                assertFalse(capture.currentAfterCommit(runtime));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void capturedSourceProjectionSharesExactSnapshotsAndRejectsForeignPaths() {
        try (var services = sources()) {
            var runtime = new UiRuntime();
            try {
                runtime.setTree(nestedDocument("wrapper", authoredRow(KEY, false), authoredRow(OTHER, false)));
                var am = STATE.bind(runtime.root().children().getFirst().componentIdentities().getFirst());
                var bm = STATE.bind(runtime.root().children().getLast().componentIdentities().getFirst());
                var a = new UiScriptScalarMount.SourceProjection("left", List.of(KEY), am.view());
                var b = new UiScriptScalarMount.SourceProjection("right", List.of(OTHER), bm.view());
                var capture = UiScriptScalarMount.captureSources(runtime, List.of(a, b));
                assertNotNull(capture);
                var publication = new UiScriptRenderResult.Publication(1, 1, 0, 1);
                var grants = capture.authorize(publication);
                assertSame(capture.props().get("left"), grants.getFirst().observed());
                assertSame(capture.props().get("right"), grants.getLast().observed());
                assertThrows(UnsupportedOperationException.class, () -> capture.props().put("left", Map.of()));
                var detached = UiScriptSnapshot.capture(capture.props());
                assertInstanceOf(Map.class, detached.get("left"));
                assertEquals(.2, ((Map<?, ?>) detached.get("left")).get("value"));
                assertTrue(capture.current(runtime));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.captureSources(runtime, List.of(a, a)));
                assertThrows(IllegalArgumentException.class, () -> UiScriptScalarMount.captureSources(runtime,
                        List.of(new UiScriptScalarMount.SourceProjection("wrong", List.of(OTHER), am.view()))));
                assertEquals(APPLIED, bm.writeDouble(bm.instanceId(), grants.getLast().observed().revision(), 0, .35));
                assertFalse(capture.current(runtime));
                assertSame(grants.getLast().observed(), capture.authorize(publication).getLast().observed());
                assertEquals(.2, ((Map<?, ?>) detached.get("right")).get("value"));
            } finally { runtime.releaseDocument(); }
        }
    }

    @Test void cachedDeclaredSourcesBootstrapAndAdmitWithoutManualMount() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/declared_native_scalar_mount.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String mountedApi;
        try (var stream = getClass().getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            mountedApi = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var handle = new UiScriptModuleHandle(id);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(api, mountedApi, id, """
                import {mounted} from '../api/mounted.js';
                const s = mounted.scalar;
                const program = name => mounted.program({name}, {value:{field:0,unit:'scalar'}}, ({value}) => ({
                    fade:{destination:'runtimeOpacity',expression:s.multiply(value,s.literal(2)),fallback:1},
                    size:{destination:'intrinsicWidth',expression:s.multiply(value,s.literal(100,'px')),fallback:1}
                }));
                const left = program('left'), right = program('right');
                const rowInit = (p, snapshot, name) => {
                    const init = {props:{label:name},meta:{trace:name}};
                    return snapshot[name]?.useNative === true ? p.apply(snapshot, init) : {
                        ...init, props:{...init.props,runtimeOpacity:1,intrinsicWidth:1}
                    };
                };
                const Row = ui.component('Row', {}, (props, scope) => ui.node('shape', {
                    ...props.init, key:scope.key
                }));
                export function render(ctx) {
                    return {type:'panel', key:'wrapper', children:[
                        Row({key:'a', init:rowInit(left,ctx.props,'left')}),
                        ...(ctx.props.left?.useNative === false ? [] :
                            [Row({key:'b', init:rowInit(right,ctx.props,'right')})])
                    ]};
                }
                """));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try (var services = sources(); var owner = new OwnerScope(UiScriptScalarMountTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                var definitions = List.of(
                        new UiScriptScalarMount.SourceDefinition("left", List.of(KEY), "Row", "a", STATE),
                        new UiScriptScalarMount.SourceDefinition("right", List.of(OTHER), "Row", "b", STATE));
                Supplier<UiRuntime> pump = () -> cached.bakeTrackedDeclaredSources(handle, handle.module(), "declared",
                        100, 100, text, 0, 0, 100, 100, definitions);
                var runtime = await(() -> {
                    var next = pump.get();
                    if (next == null) return null;
                    next.render(null);
                    var progress = cached.ownerProgress("declared");
                    return progress != null && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) && !progress.scalarAdmissionPending()
                            && next.root().children().getFirst().props().number("runtimeOpacity", -1) == .4f
                            && next.root().children().getLast().props().number("runtimeOpacity", -1) == .4f
                            && next.root().children().getFirst().props().number("intrinsicWidth", -1) == 20f
                            && next.root().children().getLast().props().number("intrinsicWidth", -1) == 20f ? next : null;
                });
                var projections = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions);
                var left = projections.getFirst().source().mountedBinding();
                assertNotNull(left);
                assertEquals("left", runtime.root().children().getFirst().props().get("label"));
                assertEquals("right", runtime.root().children().getLast().metadata().get("trace"));
                var acknowledged = cached.ownerProgress("declared").acknowledged();
                assertEquals(APPLIED, left.writeDouble(left.instanceId(), left.view().snapshot().revision(), 0, .35));
                runtime.render(null);
                assertEquals(.7f, runtime.root().children().getFirst().props().number("runtimeOpacity", -1));
                assertEquals(.4f, runtime.root().children().getLast().props().number("runtimeOpacity", -1));
                assertEquals(35f, runtime.root().children().getFirst().props().number("intrinsicWidth", -1));
                assertEquals(20f, runtime.root().children().getLast().props().number("intrinsicWidth", -1));
                assertEquals(acknowledged, cached.ownerProgress("declared").acknowledged());
                var right = projections.getLast().source();
                assertEquals(APPLIED, left.writeBoolean(left.instanceId(), left.view().snapshot().revision(), 1, false));
                await(() -> {
                    var next = pump.get();
                    if (next == null) return null;
                    next.render(null);
                    var progress = cached.ownerProgress("declared");
                    return progress != null && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) && !progress.scalarAdmissionPending()
                            && next.root().children().size() == 1
                            && next.root().children().getFirst().props().number("runtimeOpacity", -1) == 1f
                            && next.root().children().getFirst().props().number("intrinsicWidth", -1) == 1f ? next : null;
                });
                assertNull(right.snapshot());
                assertEquals("left", runtime.root().children().getFirst().metadata().get("trace"));
                assertEquals(APPLIED, left.writeBoolean(left.instanceId(), left.view().snapshot().revision(), 1, true));
                await(() -> {
                    var next = pump.get();
                    if (next == null) return null;
                    next.render(null);
                    var progress = cached.ownerProgress("declared");
                    return progress != null && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) && !progress.scalarAdmissionPending()
                            && next.root().children().size() == 2
                            && next.root().children().getFirst().props().number("runtimeOpacity", -1) == .7f
                            && next.root().children().getLast().props().number("runtimeOpacity", -1) == .4f
                            && next.root().children().getFirst().props().number("intrinsicWidth", -1) == 35f
                            && next.root().children().getLast().props().number("intrinsicWidth", -1) == 20f ? next : null;
                });
                var remounted = UiScriptScalarMount.resolveSourceDefinitions(runtime, definitions);
                assertSame(left.view(), remounted.getFirst().source());
                assertNotSame(right, remounted.getLast().source());
                assertThrows(IllegalArgumentException.class, () -> cached.bakeTrackedDeclaredSources(handle,
                        handle.module(), "declared", 100, 100, text, 0, 0, 100, 100, List.of(definitions.getFirst())));
            } finally { cached.reset(); }
        }
    }

    @Test void cachedMultiSourcePublicationRejectsStaleCaptureThenAdmitsBothWriters() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/multi_native_scalar_mount.js");
        var handle = new UiScriptModuleHandle(id);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(id, """
                const Row = ui.component('Row', {}, (props, scope) => ui.node('shape', {
                    key: scope.key,
                    props: {runtimeOpacity: 1},
                    meta: props.useNative ? {nativeScalar: {
                        destination: 'runtimeOpacity', inputs: [[0, 'scalar']],
                        instructions: [[0,0,-1,-1,0,'scalar'],[1,-1,-1,-1,2,'scalar'],[6,0,1,-1,0,'scalar']]
                    }} : {}
                }));
                export function render(ctx) {
                    return {type:'panel', key:'wrapper', children:[
                        Row({key:'a', useNative:ctx.props.left?.useNative === true}),
                        Row({key:'b', useNative:ctx.props.right?.useNative === true})
                    ]};
                }
                """));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try (var services = sources(); var owner = new OwnerScope(UiScriptScalarMountTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                UiRuntime runtime = await(() -> {
                    var next = cached.bake(handle, handle.module(), "multi", 1, 100, 100,
                            text, 0, 0, 100, 100, Map::of);
                    var progress = cached.ownerProgress("multi");
                    return next != null && progress != null && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) ? next : null;
                });
                var a = runtime.root().children().getFirst();
                var b = runtime.root().children().getLast();
                var am = STATE.bind(a.componentIdentities().getFirst());
                var bm = STATE.bind(b.componentIdentities().getFirst());
                var projections = List.of(new UiScriptScalarMount.SourceProjection("left", List.of(KEY), am.view()),
                        new UiScriptScalarMount.SourceProjection("right", List.of(OTHER), bm.view()));
                var bootstrap = cached.ownerProgress("multi").applied();
                Supplier<UiRuntime> pump = () -> cached.bakeTrackedMountedSources(handle, handle.module(), "multi",
                        100, 100, text, 0, 0, 100, 100, projections);
                var state = cachedStateForFixture(cached, "multi");
                var predecessor = runtime.root();
                var aStorage = a.props();
                var bStorage = b.props();
                long predecessorRevision = runtime.treeRevision();
                var stale = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("multi");
                    return fixtureField(state, "pendingNativeCommit") != null && progress.decoded() != null
                            && !bootstrap.equals(progress.decoded()) ? progress.decoded() : null;
                });
                await(() -> stale.equals(cached.ownerProgress("multi").ready())
                        && !((Boolean) fixtureField(state, "awaitingOwner")) ? stale : null);
                assertNotEquals(stale, cached.ownerProgress("multi").applied());
                assertSame(predecessor, runtime.root());
                assertSame(aStorage, a.props());
                assertSame(bStorage, b.props());
                assertEquals(predecessorRevision, runtime.treeRevision());
                assertTrue(((List<?>) fixtureField(state, "scalarMounts")).isEmpty());
                assertEquals(APPLIED, bm.writeDouble(bm.instanceId(), bm.view().snapshot().revision(), 0, .35));
                pump.get();
                assertNull(fixtureField(state, "pendingNativeCommit"));
                assertSame(predecessor, runtime.root());
                assertSame(aStorage, a.props());
                assertSame(bStorage, b.props());
                assertEquals(predecessorRevision, runtime.treeRevision());
                assertTrue(((List<?>) fixtureField(state, "scalarMounts")).isEmpty());
                runtime.render(null);
                assertEquals(1f, a.props().number("runtimeOpacity", -1));
                assertEquals(1f, b.props().number("runtimeOpacity", -1));
                await(() -> {
                    pump.get();
                    runtime.render(null);
                    var progress = cached.ownerProgress("multi");
                    return progress.applied() != null && !stale.equals(progress.applied()) && progress.applied().equals(progress.acknowledged())
                            && !progress.scalarAdmissionPending() && a.props().number("runtimeOpacity", -1) == .4f
                            && b.props().number("runtimeOpacity", -1) == .7f ? progress : null;
                });
                var acknowledged = cached.ownerProgress("multi").acknowledged();
                assertEquals(APPLIED, am.writeDouble(am.instanceId(), am.view().snapshot().revision(), 0, .4));
                runtime.render(null); // Pure native update: no JS evaluation or packet transfer.
                assertEquals(.8f, a.props().number("runtimeOpacity", -1));
                assertEquals(.7f, b.props().number("runtimeOpacity", -1));
                assertEquals(acknowledged, cached.ownerProgress("multi").acknowledged());
                assertEquals(APPLIED, bm.writeBoolean(bm.instanceId(), bm.view().snapshot().revision(), 1, false));
                await(() -> {
                    pump.get();
                    runtime.render(null);
                    var progress = cached.ownerProgress("multi");
                    return !acknowledged.equals(progress.applied()) && progress.applied().equals(progress.acknowledged())
                            && !progress.scalarAdmissionPending() && b.props().number("runtimeOpacity", -1) == 1f ? progress : null;
                });
                assertEquals(.8f, a.props().number("runtimeOpacity", -1));
                assertEquals(APPLIED, bm.writeDouble(bm.instanceId(), bm.view().snapshot().revision(), 0, .45));
                runtime.render(null);
                assertEquals(1f, b.props().number("runtimeOpacity", -1));
            } finally { cached.reset(); }
        }
    }

    @Test void actualA2ScalarDescriptorsMountAsOneCachedDeclarationSet() throws Exception {
        var id = UiScriptModuleId.of("combatant:test/native_scalar_set.js");
        var api = UiScriptModuleId.of("combatant:api/mounted.js");
        String mountedApi;
        try (var stream = getClass().getResourceAsStream("/" + api.resourcePath())) {
            assertNotNull(stream);
            mountedApi = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var handle = new UiScriptModuleHandle(id);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(api, mountedApi, id, """
                import {mounted} from '../api/mounted.js';
                const s = mounted.scalar;
                const {value} = s.sources({value:{field:0,unit:'scalar'}});
                const fade = {id:'fade',destination:'runtimeOpacity',expression:s.multiply(value,s.literal(2))};
                const size = {id:'size',destination:'intrinsicWidth',expression:s.multiply(value,s.literal(100,'px'))};
                const forward = s.bindAll([fade,size]);
                const reverse = s.bindAll([size,fade]);
                const Row = ui.component('Row', {}, (props, scope) => ui.node('shape', {
                    key:scope.key, props:{runtimeOpacity:1,intrinsicWidth:1},
                    meta:props.ready ? (props.reverse ? reverse : forward) : {}
                }));
                export function render(ctx) { return Row({key:'a',ready:ctx.props.useNative === true,reverse:ctx.props.alternate === true}); }
                """));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try (var services = sources(); var owner = new OwnerScope(UiScriptScalarMountTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                UiRuntime runtime = await(() -> {
                    var next = cached.bake(handle, handle.module(), "scalar-set", 1, 100, 100,
                            text, 0, 0, 100, 100, Map::of);
                    var progress = cached.ownerProgress("scalar-set");
                    return next != null && progress != null && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) ? next : null;
                });
                var component = runtime.root().componentIdentities().getFirst();
                var mounted = STATE.bind(component);
                var bootstrap = cached.ownerProgress("scalar-set").applied();
                Supplier<UiRuntime> pump = () -> cached.bakeTrackedSource(handle, handle.module(), "scalar-set",
                        100, 100, text, 0, 0, 100, 100, mounted.view(), null, null);
                var state = cachedStateForFixture(cached, "scalar-set");
                var predecessor = runtime.root();
                var storage = predecessor.props();
                long predecessorRevision = runtime.treeRevision();
                var pending = await(() -> {
                    pump.get();
                    var progress = cached.ownerProgress("scalar-set");
                    return fixtureField(state, "pendingNativeCommit") != null && progress.decoded() != null
                            && !bootstrap.equals(progress.decoded()) ? progress.decoded() : null;
                });
                await(() -> pending.equals(cached.ownerProgress("scalar-set").ready())
                        && !((Boolean) fixtureField(state, "awaitingOwner")) ? pending : null);
                assertNotEquals(pending, cached.ownerProgress("scalar-set").applied());
                assertSame(predecessor, runtime.root());
                assertSame(storage, predecessor.props());
                assertEquals(predecessorRevision, runtime.treeRevision());
                assertTrue(((List<?>) fixtureField(state, "scalarMounts")).isEmpty());
                runtime.render(null);
                assertEquals(1f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(1f, runtime.root().props().number("intrinsicWidth", -1));
                await(() -> {
                    pump.get(); runtime.render(null);
                    var progress = cached.ownerProgress("scalar-set");
                    return !progress.scalarAdmissionPending() && pending.equals(progress.acknowledged())
                            && runtime.root().props().number("runtimeOpacity", -1) == .4f
                            && runtime.root().props().number("intrinsicWidth", -1) == 20f ? progress : null;
                });
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), mounted.view().snapshot().revision(), 0, .35));
                runtime.render(null);
                assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(35f, runtime.root().props().number("intrinsicWidth", -1));
                assertEquals(pending, cached.ownerProgress("scalar-set").acknowledged());
                assertEquals(APPLIED, mounted.writeBoolean(mounted.instanceId(), mounted.view().snapshot().revision(), 2, true));
                var reordered = await(() -> {
                    pump.get(); runtime.render(null);
                    var progress = cached.ownerProgress("scalar-set");
                    return !pending.equals(progress.applied()) && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) && !progress.scalarAdmissionPending() ? progress : null;
                });
                assertSame(component, runtime.root().componentIdentities().getFirst());
                assertEquals(.7f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(35f, runtime.root().props().number("intrinsicWidth", -1));
                assertEquals(APPLIED, mounted.writeBoolean(mounted.instanceId(), mounted.view().snapshot().revision(), 1, false));
                await(() -> {
                    pump.get(); runtime.render(null);
                    var progress = cached.ownerProgress("scalar-set");
                    return !reordered.applied().equals(progress.applied()) && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) && !progress.scalarAdmissionPending()
                            && runtime.root().props().number("runtimeOpacity", -1) == 1f
                            && runtime.root().props().number("intrinsicWidth", -1) == 1f ? progress : null;
                });
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), mounted.view().snapshot().revision(), 0, .45));
                runtime.render(null);
                assertEquals(1f, runtime.root().props().number("runtimeOpacity", -1));
                assertEquals(1f, runtime.root().props().number("intrinsicWidth", -1));
            } finally { cached.reset(); }
        }
    }

    @Test void actualCachedJavetPublicationMountsNativeWriterAfterAck() throws Exception {
        cachedJavetPublication(false, false, false);
    }

    @Test void actualCachedJavetNestedPublicationMountsNativeWriterAfterAck() throws Exception {
        cachedJavetPublication(true, false, false);
    }

    @Test void actualCachedJavetSingletonRetriesWhenNativeOnlyInputChangesDuringAck() throws Exception {
        cachedJavetPublication(false, true, false);
    }

    @Test void actualCachedJavetRetriesReplacementAfterReservationFailureWithoutSourceChange() throws Exception {
        cachedJavetPublication(false, false, true);
    }

    @Test void actualCachedJavetRetriesUnacknowledgedCacheHitsWithoutReplacingLiveWriter() throws Exception {
        cachedJavetPublication(false, false, false, true);
    }

    @Test void actualCachedJavetRetriesWhenNativeTreeChangesBeforeOrAfterAdmission() throws Exception {
        cachedJavetPublication(false, false, false, false, true);
    }

    @Test void actualCachedJavetRejectsQueuedPositiveDecisionAfterSourceRebind() throws Exception {
        cachedQueuedDecisionRevocation(QueuedRevocation.SOURCE_REBIND);
    }

    @Test void actualCachedJavetRejectsQueuedPositiveDecisionAfterNativeTreeReplacement() throws Exception {
        cachedQueuedDecisionRevocation(QueuedRevocation.NATIVE_REPLACEMENT);
    }

    @Test void actualCachedJavetRejectsQueuedPositiveDecisionAfterNativeTeardown() throws Exception {
        cachedQueuedDecisionRevocation(QueuedRevocation.NATIVE_RELEASE);
    }

    @Test void actualCachedJavetRetainsNativeTreeWhenPrecommitAckIsLost() throws Exception {
        cachedQueuedDecisionRevocation(QueuedRevocation.ACK_LOST);
    }

    private enum QueuedRevocation { SOURCE_REBIND, NATIVE_REPLACEMENT, NATIVE_RELEASE, ACK_LOST }

    private void cachedQueuedDecisionRevocation(QueuedRevocation revocation) throws Exception {
        var id = UiScriptModuleId.of("combatant:test/queued_owner_decision.js");
        var handle = new UiScriptModuleHandle(id);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(id, """
                const Row = ui.component('Row', {}, (props, scope) => ui.node('shape', {
                    key: scope.key, props: {runtimeOpacity: 1, label: props.label}
                }));
                export function render(ctx) {
                    const label = ctx.props.label ?? 'mounted';
                    %s
                }
                """.formatted(revocation == QueuedRevocation.ACK_LOST ? """
                    const keys = label === 'first' ? ['a', 'b'] : ['b', 'c'];
                    return {type:'panel', key:'wrapper', props:{label},
                        children:keys.map(key => Row({key, label}))};
                    """ : "return Row({key: 'a', label});")));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try (var services = sources(); var owner = new OwnerScope(UiScriptScalarMountTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            var release = new java.util.concurrent.CountDownLatch(1);
            try {
                var runtime = await(() -> {
                    var next = cached.bake(handle, handle.module(), "queued", 1, 100, 100,
                            text, 0, 0, 100, 100, () -> Map.of("label", "first"));
                    var progress = cached.ownerProgress("queued");
                    return next != null && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) ? next : null;
                });
                var first = cached.ownerProgress("queued").applied();
                var state = cachedStateForFixture(cached, "queued");
                int lane = (Integer) fixtureField(cached, "workerLane");
                cached.bake(handle, handle.module(), "queued", 2, 100, 100,
                        text, 0, 0, 100, 100, () -> Map.of("label", "candidate"));
                await(() -> ((java.util.concurrent.atomic.AtomicReference<?>) fixtureField(state, "completed")).get());
                var candidate = cached.ownerProgress("queued").decoded();
                assertNotEquals(first, candidate);
                var entered = new java.util.concurrent.CountDownLatch(1);
                assertTrue(UiScriptWorkerPool.submit(lane, () -> {
                    entered.countDown();
                    try { release.await(5, java.util.concurrent.TimeUnit.SECONDS); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
                }));
                assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS));
                // Preflight must roll back the native candidate while the real Javet lane is blocked.
                var predecessorRoot = runtime.root();
                long predecessorRevision = runtime.treeRevision();
                var removed = revocation == QueuedRevocation.ACK_LOST ? predecessorRoot.children().getFirst() : predecessorRoot;
                var retained = revocation == QueuedRevocation.ACK_LOST ? predecessorRoot.children().getLast() : null;
                var closes = new java.util.concurrent.atomic.AtomicInteger();
                var effect = removed.componentIdentities().getFirst().state(UiComponentIdentity.effectState());
                assertTrue(effect.update(1, scope -> scope.own(closes::incrementAndGet)));
                assertSame(runtime, cached.bake(handle, handle.module(), "queued", 2, 100, 100,
                        text, 0, 0, 100, 100, () -> Map.of("label", "candidate")));
                assertNotNull(fixtureField(state, "pendingNativeCommit"));
                assertSame(predecessorRoot, runtime.root());
                assertEquals(predecessorRevision, runtime.treeRevision());
                assertEquals("first", runtime.root().props().get("label"));
                assertEquals(first, cached.ownerProgress("queued").applied());
                assertEquals(first, cached.ownerProgress("queued").acknowledged());
                if (revocation == QueuedRevocation.ACK_LOST) {
                    release.countDown();
                    await(() -> candidate.equals(cached.ownerProgress("queued").ready())
                            && !((Boolean) fixtureField(state, "awaitingOwner")) ? candidate : null);
                    assertEquals(first, cached.ownerProgress("queued").acknowledged());
                    // Lane readiness must not mutate native nodes without an owner pump.
                    assertEquals(predecessorRevision, runtime.treeRevision());
                    assertEquals("first", runtime.root().props().get("label"));
                    var readiness = state.getClass().getDeclaredField("readyPublication");
                    readiness.setAccessible(true);
                    readiness.set(state, null); // Lose readiness, not the predecessor's ACK.
                    assertSame(runtime, cached.bake(handle, handle.module(), "queued", 2, 100, 100,
                            text, 0, 0, 100, 100, () -> Map.of("label", "candidate")));
                    assertSame(predecessorRoot, runtime.root());
                    assertEquals(predecessorRevision, runtime.treeRevision());
                    assertEquals("first", runtime.root().props().get("label"));
                    assertEquals(0, closes.get());
                    assertSame(removed, runtime.root().children().getFirst());
                    assertSame(retained, runtime.root().children().getLast());
                    await(() -> {
                        var next = cached.bake(handle, handle.module(), "queued", 2, 100, 100,
                                text, 0, 0, 100, 100, () -> Map.of("label", "candidate"));
                        var progress = cached.ownerProgress("queued");
                        return next != null && progress.applied() != null && !candidate.equals(progress.applied())
                                && progress.applied().equals(progress.acknowledged())
                                && "candidate".equals(next.root().props().get("label")) ? next : null;
                    });
                    assertSame(predecessorRoot, runtime.root());
                    assertSame(retained, runtime.root().children().getFirst());
                    assertNotSame(removed, runtime.root().children().getLast());
                    assertEquals(1, closes.get());
                    return;
                }
                var mounted = STATE.bind(runtime.root().componentIdentities().getFirst());
                var epoch = fixtureField(state, "bindingEpoch");
                if (revocation != QueuedRevocation.SOURCE_REBIND) {
                    long revision = runtime.treeRevision();
                    if (revocation == QueuedRevocation.NATIVE_RELEASE) {
                        runtime.releaseDocument();
                        assertNull(runtime.root());
                        assertFalse(runtime.isTreePublicationCurrent(runtime.treeRevision()));
                    } else {
                        runtime.setTree(nativeLeaf(KEY));
                    }
                    assertTrue(runtime.treeRevision() > revision);
                    assertFalse(runtime.isTreePublicationCurrent(revision));
                    // No cached owner pump: the binding epoch is unchanged when the lane drains.
                    assertEquals(epoch, fixtureField(state, "bindingEpoch"));
                } else {
                    cached.bakeTrackedSource(handle, handle.module(), "queued", 100, 100,
                            text, 0, 0, 100, 100, mounted.view(), null, null);
                    assertNotEquals(epoch, fixtureField(state, "bindingEpoch"));
                    assertNull(cached.ownerProgress("queued").acknowledged());
                }
                // Drain the queued decision without another owner bake that could hide a stale ACK.
                var drained = new java.util.concurrent.CountDownLatch(1);
                assertTrue(UiScriptWorkerPool.submit(lane, drained::countDown));
                release.countDown();
                assertTrue(drained.await(5, java.util.concurrent.TimeUnit.SECONDS));
                var raw = fixtureField(state, "acknowledgedPublication");
                assertTrue(raw == null || !candidate.equals(fixtureField(raw, "publication")),
                        "Revoked positive decision must not be acknowledged by the lane");
                assertEquals(Long.MIN_VALUE, fixtureField(state, "ownerDecisionFailureEpoch"));
                if (revocation != QueuedRevocation.SOURCE_REBIND)
                    assertEquals(first, cached.ownerProgress("queued").acknowledged());
                if (revocation == QueuedRevocation.NATIVE_RELEASE) {
                    assertThrows(IllegalStateException.class, () -> cached.openAnimationSession(
                            "queued", handle, 1, 1, 1, 256, 256));
                    return; // Terminal document; the fixture's finally block resets the lane.
                }
                await(() -> {
                    var next = cached.bakeTrackedSource(handle, handle.module(), "queued", 100, 100,
                            text, 0, 0, 100, 100, mounted.view(), null, null);
                    var progress = cached.ownerProgress("queued");
                    return next == runtime && progress.applied() != null && !candidate.equals(progress.applied())
                            && progress.applied().equals(progress.acknowledged())
                            && !progress.scalarAdmissionPending() ? next : null;
                });
                assertSame(mounted, STATE.bind(runtime.root().componentIdentities().getFirst()));
                // A delayed failure write from the previous epoch is consumed without
                // dropping the successor's native authority or source subscription.
                long currentEpoch = (Long) fixtureField(state, "bindingEpoch");
                var current = cached.ownerProgress("queued").acknowledged();
                var subscription = fixtureField(state, "sourceSubscription");
                assertNotNull(subscription);
                var failure = state.getClass().getDeclaredField("ownerDecisionFailureEpoch");
                failure.setAccessible(true);
                failure.setLong(state, currentEpoch - 1L);
                cached.bakeTrackedSource(handle, handle.module(), "queued", 100, 100,
                        text, 0, 0, 100, 100, mounted.view(), null, null);
                assertEquals(currentEpoch, fixtureField(state, "bindingEpoch"));
                assertEquals(Long.MIN_VALUE, fixtureField(state, "ownerDecisionFailureEpoch"));
                assertEquals(current, cached.ownerProgress("queued").acknowledged());
                assertSame(subscription, fixtureField(state, "sourceSubscription"));
            } finally {
                release.countDown();
                cached.reset();
            }
        }
    }

    private static Object cachedStateForFixture(CachedUiScriptRuntime cached, String key) {
        var state = ((Map<?, ?>) fixtureField(cached, "states")).get(key);
        assertNotNull(state);
        return state;
    }

    private static Object fixtureField(Object owner, String name) {
        try {
            var field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    /** Simulates the owner-visible ACK loss reported by resolveOwnerDecision on lane failure. */
    private static void loseOwnerAckForFixture(CachedUiScriptRuntime cached, String key) throws Exception {
        var state = cachedStateForFixture(cached, key);
        var awaiting = state.getClass().getDeclaredField("awaitingOwner");
        awaiting.setAccessible(true);
        await(() -> {
            try { return awaiting.getBoolean(state) ? null : Boolean.TRUE; }
            catch (IllegalAccessException failure) { throw new AssertionError(failure); }
        });
        var ack = state.getClass().getDeclaredField("acknowledgedPublication");
        ack.setAccessible(true);
        assertNotNull(ack.get(state));
        var failed = state.getClass().getDeclaredField("ownerDecisionFailureEpoch");
        failed.setAccessible(true);
        failed.setLong(state, (Long) fixtureField(state, "bindingEpoch"));
        ack.set(state, null);
    }

    private static UiNode scalarTarget(UiRuntime runtime, boolean nested) {
        return nested ? runtime.root().children().getFirst() : runtime.root();
    }

    private void cachedJavetPublication(boolean nested, boolean staleDuringAck, boolean reservationFailure) throws Exception {
        cachedJavetPublication(nested, staleDuringAck, reservationFailure, false);
    }

    private void cachedJavetPublication(boolean nested, boolean staleDuringAck, boolean reservationFailure,
            boolean lostAck) throws Exception {
        cachedJavetPublication(nested, staleDuringAck, reservationFailure, lostAck, false);
    }

    private void cachedJavetPublication(boolean nested, boolean staleDuringAck, boolean reservationFailure,
            boolean lostAck, boolean changedNativeTree) throws Exception {
        var id = UiScriptModuleId.of("combatant:test/native_scalar_mount.js");
        var handle = new UiScriptModuleHandle(id);
        var modules = new UiScriptModuleLoader.SourceSet(Map.of(id, """
                const Row = ui.component('Row', {}, (props, scope) => ui.node('shape', {
                    key: scope.key,
                    props: {runtimeOpacity: 1},
                    meta: props.useNative ? {nativeScalar: {
                        destination: 'runtimeOpacity', inputs: [[0, 'scalar']],
                        instructions: [[0,0,-1,-1,0,'scalar'],[1,-1,-1,-1,props.alternate ? 1 : 2,'scalar'],[6,0,1,-1,0,'scalar']]
                    }} : {}
                }));
                export function render(ctx) {
                    const row = Row({key:'a', useNative:ctx.props.useNative === true, alternate:ctx.props.alternate === true});
                    return %s;
                }
                """.formatted(nested ? "{type:'panel', key:'wrapper', children:[row]}" : "row")));
        assertEquals(UiScriptModuleHandle.ReloadResult.CHANGED, handle.reload(modules));
        TextRenderer text = (TextRenderer) Proxy.newProxyInstance(TextRenderer.class.getClassLoader(),
                new Class<?>[]{TextRenderer.class}, (proxy, method, args) -> {
                    if (method.getReturnType() == double.class) return 10.0;
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
        try (var services = sources(); var owner = new OwnerScope(UiScriptScalarMountTest.class,
                OwnerScope.Lifetime.DOCUMENT, () -> true)) {
            var cached = new CachedUiScriptRuntime(null, true, owner);
            try {
                UiRuntime runtime = await(() -> {
                    var next = cached.bake(handle, handle.module(), "scalar", 1, 100, 100,
                            text, 0, 0, 100, 100, Map::of);
                    var progress = cached.ownerProgress("scalar");
                    return next != null && progress != null && progress.applied() != null
                            && progress.applied().equals(progress.acknowledged()) ? next : null;
                });
                if (lostAck) {
                    var first = cached.ownerProgress("scalar").applied();
                    var root = runtime.root();
                    loseOwnerAckForFixture(cached, "scalar");
                    await(() -> {
                        var next = cached.bake(handle, handle.module(), "scalar", 1, 100, 100,
                                text, 0, 0, 100, 100, Map::of);
                        var progress = cached.ownerProgress("scalar");
                        assertSame(runtime, next);
                        assertSame(root, next.root());
                        return progress.applied() != null && !first.equals(progress.applied())
                                && progress.applied().equals(progress.acknowledged()) ? progress : null;
                    });
                }
                var component = scalarTarget(runtime, nested).componentIdentities().getFirst();
                var mounted = STATE.bind(component);
                var bootstrap = cached.ownerProgress("scalar").applied();
                var pendingSourceState = cachedStateForFixture(cached, "scalar");
                var firstRoot = runtime.root();
                var firstTarget = scalarTarget(runtime, nested);
                var firstStorage = firstTarget.props();
                long firstRevision = runtime.treeRevision();
                var pending = await(() -> {
                    cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                            text, 0, 0, 100, 100, mounted.view(), null, null);
                    var progress = cached.ownerProgress("scalar");
                    return fixtureField(pendingSourceState, "pendingNativeCommit") != null
                            && progress.decoded() != null && !bootstrap.equals(progress.decoded()) ? progress.decoded() : null;
                });
                // Poll diagnostics only: lane readiness must not release the owner admission fence.
                await(() -> {
                    var progress = cached.ownerProgress("scalar");
                    return pending.equals(progress.ready())
                            && !((Boolean) fixtureField(cachedStateForFixture(cached, "scalar"), "awaitingOwner"))
                            ? progress : null;
                });
                assertNotNull(fixtureField(pendingSourceState, "pendingNativeCommit"));
                assertEquals(pending, cached.ownerProgress("scalar").decoded());
                assertNotEquals(pending, cached.ownerProgress("scalar").applied());
                assertSame(firstRoot, runtime.root());
                assertSame(firstStorage, firstTarget.props());
                assertEquals(firstRevision, runtime.treeRevision());
                assertTrue(((List<?>) fixtureField(pendingSourceState, "scalarMounts")).isEmpty());
                assertNull(fixtureField(pendingSourceState, "sourceSubscription"));
                assertNull(fixtureField(pendingSourceState, "sourceAcknowledgedPublication"));
                // The exact ACK alone is not permission to bypass the owner admission boundary.
                assertThrows(IllegalStateException.class, () -> cached.bindMountedScalar("scalar", handle, pending,
                        mounted, UiScriptScalarDeclaration.decode(descriptor(2))));
                assertNotNull(fixtureField(pendingSourceState, "pendingNativeCommit"));
                assertEquals(1f, scalarTarget(runtime, nested).props().number("runtimeOpacity", -1));
                if (changedNativeTree) {
                    var target = runtime.root();
                    long revision = runtime.treeRevision();
                    // Same semantic owner and source snapshot, but another native tree.
                    runtime.setTree(nativeLeaf(KEY));
                    assertSame(target, runtime.root());
                    assertTrue(runtime.treeRevision() > revision);
                    cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                            text, 0, 0, 100, 100, mounted.view(), null, null);
                    assertFalse(cached.ownerProgress("scalar").scalarAdmissionPending());
                    runtime.render(null);
                    assertEquals(1f, target.props().number("runtimeOpacity", -1));
                }
                if (staleDuringAck) {
                    // The scalar input is not read by JS; ordinary tracked equivalence
                    // alone must not consume this denied admission or suppress the retry.
                    var ownerState = cachedStateForFixture(cached, "scalar");
                    var epoch = fixtureField(ownerState, "bindingEpoch");
                    var observed = mounted.view().snapshot();
                    assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .35));
                    cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                            text, 0, 0, 100, 100, mounted.view(), null, null);
                    assertNull(fixtureField(ownerState, "pendingNativeCommit"));
                    assertFalse(cached.ownerProgress("scalar").scalarAdmissionPending());
                    // Switching to a mounted source revoked the bootstrap binding. Readiness
                    // alone must not grant the rejected candidate any callback authority.
                    assertNotEquals(epoch, fixtureField(ownerState, "bindingEpoch"));
                    assertSame(firstRoot, runtime.root());
                    assertSame(firstStorage, firstTarget.props());
                    assertEquals(firstRevision, runtime.treeRevision());
                    assertNull(fixtureField(ownerState, "treeModule"));
                    assertNull(cached.ownerProgress("scalar").acknowledged());
                    runtime.render(null);
                    assertEquals(1f, scalarTarget(runtime, nested).props().number("runtimeOpacity", -1));
                }
                await(() -> {
                    var next = cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                            text, 0, 0, 100, 100, mounted.view(), null, null);
                    if (next == null) return null;
                    var progress = cached.ownerProgress("scalar");
                    next.render(null);
                    return progress != null && progress.applied() != null && !bootstrap.equals(progress.applied())
                            && progress.applied().equals(progress.acknowledged())
                            && progress.applied() == fixtureField(pendingSourceState, "sourceAcknowledgedPublication")
                            && (!(staleDuringAck || changedNativeTree) || !pending.equals(progress.applied()))
                            && scalarTarget(next, nested).props().number("runtimeOpacity", -1)
                                    == (staleDuringAck ? .7f : .4f) ? next : null;
                });
                if (staleDuringAck) {
                    var observed = mounted.view().snapshot();
                    assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .2));
                    runtime.render(null);
                    assertEquals(.4f, scalarTarget(runtime, nested).props().number("runtimeOpacity", -1));
                }
                assertSame(component, scalarTarget(runtime, nested).componentIdentities().getFirst());
                assertFalse(cached.ownerProgress("scalar").scalarAdmissionPending());
                if (lostAck || changedNativeTree) {
                    var first = cached.ownerProgress("scalar").acknowledged();
                    var descriptor = UiScriptScalarDeclaration.decode(descriptor(2));
                    var writer = cached.bindMountedScalar("scalar", handle, first, mounted, descriptor);
                    var target = scalarTarget(runtime, nested);
                    if (changedNativeTree) {
                        long revision = runtime.treeRevision();
                        runtime.setTree(nativeLeaf(KEY));
                        assertSame(target, runtime.root());
                        assertTrue(runtime.treeRevision() > revision);
                        assertThrows(IllegalStateException.class, () -> cached.bindMountedScalar(
                                "scalar", handle, first, mounted, descriptor));
                        assertThrows(IllegalStateException.class, () -> cached.openAnimationSession(
                                "scalar", handle, 1, 1, 1, 256, 256));
                        assertTrue(writer.isActive());
                        assertEquals(.4f, target.props().number("runtimeOpacity", -1));
                    } else {
                        var state = cachedStateForFixture(cached, "scalar");
                        var subscription = fixtureField(state, "sourceSubscription");
                        var readSet = fixtureField(state, "sourceReadSet");
                        assertNotNull(subscription);
                        loseOwnerAckForFixture(cached, "scalar");
                        assertThrows(IllegalStateException.class, () -> cached.bindMountedScalar(
                                "scalar", handle, first, mounted, descriptor));
                        cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                                text, 0, 0, 100, 100, mounted.view(), null, null);
                        assertSame(subscription, fixtureField(state, "sourceSubscription"));
                        assertSame(readSet, fixtureField(state, "sourceReadSet"));
                        assertEquals(first, fixtureField(state, "sourceAcknowledgedPublication"));
                        assertSame(handle.module(), fixtureField(state, "treeModule"));
                        assertTrue(writer.isActive());
                    }
                    var recovered = await(() -> {
                        var next = cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                                text, 0, 0, 100, 100, mounted.view(), null, null);
                        assertSame(runtime, next);
                        assertSame(target, scalarTarget(next, nested));
                        assertTrue(writer.isActive());
                        next.render(null);
                        assertEquals(.4f, target.props().number("runtimeOpacity", -1));
                        var progress = cached.ownerProgress("scalar");
                        return progress.applied() != null && !first.equals(progress.applied())
                                && progress.applied().equals(progress.acknowledged())
                                && !progress.scalarAdmissionPending() ? progress.acknowledged() : null;
                    });
                    // The lane's volatile ACK is written just before its owner fence is released.
                    // Pump until the owner consumes the fresh acknowledged baseline.
                    await(() -> {
                        cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                                text, 0, 0, 100, 100, mounted.view(), null, null);
                        try { return cached.bindMountedScalar("scalar", handle, recovered, mounted, descriptor); }
                        catch (IllegalStateException awaitingAck) { return null; }
                    });
                    assertSame(writer, cached.bindMountedScalar("scalar", handle, recovered, mounted, descriptor));
                }
                var token = cached.ownerProgress("scalar").acknowledged();
                assertThrows(IllegalArgumentException.class, () -> cached.bindMountedScalar("scalar", handle, token,
                        mounted, UiScriptScalarDeclaration.decode(descriptor(3))));
                var observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .35));
                // No cached bake, JS render, or packet transfer is needed for this property update.
                runtime.render(null);
                assertEquals(.7f, scalarTarget(runtime, nested).props().number("runtimeOpacity", -1));
                assertEquals(token, cached.ownerProgress("scalar").acknowledged());
                var original = cached.bindMountedScalar("scalar", handle, token, mounted,
                        UiScriptScalarDeclaration.decode(descriptor(2)));
                assertSame(original, cached.bindMountedScalar("scalar", handle, token, mounted,
                        UiScriptScalarDeclaration.decode(descriptor(2))));
                assertEquals(token, cached.ownerProgress("scalar").acknowledged());
                assertFalse(cached.ownerProgress("scalar").scalarAdmissionPending());
                var admittedSourceState = cachedStateForFixture(cached, "scalar");
                var predecessorSubscription = fixtureField(admittedSourceState, "sourceSubscription");
                assertNotNull(predecessorSubscription);
                var predecessorReadSet = fixtureField(admittedSourceState, "sourceReadSet");
                var predecessorRevision = fixtureField(predecessorSubscription, "observedRevision");
                assertEquals(token, fixtureField(admittedSourceState, "sourceAcknowledgedPublication"));
                observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeBoolean(mounted.instanceId(), observed.revision(), 2, true));
                if (reservationFailure) {
                    var previousRoot = runtime.root();
                    var previousTarget = scalarTarget(runtime, nested);
                    var previousStorage = previousTarget.props();
                    long previousTreeRevision = runtime.treeRevision();
                    long previousProgramRevision = runtime.renderProgramRevision();
                    try (var blocked = new OwnerScope(UiScriptScalarMountTest.class,
                            OwnerScope.Lifetime.DOCUMENT, () -> true)) {
                        var rejectedPublication = await(() -> {
                            cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                                    text, 0, 0, 100, 100, mounted.view(), null, null);
                            var progress = cached.ownerProgress("scalar");
                            var pendingCommit = fixtureField(admittedSourceState, "pendingNativeCommit");
                            return pendingCommit != null && progress.decoded() != null
                                    && !token.equals(progress.decoded()) ? progress.decoded() : null;
                        });
                        assertEquals(token, cached.ownerProgress("scalar").applied());
                        assertSame(previousRoot, runtime.root());
                        assertSame(previousStorage, previousTarget.props());
                        assertEquals(previousTreeRevision, runtime.treeRevision());
                        assertTrue(original.isActive());
                        // Exhaust capacity after preflight so this still exercises the ACK-time failure.
                        var cell = component.state(UiComponentIdentity.doubleState(1));
                        for (int i = 0; i < 255; i++) cell.subscribe(blocked);
                        await(() -> rejectedPublication.equals(cached.ownerProgress("scalar").ready())
                                && !((Boolean) fixtureField(admittedSourceState, "awaitingOwner"))
                                ? rejectedPublication : null);
                        if (UiRuntimeValidation.enabled()) {
                            assertThrows(IllegalStateException.class, () -> cached.bakeTrackedSource(
                                    handle, handle.module(), "scalar", 100, 100,
                                    text, 0, 0, 100, 100, mounted.view(), null, null));
                        } else {
                            cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                                    text, 0, 0, 100, 100, mounted.view(), null, null);
                        }
                        assertFalse(cached.ownerProgress("scalar").scalarAdmissionPending());
                        assertNull(fixtureField(admittedSourceState, "pendingNativeCommit"));
                        assertNotEquals(rejectedPublication, cached.ownerProgress("scalar").applied());
                        assertEquals(token, cached.ownerProgress("scalar").acknowledged());
                        assertSame(previousRoot, runtime.root());
                        assertSame(previousTarget, scalarTarget(runtime, nested));
                        assertSame(previousStorage, previousTarget.props());
                        assertEquals(previousTreeRevision, runtime.treeRevision());
                        assertEquals(previousProgramRevision, runtime.renderProgramRevision());
                        assertSame(predecessorSubscription, fixtureField(admittedSourceState, "sourceSubscription"));
                        assertSame(predecessorReadSet, fixtureField(admittedSourceState, "sourceReadSet"));
                        assertEquals(predecessorRevision, fixtureField(predecessorSubscription, "observedRevision"));
                        assertEquals(token, fixtureField(admittedSourceState, "sourceAcknowledgedPublication"));
                        assertTrue(original.isActive());
                        assertThrows(IllegalStateException.class, () -> {
                            try (var session = cached.openAnimationSession("scalar", handle, 4, 4, 2, 4096, 4096)) {
                                fail("Rejected scalar publication admitted animation session");
                            }
                        });
                        runtime.render(null);
                        assertEquals(.7f, scalarTarget(runtime, nested).props().number("runtimeOpacity", -1));
                    }
                    // Release capacity without changing any source revision. The rejected
                    // evaluation must not suppress a new publication with identical inputs.
                }
                await(() -> {
                    var next = cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                            text, 0, 0, 100, 100, mounted.view(), null, null);
                    if (next == null) return null;
                    var progress = cached.ownerProgress("scalar");
                    next.render(null);
                    return progress != null && progress.applied() != null && !token.equals(progress.applied())
                            && progress.applied().equals(progress.acknowledged())
                            && progress.applied() == fixtureField(admittedSourceState, "sourceAcknowledgedPublication")
                            && !original.isActive() && scalarTarget(next, nested).props().number("runtimeOpacity", -1) == .35f ? next : null;
                });
                var replacementToken = cached.ownerProgress("scalar").acknowledged();
                var active = cached.bindMountedScalar("scalar", handle, replacementToken, mounted,
                        UiScriptScalarDeclaration.decode(descriptor(1)));
                assertEquals(replacementToken, fixtureField(admittedSourceState, "sourceAcknowledgedPublication"));
                if (reservationFailure) {
                    try (var session = cached.openAnimationSession("scalar", handle, 4, 4, 2, 4096, 4096)) {
                        assertEquals(replacementToken, session.publication());
                    }
                }
                observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeBoolean(mounted.instanceId(), observed.revision(), 1, false));
                var removalTarget = scalarTarget(runtime, nested);
                var removalStorage = removalTarget.props();
                long removalTree = runtime.treeRevision();
                var deniedRemoval = await(() -> {
                    cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                            text, 0, 0, 100, 100, mounted.view(), null, null);
                    var progress = cached.ownerProgress("scalar");
                    return fixtureField(admittedSourceState, "pendingNativeCommit") != null
                            && progress.decoded() != null && !replacementToken.equals(progress.decoded())
                            ? progress.decoded() : null;
                });
                await(() -> deniedRemoval.equals(cached.ownerProgress("scalar").ready())
                        && !((Boolean) fixtureField(admittedSourceState, "awaitingOwner")) ? deniedRemoval : null);
                assertEquals(replacementToken, cached.ownerProgress("scalar").acknowledged());
                assertEquals(replacementToken, cached.ownerProgress("scalar").applied());
                assertSame(removalStorage, removalTarget.props());
                assertEquals(removalTree, runtime.treeRevision());
                assertTrue(active.isActive());
                // Revoke the exact source grant after the lane ACK; the old native writer
                // must still own its destination and continue native-only publication.
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), mounted.view().snapshot().revision(), 0, .45));
                cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                        text, 0, 0, 100, 100, mounted.view(), null, null);
                assertNull(fixtureField(admittedSourceState, "pendingNativeCommit"));
                assertEquals(replacementToken, cached.ownerProgress("scalar").acknowledged());
                assertSame(removalTarget, scalarTarget(runtime, nested));
                assertSame(removalStorage, removalTarget.props());
                assertEquals(removalTree, runtime.treeRevision());
                assertTrue(active.isActive());
                runtime.render(null);
                assertEquals(.45f, removalTarget.props().number("runtimeOpacity", -1));
                await(() -> {
                    var next = cached.bakeTrackedSource(handle, handle.module(), "scalar", 100, 100,
                            text, 0, 0, 100, 100, mounted.view(), null, null);
                    if (next == null) return null;
                    var progress = cached.ownerProgress("scalar");
                    next.render(null);
                    return progress != null && progress.applied() != null && !replacementToken.equals(progress.applied())
                            && progress.applied().equals(progress.acknowledged())
                            && !deniedRemoval.equals(progress.applied())
                            && !active.isActive() && scalarTarget(next, nested).props().number("runtimeOpacity", -1) == 1f ? next : null;
                });
                assertTrue(((List<?>) fixtureField(admittedSourceState, "scalarMounts")).isEmpty());
                observed = mounted.view().snapshot();
                assertEquals(APPLIED, mounted.writeDouble(mounted.instanceId(), observed.revision(), 0, .55));
                runtime.render(null);
                assertEquals(1f, scalarTarget(runtime, nested).props().number("runtimeOpacity", -1));
            } finally { cached.reset(); }
        }
    }

    private static <T> T await(Supplier<T> poll) throws InterruptedException {
        long deadline = System.nanoTime() + 5_000_000_000L;
        do {
            T value = poll.get();
            if (value != null) return value;
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        fail("Timed out waiting for cached native scalar publication");
        return null;
    }
}
