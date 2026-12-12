/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlign;
import combatant.client.render.engine.renderer.ui.runtime.style.UiGridPlacement;
import combatant.client.render.engine.renderer.ui.runtime.style.UiGridTemplate;
import combatant.client.render.engine.renderer.ui.runtime.style.UiGridTrack;
import combatant.client.render.engine.renderer.ui.runtime.style.UiJustify;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiRelativeSizing;
import combatant.client.render.engine.renderer.ui.runtime.style.UiSizingPolicy;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static combatant.client.render.engine.renderer.ui.runtime.style.UiGridTrack.*;
import static org.junit.jupiter.api.Assertions.*;

class UiGridLayoutTest {
    private static UiNodeSpec spec(String key, UiNodeType type, UiStyle style, Map<String, Object> props, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.fromDetachedSnapshot(Map.copyOf(props)),
                style, "", null, Map.of(), Map.of(), List.of(children));
    }
    private static UiNodeSpec leaf(String key, float w, float h, UiStyle style) {
        return spec(key, UiNodeType.SHAPE, style, Map.of("intrinsicWidth", w, "intrinsicHeight", h));
    }
    private static UiNodeSpec leaf(String key, float w, float h) { return leaf(key, w, h, UiStyle.DEFAULT); }
    private static UiNodeSpec grid(String key, UiStyle style, UiNodeSpec... children) {
        return spec(key, UiNodeType.PANEL, style, Map.of(), children);
    }
    private static UiStyle.Builder tracks(UiGridTrack... tracks) { return UiStyle.builder().grid(UiGridTemplate.ofColumns(tracks)); }
    private static UiNode mount(UiNodeSpec spec) { return new UiReconciler().reconcile(null, spec); }
    private static UiLayoutEngine engine() { return new UiLayoutEngine(new UiTextRenderer()); }
    private static UiNode child(UiNode root, int index) { return root.children().get(index); }
    private static void box(UiNode node, float x, float y, float w, float h) {
        UiBounds b = node.bounds();
        assertEquals(x, b.x(), .001f); assertEquals(y, b.y(), .001f);
        assertEquals(w, b.width(), .001f); assertEquals(h, b.height(), .001f);
    }

    @Test void templateIsImmutableAndValidated() {
        var columns = new ArrayList<>(List.of(fixed(10), AUTO));
        var template = new UiGridTemplate(columns, List.of(fr(1)));
        columns.clear();
        assertEquals(2, template.columns().size());
        assertThrows(UnsupportedOperationException.class, () -> template.columns().clear());
        assertThrows(IllegalArgumentException.class, () -> UiGridTemplate.ofColumns(new UiGridTrack[0]));
        assertThrows(IllegalArgumentException.class, () -> fixed(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> minmax(20, 10));
        assertThrows(IllegalArgumentException.class, () -> fr(0));
        assertThrows(IllegalArgumentException.class, () -> fr(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> UiGridTemplate.ofColumns(AUTO).rowCount(65_537));
        var style = UiStyle.builder().grid(template).build();
        assertEquals(template, UiStyle.builder(style).opacity(.5f).build().grid());
        assertNull(UiStyle.builder(style).grid(null).build().grid());
    }

    @Test void mixedColumnsAndImplicitRowsShareTrackGeometry() {
        var root = mount(grid("root", tracks(fixed(20), AUTO, fr(1)).align(UiAlign.STRETCH).gap(5).padding(10).build(),
                leaf("a", 12, 8), leaf("b", 30, 12), leaf("c", 5, 6),
                leaf("d", 5, 22), leaf("e", 40, 8), leaf("f", 12, 10)));
        engine().layout(root, null, 2, 3, 140, 100);
        box(child(root,0), 12,13,20,12); box(child(root,1),37,13,40,12); box(child(root,2),82,13,50,12);
        box(child(root,3),12,30,20,22); box(child(root,4),37,30,40,22); box(child(root,5),82,30,50,22);
        assertEquals(120f, root.state().contentWidth(), .001f);
        assertEquals(39f, root.state().contentHeight(), .001f);
    }

    @Test void fractionalFloorsFreezeRatherThanAddingFractionsToEveryFloor() {
        var root = mount(grid("root", tracks(minmaxFr(40,1), fr(1), fr(2)).align(UiAlign.STRETCH).build(),
                leaf("a",100,10), leaf("b",100,10), leaf("c",100,10)));
        var layout = engine();
        layout.layout(root, null, 0,0,100,20);
        box(child(root,0),0,0,40,10); box(child(root,1),40,0,20,10); box(child(root,2),60,0,40,10);
        layout.layout(root, null, 0,0,200,20);
        box(child(root,0),0,0,50,10); box(child(root,1),50,0,50,10); box(child(root,2),100,0,100,10);
        layout.layout(root, null, 0,0,0,20);
        box(child(root,0),0,0,40,10); box(child(root,1),40,0,0,10); box(child(root,2),40,0,0,10);
    }

    @Test void finiteMinmaxClampsIntrinsicAndLeavesResidualSpace() {
        var root = mount(grid("root", tracks(minmax(10,30), minmax(20,40), AUTO).align(UiAlign.STRETCH)
                .justify(UiJustify.BETWEEN).gap(5).build(), leaf("a",60,5),leaf("b",5,5),leaf("c",10,5)));
        engine().layout(root,null,0,0,100,20);
        box(child(root,0),0,0,30,5); box(child(root,1),50,0,20,5); box(child(root,2),90,0,10,5);
    }

    @Test void definiteFractionalRowsAndEmptyExplicitTracks() {
        var template = new UiGridTemplate(List.of(fixed(10)), List.of(fixed(10), fr(1), fr(2), fixed(5)));
        var root = mount(grid("root", UiStyle.builder().grid(template).align(UiAlign.STRETCH).gap(5).build(),
                leaf("a",10,4),leaf("b",10,4),leaf("c",10,4)));
        engine().layout(root,null,0,0,40,120);
        box(child(root,0),0,0,10,10); box(child(root,1),0,15,10,30); box(child(root,2),0,50,10,60);
        assertEquals(120f,root.state().contentHeight(),.001f);
    }

    @Test void intrinsicFractionsDoNotResolveAgainstSoftFiniteProposal() {
        var root = mount(grid("root", tracks(fr(1),fr(2)).widthPolicy(UiSizingPolicy.FIT).heightPolicy(UiSizingPolicy.FIT)
                .align(UiAlign.STRETCH).gap(5).build(),leaf("a",15,10),leaf("b",25,20)));
        var layout=engine(); layout.layout(root,null,0,0,100,100);
        box(root,0,0,45,20); box(child(root,0),0,0,15,20); box(child(root,1),20,0,25,20);
        layout.layout(root,null,0,0,UiLayoutProposal.INTRINSIC);
        box(root,0,0,45,20);
    }

    @Test void cellRelativeSizingAndFitUseActualCellNotGridViewport() {
        var half = UiStyle.builder().relativeSizing(UiRelativeSizing.size(.5f,.5f)).margin(2).build();
        var fit = UiStyle.builder().widthPolicy(UiSizingPolicy.FIT).heightPolicy(UiSizingPolicy.FIT).build();
        var template = new UiGridTemplate(List.of(fr(1),fr(1)),List.of(fixed(40)));
        var root = mount(grid("root", UiStyle.builder().grid(template).align(UiAlign.STRETCH).build(),
                leaf("a",10,10,half),leaf("b",7,8,fit)));
        engine().layout(root,null,0,0,100,100);
        box(child(root,0),2,2,25,20); box(child(root,1),50,0,7,8);
    }

    @Test void columnsDriveAutoRowAspectRatioWithoutFeedback() {
        var ratio = UiStyle.builder().aspectRatio(2).build();
        var root = mount(grid("root",tracks(fr(1),fr(1)).align(UiAlign.STRETCH).heightPolicy(UiSizingPolicy.FIT).build(),
                leaf("a",10,5,ratio),leaf("b",5,10)));
        var layout=engine(); layout.layout(root,null,0,0,100,100);
        box(root,0,0,100,25); box(child(root,0),0,0,50,25); box(child(root,1),50,0,50,25);
        layout.layout(root,null,0,0,200,100); box(root,0,0,200,50);
    }

    @Test void absoluteChildrenDoNotConsumeCellsOrResizeTracks() {
        var overlay = UiStyle.builder().absolute(true).offsetRight(5).offsetBottom(7).width(12).height(8).build();
        var root=mount(grid("root",tracks(fixed(20),fixed(20)).gap(5).align(UiAlign.STRETCH).build(),
                leaf("a",10,10),leaf("overlay",200,200,overlay),leaf("b",10,12),leaf("c",10,8)));
        engine().layout(root,null,0,0,100,100);
        box(child(root,0),0,0,20,12); box(child(root,1),83,85,12,8);
        box(child(root,2),25,0,20,12); box(child(root,3),0,17,20,8);
        assertEquals(25f, root.state().contentHeight(),.001f);
    }

    @Test void scrollTracksPreserveIntrinsicFractionalFloorsAndOverflow() {
        var root=mount(grid("root",tracks(fr(1),fr(1)).overflow(UiOverflow.SCROLL_X).align(UiAlign.STRETCH).build(),
                leaf("a",70,10),leaf("b",50,10)));
        engine().layout(root,null,0,0,80,40);
        box(child(root,0),0,0,70,10);box(child(root,1),70,0,50,10);
        assertEquals(120f,root.state().contentWidth(),.001f);
    }

    @Test void templateReplacementInvalidatesRetainedLayoutButKeepsNodes() {
        var a=leaf("a",12,10); var b=leaf("b",12,10);
        var rec=new UiReconciler(); var layout=engine();
        var root=rec.reconcile(null,grid("root",tracks(fixed(20),fr(1)).align(UiAlign.STRETCH).build(),a,b));
        layout.layout(root,null,0,0,100,60); var retained=child(root,1);box(retained,20,0,80,10);
        root=rec.reconcile(root,grid("root",tracks(fixed(40),fr(1)).align(UiAlign.STRETCH).build(),a,b));
        layout.layout(root,null,0,0,100,60);assertSame(retained,child(root,1));box(retained,40,0,60,10);
        layout.layout(root,null,0,0,100,60);assertEquals(0,layout.measuredNodes());assertEquals(0,layout.assignedNodes());
    }

    @Test void fractionalSolverMatchesIndependentReferenceAcrossFloors() {
        var random=new Random(4101); var scratch=new UiGridAllocation();
        for(int trial=0;trial<1000;trial++) {
            int n=1+random.nextInt(32); float viewport=random.nextInt(3000); float gap=random.nextInt(6);
            float[] floor=new float[n], weight=new float[n];double floors=0;
            int mark=scratch.open(n);
            for(int i=0;i<n;i++) {floor[i]=random.nextInt(100);weight[i]=1+random.nextInt(12);floors+=floor[i];scratch.prepare(mark+i,minmaxFr(floor[i],weight[i]),true,false);}
            double available=Math.max(0,viewport-gap*(n-1));double lo=0,hi=available;
            if(available>floors) for(int step=0;step<60;step++){double mid=(lo+hi)*.5,total=0;for(int i=0;i<n;i++)total+=Math.max(floor[i],weight[i]*mid);if(total>available)hi=mid;else lo=mid;}
            scratch.solve(mark,n,viewport,gap,true);
            for(int i=0;i<n;i++)assertEquals((float)Math.max(floor[i],weight[i]*lo),scratch.size(mark+i),.002f);
            scratch.close(mark);
        }
    }

    @Test void nestedArenaAndWarmColdLayoutStayEquivalent() {
        var random=new Random(4111);
        for(int trial=0;trial<60;trial++) {
            var inner=grid("inner",tracks(fixed(5+random.nextInt(25)),minmaxFr(random.nextInt(20),1)).align(UiAlign.STRETCH).gap(2).build(),
                    leaf("x",random.nextInt(70),random.nextInt(40)),leaf("y",random.nextInt(80),random.nextInt(40)),leaf("z",20,5));
            var document=grid("root",tracks(fr(1),AUTO,fr(2)).align(UiAlign.STRETCH).gap(3).build(),inner,
                    leaf("b",random.nextInt(40),random.nextInt(30)),leaf("c",20,10),leaf("d",10,5));
            var warm=mount(document); var layout=engine();
            for(int i=0;i<5;i++){float w=random.nextInt(200),h=random.nextInt(160);layout.layout(warm,null,2,3,w,h);var cold=mount(document);engine().layout(cold,null,2,3,w,h);equalTree(cold,warm);layout.layout(warm,null,2,3,w,h);assertEquals(0,layout.measuredNodes());assertEquals(0,layout.assignedNodes());}
        }
    }
    @Test void predeterminedNestedTracksDoNotMultiplyMeasurementPasses() {
        var template = new UiGridTemplate(List.of(fixed(80)), List.of(fr(1)));
        var style = UiStyle.builder().grid(template).align(UiAlign.STRETCH).build();
        UiNodeSpec doc = leaf("leaf", 5, 5);
        for (int i = 0; i < 32; i++) doc = grid("nested:" + i, style, doc);
        var root = mount(doc); var layout = engine();
        layout.layout(root, null, 0, 0, 80, 60);
        assertTrue(layout.measuredNodes() <= 2 * 33);
        UiNode cursor = root;
        while (!cursor.children().isEmpty()) { cursor = child(cursor, 0); box(cursor, 0, 0, 80, 60); }
        layout.layout(root, null, 0, 0, 80, 60);
        assertEquals(0, layout.measuredNodes()); assertEquals(0, layout.assignedNodes());
    }

    @Test void largeNestedArenaKeepsOuterTracksAndFractionalFloors() {
        var arena = new UiGridAllocation();
        int outer = arena.open(2);
        arena.prepare(outer, minmaxFr(40, 1), true, false);
        arena.prepare(outer + 1, fr(1), true, false);
        assertEquals(100f, arena.solve(outer, 2, 100, 0, true), .001f);
        int n = 4096, nested = arena.open(n);
        for (int i = 0; i < n; i++) arena.prepare(nested + i, minmaxFr(i, 1), true, false);
        float extent = arena.solve(nested, n, 9_000_000, 1, true);
        assertEquals(9_000_000f, extent, 4f);
        assertEquals(50f, arena.size(outer), .001f);
        assertEquals(50f, arena.start(outer + 1), .001f);
        for (int i = 0; i < n; i++) assertTrue(arena.size(nested + i) >= i);
        arena.close(nested); arena.close(outer);
    }

    @Test void autoTrackContentChangeAndKeyedReorderInvalidateWithoutReplacingChildren() {
        var style = tracks(AUTO, fr(1)).align(UiAlign.STRETCH).gap(2).build();
        var a = leaf("a", 12, 10); var b = leaf("b", 5, 8);
        var rec = new UiReconciler(); var layout = engine();
        var root = rec.reconcile(null, grid("root", style, a, b));
        layout.layout(root, null, 0, 0, 100, 40);
        var retainedA = child(root, 0); var retainedB = child(root, 1);
        box(retainedB, 14, 0, 86, 10);
        root = rec.reconcile(root, grid("root", style, leaf("a", 30, 20), b));
        layout.layout(root, null, 0, 0, 100, 40);
        assertSame(retainedA, child(root, 0)); box(retainedB, 32, 0, 68, 20);
        root = rec.reconcile(root, grid("root", style, b, leaf("a", 30, 20)));
        layout.layout(root, null, 0, 0, 100, 40);
        assertSame(retainedA, child(root, 1)); assertSame(retainedB, child(root, 0));
        box(retainedB, 0, 0, 5, 20); box(retainedA, 7, 0, 93, 20);
    }

    @Test void emptyExplicitTracksContributeToIntrinsicExtent() {
        var template = new UiGridTemplate(List.of(fixed(20), minmax(10, 30)), List.of(fixed(8), fixed(12)));
        var root = mount(grid("root", UiStyle.builder().grid(template).gap(2).build()));
        engine().layout(root, null, 0, 0, UiLayoutProposal.INTRINSIC);
        box(root, 0, 0, 32, 22);
        assertEquals(32f, root.state().contentWidth(), .001f);
        assertEquals(22f, root.state().contentHeight(), .001f);
    }

    @Test void explicitCellsReserveBeforeAutomaticAndPartialPlacement() {
        var pinned = UiStyle.builder().gridPlacement(new UiGridPlacement(0, 0)).build();
        var row = UiStyle.builder().gridPlacement(new UiGridPlacement(0, -1)).build();
        var col = UiStyle.builder().gridPlacement(new UiGridPlacement(-1, 0)).build();
        var root = mount(grid("root", tracks(fixed(20), fixed(30)).align(UiAlign.STRETCH).gap(2).build(),
                leaf("auto", 4, 8), leaf("column", 4, 10, col), leaf("row", 4, 6, row), leaf("explicit", 4, 5, pinned)));
        engine().layout(root, null, 0, 0, 100, 100);
        box(child(root, 0), 22, 8, 30, 10);
        box(child(root, 1), 0, 8, 20, 10);
        box(child(root, 2), 22, 0, 30, 6);
        box(child(root, 3), 0, 0, 20, 6);
    }

    @Test void placementChangeInvalidatesRetainedParentAndPreservesIdentity() {
        var style = tracks(fixed(20), fixed(30)).align(UiAlign.STRETCH).build();
        var a = leaf("a", 3, 5); var b = leaf("b", 3, 10);
        var rec = new UiReconciler(); var layout = engine();
        var root = rec.reconcile(null, grid("root", style, a, b));
        layout.layout(root, null, 0, 0, 100, 50);
        var retained = child(root, 0);
        box(retained, 0, 0, 20, 10);
        var moved = UiStyle.builder().gridPlacement(new UiGridPlacement(0, 1)).build();
        root = rec.reconcile(root, grid("root", style, leaf("a", 3, 5, moved), b));
        layout.layout(root, null, 0, 0, 100, 50);
        assertSame(retained, child(root, 0));
        box(retained, 20, 0, 30, 10);
        box(child(root, 1), 0, 0, 20, 10);
        layout.layout(root, null, 0, 0, 100, 50);
        assertEquals(0, layout.measuredNodes()); assertEquals(0, layout.assignedNodes());
    }

    @Test void sparseRowsAndNestedPlacementKeepParentCellRanges() {
        var at = UiStyle.builder().gridPlacement(new UiGridPlacement(2, 1)).build();
        var inner = grid("inner", tracks(fixed(5), fixed(7)).gridPlacement(new UiGridPlacement(1, 0)).build(),
                leaf("x", 5, 5, at), leaf("y", 5, 4));
        var root = mount(grid("root", tracks(fixed(20), fixed(30)).gap(2).build(), inner,
                leaf("tail", 4, 6, at)));
        engine().layout(root, null, 0, 0, 100, 100);
        var tail = child(root, 1);
        assertEquals(22f, tail.bounds().x(), .001f);
        assertTrue(tail.bounds().y() > child(root, 0).bounds().y());
        assertEquals(0, child(child(root, 0), 1).bounds().x(), .001f);
        assertEquals(5, child(child(root, 0), 0).bounds().x(), .001f);
    }

    @Test void invalidPlacementsDoNotLeakScratchIntoNextLayout() {
        var pinned = UiStyle.builder().gridPlacement(new UiGridPlacement(0, 0)).build();
        var badColumn = UiStyle.builder().gridPlacement(new UiGridPlacement(0, 1)).build();
        var style = tracks(fixed(20)).build();
        var layout = engine();
        assertThrows(IllegalArgumentException.class, () -> new UiGridPlacement(-2, 0));
        assertThrows(IllegalArgumentException.class, () -> new UiGridPlacement(0, 65_536));
        assertThrows(IllegalArgumentException.class, () -> layout.layout(mount(grid("root", style,
                leaf("a", 3, 5, pinned), leaf("b", 3, 5, pinned))), null, 0, 0, 40, 40));
        assertThrows(IllegalArgumentException.class, () -> layout.layout(mount(grid("root", style,
                leaf("a", 3, 5, badColumn))), null, 0, 0, 40, 40));
        var row = UiStyle.builder().gridPlacement(new UiGridPlacement(0, -1)).build();
        assertThrows(IllegalArgumentException.class, () -> layout.layout(mount(grid("root", style,
                leaf("a", 3, 5, pinned), leaf("b", 3, 5, row))), null, 0, 0, 40, 40));
        var valid = mount(grid("root", style, leaf("a", 3, 5, pinned)));
        layout.layout(valid, null, 0, 0, 40, 40);
        box(child(valid, 0), 0, 0, 3, 5);
        assertEquals(pinned.gridPlacement(), UiStyle.builder(pinned).opacity(.5f).build().gridPlacement());
    }

    private static void equalTree(UiNode a, UiNode b) {
        assertEquals(a.bounds(),b.bounds());assertEquals(a.state().contentWidth(),b.state().contentWidth(),.001f);
        assertEquals(a.state().contentHeight(),b.state().contentHeight(),.001f);
        assertEquals(a.children().size(),b.children().size());for(int i=0;i<a.children().size();i++)equalTree(child(a,i),child(b,i));
    }
}
