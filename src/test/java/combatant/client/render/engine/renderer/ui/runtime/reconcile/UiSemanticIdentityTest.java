/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.reconcile;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiLifecycle;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiInlineStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiSemanticIdentityTest {
    private static String key(String type, String local) {
        return "@component:" + type.length() + ":" + type + ":" + local.length() + ":" + local + ":";
    }

    private static UiNodeSpec node(String key, UiNodeType type, UiNodeSpec... children) {
        return UiNodeSpec.node(key, type, UiStyle.DEFAULT, children);
    }

    private static UiNodeSpec root(UiNodeSpec... children) { return UiNodeSpec.root(children); }

    @Test void nestedIdentitiesMatchUtf16AuthoringEncoding() {
        String outer = key("界😀:@component:", "a:😀");
        String inner = key("Inner", "");
        UiNode node = new UiReconciler().reconcile(null, node(outer + inner, UiNodeType.ROW));
        assertEquals(outer, node.siblingKey());
        assertEquals(2, node.componentIdentities().size());
        assertEquals("界😀:@component:", node.componentIdentities().get(0).componentType());
        assertEquals("a:😀", node.componentIdentities().get(0).localKey());
        assertEquals("", node.componentIdentities().get(1).localKey());
        assertThrows(UnsupportedOperationException.class, () -> node.componentIdentities().clear());
    }

    @Test void identicalNestedSegmentsAreDistinctInstances() {
        String k = key("Button", "same");
        UiNode node = new UiReconciler().reconcile(null, node(k + k, UiNodeType.BUTTON));
        assertNotEquals(node.componentIdentities().get(0).instanceId(), node.componentIdentities().get(1).instanceId());
    }

    @Test void nativeTypeReplacementRetainsLogicalChainOnly() {
        var r = new UiReconciler();
        String k = key("Outer", "a") + key("Inner", "b");
        UiNode old = r.reconcile(null, node(k, UiNodeType.ROW));
        var identities = old.componentIdentities();
        UiNode replacement = r.reconcile(old, node(k, UiNodeType.COLUMN));
        assertNotSame(old, replacement);
        assertNotSame(old.state(), replacement.state());
        assertSame(identities.get(0), replacement.componentIdentities().get(0));
        assertSame(identities.get(1), replacement.componentIdentities().get(1));
        assertTrue(old.componentIdentities().isEmpty());
    }

    @Test void changedInnerChainRetainsOnlyCompatiblePrefixAndReorders() {
        var r = new UiReconciler();
        String outer = key("Outer", "a"), inner = key("Inner", "b"), leaf = key("Leaf", "c");
        String sibling = key("Other", "a");
        UiNode old = r.reconcile(null, root(node(outer + inner + leaf, UiNodeType.ROW), node(sibling, UiNodeType.ROW)));
        UiNode a = old.children().get(0), b = old.children().get(1);
        var before = a.componentIdentities();
        UiNode updated = r.reconcile(old, root(node(sibling, UiNodeType.ROW), node(outer + key("NewInner", "b") + leaf, UiNodeType.ROW)));
        assertSame(b, updated.children().get(0));
        UiNode next = updated.children().get(1);
        assertNotSame(a, next);
        assertSame(before.get(0), next.componentIdentities().get(0));
        assertNotEquals(before.get(1).instanceId(), next.componentIdentities().get(1).instanceId());
        assertNotEquals(before.get(2).instanceId(), next.componentIdentities().get(2).instanceId());
        assertTrue(a.componentIdentities().isEmpty());
    }

    @Test void unkeyedInsertionDoesNotConsumeKeyedCandidate() {
        var r = new UiReconciler();
        String k = key("A", "x");
        UiNode old = r.reconcile(null, root(node(k, UiNodeType.ROW)));
        UiNode child = old.children().get(0);
        UiNode result = r.reconcile(old, root(node("", UiNodeType.PANEL), node(k, UiNodeType.ROW)));
        assertSame(child, result.children().get(1));
        assertFalse(child.componentIdentities().isEmpty());
    }

    @Test void duplicateOuterKeysRejectAndRollbackAllTouchedNodes() {
        var r = new UiReconciler();
        String k = key("A", "x"), inner = key("B", "y");
        UiNode old = r.reconcile(null, root(node(k, UiNodeType.ROW)));
        UiNode child = old.children().get(0);
        var original = child.componentIdentities();
        var stats = r.lastStats();
        assertThrows(IllegalArgumentException.class, () -> r.reconcile(old,
                root(node(k + inner, UiNodeType.COLUMN), node(k + key("C", "z"), UiNodeType.ROW))));
        assertEquals(1, old.children().size());
        assertSame(child, old.children().get(0));
        assertSame(old, child.parent());
        assertSame(original, child.componentIdentities());
        assertSame(stats, r.lastStats());
        assertSame(old, r.reconcile(old, root(node(k, UiNodeType.ROW))));
    }

    @Test void explicitRollbackDiscardsProvisionalAssociationOnly() {
        var r = new UiReconciler();
        String k = key("A", "x");
        UiNode old = r.reconcile(null, node(k, UiNodeType.ROW));
        var original = old.componentIdentities();
        UiNode provisional;
        try (var tx = r.begin(old, node(k, UiNodeType.COLUMN))) {
            provisional = tx.root();
            assertSame(original.get(0), provisional.componentIdentities().get(0));
        }
        assertSame(original, old.componentIdentities());
        assertTrue(provisional.componentIdentities().isEmpty());
    }

    @Test void retireAndRemountNeverReusesLogicalId() {
        var r = new UiReconciler();
        String k = key("A", "x");
        UiNode old = r.reconcile(null, root(node(k, UiNodeType.ROW)));
        UiNode child = old.children().get(0);
        long id = child.componentIdentities().get(0).instanceId();
        List<UiNode> unmounted = new ArrayList<>();
        var context = new UiReconcileContext(new UiLifecycle() {
            @Override public void onUnmount(UiNode n) { unmounted.add(n); }
        });
        r.reconcile(old, root(), context);
        r.reconcile(old, root(), context);
        assertEquals(List.of(child), unmounted);
        assertTrue(child.componentIdentities().isEmpty());
        UiNode result = r.reconcile(old, root(node(k, UiNodeType.ROW)));
        assertNotEquals(id, result.children().get(0).componentIdentities().get(0).instanceId());
    }

    @Test void malformedReservedKeysRejectButOrdinaryKeysRemainUnchanged() {
        String[] invalid = {"@component:", "@component:01:A:0::", "@component:2147483648:A:0::",
                "@component:0::0::", "@component:1:A:3:x:", key("A", "x") + "garbage",
                key("A", "x") + "@component:", key("\u00a0", "x")};
        for (String k : invalid) {
            assertThrows(IllegalArgumentException.class, () -> UiComponentIdentity.siblingKey(k));
            assertThrows(IllegalArgumentException.class, () -> new UiReconciler().reconcile(null, node(k, UiNodeType.ROW)));
        }
        String ordinary = "abc@component:0:";
        assertSame(ordinary, UiComponentIdentity.siblingKey(ordinary));
        assertTrue(new UiReconciler().reconcile(null, node(ordinary, UiNodeType.ROW)).componentIdentities().isEmpty());
    }

    @Test void equalComponentKeysUnderDifferentParentsHaveIndependentIdentities() {
        String k = key("A", "x");
        UiNode result = new UiReconciler().reconcile(null, root(
                node("left", UiNodeType.COLUMN, node(k, UiNodeType.ROW)),
                node("right", UiNodeType.COLUMN, node(k, UiNodeType.ROW))));
        assertNotEquals(result.children().get(0).children().get(0).componentIdentities().get(0).instanceId(),
                result.children().get(1).children().get(0).componentIdentities().get(0).instanceId());
    }

    @Test void unchangedDetachedSnapshotKeepsIdentityWithoutReconciliation() {
        var r = new UiReconciler();
        var spec = UiNodeSpec.fromDetachedSnapshot(key("A", "x"), UiNodeType.ROW,
                UiProps.EMPTY, UiStyle.DEFAULT, "", UiInlineStyle.EMPTY, Map.of(), Map.of(), List.of());
        UiNode old = r.reconcile(null, spec);
        var identities = old.componentIdentities();
        assertSame(old, r.reconcile(old, spec));
        assertSame(identities, old.componentIdentities());
        assertEquals(1, r.lastStats().skippedSubtrees());
    }

    @Test void removingWholeTreeDiscardsAllLogicalAssociations() {
        var r = new UiReconciler();
        String k = key("A", "x");
        UiNode old = r.reconcile(null, node(k, UiNodeType.COLUMN, node(k, UiNodeType.ROW)));
        UiNode child = old.children().get(0);
        assertNull(r.reconcile(old, null));
        assertTrue(old.componentIdentities().isEmpty());
        assertTrue(child.componentIdentities().isEmpty());
    }

    @Test void reparentingAcrossNativeParentsCreatesNewIdentity() {
        var r = new UiReconciler();
        String k = key("A", "x");
        UiNode old = r.reconcile(null, root(node("left", UiNodeType.ROW, node(k, UiNodeType.ROW)),
                node("right", UiNodeType.ROW)));
        UiNode child = old.children().get(0).children().get(0);
        long id = child.componentIdentities().get(0).instanceId();
        UiNode next = r.reconcile(old, root(node("left", UiNodeType.ROW),
                node("right", UiNodeType.ROW, node(k, UiNodeType.ROW))));
        assertTrue(child.componentIdentities().isEmpty());
        assertNotEquals(id, next.children().get(1).children().get(0).componentIdentities().get(0).instanceId());
    }

}
