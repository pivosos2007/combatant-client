/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.*;
import static org.junit.jupiter.api.Assertions.*;

class UiComponentGeometryObservableTest {
    private static final String ROOT = "@component:4:Root:1:r:";
    private static final String CHILD = "@component:5:Child:1:c:";

    private static void assign(UiNode node, UiBounds bounds) {
        node.applyLayoutBounds(bounds);
        node.finishAssignment();
    }

    @Test void snapshotAndFineGrainedCellsExposeInsetsViewportScrollAndParentSpace() {
        var runtime = new UiRuntime();
        try {
            var rootSpec = UiNodeSpec.node(ROOT, UiNodeType.PANEL,
                    UiStyle.builder().padding(10, 5, 20, 15).overflow(UiOverflow.SCROLL_Y).build(),
                    UiNodeSpec.node(CHILD, UiNodeType.PANEL, UiStyle.builder().padding(2).build()));
            runtime.setTree(rootSpec);
            var rootNode = runtime.root();
            var childNode = rootNode.children().getFirst();
            var root = rootNode.componentIdentities().getFirst();
            var child = childNode.componentIdentities().getFirst();
            var x = root.state(layoutXState());
            var contentWidth = root.state(geometryState(GeometryMetric.CONTENT_WIDTH));
            var scrollY = root.state(geometryState(GeometryMetric.SCROLL_Y));
            var paddingLeft = root.state(geometryState(GeometryMetric.PADDING_LEFT));
            var reference = runtime.componentGeometry(root);
            assertFalse(x.isAvailable());
            assertFalse(contentWidth.isAvailable());
            assertFalse(reference.isAvailable());
            assertThrows(IllegalStateException.class, contentWidth::get);

            assign(rootNode, new UiBounds(15, 25, 120, 90));
            assign(childNode, new UiBounds(30, 40, 50, 20));
            assertEquals(15, x.get());
            assertEquals(90, contentWidth.get());
            assertEquals(0, scrollY.get());
            assertEquals(10, paddingLeft.get());
            var snapshot = reference.snapshot();
            assertEquals(new UiBounds(15, 25, 120, 90), snapshot.documentBounds());
            assertEquals(new UiBounds(15, 25, 120, 90), snapshot.parentBounds());
            assertEquals(new UiBounds(25, 30, 90, 70), snapshot.contentBounds());
            assertEquals(new UiBounds(0, 0, 120, 90), snapshot.localBounds());
            assertEquals(new UiBounds(10, 5, 90, 70), snapshot.localContentBounds());
            assertEquals(10, snapshot.paddingLeft());
            assertEquals(5, snapshot.paddingTop());
            assertEquals(20, snapshot.paddingRight());
            assertEquals(15, snapshot.paddingBottom());
            assertEquals(90, snapshot.viewportWidth());
            assertEquals(70, snapshot.viewportHeight());
            assertFalse(snapshot.scrollableX());
            assertTrue(snapshot.scrollableY());

            var childReference = runtime.componentGeometry(child);
            var childSnapshot = childReference.snapshot();
            assertEquals(new UiBounds(30, 40, 50, 20), childSnapshot.documentBounds());
            assertEquals(new UiBounds(15, 15, 50, 20), childSnapshot.parentBounds());
            assertEquals(new UiBounds(32, 42, 46, 16), childSnapshot.contentBounds());
            assertEquals(new UiBounds(2, 2, 46, 16), childSnapshot.localContentBounds());

            long xRevision = x.revision(), contentRevision = contentWidth.revision();
            long scrollRevision = scrollY.revision();
            rootNode.state().setContentSize(400, 500);
            rootNode.state().setScroll(0, 70);
            rootNode.finishAssignment();
            assertEquals(70, scrollY.get());
            assertEquals(400, root.state(geometryState(GeometryMetric.SCROLL_CONTENT_WIDTH)).get());
            assertEquals(500, root.state(geometryState(GeometryMetric.SCROLL_CONTENT_HEIGHT)).get());
            assertEquals(430, root.state(geometryState(GeometryMetric.MAX_SCROLL_Y)).get());
            assertEquals(0, root.state(geometryState(GeometryMetric.MAX_SCROLL_X)).get());
            assertEquals(xRevision, x.revision());
            assertEquals(contentRevision, contentWidth.revision());
            assertTrue(scrollY.revision() > scrollRevision);

            long scrollRevisionAfterTick = scrollY.revision();
            assign(rootNode, new UiBounds(20, 25, 120, 90));
            assertEquals(20, x.get());
            assertTrue(x.revision() > xRevision);
            assertEquals(30, root.state(geometryState(GeometryMetric.CONTENT_X)).get());
            assertEquals(contentRevision, contentWidth.revision());
            assertEquals(scrollRevisionAfterTick, scrollY.revision());
            assertEquals(new UiBounds(20, 25, 120, 90), reference.parentBounds());
            assertEquals(new UiBounds(30, 30, 90, 70), reference.contentBounds());
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void scrollTypeClampsContentBoxAndNoOpAssignmentKeepsRevisions() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.node(ROOT, UiNodeType.SCROLL,
                    UiStyle.builder().padding(50).build()));
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var contentWidth = component.state(geometryState(GeometryMetric.CONTENT_WIDTH));
            var viewportHeight = component.state(geometryState(GeometryMetric.VIEWPORT_HEIGHT));
            assign(node, new UiBounds(4, 7, 20, 10));
            assertEquals(0, contentWidth.get());
            assertEquals(0, viewportHeight.get());
            var snapshot = runtime.componentGeometry(component).snapshot();
            assertTrue(snapshot.scrollableX());
            assertTrue(snapshot.scrollableY());
            long contentRevision = contentWidth.revision();
            node.state().setContentSize(100, 80);
            node.state().setScroll(12, 9);
            node.finishAssignment();
            assertEquals(100, component.state(geometryState(GeometryMetric.MAX_SCROLL_X)).get());
            assertEquals(80, component.state(geometryState(GeometryMetric.MAX_SCROLL_Y)).get());
            assertEquals(12, component.state(geometryState(GeometryMetric.SCROLL_X)).get());
            assertEquals(contentRevision, contentWidth.revision());
            node.finishAssignment();
            assertEquals(contentRevision, contentWidth.revision());
            assertEquals(12, runtime.componentGeometry(component).scrollX());
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void nativeLayoutScrollReassignsChildSnapshotWithoutManualCommit() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.node(ROOT, UiNodeType.SCROLL,
                    UiStyle.builder().padding(10f).overflow(UiOverflow.SCROLL_Y).build(),
                    UiNodeSpec.node(CHILD, UiNodeType.PANEL,
                            UiStyle.builder().width(80f).height(120f).build())));
            var rootNode = runtime.root();
            var childNode = rootNode.children().getFirst();
            var root = rootNode.componentIdentities().getFirst();
            var child = childNode.componentIdentities().getFirst();
            runtime.layout(null, 5f, 7f, 100f, 60f);
            var rootRef = runtime.componentGeometry(root);
            var childRef = runtime.componentGeometry(child);
            assertEquals(new UiBounds(5f, 7f, 100f, 60f), rootRef.documentBounds());
            assertEquals(new UiBounds(15f, 17f, 80f, 120f), childRef.documentBounds());
            assertEquals(new UiBounds(10f, 10f, 80f, 120f), childRef.parentBounds());
            assertEquals(80, rootRef.maxScrollY());
            assertEquals(0, rootRef.maxScrollX());
            long childYRevision = child.state(layoutYState()).revision();
            rootNode.state().setScroll(0f, 25f);
            runtime.layout(null, 5f, 7f, 100f, 60f);
            assertEquals(new UiBounds(15f, -8f, 80f, 120f), childRef.documentBounds());
            assertEquals(new UiBounds(10f, -15f, 80f, 120f), childRef.parentBounds());
            assertEquals(25, rootRef.scrollY());
            assertTrue(child.state(layoutYState()).revision() > childYRevision);
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void viewportMetricPublishesPaintOnlyAtFinalLayoutWithoutLayoutFeedback() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.fromDetachedSnapshot(ROOT, UiNodeType.SHAPE,
                    UiProps.fromDetachedSnapshot(java.util.Map.of("runtimeOpacity", 1f,
                            "intrinsicWidth", 1f, "intrinsicHeight", 1f)),
                    UiStyle.builder().padding(10f).build(),
                    "", null, java.util.Map.of(), java.util.Map.of(), java.util.List.of()));
            var node = runtime.root();
            var component = node.componentIdentities().getFirst();
            var viewport = component.state(geometryState(GeometryMetric.CONTENT_WIDTH));
            var program = scalarExpressionState(UiScalarExpression.compile(
                    new UiScalarExpression.Unit[]{UiScalarExpression.Unit.LOGICAL_PX},
                    UiScalarExpression.Instruction.input(0),
                    UiScalarExpression.Instruction.constant(100, UiScalarExpression.Unit.LOGICAL_PX),
                    UiScalarExpression.Instruction.binary(UiScalarExpression.DIVIDE, 0, 1)),
                    java.util.List.of(geometryState(GeometryMetric.CONTENT_WIDTH)));
            var binding = runtime.bindComponentScalar(component, program, UiScalarProperty.RUNTIME_OPACITY);
            assertTrue(binding.lateGeometryPaint());
            assertFalse(viewport.isAvailable());
            runtime.layout(null, 0, 0, 80, 30);
            assertTrue(viewport.isAvailable());
            assertEquals(60, viewport.get());
            assertEquals(.6f, node.props().number("runtimeOpacity", -1));
            assertFalse(node.assignmentDirty());
            assertEquals(0, runtime.flushGeometryPaintBindings());
            runtime.layout(null, 0, 0, 100, 30);
            assertEquals(80, viewport.get());
            assertEquals(.8f, node.props().number("runtimeOpacity", -1));
            assertFalse(node.assignmentDirty());
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test void referencedMetricStaysDocumentScopedAndCannotFeedLayout() {
        var runtime = new UiRuntime();
        var other = new UiRuntime();
        try {
            runtime.setTree(UiNodeSpec.root(
                    UiNodeSpec.node(ROOT, UiNodeType.PANEL, UiStyle.builder().padding(10).build()),
                    UiNodeSpec.node(CHILD, UiNodeType.PANEL, UiStyle.DEFAULT)));
            other.setTree(UiNodeSpec.node(ROOT, UiNodeType.PANEL, UiStyle.DEFAULT));
            var sourceNode = runtime.root().children().getFirst();
            var consumerNode = runtime.root().children().getLast();
            var source = sourceNode.componentIdentities().getFirst();
            var consumer = consumerNode.componentIdentities().getFirst();
            assign(sourceNode, new UiBounds(10, 20, 100, 100));
            assign(consumerNode, new UiBounds(25, 35, 40, 30));
            var reference = runtime.componentGeometry(source);
            var key = runtime.componentGeometryInput(consumer, reference, GeometryMetric.CONTENT_WIDTH);
            var cell = consumer.state(key);
            assertEquals(80, cell.get());
            assertTrue(cell.unit() == UiScalarExpression.Unit.LOGICAL_PX);
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.bindComponentScalar(consumer, key, UiScalarProperty.INTRINSIC_WIDTH));
            var program = scalarExpressionState(UiScalarExpression.compile(
                    new UiScalarExpression.Unit[]{UiScalarExpression.Unit.LOGICAL_PX},
                    UiScalarExpression.Instruction.input(0),
                    UiScalarExpression.Instruction.constant(100, UiScalarExpression.Unit.LOGICAL_PX),
                    UiScalarExpression.Instruction.binary(UiScalarExpression.DIVIDE, 0, 1)), java.util.List.of(key));
            assertThrows(IllegalArgumentException.class,
                    () -> runtime.bindComponentScalar(consumer, program, UiScalarProperty.INTRINSIC_WIDTH));

            var foreign = other.root().componentIdentities().getFirst();
            assertThrows(IllegalArgumentException.class,
                    () -> other.componentGeometryInput(foreign, reference, GeometryMetric.CONTENT_WIDTH));

            long revision = cell.revision();
            assign(sourceNode, new UiBounds(10, 20, 120, 100));
            assertEquals(100, cell.get());
            assertTrue(cell.revision() > revision);
            assertThrows(IllegalArgumentException.class, () -> source.state(key));
            runtime.setTree(UiNodeSpec.root(UiNodeSpec.node(CHILD, UiNodeType.PANEL, UiStyle.DEFAULT)));
            assertFalse(reference.isAvailable());
            assertFalse(cell.isAvailable());
            assertThrows(IllegalStateException.class, cell::get);
        } finally {
            other.releaseDocument();
            runtime.releaseDocument();
        }
    }
}
