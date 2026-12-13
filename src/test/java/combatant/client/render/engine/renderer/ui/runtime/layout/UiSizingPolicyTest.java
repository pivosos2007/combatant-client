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
import combatant.client.render.engine.renderer.ui.runtime.style.UiRelativeSizing;
import combatant.client.render.engine.renderer.ui.runtime.style.UiSizingPolicy;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class UiSizingPolicyTest {
    private static UiNodeSpec node(String key, UiNodeType type, UiStyle style,
                                   Map<String, Object> props, UiNodeSpec... children) {
        return UiNodeSpec.fromDetachedSnapshot(key, type, UiProps.fromDetachedSnapshot(Map.copyOf(props)),
                style, "", null, Map.of(), Map.of(), List.of(children));
    }

    private static UiNodeSpec leaf(String key, float w, float h, UiStyle style) {
        return node(key, UiNodeType.SHAPE, style, Map.of("intrinsicWidth", w, "intrinsicHeight", h));
    }

    private static UiNodeSpec box(String key, UiNodeType type, UiStyle style, UiNodeSpec... children) {
        return node(key, type, style, Map.of(), children);
    }

    private static UiNode mount(UiNodeSpec spec) { return new UiReconciler().reconcile(null, spec); }
    private static UiLayoutEngine engine() { return new UiLayoutEngine(new UiTextRenderer()); }
    private static UiNode child(UiNode node, int i) { return node.children().get(i); }
    private static UiStyle.Builder fit() { return UiStyle.builder().widthPolicy(UiSizingPolicy.FIT).heightPolicy(UiSizingPolicy.FIT); }
    private static UiStyle.Builder fill() { return UiStyle.builder().widthPolicy(UiSizingPolicy.FILL).heightPolicy(UiSizingPolicy.FILL); }

    private static void dimensions(UiNode node, float w, float h) {
        assertEquals(w, node.bounds().width(), 0.0001f);
        assertEquals(h, node.bounds().height(), 0.0001f);
    }

    @Test void policyReplacementAndStyleCopyPreserveIndependentBounds() {
        var base = UiStyle.builder().relativeSizing(new UiRelativeSizing(.5f, .4f, .1f,
                UiRelativeSizing.UNSET, .7f, UiRelativeSizing.UNSET)).widthPolicy(UiSizingPolicy.FILL).build();
        assertEquals(UiSizingPolicy.FILL, base.widthPolicy());
        assertEquals(UiSizingPolicy.AUTO, base.heightPolicy());
        assertTrue(Float.isNaN(base.relativeSizing().width()));
        assertEquals(.4f, base.relativeSizing().height());
        assertEquals(.1f, base.relativeSizing().minWidth());
        assertEquals(.7f, base.relativeSizing().maxWidth());
        var copy = UiStyle.builder(base).opacity(.5f).build();
        assertEquals(UiSizingPolicy.FILL, copy.widthPolicy());
        assertEquals(70f, copy.resolveWidth(10, 100, true));
        assertEquals(10f, copy.resolveWidth(10, 100, false));
        var fixed = UiStyle.builder(copy).width(20).build();
        assertEquals(UiSizingPolicy.AUTO, fixed.widthPolicy());
        assertEquals(20f, fixed.resolveWidth(10, 100, true));
        var relative = UiStyle.builder(copy).relativeSizing(UiRelativeSizing.size(.3f, .6f)).build();
        assertEquals(UiSizingPolicy.AUTO, relative.widthPolicy());
        assertEquals(30f, relative.resolveWidth(10, 100, true), .0001f);
        var reset = UiStyle.builder(fixed).widthPolicy(UiSizingPolicy.AUTO).build();
        assertNull(reset.width());
        assertFalse(reset.hasDefiniteWidth(true));
        assertThrows(NullPointerException.class, () -> UiStyle.builder().widthPolicy(null));
    }

    @Test void fitRootOptsOutOfExternalFillOnEachAxis() {
        var root = mount(leaf("root", 30, 20, fit().padding(5).build()));
        var layout = engine();
        layout.layout(root, null, 3, 5, 120, 100);
        assertEquals(new UiBounds(3, 5, 40, 30), root.bounds());
        layout.layout(root, null, 3, 5, 20, 100);
        dimensions(root, 20, 30);
        layout.layout(root, null, 3, 5, UiLayoutProposal.INTRINSIC);
        dimensions(root, 40, 30);
        var mixed = mount(leaf("mixed", 30, 20, UiStyle.builder().widthPolicy(UiSizingPolicy.FIT).build()));
        layout.layout(mixed, null, 0, 0, 120, 100);
        dimensions(mixed, 30, 100);
    }

    @Test void fillUsesInnerViewportLessMarginsAndKeepsExplicitLimits() {
        var root = mount(box("root", UiNodeType.STACK, UiStyle.builder().padding(10).build(),
                leaf("fill", 5, 7, fill().margin(4).maxWidth(70).minHeight(50).build())));
        var layout = engine();
        layout.layout(root, null, 0, 0, 120, 100);
        assertEquals(new UiBounds(14, 14, 70, 72), child(root, 0).bounds());
        layout.layout(root, null, 0, 0, 20, 20);
        dimensions(child(root, 0), 0, 50);
    }

    @Test void fillMainIsFixedAndExplicitGrowStillDistributesRemainder() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.DEFAULT,
                leaf("fill", 5, 8, UiStyle.builder().widthPolicy(UiSizingPolicy.FILL).margin(5).maxWidth(45).grow(1).shrink(1).build()),
                leaf("grow", 5, 8, UiStyle.builder().grow(1).build())));
        engine().layout(root, null, 0, 0, 100, 50);
        assertEquals(new UiBounds(5, 5, 45, 8), child(root, 0).bounds());
        assertEquals(new UiBounds(55, 0, 45, 8), child(root, 1).bounds());
    }

    @Test void fitCrossOverridesStretchInRowColumnAndStack() {
        var style = UiStyle.builder().align(UiAlign.STRETCH).build();
        for (var type : new UiNodeType[]{UiNodeType.ROW, UiNodeType.COLUMN, UiNodeType.STACK}) {
            var root = mount(box("root", type, style, leaf("fit", 17, 23, fit().build())));
            engine().layout(root, null, 0, 0, 100, 80);
            dimensions(child(root, 0), 17, 23);
        }
        var root = mount(box("root", UiNodeType.ROW, style,
                leaf("fit", 17, 23, fit().grow(1).build())));
        engine().layout(root, null, 0, 0, 100, 80);
        dimensions(child(root, 0), 100, 23);
    }

    @Test void vectorFitDoesNotReplaceUnauthoredFullViewportAxis() {
        var root = mount(box("root", UiNodeType.VECTOR, UiStyle.DEFAULT,
                leaf("fit", 18, 19, UiStyle.builder().heightPolicy(UiSizingPolicy.FIT).build()),
                leaf("normal", 5, 5, UiStyle.DEFAULT)));
        engine().layout(root, null, 0, 0, 120, 90);
        dimensions(child(root, 0), 120, 19);
        dimensions(child(root, 1), 120, 90);
    }

    @Test void fillAbsoluteHonorsInsetsAndFitAllowsExplicitPairedAnchors() {
        var root = mount(box("root", UiNodeType.STACK, UiStyle.DEFAULT,
                leaf("fill", 5, 7, fill().absolute(true).offsetX(10).offsetBottom(20).margin(5).build()),
                leaf("fit", 5, 7, fit().absolute(true).offsetX(10).offsetRight(20).offsetBottom(4).build())));
        engine().layout(root, null, 0, 0, 100, 80);
        assertEquals(new UiBounds(15, 5, 80, 50), child(root, 0).bounds());
        assertEquals(new UiBounds(10, 69, 70, 7), child(root, 1).bounds());
    }

    @Test void fillResolvesAgainstScrollViewportNotContentExtent() {
        var root = mount(box("root", UiNodeType.ROW, UiStyle.builder().overflow(UiOverflow.SCROLL_X).build(),
                leaf("wide", 200, 15, UiStyle.builder().width(200).build()),
                leaf("fill", 10, 15, UiStyle.builder().widthPolicy(UiSizingPolicy.FILL).build())));
        var layout = engine();
        layout.layout(root, null, 0, 0, 100, 50);
        dimensions(child(root, 1), 100, 15);
        assertEquals(300f, root.state().contentWidth());
        layout.layout(root, null, 0, 0, 60, 50);
        dimensions(child(root, 1), 60, 15);
        assertEquals(260f, root.state().contentWidth());
    }

    @Test void fillUnderIntrinsicParentFallsBackWithoutInventingDefiniteness() {
        var root = mount(box("root", UiNodeType.STACK, fit().build(),
                leaf("fill", 12, 14, fill().build()), leaf("wide", 50, 60, UiStyle.DEFAULT)));
        engine().layout(root, null, 0, 0, 100, 100);
        dimensions(root, 50, 60);
        dimensions(child(root, 0), 12, 14);
    }

    @Test void fillDrivesPreferredRatioAndFitRootCanUseIntrinsicRatio() {
        var root = mount(box("root", UiNodeType.STACK, UiStyle.DEFAULT,
                leaf("fill", 10, 20, UiStyle.builder().widthPolicy(UiSizingPolicy.FILL)
                        .heightPolicy(UiSizingPolicy.FIT).aspectRatio(2).build())));
        var layout = engine();
        layout.layout(root, null, 0, 0, 80, 100);
        dimensions(child(root, 0), 80, 40);
        var intrinsic = mount(leaf("root", 10, 20, fit().aspectRatio(2).build()));
        layout.layout(intrinsic, null, 0, 0, 100, 100);
        dimensions(intrinsic, 40, 20);
    }

    @Test void styleChangeAtIdenticalBoundsReevaluatesRelativeDescendants() {
        var percent = leaf("percent", 10, 10, UiStyle.builder().relativeSizing(UiRelativeSizing.size(.5f, .5f)).build());
        var wide = leaf("wide", 100, 80, UiStyle.DEFAULT);
        var fitSpec = box("root", UiNodeType.STACK, fit().build(), percent, wide);
        var fillSpec = box("root", UiNodeType.STACK, fill().build(), percent, wide);
        var reconciler = new UiReconciler();
        var root = reconciler.reconcile(null, fitSpec);
        var layout = engine();
        layout.layout(root, null, 0, 0, 100, 80);
        dimensions(root, 100, 80);
        dimensions(child(root, 0), 10, 10);
        root = reconciler.reconcile(root, fillSpec);
        layout.layout(root, null, 0, 0, 100, 80);
        dimensions(root, 100, 80);
        dimensions(child(root, 0), 50, 40);
        root = reconciler.reconcile(root, fitSpec);
        layout.layout(root, null, 0, 0, 100, 80);
        dimensions(child(root, 0), 10, 10);
        layout.layout(root, null, 0, 0, 100, 80);
        assertEquals(0, layout.measuredNodes());
        assertEquals(0, layout.assignedNodes());
    }

    private static UiStyle randomStyle(Random random) {
        var policies = UiSizingPolicy.values();
        return UiStyle.builder().widthPolicy(policies[random.nextInt(3)]).heightPolicy(policies[random.nextInt(3)])
                .margin(random.nextInt(3)).padding(random.nextInt(3)).grow(random.nextInt(2)).shrink(random.nextInt(2))
                .align(UiAlign.values()[random.nextInt(UiAlign.values().length)])
                .aspectRatio(random.nextBoolean() ? 0 : 2).build();
    }

    private static UiNodeSpec randomTree(Random random, String key, int depth) {
        var style = randomStyle(random);
        if (depth == 0) return leaf(key, random.nextInt(30), random.nextInt(30), style);
        var types = new UiNodeType[]{UiNodeType.ROW, UiNodeType.COLUMN, UiNodeType.STACK, UiNodeType.VECTOR};
        return box(key, types[random.nextInt(types.length)], style,
                randomTree(random, key + "a", depth - 1), randomTree(random, key + "b", depth - 1));
    }

    private static void equalTree(UiNode a, UiNode b) {
        assertEquals(b.bounds(), a.bounds());
        assertEquals(b.state().contentWidth(), a.state().contentWidth(), .0001f);
        assertEquals(b.state().contentHeight(), a.state().contentHeight(), .0001f);
        for (int i = 0; i < a.children().size(); i++) equalTree(child(a, i), child(b, i));
    }

    @Test void randomizedWarmAndColdLayoutsAgreeAcrossPoliciesAndResize() {
        var random = new Random(0x4014);
        for (int i = 0; i < 80; i++) {
            var spec = randomTree(random, "root", 2);
            var warm = mount(spec);
            var engine = engine();
            for (int j = 0; j < 5; j++) {
                float w = random.nextBoolean() ? random.nextInt(150) : UiLayoutProposal.UNBOUNDED;
                float h = random.nextBoolean() ? random.nextInt(150) : UiLayoutProposal.UNBOUNDED;
                engine.layout(warm, null, 1, 2, w, h);
                var cold = mount(spec);
                engine().layout(cold, null, 1, 2, w, h);
                equalTree(warm, cold);
                engine.layout(warm, null, 1, 2, w, h);
                assertEquals(0, engine.measuredNodes());
                assertEquals(0, engine.assignedNodes());
            }
        }
    }
}
