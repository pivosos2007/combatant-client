/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.svg;

import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.renderer.ui.DrawBatch;
import combatant.client.render.engine.renderer.ui.OrderedUiBatcher;
import combatant.client.render.engine.renderer.ui.UiCompositeGroup;
import combatant.client.render.engine.renderer.ui.UiRendererSubsystem;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiClipStack;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.engine.ui.effect.UiBloom;
import combatant.client.render.engine.ui.effect.UiCoverageFilter;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.engine.ui.material.UiPaint;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class SvgDocumentIsolationTest {
    private static SvgMeshBackend.SvgDoc parse(String svg) {
        var doc = SvgMeshBackend.parseSvg(new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)), "test-isolation");
        assertNotNull(doc, "SVG must parse");
        return doc;
    }

    private static BufferedImage raster(SvgMeshBackend.SvgDoc doc, int size) {
        return SvgMeshBackend.rasterizeImage(doc, size, size, SvgRenderOptions.DEFAULT);
    }

    private static int alpha(BufferedImage image, int x, int y) {
        return (image.getRGB(x, y) >>> 24) & 0xFF;
    }

    private static void assertCoverage(double expected, int alpha, String message) {
        assertEquals(expected * 255.0, alpha, 3.0, message);
    }

    private static SvgDocumentPlan plan(SvgMeshBackend.SvgDoc doc) {
        var plan = SvgMeshBackend.compileVector(doc, 20, 20, 0.1);
        assertNotNull(plan, "SVG must lower to the native vector plan");
        return plan;
    }

    private static List<UiCompositeGroup.Entry> entries(UiCompositeGroup group) {
        return group.entries();
    }

    @Test
    void overlappingOpaqueShapesUseGroupOpacityOnceOnTransparentTarget() {
        var doc = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <g opacity="0.5">
                    <rect x="0" y="0" width="12" height="12" fill="#ff0000"/>
                    <rect x="4" y="4" width="12" height="12" fill="#0000ff"/>
                  </g>
                </svg>
                """);
        var image = raster(doc, 20);
        assertCoverage(0.5, alpha(image, 2, 2), "single shape keeps group opacity");
        assertCoverage(0.5, alpha(image, 8, 8), "overlap must stay at group opacity, not 0.75");
        assertCoverage(0.5, alpha(image, 14, 14), "second shape keeps group opacity");
        assertEquals(0, alpha(image, 18, 18), "outside the group stays transparent");

        var plan = plan(doc);
        assertTrue(plan.hasNestedOpacity());
        var nested = (SvgDocumentPlan.Group) plan.root().children().getFirst();
        assertEquals(0.5f, nested.opacity(), 1e-6f);
        assertEquals(2, nested.children().size());
        for (var child : nested.children()) {
            var leaf = (SvgDocumentPlan.Leaf) child;
            for (int i = 0; i < leaf.plan().layerCount(); i++) {
                UiPaint paint = leaf.plan().layer(i).paint();
                assertTrue(paint.isSolid());
                assertEquals(0xFF, (paint.solidColor() >>> 24) & 0xFF,
                        "opacity must not be baked into individual opaque paths");
            }
        }

        var group = plan.group(1f, 0, 0, 20, 20, List.of(), null, null);
        assertNotNull(group);
        assertEquals(0.5f, group.spec().opacity(), 1e-6f);
        assertEquals(0, group.spec().operation().shaderId(), "existing normal composite variant is used");
        assertEquals(1f, group.spec().operation().strength(), 1e-6f);
        assertEquals(1, entries(group).size());
        assertInstanceOf(UiCompositeGroup.Direct.class, entries(group).getFirst());

        // CPU counterpart of ui_surface_composite.frag normal source-over onto a transparent target.
        double sourceCoverage = 1.0;
        double isolated = sourceCoverage * group.spec().opacity();
        double flattenedPerPath = 0.5 + 0.5 * (1.0 - 0.5);
        assertEquals(0.5, isolated, 1e-6);
        assertEquals(0.75, flattenedPerPath, 1e-6);
    }

    @Test
    void objectOpacityIsolatesFillAndStrokeWhilePaintOpacityStaysPerOperation() {
        var objectOpacity = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <rect x="0" y="0" width="20" height="20" fill="#ff0000" stroke="#0000ff"
                        stroke-width="10" opacity="0.5"/>
                </svg>
                """);
        var image = raster(objectOpacity, 20);
        assertCoverage(0.5, alpha(image, 2, 10), "fill and stroke are isolated once by object opacity");
        assertCoverage(0.5, alpha(image, 10, 10), "fill-only pixel uses object opacity once");

        // Native vector fill and stroke keep their own opacity payloads; closed stroked shapes
        // with multiple contours stay on the raster fallback, so exercise each native paint kind.
        var nativeFill = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <rect x="0" y="0" width="20" height="20" fill="#ff0000" fill-opacity="0.5"
                        opacity="0.5"/>
                </svg>
                """);
        var fillPlan = plan(nativeFill);
        var fillGroup = (SvgDocumentPlan.Group) fillPlan.root().children().getFirst();
        assertEquals(0.5f, fillGroup.opacity(), 1e-6f);
        var fillLeaf = (SvgDocumentPlan.Leaf) fillGroup.children().getFirst();
        assertEquals(0x80FF0000, fillLeaf.plan().layer(0).paint().solidColor(),
                "fill-opacity stays in the fill paint; object opacity stays on the group");

        var nativeStroke = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <line x1="2" y1="10" x2="18" y2="10" fill="none" stroke="#0000ff"
                        stroke-opacity="0.5" stroke-width="2" opacity="0.5"/>
                </svg>
                """);
        var strokePlan = plan(nativeStroke);
        var strokeGroup = (SvgDocumentPlan.Group) strokePlan.root().children().getFirst();
        assertEquals(0.5f, strokeGroup.opacity(), 1e-6f);
        var strokeLeaf = (SvgDocumentPlan.Leaf) strokeGroup.children().getFirst();
        assertEquals(1, strokeLeaf.plan().layerCount());
        assertEquals(0x800000FF, strokeLeaf.plan().layer(0).paint().solidColor(),
                "stroke-opacity stays in the stroke paint; object opacity stays on the group");

        var paintOpacity = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <rect x="0" y="0" width="20" height="20" fill="#ff0000" fill-opacity="0.5"
                        stroke="#0000ff" stroke-opacity="0.5" stroke-width="10"/>
                </svg>
                """);
        var paintImage = raster(paintOpacity, 20);
        assertCoverage(0.5, alpha(paintImage, 10, 10), "fill-opacity applies to the fill operation");
        assertCoverage(0.75, alpha(paintImage, 2, 10),
                "independent fill and stroke opacity accumulate normally where they overlap");
    }

    @Test
    void gradientStopOpacityStaysInStopsAndDocumentOpacityAppliesOnce() {
        var doc = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20" opacity="0.5">
                  <defs>
                    <linearGradient id="base" x1="0" y1="0" x2="1" y2="0">
                      <stop offset="0" stop-color="#ff0000" stop-opacity="0.5"/>
                      <stop offset="1" stop-color="#0000ff" stop-opacity="1"/>
                    </linearGradient>
                  </defs>
                  <rect x="0" y="0" width="20" height="20" fill="url(#base)"/>
                </svg>
                """);
        var image = raster(doc, 20);
        assertCoverage(0.25, alpha(image, 0, 10), "stop alpha 0.5 multiplied by document opacity 0.5");
        assertCoverage(0.5, alpha(image, 19, 10), "opaque stop multiplied by document opacity 0.5");

        var plan = plan(doc);
        assertEquals(0.5f, plan.rootOpacity(), 1e-6f);
        var leaf = (SvgDocumentPlan.Leaf) plan.root().children().getFirst();
        var stops = leaf.plan().layer(0).paint().gradient().stops();
        assertEquals(128, (stops.color(0) >>> 24) & 0xFF);
        assertEquals(255, (stops.color(stops.count() - 1) >>> 24) & 0xFF);
        var group = plan.group(1f, 0, 0, 20, 20, List.of(), null, null);
        assertNotNull(group);
        assertEquals(0.5f, group.spec().opacity(), 1e-6f);

        var overlapping = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20" opacity="0.5">
                  <defs>
                    <linearGradient id="opaque">
                      <stop offset="0" stop-color="#ff0000"/>
                      <stop offset="1" stop-color="#0000ff"/>
                    </linearGradient>
                  </defs>
                  <rect x="0" y="0" width="12" height="12" fill="url(#opaque)"/>
                  <rect x="4" y="4" width="12" height="12" fill="url(#opaque)"/>
                </svg>
                """);
        var overlapImage = raster(overlapping, 20);
        assertCoverage(0.5, alpha(overlapImage, 8, 8),
                "document opacity applies once to overlapping gradient shapes");
        var overlapPlan = plan(overlapping);
        assertEquals(2, overlapPlan.root().children().size(),
                "both gradient paths stay in document order");
        assertEquals(2, overlapPlan.leafCount());
        var overlapGroup = overlapPlan.group(1f, 0, 0, 20, 20, List.of(), null, null);
        assertNotNull(overlapGroup);
        assertEquals(0.5f, overlapGroup.spec().opacity(), 1e-6f);
        assertEquals(1, entries(overlapGroup).size(),
                "adjacent direct recorders coalesce without reordering");
        assertInstanceOf(UiCompositeGroup.Direct.class, entries(overlapGroup).getFirst());
    }

    @Test
    void nestedGroupsBecomeChildrenAndKeepPainterOrderAndClipBudget() {
        var doc = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <rect x="0" y="0" width="6" height="6" fill="#ff0000"/>
                  <g opacity="0.5">
                    <rect x="2" y="2" width="6" height="6" fill="#00ff00"/>
                    <rect x="4" y="4" width="6" height="6" fill="#0000ff"/>
                  </g>
                  <rect x="8" y="8" width="6" height="6" fill="#ffffff"/>
                </svg>
                """);
        var plan = plan(doc);
        var group = plan.group(1f, 3, 5, 20, 20, List.of(), null, null);
        assertNotNull(group);
        assertEquals(3, entries(group).size());
        assertInstanceOf(UiCompositeGroup.Direct.class, entries(group).get(0));
        var child = assertInstanceOf(UiCompositeGroup.Child.class, entries(group).get(1));
        assertEquals(0.5f, child.group().spec().opacity(), 1e-6f);
        assertInstanceOf(UiCompositeGroup.Direct.class, entries(group).get(2));

        var image = raster(doc, 20);
        assertCoverage(1.0, alpha(image, 1, 1), "first opaque path");
        assertCoverage(0.5, alpha(image, 7, 7), "nested group overlap stays at its own opacity");
        assertCoverage(1.0, alpha(image, 13, 13), "later opaque path stays in document order");

        var nestedTwice = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <g opacity="0.5"><g opacity="0.5">
                    <rect x="0" y="0" width="12" height="12" fill="#ff0000"/>
                    <rect x="4" y="4" width="12" height="12" fill="#0000ff"/>
                  </g></g>
                </svg>
                """);
        assertCoverage(0.25, alpha(raster(nestedTwice, 20), 8, 8), "nested group opacities multiply");
        var nestedPlan = plan(nestedTwice);
        var outer = (SvgDocumentPlan.Group) nestedPlan.root().children().getFirst();
        var inner = (SvgDocumentPlan.Group) outer.children().getFirst();
        assertEquals(0.5f, outer.opacity(), 1e-6f);
        assertEquals(0.5f, inner.opacity(), 1e-6f);
        assertEquals(2, inner.children().size());
    }

    @Test
    void groupOpacityIsNotInheritedOutsideItsGroupAndInlineStyleWins() {
        var doc = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <g opacity="0.25" style="opacity:0.5">
                    <rect x="0" y="0" width="10" height="10" fill="#ff0000"/>
                  </g>
                  <rect x="10" y="0" width="10" height="10" fill="#0000ff"/>
                </svg>
                """);
        var image = raster(doc, 20);
        assertCoverage(0.5, alpha(image, 2, 2), "inline opacity overrides the presentation attribute");
        assertCoverage(1.0, alpha(image, 12, 2), "group opacity does not leak to a following sibling");
        assertEquals(2, doc.root().children().size());
        var group = assertInstanceOf(SvgNode.Group.class, doc.root().children().get(0));
        assertEquals(0.5f, group.opacity(), 1e-6f);
        assertInstanceOf(SvgNode.Shape.class, doc.root().children().get(1));
    }

    @Test
    void wholeCallerOpacityMultipliesRootOnlyAndShadowStaysAtGroupBoundary() {
        var doc = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <rect x="0" y="0" width="12" height="12" fill="#ff0000"/>
                  <g opacity="0.5">
                    <rect x="4" y="4" width="12" height="12" fill="#0000ff"/>
                  </g>
                </svg>
                """);
        var plan = plan(doc);
        var shadow = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(2f, 0f), 0f, 0f, 0xFF000000, 1f);
        var group = plan.group(0.5f, 0, 0, 20, 20, List.of(shadow), null, null);
        assertNotNull(group);
        assertEquals(0.5f, group.spec().opacity(), 1e-6f, "caller opacity applies once to the whole document");
        assertEquals(List.of(shadow), group.spatial(), "shadow is attached once to the group");
        assertFalse(group.emits(), "shadow does not allocate an emission plane");
        assertFalse(group.transportSource());
        var child = assertInstanceOf(UiCompositeGroup.Child.class, entries(group).get(1));
        assertEquals(0.5f, child.group().spec().opacity(), 1e-6f, "nested opacity remains nested");

        var glow = new UiSpatialEffect(UiSpatialEffect.Kind.GLOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(2f, 0f), 0f, 0f, 0xFF00FF00, 1f);
        var emitting = plan.group(1f, 0, 0, 20, 20, List.of(glow),
                new UiBloom(0.5f, 0.1f, 4f, 1f), null);
        assertNotNull(emitting);
        assertTrue(emitting.emits(), "glow/bloom ownership is exposed to the compositor");
        assertFalse(emitting.transportSource());
        var submission = UiCompositeSubmissionAccess.groupSubmission(emitting);
        assertTrue(submission.bloom() != null);
        assertEquals(1, submission.spatial().size());
        var groupWithoutEffects = plan.group(1f, 0, 0, 20, 20, List.of(), null, null);
        assertNotNull(groupWithoutEffects);
        assertFalse(groupWithoutEffects.emits());
        assertTrue(groupWithoutEffects.spatial().isEmpty());
        assertNull(groupWithoutEffects.bloom());
    }

    private static final class UiCompositeSubmissionAccess {
        static combatant.client.render.engine.renderer.ui.UiCompositeSubmission groupSubmission(UiCompositeGroup group) {
            return combatant.client.render.engine.renderer.ui.UiCompositeSubmission.group(
                    (frame, rhi) -> { throw new AssertionError("destinations resolve only at execution"); }, group);
        }
    }

    @Test
    void detachedRecorderAppliesLocalClipRestoresParentAndRepeatsWithoutAccumulation() throws Exception {
        var doc = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <g opacity="0.5">
                    <rect x="0" y="0" width="20" height="20" fill="#ff0000"/>
                    <rect x="4" y="4" width="16" height="16" fill="#0000ff"/>
                  </g>
                </svg>
                """);
        var plan = plan(doc);
        var group = plan.group(1f, 10, 6, 20, 20, List.of(), null, null);
        assertNotNull(group);
        assertEquals(0.5f, group.spec().opacity(), 1e-6f);
        var direct = assertInstanceOf(UiCompositeGroup.Direct.class, entries(group).getFirst());

        var owner = new UiRendererSubsystem();
        var batcher = new OrderedUiBatcher(owner);
        var parent = new UiClipStack().push(UiShape.rect(0, 0, 100, 100));
        assertTrue(ClipFunction.pushDetachedRect(1, 2, 3, 4));
        assertEquals(1, ClipFunction.depth());
        ClipFunction.popDetached();
        assertEquals(0, ClipFunction.depth());

        var recorded = new java.util.ArrayList<String>();
        for (int pass = 0; pass < 2; pass++) {
            batcher.begin();
            ClipFunction.withCapturedSnapshot(parent, () -> {
                assertSame(parent, ClipFunction.currentSnapshot());
                ClipFunction.withCapturedSnapshot(UiClipSnapshot.NONE, () ->
                        direct.recorder().accept(batcher));
                assertSame(parent, ClipFunction.currentSnapshot());
            });
            assertEquals(0, ClipFunction.depth());
            var order = recordedOrder(batcher);
            var batches = order.stream().filter(DrawBatch.class::isInstance).map(DrawBatch.class::cast).toList();
            assertFalse(batches.isEmpty(), "recorder must emit native vector batches");
            int vertices = 0;
            int indices = 0;
            for (var batch : batches) {
                assertEquals(1.0, batch.mesh.alpha, 1e-9,
                        "detached layer keeps unit vertex opacity; group opacity is composited once");
                assertTrue(batch.clipSnapshot.active(),
                        () -> "viewport local clip is captured per batch: " + batch.clipSnapshot);
                assertEquals(UiRect.of(10f, 6f, 20f, 20f), batch.clipSnapshot.logicalBounds(),
                        "parent clip is detached; only the local SVG viewport clip is recorded");
                assertFalse(batch.clipSnapshot.logicalBounds().equals(parent.logicalBounds()));
                vertices += batch.mesh.getVertexCount();
                indices += batch.mesh.getIndicesCount();
            }
            recorded.add(batches.size() + ":" + vertices + ":" + indices);
        }
        assertEquals(recorded.get(0), recorded.get(1), "repeated recording is deterministic");
    }

    @Test
    void recorderFailureRestoresLocalClipAndNextDrawStillWorks() throws Exception {
        var doc = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <defs>
                    <linearGradient id="g">
                      <stop offset="0" stop-color="#ff0000"/>
                      <stop offset="1" stop-color="#0000ff"/>
                    </linearGradient>
                  </defs>
                  <g opacity="0.5">
                    <rect x="0" y="0" width="20" height="20" fill="url(#g)"/>
                  </g>
                </svg>
                """);
        var plan = plan(doc);
        var group = plan.group(1f, 0, 0, 20, 20, List.of(), null, null);
        assertNotNull(group);
        assertEquals(0.5f, group.spec().opacity(), 1e-6f);
        var direct = assertInstanceOf(UiCompositeGroup.Direct.class, entries(group).getFirst());
        var owner = new UiRendererSubsystem();
        var batcher = new OrderedUiBatcher(owner);
        var parent = new UiClipStack().push(UiShape.rect(0, 0, 100, 100));

        boolean previous3d = RenderState.rendering3D;
        RenderState.rendering3D = true;
        try {
            ClipFunction.withCapturedSnapshot(UiClipSnapshot.NONE, () ->
                    assertThrows(IllegalStateException.class, () -> direct.recorder().accept(batcher)));
            assertSame(UiClipSnapshot.NONE, ClipFunction.currentSnapshot());
            assertEquals(0, ClipFunction.depth());
            ClipFunction.withCapturedSnapshot(parent, () -> assertSame(parent, ClipFunction.currentSnapshot()));
        } finally {
            RenderState.rendering3D = previous3d;
        }

        batcher.begin();
        ClipFunction.withCapturedSnapshot(UiClipSnapshot.NONE, () -> direct.recorder().accept(batcher));
        assertFalse(recordedOrder(batcher).isEmpty(), "next draw after failure records normally");
        assertSame(UiClipSnapshot.NONE, ClipFunction.currentSnapshot());
        assertEquals(0, ClipFunction.depth());
    }

    @Test
    void assembledSvgRetainedGroupKeepsNestedRoundedClipShadowAndEmptyParentBoundary() {
        var doc = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20">
                  <defs>
                    <linearGradient id="g" x1="0" y1="0" x2="1" y2="0">
                      <stop offset="0" stop-color="#ff0000"/>
                      <stop offset="1" stop-color="#0000ff"/>
                    </linearGradient>
                  </defs>
                  <g opacity="0.5">
                    <rect x="0" y="0" width="12" height="12" fill="url(#g)"/>
                    <rect x="4" y="4" width="12" height="12" fill="#00ff00"/>
                  </g>
                </svg>
                """);
        assertCoverage(0.5, alpha(raster(doc, 20), 8, 8),
                "overlapping SVG shapes keep group opacity 0.5 through the assembled group");

        var plan = plan(doc);
        var shadow = new UiSpatialEffect(UiSpatialEffect.Kind.SHADOW, UiSpatialEffect.Placement.OUTER,
                new UiCoverageFilter(2f, 0f), 0f, 0f, 0xFF000000, 1f);
        var root = plan.group(1f, 0, 0, 20, 20, List.of(shadow), null, null);
        assertNotNull(root);
        assertEquals(List.of(shadow), root.spatial());
        assertFalse(root.emits());
        var opacityChild = assertInstanceOf(UiCompositeGroup.Child.class, entries(root).getFirst());
        assertEquals(0.5f, opacityChild.group().spec().opacity(), 1e-6f);
        assertInstanceOf(UiCompositeGroup.Direct.class, entries(opacityChild.group()).getFirst(),
                "adjacent SVG leaves coalesce inside their isolated painter group");

        // Nested rounded clips and a local framebuffer scissor belong to the retained child boundary.
        var retainedClipStack = new UiClipStack();
        var outerRounded = retainedClipStack.push(UiShape.roundedRect(0, 0, 100, 100, 12));
        var nestedRounded = retainedClipStack.push(UiShape.roundedRect(3, 3, 94, 94, 8));
        assertNotNull(outerRounded);
        assertNotNull(nestedRounded);
        assertEquals(2, nestedRounded.primitives().size());
        var localScissor = new GlobalScissorState.Snapshot(4, 5, 90, 88);
        var retainedChild = new UiCompositeGroup.Child(root, nestedRounded, localScissor);
        var retained = new UiCompositeGroup(
                new combatant.client.render.engine.ui.effect.UiCompositeSpec(
                        new combatant.client.render.engine.ui.effect.UiCompositeSpec.Blend(
                                combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode.NORMAL, 1f), 1f),
                List.of(retainedChild), List.of(), null, null);
        assertEquals(1, entries(retained).size());
        var child = assertInstanceOf(UiCompositeGroup.Child.class, entries(retained).getFirst());
        assertEquals(nestedRounded, child.clip());
        assertEquals(localScissor, child.scissor());
        assertEquals(List.of(shadow), child.group().spatial(),
                "shadow remains on the isolated group and is clipped only at the final child stage");
        assertTrue(child.clip().primitives().size() >= 2);

        // An empty retained parent rectangle is rejected before any detached layer or compositor resource.
        assertNull(plan.group(1f, 0, 0, 0, 20, List.of(), null, null));
        assertNull(plan.group(1f, 0, 0, 20, 0, List.of(), null, null));
        assertNull(plan.group(1f, Float.NaN, 0, 20, 20, List.of(), null, null));

        var emptyClipStack = new UiClipStack();
        var clippedA = emptyClipStack.push(UiShape.roundedRect(0, 0, 10, 10, 2));
        var clippedB = emptyClipStack.push(UiShape.roundedRect(20, 20, 10, 10, 2));
        assertNotNull(clippedA);
        assertNotNull(clippedB);
        assertEquals(0f, clippedB.logicalBounds().width());
        var culled = new UiCompositeGroup.Child(root, clippedB, null);
        var emptyParent = new UiCompositeGroup(retained.spec(), List.of(culled), List.of(), null, null);
        assertTrue(emptyParent.spec().identity());
        assertTrue(emptyParent.entries().isEmpty());
    }

    @Test
    void unavailableScreenDestinationFailsClosedBeforeAnyPass() {
        var owner = new UiRendererSubsystem();
        var doc = parse("""
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" width="20" height="20" opacity="0.5">
                  <rect x="0" y="0" width="20" height="20" fill="#ff0000"/>
                </svg>
                """);
        var group = plan(doc).group(1f, 0, 0, 20, 20, List.of(), null, null);
        assertNotNull(group);
        if (!owner.canSubmitScreenComposite()) {
            assertFalse(owner.submitScreenComposite(group));
            assertFalse(owner.hasPendingCommands());
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Object> recordedOrder(OrderedUiBatcher batcher) throws Exception {
        Field field = OrderedUiBatcher.class.getDeclaredField("order");
        field.setAccessible(true);
        return (List<Object>) field.get(batcher);
    }
}
