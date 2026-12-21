/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.svg;

import combatant.client.render.engine.RenderState;
import combatant.client.render.engine.renderer.ui.UiCompositeGroup;
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendMode;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.ui.effect.UiBloom;
import combatant.client.render.engine.ui.effect.UiCompositeSpec;
import combatant.client.render.engine.ui.effect.UiContentBlur;
import combatant.client.render.engine.ui.effect.UiSpatialEffect;
import combatant.client.render.helpers.ClipFunction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Detached native lowering plan for one SVG document at a fixed logical size. Leaf vector
 * plans keep fill/stroke/stop opacity; group opacity boundaries become isolated compositor
 * groups so document and group opacity is applied once to the finished content.
 */
final class SvgDocumentPlan {
    sealed interface Node permits Leaf, Group {}
    record Leaf(SvgVectorPlan plan) implements Node {
        Leaf { Objects.requireNonNull(plan, "plan"); }
    }
    record Group(float opacity, List<Node> children) implements Node {
        Group {
            opacity = Float.isFinite(opacity) ? Math.clamp(opacity, 0f, 1f) : 0f;
            children = List.copyOf(children);
        }
        boolean isolated() { return opacity > 0f && opacity < 1f; }
    }

    private final Group root;

    SvgDocumentPlan(Group root) { this.root = Objects.requireNonNull(root, "root"); }

    Group root() { return root; }
    float rootOpacity() { return root.opacity(); }

    boolean hasNestedOpacity() { return hasNestedOpacity(root); }

    private static boolean hasNestedOpacity(Group group) {
        for (Node child : group.children()) {
            if (child instanceof Group nested) {
                if (nested.isolated() || hasNestedOpacity(nested)) return true;
            }
        }
        return false;
    }

    int leafCount() {
        int count = 0;
        for (Node child : root.children()) count += leafCount(child);
        return count;
    }

    private static int leafCount(Node node) {
        if (node instanceof Leaf) return 1;
        int count = 0;
        for (Node child : ((Group) node).children()) count += leafCount(child);
        return count;
    }

    /** Draws a document without any isolated group opacity directly through the root batch. */
    boolean drawDirect(UiDrawContext context, double x, double y, double width, double height) {
        var leaves = new ArrayList<SvgVectorPlan>();
        collectLeaves(root, leaves);
        if (leaves.isEmpty()) return true;
        boolean clip = false;
        boolean table = false;
        for (SvgVectorPlan leaf : leaves) {
            clip |= leaf.needsClip();
            table |= leaf.tablePaint();
        }
        if (table && RenderState.rendering3D) return false;
        if (clip && !ClipFunction.pushRect(x, y, width, height)) return false;
        boolean auto = false;
        try {
            auto = context.beginAutoBatch();
            double opacity = context.effectiveOpacity();
            for (SvgVectorPlan leaf : leaves) {
                if (!leaf.appendLayers(context, opacity, x, y)) return false;
            }
            return true;
        } finally {
            try {
                context.endAutoBatch(auto);
            } finally {
                if (clip) ClipFunction.pop();
            }
        }
    }

    private static void collectLeaves(Node node, List<SvgVectorPlan> out) {
        if (node instanceof Leaf leaf) {
            if (leaf.plan().layerCount() > 0) out.add(leaf.plan());
            return;
        }
        for (Node child : ((Group) node).children()) collectLeaves(child, out);
    }

    /**
     * Creates the isolated compositor group for this document. The root opacity and the
     * caller's whole-document opacity (option alpha and recording opacity) are multiplied
     * once into the final composite; nested opacity groups stay nested children in painter
     * order. Returns null when nothing visible would be emitted.
     */
    @Nullable UiCompositeGroup group(float wholeOpacity, double x, double y, double width, double height,
                                     List<UiSpatialEffect> spatial, @Nullable UiBloom bloom,
                                     @Nullable UiContentBlur contentBlur) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !(width > 0.0) || !(height > 0.0)) return null;
        float opacity = clamp01(root.opacity() * clamp01(wholeOpacity));
        if (opacity <= 0f || root.children().isEmpty()) return null;
        var entries = entries(root.children(), x, y, width, height);
        if (entries.isEmpty()) return null;
        var spec = new UiCompositeSpec(new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), opacity);
        var group = new UiCompositeGroup(spec, entries, spatial == null ? List.of() : spatial, bloom, contentBlur);
        if (group.spec().identity()) return null;
        // A single nested isolated child already composites its own opacity onto the parent
        // backdrop; an extra unit root pass would not change normal source-over output.
        if (opacity >= 1f && group.spatial().isEmpty() && group.bloom() == null
                && group.contentBlur() == null && group.entries().size() == 1
                && group.entries().getFirst() instanceof UiCompositeGroup.Child child) {
            return child.group();
        }
        return group;
    }

    private static List<UiCompositeGroup.Entry> entries(List<Node> nodes, double x, double y,
                                                         double width, double height) {
        var entries = new ArrayList<UiCompositeGroup.Entry>();
        for (Node node : nodes) append(node, entries, x, y, width, height);
        return List.copyOf(entries);
    }

    private static void append(Node node, List<UiCompositeGroup.Entry> out, double x, double y,
                               double width, double height) {
        if (node instanceof Leaf leaf) {
            if (leaf.plan().layerCount() == 0) return;
            var plan = leaf.plan();
            out.add(new UiCompositeGroup.Direct(batcher -> {
                if (!plan.drawDetached(batcher, x, y, width, height)) {
                    throw new IllegalStateException("SVG detached layer recording was rejected");
                }
            }));
            return;
        }
        var group = (Group) node;
        if (group.opacity() <= 0f || group.children().isEmpty()) return;
        var childEntries = entries(group.children(), x, y, width, height);
        if (childEntries.isEmpty()) return;
        if (!group.isolated()) {
            out.addAll(childEntries);
            return;
        }
        var spec = new UiCompositeSpec(new UiCompositeSpec.Blend(UiBackdropBlendMode.NORMAL, 1f), group.opacity());
        var child = new UiCompositeGroup(spec, childEntries, List.of(), null, null);
        if (!child.spec().identity()) out.add(new UiCompositeGroup.Child(child));
    }

    private static float clamp01(float value) {
        if (!Float.isFinite(value) || value <= 0f) return 0f;
        return Math.min(value, 1f);
    }
}
