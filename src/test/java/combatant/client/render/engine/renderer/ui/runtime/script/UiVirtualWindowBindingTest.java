/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;
import combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiVirtualWindowBindingTest {
    private static final UiStyle SCROLL = UiStyle.builder().overflow(UiOverflow.SCROLL_Y).build();

    private static UiNodeSpec spec(String key, UiNodeType type, UiStyle style, List<UiNodeSpec> children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.EMPTY, style, "", null, Map.of(), Map.of(), children);
    }

    private static UiNodeSpec tree(UiStyle scrollStyle, List<UiNodeSpec> rows) {
        return spec("root", UiNodeType.PANEL, UiStyle.DEFAULT,
                List.of(spec("list", UiNodeType.SCROLL, scrollStyle, rows)));
    }

    private static List<UiNodeSpec> rows(UiVirtualViewport.Window window) {
        var rows = new ArrayList<UiNodeSpec>();
        for (int i = 0; i < window.size(); i++) rows.add(spec(window.keyAt(i), UiNodeType.PANEL, UiStyle.DEFAULT, List.of()));
        return rows;
    }

    private static void publish(UiVirtualViewport viewport) {
        String[] keys = new String[100];
        float[] extents = new float[100];
        Arrays.fill(extents, 20);
        for (int i = 0; i < keys.length; i++) keys[i] = "row:" + i;
        viewport.replace(keys, extents, 0, false, 80);
    }

    private static UiVirtualWindowBinding bind(UiRuntime runtime) {
        runtime.setTree(tree(SCROLL, List.of()));
        var owner = runtime.root().children().getFirst();
        owner.setBounds(new UiBounds(0, 0, 100, 80));
        publish(owner.state().virtualViewport(false));
        return new UiVirtualWindowBinding(runtime, owner, 0);
    }

    @Test void exactResponseCommitsThroughOrdinaryRetainedTree() {
        var runtime = new UiRuntime();
        try {
            var binding = bind(runtime);
            var owner = runtime.root().children().getFirst();
            var ticket = binding.sample();
            assertEquals(4, ticket.size());
            assertSame(ticket, binding.sample());
            var candidate = tree(SCROLL, rows(ticket));
            assertTrue(binding.accepts(ticket, candidate));
            runtime.setTree(candidate);
            assertSame(owner, runtime.root().children().getFirst());
            var retained = owner.children().get(1);
            owner.state().setScroll(0, 20);
            var next = binding.sample();
            assertFalse(binding.accepts(ticket, candidate));
            var replacement = tree(SCROLL, rows(next));
            assertTrue(binding.accepts(next, replacement));
            runtime.setTree(replacement);
            assertSame(retained, owner.children().getFirst());
            binding.release();
            assertNull(owner.state().existingVirtualViewport());
        } finally { runtime.releaseDocument(); }
    }

    @Test void sameRangeAfterReversalAndSourceReplacementRejectsOldTicket() {
        var runtime = new UiRuntime();
        try {
            var binding = bind(runtime);
            var owner = runtime.root().children().getFirst();
            var first = binding.sample();
            owner.state().setScroll(0, 300);
            var second = binding.sample();
            owner.state().setScroll(0, 0);
            var third = binding.sample();
            assertNotSame(first, third);
            assertEquals(first.first(), third.first());
            assertFalse(binding.accepts(first, tree(SCROLL, rows(first))));
            assertFalse(binding.accepts(second, tree(SCROLL, rows(second))));
            assertTrue(binding.accepts(third, tree(SCROLL, rows(third))));
            owner.state().existingVirtualViewport().stageReplacement(sourceKeys(), estimates(100, 20), 0, false);
            assertFalse(binding.accepts(third, tree(SCROLL, rows(third))));
        } finally { runtime.releaseDocument(); }
    }

    @Test void invalidCandidateDoesNotPublishOrRetireTheLiveOwner() {
        var runtime = new UiRuntime();
        try {
            var binding = bind(runtime);
            var owner = runtime.root().children().getFirst();
            var ticket = binding.sample();
            var children = rows(ticket);
            var reversed = new ArrayList<>(children);
            java.util.Collections.reverse(reversed);
            assertFalse(binding.accepts(ticket, tree(SCROLL, reversed)));
            assertFalse(binding.accepts(ticket, tree(UiStyle.builder().overflow(UiOverflow.SCROLL_X).build(), children)));
            assertFalse(binding.accepts(ticket, tree(UiStyle.builder(SCROLL).clip(false).build(), children)));
            var margin = new ArrayList<>(children);
            margin.set(0, spec(ticket.keyAt(0), UiNodeType.PANEL, UiStyle.builder().margin(1).build(), List.of()));
            assertFalse(binding.accepts(ticket, tree(SCROLL, margin)));
            var duplicate = spec("root", UiNodeType.PANEL, UiStyle.DEFAULT,
                    List.of(spec("list", UiNodeType.SCROLL, SCROLL, children), spec("list", UiNodeType.SCROLL, SCROLL, children)));
            assertFalse(binding.accepts(ticket, duplicate));
            assertTrue(owner.children().isEmpty());
            assertSame(owner, runtime.root().children().getFirst());
            assertTrue(binding.accepts(ticket, tree(SCROLL, children)));
        } finally { runtime.releaseDocument(); }
    }

    @Test void releaseDoesNotClearReplacementIndexAndRejectsRetiredPath() {
        var runtime = new UiRuntime();
        try {
            var binding = bind(runtime);
            var owner = runtime.root().children().getFirst();
            var ticket = binding.sample();
            owner.state().clearVirtualViewport();
            var replacement = owner.state().virtualViewport(false);
            publish(replacement);
            assertFalse(binding.owns(owner));
            assertFalse(binding.accepts(ticket, tree(SCROLL, rows(ticket))));
            binding.release();
            assertSame(replacement, owner.state().existingVirtualViewport());
            var next = new UiVirtualWindowBinding(runtime, owner, 0);
            var request = next.sample();
            runtime.setTree(spec("different", UiNodeType.PANEL, UiStyle.DEFAULT, List.of()));
            assertFalse(next.accepts(request, tree(SCROLL, rows(request))));
            assertThrows(IllegalStateException.class, next::sample);
            next.release();
        } finally { runtime.releaseDocument(); }
    }

    @Test void foreignOrUnkeyedOwnerCannotBeBound() {
        var runtime = new UiRuntime();
        var foreign = new UiRuntime();
        try {
            var binding = bind(runtime);
            bind(foreign);
            assertThrows(IllegalArgumentException.class,
                    () -> new UiVirtualWindowBinding(runtime, foreign.root().children().getFirst(), 0));
            var ticket = binding.sample();
            assertThrows(IllegalArgumentException.class, () -> binding.setOverscan(Float.NaN));
            assertSame(ticket, binding.sample());
            foreign.setTree(spec("root", UiNodeType.PANEL, UiStyle.DEFAULT,
                    List.of(spec("", UiNodeType.SCROLL, SCROLL, List.of()))));
            var unkeyed = foreign.root().children().getFirst();
            publish(unkeyed.state().virtualViewport(false));
            assertThrows(IllegalArgumentException.class, () -> new UiVirtualWindowBinding(foreign, unkeyed, 0));
        } finally { runtime.releaseDocument(); foreign.releaseDocument(); }
    }

    @Test void naturalWindowRejectsCrossSizingAndRootAspectBeforePublication() {
        var runtime = new UiRuntime();
        try {
            var binding = bind(runtime);
            var owner = runtime.root().children().getFirst();
            owner.state().existingVirtualViewport().setNaturalMeasurement(true);
            var ticket = binding.sample();
            var children = rows(ticket);
            assertTrue(binding.accepts(ticket, tree(SCROLL, children)));
            for (UiStyle invalid : List.of(UiStyle.builder().width(100).build(),
                    UiStyle.builder().maxWidth(100).build(), UiStyle.builder().aspectRatio(2).build())) {
                var replacement = new ArrayList<>(children);
                replacement.set(0, spec(ticket.keyAt(0), UiNodeType.PANEL, invalid, List.of()));
                assertFalse(binding.accepts(ticket, tree(SCROLL, replacement)));
            }
            assertTrue(owner.children().isEmpty());
            var replacement = new ArrayList<>(children);
            replacement.set(0, spec(ticket.keyAt(0), UiNodeType.PANEL, UiStyle.builder().height(35).build(), List.of()));
            assertTrue(binding.accepts(ticket, tree(SCROLL, replacement)));
        } finally { runtime.releaseDocument(); }
    }

    private static String[] sourceKeys() {
        String[] keys = new String[100];
        for (int i = 0; i < keys.length; i++) keys[i] = "row:" + i;
        return keys;
    }

    private static float[] estimates(int count, float extent) {
        float[] sizes = new float[count];
        Arrays.fill(sizes, extent);
        return sizes;
    }

    @Test void pendingReplacementLeavesCommittedRowsAndScrollUntilPublication() {
        var runtime = new UiRuntime();
        try {
            var binding = bind(runtime);
            var owner = runtime.root().children().getFirst();
            var viewport = owner.state().existingVirtualViewport();
            var active = binding.sample();
            binding.publish(active, tree(SCROLL, rows(active)));
            var retained = owner.children().get(1);
            long oldGeneration = viewport.generation();
            long oldGeometry = viewport.geometryRevision();
            owner.state().setCurrentScroll(0, 25);
            owner.state().setTargetScroll(0, 65);
            long generation = viewport.stageReplacement(new String[]{"row:3", "row:1", "row:4", "row:5", "row:6", "row:7"},
                    estimates(6, 30), 0, false);
            assertEquals(oldGeneration, viewport.generation());
            assertEquals(oldGeometry, viewport.geometryRevision());
            assertEquals(2000.0, viewport.contentExtent());
            assertEquals(25f, owner.state().scrollY());
            assertEquals(65f, owner.state().targetScrollY());
            assertEquals("row:0", owner.children().getFirst().key());
            assertEquals(0, viewport.indexOf("row:0"));
            var ticket = binding.sample();
            assertEquals(generation, ticket.generation());
            assertEquals("row:1", ticket.keyAt(0));
            binding.publish(ticket, tree(SCROLL, rows(ticket)));
            assertEquals(generation, viewport.generation());
            assertEquals(0, viewport.pendingGeneration());
            assertEquals(-1, viewport.indexOf("row:0"));
            assertEquals(180.0, viewport.contentExtent());
            assertEquals(35f, owner.state().scrollY());
            assertEquals(5f, owner.state().targetScrollY());
            assertSame(retained, owner.children().getFirst());
            assertSame(ticket, binding.sample());
        } finally { runtime.releaseDocument(); }
    }

    @Test void rejectedProvisionalTreeRestoresOldRowsAndLeavesIndexUnpublished() {
        var runtime = new UiRuntime();
        runtime.setErrorPolicy(UiErrorPolicy.THROW);
        try {
            var binding = bind(runtime);
            var owner = runtime.root().children().getFirst();
            var viewport = owner.state().existingVirtualViewport();
            var active = binding.sample();
            binding.publish(active, tree(SCROLL, rows(active)));
            var first = owner.children().getFirst();
            long layoutRevision = runtime.layoutRevision(), treeRevision = runtime.treeRevision();
            long oldGeneration = viewport.generation();
            long staged = viewport.stageReplacement(new String[]{"new:0", "new:1", "new:2", "new:3"},
                    estimates(4, 20), 0, false);
            var ticket = binding.sample();
            var wrong = new ArrayList<>(rows(ticket));
            java.util.Collections.reverse(wrong);
            // Deliberately use the native transaction directly to exercise provisional rollback.
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.setVirtualTree(owner, ticket, tree(SCROLL, wrong), 0));
            assertSame(first, owner.children().getFirst());
            assertEquals(oldGeneration, viewport.generation());
            assertEquals(staged, viewport.pendingGeneration());
            assertEquals(layoutRevision, runtime.layoutRevision());
            assertEquals(treeRevision, runtime.treeRevision());
            binding.reject(ticket);
            assertEquals(0, viewport.pendingGeneration());
            assertEquals(oldGeneration, viewport.generation());
            assertEquals(2000.0, viewport.contentExtent());
        } finally { runtime.releaseDocument(); }
    }

    @Test void supersededAndCanceledGenerationsCannotPublishOrRejectSuccessors() {
        var runtime = new UiRuntime();
        try {
            var binding = bind(runtime);
            var owner = runtime.root().children().getFirst();
            var viewport = owner.state().existingVirtualViewport();
            binding.sample();
            long a = viewport.stageReplacement(sourceKeys(), estimates(100, 25), 0, false);
            var old = binding.sample();
            assertThrows(IllegalArgumentException.class, () -> viewport.stageReplacement(
                    new String[]{"duplicate", "duplicate"}, estimates(2, 20), 0, false));
            assertSame(old, binding.sample());
            long b = viewport.stageReplacement(sourceKeys(), estimates(100, 30), 0, false);
            var next = binding.sample();
            assertTrue(b > a);
            assertFalse(binding.accepts(old, tree(SCROLL, rows(old))));
            binding.reject(old);
            assertEquals(b, viewport.pendingGeneration());
            assertFalse(viewport.cancelReplacement(a));
            assertTrue(viewport.cancelReplacement(b));
            long c = viewport.stageReplacement(sourceKeys(), estimates(100, 30), 0, false);
            assertTrue(c > b);
            assertFalse(binding.accepts(next, tree(SCROLL, rows(next))));
        } finally { runtime.releaseDocument(); }
    }

    @Test void olderTicketOfSameCandidateCannotCancelLatestRange() {
        var runtime = new UiRuntime();
        try {
            var binding = bind(runtime);
            var owner = runtime.root().children().getFirst();
            var viewport = owner.state().existingVirtualViewport();
            binding.sample();
            long pending = viewport.stageReplacement(sourceKeys(), estimates(100, 30), 0, false);
            var old = binding.sample();
            owner.state().setScroll(0, 100);
            var next = binding.sample();
            assertNotSame(old, next);
            assertEquals(old.generation(), next.generation());
            binding.reject(old);
            assertEquals(pending, viewport.pendingGeneration());
            assertSame(next, binding.sample());
            binding.reject(next);
            assertEquals(0, viewport.pendingGeneration());
        } finally { runtime.releaseDocument(); }
    }

    @Test void offWindowExtentOnlyReplacementInvalidatesLayoutWithoutReplacingRows() {
        var runtime = new UiRuntime();
        try {
            var binding = bind(runtime);
            var owner = runtime.root().children().getFirst();
            var viewport = owner.state().existingVirtualViewport();
            var active = binding.sample();
            var rootSpec = tree(SCROLL, rows(active));
            binding.publish(active, rootSpec);
            var first = owner.children().getFirst();
            long layoutRevision = runtime.layoutRevision();
            long treeRevision = runtime.treeRevision();
            var extents = estimates(100, 20);
            extents[99] = 50;
            viewport.stageReplacement(sourceKeys(), extents, 0, false);
            binding.publish(binding.sample(), rootSpec);
            assertEquals(2030.0, viewport.contentExtent());
            assertEquals(layoutRevision + 1, runtime.layoutRevision());
            assertEquals(treeRevision, runtime.treeRevision());
            assertSame(first, owner.children().getFirst());
        } finally { runtime.releaseDocument(); }
    }

    @Test void measurementsChangedWhilePendingBecomeEstimatesOnCommit() {
        var runtime = new UiRuntime();
        try {
            var binding = bind(runtime);
            var owner = runtime.root().children().getFirst();
            var viewport = owner.state().existingVirtualViewport();
            binding.sample();
            long active = viewport.generation();
            assertTrue(viewport.measure(active, "row:0", 30, 80));
            viewport.stageReplacement(sourceKeys(), estimates(100, 20), 0, true);
            assertTrue(viewport.measure(active, "row:0", 40, 80));
            var ticket = binding.sample();
            binding.publish(ticket, tree(SCROLL, rows(ticket)));
            assertEquals(30f, viewport.extentAt(0));
            assertFalse(viewport.measuredAt(0));
            assertFalse(viewport.measure(active, "row:0", 50, 80));
        } finally { runtime.releaseDocument(); }
    }

}
