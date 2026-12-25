/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.layout;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiVirtualViewport;
import combatant.client.render.engine.renderer.ui.runtime.core.UiPropLayoutDependency;
import combatant.client.render.engine.renderer.ui.runtime.animation.UiEasing;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.render.engine.renderer.ui.runtime.render.UiReactiveVisual;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlign;
import combatant.client.render.engine.renderer.ui.runtime.style.UiAlignContent;
import combatant.client.render.engine.renderer.ui.runtime.style.UiDisplay;
import combatant.client.render.engine.renderer.ui.runtime.style.UiFlexDirection;
import combatant.client.render.engine.renderer.ui.runtime.style.UiFlexWrap;
import combatant.client.render.engine.renderer.ui.runtime.style.UiJustify;
import combatant.client.render.engine.renderer.ui.runtime.style.UiGridTemplate;
import combatant.client.render.engine.renderer.ui.runtime.style.UiGridTrack;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiSizingPolicy;
import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.text.TextRenderer;

import java.util.ArrayList;

import static combatant.client.render.engine.renderer.ui.runtime.layout.UiScrollRuntime.scrollsX;
import static combatant.client.render.engine.renderer.ui.runtime.layout.UiScrollRuntime.scrollsY;

/**
 * Measures and positions retained UI nodes in logical coordinates using their resolved styles.
 */
// TODO: Extend the existing engine with intrinsic component measurement, constrained sizing, reusable layout strategies and custom containers. Support grid, lazy collections and component-defined layouts without introducing a second layout engine.
public final class UiLayoutEngine {
    private final UiTextRenderer textRenderer;
    private final UiFlexAllocation flex = new UiFlexAllocation();
    private final UiWrapLines wrapLines = new UiWrapLines();
    private final UiGridAllocation grid = new UiGridAllocation();
    private final UiGridPlacementArena gridPlacement = new UiGridPlacementArena();
    // Reused during the pre-assignment measurement batch. No recursion into assignment
    // occurs while these arrays are in use, including for nested virtual viewports.
    private int[] virtualMeasurementItems;
    private float[] virtualMeasurementExtents;
    private long previousRootId, previousFontGeneration = Long.MIN_VALUE;
    private TextRenderer previousTextRenderer;
    private boolean fullPass;
    private static final int DEFINITE_X = 1, DEFINITE_Y = 2;
    private int previousRootDefiniteAxes;
    private ArrayList<UiNode> unstableInputs;
    private int measuredNodes, assignedNodes, skippedMeasures, skippedAssignments, allocationMeasurements;
    private long layoutNowNanos;

    public int measuredNodes() { return measuredNodes; }
    /** Actual additional container measurements, included in {@link #measuredNodes()}. */
    public int allocationMeasurements() { return allocationMeasurements; }
    public int assignedNodes() { return assignedNodes; }
    public int skippedMeasures() { return skippedMeasures; }
    public int skippedAssignments() { return skippedAssignments; }

    public UiLayoutEngine(UiTextRenderer textRenderer) {
        this.textRenderer = textRenderer;
    }

    private static float intrinsic(UiNode node, String key, float fallback) {
        return node.props().number(key, fallback);
    }

    private static float childWidth(UiNode child, float available, UiAlign align, float measured, float parent, int axes) {
        float inner = Math.max(0.0f, available - child.style().marginX());
        return child.style().resolveWidth(align == UiAlign.STRETCH && child.style().widthPolicy() != UiSizingPolicy.FIT ? inner : Math.min(inner, measured), parent, definite(axes, true));
    }

    private static float childHeight(UiNode child, float available, UiAlign align, float measured, float parent, int axes) {
        float inner = Math.max(0.0f, available - child.style().marginY());
        return child.style().resolveHeight(align == UiAlign.STRETCH && child.style().heightPolicy() != UiSizingPolicy.FIT ? inner : Math.min(inner, measured), parent, definite(axes, false));
    }

    private static float alignedStart(float start, float available, float size, UiAlign align) {
        float free = Math.max(0.0f, available - size);
        return switch (align) {
            case CENTER -> start + free * 0.5f;
            case END -> start + free;
            default -> start;
        };
    }

    private static float stackedY(UiJustify justify, float start, float available, float size) {
        float free = Math.max(0.0f, available - size);
        return switch (justify) {
            case CENTER -> start + free * 0.5f;
            case END -> start + free;
            default -> start;
        };
    }

    private static float justifyOffset(UiJustify justify, float free) {
        return switch (justify) {
            case CENTER -> free * 0.5f;
            case END -> free;
            default -> 0.0f;
        };
    }

    private static float justifyLeading(UiJustify justify, float free, int count) {
        if (count <= 0 || !(free > 0.0f)) return 0.0f;
        return switch (justify) {
            case CENTER -> free * 0.5f;
            case END -> free;
            case AROUND -> free / (2.0f * count);
            case EVENLY -> free / (count + 1.0f);
            default -> 0.0f;
        };
    }

    private static float justifyExtraGap(UiJustify justify, float free, int count) {
        if (count <= 1 || !(free > 0.0f)) return 0.0f;
        return switch (justify) {
            case BETWEEN -> free / (count - 1.0f);
            case AROUND -> free / count;
            case EVENLY -> free / (count + 1.0f);
            default -> 0.0f;
        };
    }

    private static boolean wrapsFlex(UiNode node, Flow flow) {
        return (flow == Flow.ROW || flow == Flow.COLUMN) && node.type() != UiNodeType.VECTOR
                && node.style().flexWrap() == UiFlexWrap.WRAP;
    }

    private static float absoluteRight(UiNode child) {
        UiStyle style = child.style();
        float left = style.offsetX() != null ? style.offsetX() : 0.0f;
        float right = style.offsetRight() != null ? style.offsetRight() : 0.0f;
        return left + right + style.marginLeft() + child.measuredWidth() + style.marginRight();
    }

    private static float absoluteBottom(UiNode child) {
        UiStyle style = child.style();
        float top = style.offsetY() != null ? style.offsetY() : 0.0f;
        float bottom = style.offsetBottom() != null ? style.offsetBottom() : 0.0f;
        return top + bottom + style.marginTop() + child.measuredHeight() + style.marginBottom();
    }

    private static Flow containerFlow(UiNode node) {
        if (node == null) return null;
        boolean container = switch (node.type()) {
            case ROOT, PANEL, ROW, COLUMN, STACK, VECTOR, BUTTON, SCROLL, CANVAS -> true;
            default -> false;
        };
        if (!container) return null;

        UiStyle style = node.style();
        if (style.grid() != null && node.type() != UiNodeType.VECTOR) return Flow.GRID;
        UiDisplay display = style.display();
        UiFlexDirection direction = style.flexDirection();
        if (display == UiDisplay.BLOCK) return Flow.COLUMN;
        if (display == UiDisplay.FLEX) {
            return direction == UiFlexDirection.COLUMN ? Flow.COLUMN : Flow.ROW;
        }
        if (direction != null) return direction == UiFlexDirection.ROW ? Flow.ROW : Flow.COLUMN;
        return switch (node.type()) {
            case ROW -> Flow.ROW;
            case COLUMN, PANEL -> Flow.COLUMN;
            default -> Flow.STACK;
        };
    }

    public void layout(UiNode root, TextRenderer fallbackTextRenderer, float x, float y,
                       UiLayoutProposal proposal) {
        layout(root, fallbackTextRenderer, x, y, proposal.width(), proposal.height());
    }

    /** Finite axes fill the root allocation; unbounded axes use its measured intrinsic size. */
    public void layout(UiNode root,
                       TextRenderer fallbackTextRenderer,
                       float x,
                       float y,
                       float width,
                       float height) {
        measuredNodes = assignedNodes = skippedMeasures = skippedAssignments = allocationMeasurements = 0;
        layoutNowNanos = System.nanoTime();
        if (root == null) {
            previousRootId = 0;
            previousTextRenderer = null;
            return;
        }
        width = UiLayoutProposal.requireAxis(width);
        height = UiLayoutProposal.requireAxis(height);
        if (!Float.isFinite(x) || !Float.isFinite(y)) throw new IllegalArgumentException("Non-finite layout origin");
        long fontGeneration = Fonts.generation();
        // Mutable Java specs do not establish the retained snapshot invalidation contract.
        fullPass = !root.hasDetachedAppliedSnapshot() || previousRootId != root.runtimeId()
                || previousFontGeneration != fontGeneration || previousTextRenderer != fallbackTextRenderer;
        int proposalAxes = (Float.isFinite(width) ? DEFINITE_X : 0) | (Float.isFinite(height) ? DEFINITE_Y : 0);
        UiStyle rootStyle = root.style();
        int authoredAxes = explicitAxes(rootStyle, proposalAxes);
        int fitAxes = fitAxes(rootStyle);
        int rootAxes = (proposalAxes & ~fitAxes) | authoredAxes;
        float proposalW = width, proposalH = height;
        boolean ratioRoot = rootStyle.aspectRatio() > 0.0f && rootAxes != 0 && authoredAxes != (DEFINITE_X | DEFINITE_Y);
        if (ratioRoot) {
            float w = rootStyle.resolveWidth(width, width, definite(proposalAxes, true));
            float h = rootStyle.resolveHeight(height, height, definite(proposalAxes, false));
            int drive = authoredAxes != 0 ? authoredAxes : rootAxes;
            if (drive == DEFINITE_X) h = Math.min(h, ratioCross(w, rootStyle.aspectRatio(), true));
            else if (drive == DEFINITE_Y) w = Math.min(w, ratioCross(h, rootStyle.aspectRatio(), false));
            else {
                w = Math.min(w, ratioCross(h, rootStyle.aspectRatio(), false));
                h = ratioCross(w, rootStyle.aspectRatio(), true);
            }
            proposalW = rootStyle.resolveWidth(w, width, definite(proposalAxes, true));
            proposalH = rootStyle.resolveHeight(h, height, definite(proposalAxes, false));
            rootAxes = DEFINITE_X | DEFINITE_Y;
        }
        if (previousRootDefiniteAxes != rootAxes) root.invalidateLayout();
        previousRootId = 0; // A failed pass must not establish a reusable geometry baseline.
        try {
            measure(root, fallbackTextRenderer, proposalW, proposalH, false, rootAxes, width, height, proposalAxes);
            float resolvedW = rootStyle.resolveWidth(Float.isFinite(proposalW) && (ratioRoot || !definite(fitAxes, true)) ? proposalW : root.measuredWidth(), width, definite(proposalAxes, true));
            float resolvedH = rootStyle.resolveHeight(Float.isFinite(proposalH) && (ratioRoot || !definite(fitAxes, false)) ? proposalH : root.measuredHeight(), height, definite(proposalAxes, false));
            assign(root, fallbackTextRenderer, x, y, resolvedW, resolvedH, rootAxes);
            previousRootDefiniteAxes = rootAxes;
            previousRootId = root.runtimeId();
            previousFontGeneration = fontGeneration;
            previousTextRenderer = fallbackTextRenderer;
        } finally {
            // Preserve explicit layout semantics for mutable runtime measurement values.
            if (unstableInputs != null) {
                for (UiNode node : unstableInputs) node.invalidateLayout();
                unstableInputs = null;
            }
            fullPass = false;
        }
    }

    /** Assigns a measured portal's exact border box outside normal ancestor layout.
     * Reuses the document's allocation machinery and text renderer without replacing the
     * previous document-root baseline or installing a second layout engine. Owner turn only. */
    public void layoutPortalSurface(UiNode surface, TextRenderer fallback, UiBounds allocation) {
        if (surface == null || allocation == null || !surface.style().absolute()
                || !Float.isFinite(allocation.x()) || !Float.isFinite(allocation.y())
                || !Float.isFinite(allocation.right()) || !Float.isFinite(allocation.bottom())
                || !(allocation.width() > 0) || !(allocation.height() > 0)) {
            throw new IllegalArgumentException("Invalid portal allocation");
        }
        long priorNow = layoutNowNanos;
        layoutNowNanos = System.nanoTime();
        boolean priorFull = fullPass;
        fullPass = !surface.hasDetachedAppliedSnapshot()
                || previousFontGeneration != Fonts.generation() || previousTextRenderer != fallback;
        try {
            int axes = DEFINITE_X | DEFINITE_Y;
            measure(surface, fallback, allocation.width(), allocation.height(), true, axes,
                    allocation.width(), allocation.height(), axes);
            assign(surface, fallback, allocation.x(), allocation.y(), allocation.width(), allocation.height(), axes);
        } finally {
            if (unstableInputs != null) {
                for (UiNode node : unstableInputs) node.invalidateLayout();
                unstableInputs = null;
            }
            fullPass = priorFull;
            layoutNowNanos = priorNow;
        }
    }

    private static long pack(float width, float height) {
        if (!Float.isFinite(width) || !Float.isFinite(height)) {
            throw new IllegalArgumentException("Non-finite measured size");
        }
        return ((long) Float.floatToRawIntBits(width) << 32) | (Float.floatToRawIntBits(height) & 0xFFFFFFFFL);
    }

    private static long size(float width, float height) {
        // Both components are finite nonnegative floats, so -1 is an unused sentinel.
        if (!Float.isFinite(width) || !Float.isFinite(height)) throw new IllegalArgumentException("Non-finite measured size");
        return pack(Math.max(0.0f, width), Math.max(0.0f, height));
    }

    private static float width(long size) { return Float.intBitsToFloat((int) (size >>> 32)); }
    private static float height(long size) { return Float.intBitsToFloat((int) size); }

    private long measure(UiNode node, TextRenderer fallbackTextRenderer, float proposedW, float proposedH,
                         boolean allocated, int proposedDefiniteAxes, float parentW, float parentH, int parentAxes) {
        UiStyle style = node.style();
        int authored = explicitAxes(style, parentAxes);
        int axes = proposedDefiniteAxes | authored;
        boolean parentX = definite(parentAxes, true), parentY = definite(parentAxes, false);
        float limitW = UiLayoutProposal.requireAxis(style.resolveWidth(proposedW, parentW, parentX));
        float limitH = UiLayoutProposal.requireAxis(style.resolveHeight(proposedH, parentH, parentY));
        float minW = Math.max(0.0f, style.resolveWidth(0.0f, parentW, parentX));
        float minH = Math.max(0.0f, style.resolveHeight(0.0f, parentH, parentY));
        if (style.aspectRatio() > 0.0f) {
            if (authored == DEFINITE_X) {
                limitH = minH = Math.max(minH, Math.min(limitH, ratioCross(limitW, style.aspectRatio(), true)));
                axes |= DEFINITE_Y;
            } else if (authored == DEFINITE_Y) {
                limitW = minW = Math.max(minW, Math.min(limitW, ratioCross(limitH, style.aspectRatio(), false)));
                axes |= DEFINITE_X;
            }
        }
        long minimums = size(minW, minH);
        boolean textNode = node.type() == UiNodeType.TEXT;
        if ((allocated || !fullPass) && !(fullPass && textNode)
                && node.hasMeasurementFor(limitW, limitH, minimums, axes)) {
            if (!allocated) skippedMeasures++;
            return size(node.measuredWidth(), node.measuredHeight());
        }
        Flow flow = containerFlow(node);
        if (allocated && node.hasIntrinsicMeasurement()) {
            if (flow == null && !textNode) {
                // Non-text intrinsic leaf metrics do not depend on allocation width.
                return resolvedSize(style, node.measuredContentWidth(), node.measuredContentHeight(), limitW, limitH, minW, minH);
            }
            long cached = fullPass && textNode ? -1L : node.allocationMeasurement(limitW, limitH, minimums, axes);
            if (cached != -1L) return cached;
        } else if (allocated) {
            // A non-container parent can contain authored children; establish their initial basis if needed.
            allocated = false;
        }
        measuredNodes++;
        if (allocated) allocationMeasurements++;
        if (!allocated && !node.props().isDetachedSnapshot() && !UiPropLayoutDependency.cacheableInputs(node.type(), node.props())) {
            if (unstableInputs == null) unstableInputs = new ArrayList<>();
            unstableInputs.add(node);
        }
        float innerW = Math.max(0.0f, limitW - style.paddingX());
        float innerH = Math.max(0.0f, limitH - style.paddingY());
        float contentW;
        float contentH;
        if (isDepthStack(node)) {
            long content = measureDepthStack(node, fallbackTextRenderer, innerW, innerH, allocated, axes);
            contentW = width(content);
            contentH = height(content);
        } else if (flow != null) {
            long content = measureChildren(node, fallbackTextRenderer, flow, innerW, innerH, allocated, axes);
            contentW = width(content);
            contentH = height(content);
        } else {
            // Even non-container authored children participate in the existing stack arrangement.
            if (!node.children().isEmpty()) {
                measureChildren(node, fallbackTextRenderer, Flow.STACK, innerW, innerH, allocated, axes);
            }
            switch (node.type()) {
                case TEXT -> {
                    var layout = node.measureText(textRenderer, fallbackTextRenderer, innerW, allocated).layout();
                    contentW = layout.width();
                    contentH = layout.height();
                }
                case IMAGE, SVG, SHAPE, CONNECTOR, PATH, ITEM, SPACER, DIVIDER, INPUT, INPUT_TEXT, CHECKBOX, SLIDER -> {
                    contentW = intrinsic(node, "intrinsicWidth", style.width() != null ? style.width() : 16.0f);
                    contentH = intrinsic(node, "intrinsicHeight", style.height() != null ? style.height() : 16.0f);
                }
                default -> {
                    contentW = 0.0f;
                    contentH = 0.0f;
                }
            }
        }
        long measured = resolvedSize(style, contentW, contentH, limitW, limitH, minW, minH);
        if (allocated) {
            node.cacheAllocationMeasurement(limitW, limitH, minimums, axes, measured);
        } else {
            node.state().setContentSize(contentW, contentH);
            node.setMeasuredSize(width(measured), height(measured));
            node.finishMeasurement(limitW, limitH, minimums, axes, contentW, contentH);
        }
        return measured;
    }

    private long measureChild(UiNode child, TextRenderer fallbackTextRenderer, Flow flow,
                              float innerW, float innerH, boolean scrollX, boolean scrollY, boolean allocated, int axes) {
        UiStyle style = child.style();
        boolean absolute = style.absolute();
        // Flex bases remain intrinsic along the main axis. Scroll axes are independent of the viewport.
        float childW = !absolute && (scrollX || flow == Flow.ROW)
                ? UiLayoutProposal.UNBOUNDED : Math.max(0.0f, innerW - style.marginX());
        float childH = !absolute && (scrollY || flow == Flow.COLUMN)
                ? UiLayoutProposal.UNBOUNDED : Math.max(0.0f, innerH - style.marginY());
        if (absolute) {
            childW = insetLimit(childW, style.offsetX(), style.offsetRight());
            childH = insetLimit(childH, style.offsetY(), style.offsetBottom());
        }
        return measure(child, fallbackTextRenderer, childW, childH, allocated, 0, innerW, innerH, axes);
    }

    private long measureChildren(UiNode node, TextRenderer fallbackTextRenderer, Flow flow,
                                 float innerW, float innerH, boolean allocated, int axes) {
        UiVirtualViewport virtual = virtualLayout(node);
        if (virtual != null) return measureVirtual(node, virtual, fallbackTextRenderer, innerW, innerH, allocated, axes);
        if (flow == Flow.GRID) return gridLayout(node, fallbackTextRenderer, 0, 0, innerW, innerH, allocated, axes, false);
        if (wrapsFlex(node, flow)) return measureWrappedChildren(node, fallbackTextRenderer, flow, innerW, innerH, allocated, axes);
        boolean scrollX = scrollsX(node), scrollY = scrollsY(node);
        float contentW = 0.0f;
        float contentH = 0.0f;
        int flowChildren = 0;
        boolean ratioChildren = false;
        for (UiNode child : node.children()) {
            UiStyle style = child.style();
            long measured = measureChild(child, fallbackTextRenderer, flow, innerW, innerH, scrollX, scrollY, allocated, axes);
            if (style.absolute()) continue;
            float w = width(measured), h = height(measured);
            if (node.type() != UiNodeType.VECTOR) {
                if (flow == Flow.ROW) {
                    w = mainBasis(style, true, innerW, axes, w);
                    ratioChildren |= wrapsAllocatedText(child);
                    if (derivesCross(style, true, axes)) {
                        ratioChildren = true;
                        h = ratioLinearCross(style, true, w, innerH, scrollY, axes);
                    }
                }
                if (flow == Flow.COLUMN) {
                    h = mainBasis(style, false, innerH, axes, h);
                    if (derivesCross(style, false, axes)) {
                        ratioChildren = true;
                        w = ratioLinearCross(style, false, h, innerW, scrollX, axes);
                    }
                }
            }
            w += style.marginX();
            h += style.marginY();
            switch (flow) {
                case ROW -> { contentW += w; contentH = Math.max(contentH, h); }
                case COLUMN -> { contentW = Math.max(contentW, w); contentH += h; }
                case STACK -> { contentW = Math.max(contentW, w); contentH = Math.max(contentH, h); }
            }
            flowChildren++;
        }
        if (flowChildren > 1) {
            if (flow == Flow.ROW) contentW += node.style().gap() * (flowChildren - 1);
            if (flow == Flow.COLUMN) contentH += node.style().gap() * (flowChildren - 1);
        }
        if (ratioChildren && flow != Flow.STACK) {
            boolean row = flow == Flow.ROW;
            // A definite main axis permits a bounded flex solve before auto cross measurement.
            // Never feed the resulting cross size back into main-axis allocation.
            if (definite(axes, row) && !definite(axes, !row) && Float.isFinite(row ? innerW : innerH)) {
                float cross = measureRatioCross(node, fallbackTextRenderer, flow, innerW, innerH,
                        scrollX, scrollY, axes, flowChildren);
                if (row) contentH = cross;
                else contentW = cross;
            }
        }
        return pack(contentW, contentH);
    }

    private long measureWrappedChildren(UiNode node, TextRenderer fallback,
                                        Flow flow, float innerW, float innerH, boolean allocated, int axes) {
        boolean row = flow == Flow.ROW;
        boolean scrollX = scrollsX(node), scrollY = scrollsY(node);
        UiStyle container = node.style();
        float gap = container.gap(), lineGap = container.lineGap();
        float capacity = row ? innerW : innerH;
        boolean bounded = Float.isFinite(capacity);
        float lineMain = 0.0f, lineCross = 0.0f, maxMain = 0.0f, totalCross = 0.0f;
        int lineItems = 0, lines = 0;
        for (UiNode child : node.children()) {
            UiStyle style = child.style();
            long measured = measureChild(child, fallback, flow, innerW, innerH, scrollX, scrollY, allocated, axes);
            if (style.absolute()) continue;
            float w = width(measured), h = height(measured);
            if (flow == Flow.ROW) {
                w = mainBasis(style, true, innerW, axes, w);
                if (derivesCross(style, true, axes))
                    h = ratioLinearCross(style, true, w, innerH, scrollY, axes);
            } else {
                h = mainBasis(style, false, innerH, axes, h);
                if (derivesCross(style, false, axes))
                    w = ratioLinearCross(style, false, h, innerW, scrollX, axes);
            }
            w += style.marginX();
            h += style.marginY();
            float main = row ? w : h, cross = row ? h : w;
            if (lineItems > 0 && bounded && (double) lineMain + gap + main > capacity) {
                maxMain = Math.max(maxMain, lineMain);
                if (lines > 0) totalCross += lineGap;
                totalCross += lineCross;
                lines++;
                lineMain = main;
                lineCross = cross;
                lineItems = 1;
            } else {
                if (lineItems > 0) lineMain += gap;
                lineMain += main;
                lineCross = Math.max(lineCross, cross);
                lineItems++;
            }
        }
        if (lineItems > 0) {
            maxMain = Math.max(maxMain, lineMain);
            if (lines > 0) totalCross += lineGap;
            totalCross += lineCross;
        }
        return row ? pack(maxMain, totalCross) : pack(totalCross, maxMain);
    }

    private float measureRatioCross(UiNode node, TextRenderer fallback, Flow flow, float innerW, float innerH,
                                    boolean scrollX, boolean scrollY, int axes, int count) {
        boolean row = flow == Flow.ROW;
        float viewportMain = row ? innerW : innerH;
        int mark = flex.open(count);
        try {
            double occupied = 0.0;
            int slot = mark;
            for (UiNode child : node.children()) {
                UiStyle style = child.style();
                if (style.absolute()) continue;
                long measured = measureChild(child, fallback, flow, innerW, innerH, scrollX, scrollY, true, axes);
                float basis = mainBasis(style, row, viewportMain, axes, row ? width(measured) : height(measured));
                flex.prepare(slot++, basis, row ? height(measured) : width(measured));
                occupied += (double) basis + (row ? style.marginX() : style.marginY());
            }
            occupied += (double) node.style().gap() * Math.max(0, count - 1);
            float main = (float) Math.max(0.0, occupied);
            double delta = ((row ? scrollX : scrollY) ? Math.max(viewportMain, main) : viewportMain) - occupied;
            slot = mark;
            for (UiNode child : node.children()) {
                if (!child.style().absolute()) prepareFlexSlot(slot++, child.style(), row, innerW, innerH, axes, delta >= 0.0);
            }
            flex.solve(mark, count, delta);
            float cross = 0.0f;
            slot = mark;
            for (UiNode child : node.children()) {
                UiStyle style = child.style();
                if (style.absolute()) continue;
                float extent = derivesCross(style, row, axes)
                        ? ratioLinearCross(style, row, flex.size(slot), row ? innerH : innerW, row ? scrollY : scrollX, axes)
                        : row && wrapsAllocatedText(child)
                            ? textRowCross(child, fallback, flex.size(slot), innerH, axes)
                            : flex.crossSize(slot);
                cross = Math.max(cross, extent + (row ? style.marginY() : style.marginX()));
                slot++;
            }
            return cross;
        } finally {
            flex.close(mark);
        }
    }

    private static boolean wrapsAllocatedText(UiNode node) {
        return node.type() == UiNodeType.TEXT && node.style().wrapsText();
    }

    private float textRowCross(UiNode child, TextRenderer fallback, float main, float parentH, int axes) {
        UiStyle style = child.style();
        float content = Math.max(0.0f, main - style.paddingX());
        float natural = child.measureText(textRenderer, fallback, content, true).layout().height() + style.paddingY();
        return style.resolveHeight(natural, parentH, definite(axes, false));
    }

    private static int fitAxes(UiStyle style) {
        return (style.widthPolicy() == UiSizingPolicy.FIT ? DEFINITE_X : 0)
                | (style.heightPolicy() == UiSizingPolicy.FIT ? DEFINITE_Y : 0);
    }

    private static int explicitAxes(UiStyle style, int parentAxes) {
        return (style.hasDefiniteWidth(definite(parentAxes, true)) ? DEFINITE_X : 0)
                | (style.hasDefiniteHeight(definite(parentAxes, false)) ? DEFINITE_Y : 0);
    }

    private static boolean definite(int axes, boolean row) {
        return (axes & (row ? DEFINITE_X : DEFINITE_Y)) != 0;
    }

    private static float mainBasis(UiStyle style, boolean row, float parentMain, int axes, float intrinsic) {
        // Existing explicit dimensions are fixed. Basis changes only auto main-axis sizes.
        if (definite(explicitAxes(style, axes), row) || !style.flexBasis().isDefinite(definite(axes, row))) {
            return intrinsic;
        }
        float value = style.flexBasis().resolve(parentMain, definite(axes, row), intrinsic);
        return Math.max(0.0f, row ? style.resolveWidth(value, parentMain, definite(axes, true))
                : style.resolveHeight(value, parentMain, definite(axes, false)));
    }

    private static int linearChildAxes(UiStyle style, boolean row, int axes, boolean definiteAllocation,
                                       boolean stretchCross) {
        int mainAxis = row ? DEFINITE_X : DEFINITE_Y;
        int crossAxis = row ? DEFINITE_Y : DEFINITE_X;
        int result = explicitAxes(style, axes) | (definiteAllocation ? axes & mainAxis : 0);
        if (style.flexBasis().isDefinite(definite(axes, row))) result |= mainAxis;
        if (stretchCross) result |= axes & crossAxis & ~fitAxes(style);
        return result;
    }

    private static float insetLimit(float limit, Float start, Float end) {
        if (start == null || end == null || !Float.isFinite(limit)) return limit;
        return Math.max(0.0f, limit - start - end);
    }

    private static float ratioCross(float main, float ratio, boolean row) {
        if (main == Float.POSITIVE_INFINITY) return main;
        double cross = row ? (double) main / ratio : (double) main * ratio;
        return (float) Math.min(Float.MAX_VALUE, Math.max(0.0, cross));
    }

    private static boolean derivesCross(UiStyle style, boolean row, int axes) {
        return style.aspectRatio() > 0.0f && !definite(explicitAxes(style, axes), !row);
    }

    private static float ratioLinearCross(UiStyle style, boolean row, float main,
                                          float viewportCross, boolean scrollCross, int axes) {
        float wanted = ratioCross(main, style.aspectRatio(), row);
        float available = scrollCross ? Float.POSITIVE_INFINITY : Math.max(0.0f, viewportCross
                - (row ? style.marginY() : style.marginX()));
        float cross = Math.min(wanted, available);
        return Math.max(0.0f, row ? style.resolveHeight(cross, viewportCross, definite(axes, false))
                : style.resolveWidth(cross, viewportCross, definite(axes, true)));
    }

    /** Independent explicit dimensions and paired absolute anchors take precedence over a preferred ratio. */
    private static long ratioBox(UiStyle style, float w, float h, float parentW, float parentH, int axes, int drive,
                                 float availableW, float availableH) {
        float ratio = style.aspectRatio();
        if (ratio == 0.0f || drive == (DEFINITE_X | DEFINITE_Y)) return size(w, h);
        if (drive == DEFINITE_X) h = Math.min(availableH, ratioCross(w, ratio, true));
        else if (drive == DEFINITE_Y) w = Math.min(availableW, ratioCross(h, ratio, false));
        else {
            w = Math.min(w, ratioCross(h, ratio, false));
            h = ratioCross(w, ratio, true);
        }
        return size(style.resolveWidth(w, parentW, definite(axes, true)),
                style.resolveHeight(h, parentH, definite(axes, false)));
    }

    private static int ratioAxes(UiStyle style, int axes) {
        return style.aspectRatio() > 0.0f && axes != 0 ? DEFINITE_X | DEFINITE_Y : axes;
    }

    private static long resolvedSize(UiStyle style, float contentW, float contentH, float limitW, float limitH, float minW, float minH) {
        if (!Float.isFinite(contentW) || !Float.isFinite(contentH)) {
            throw new IllegalArgumentException("Non-finite intrinsic size");
        }
        float w = contentW + style.paddingX(), h = contentH + style.paddingY();
        if (style.aspectRatio() > 0.0f) {
            float ratio = style.aspectRatio();
            float desiredW = Math.max(Math.max(w, minW), ratioCross(Math.max(h, minH), ratio, false));
            w = Math.min(desiredW, Math.min(limitW, ratioCross(limitH, ratio, false)));
            h = ratioCross(w, ratio, true);
        }
        return size(Math.max(minW, Math.min(limitW, w)), Math.max(minH, Math.min(limitH, h)));
    }

    /** Width and height have already been resolved against the assigned child's style. */
    private void assign(UiNode node,
                        TextRenderer fallbackTextRenderer,
                        float x,
                        float y,
                        float w,
                        float h, int proposedDefiniteAxes) {
        UiStyle style = node.style();
        int axes = proposedDefiniteAxes;
        UiBounds previous = node.bounds();
        boolean sameBounds = Float.compare(previous.x(), x) == 0 && Float.compare(previous.y(), y) == 0
                && Float.compare(previous.width(), w) == 0 && Float.compare(previous.height(), h) == 0;
        if (!fullPass && !node.assignmentDirty() && sameBounds && node.hasAssignedDefiniteAxes(axes)) {
            skippedAssignments++;
            return;
        }
        assignedNodes++;
        if (!sameBounds) node.applyLayoutBounds(new UiBounds(x, y, w, h));

        float contentX = x + style.paddingLeft();
        float contentY = y + style.paddingTop();
        float contentW = UiScrollRuntime.viewportWidth(node);
        float contentH = UiScrollRuntime.viewportHeight(node);
        if (node.type() == UiNodeType.TEXT) {
            node.publishPreparedText(textRenderer, fallbackTextRenderer, contentW);
        }
        if (scrollsX(node)) contentX -= node.state().scrollX();
        if (scrollsY(node)) contentY -= node.state().scrollY();

        UiVirtualViewport virtual = virtualLayout(node);
        if (virtual != null) {
            assignVirtual(node, virtual, fallbackTextRenderer, x + style.paddingLeft(), y + style.paddingTop(), contentW, contentH, axes);
            node.finishAssignment(axes);
            return;
        }
        if (isDepthStack(node)) {
            assignDepthStack(node, fallbackTextRenderer, contentX, contentY, contentW, contentH, axes);
            node.finishAssignment(axes);
            return;
        }
        Flow flow = containerFlow(node);
        if (node.type() == UiNodeType.VECTOR) {
            long content = measureChildren(node, fallbackTextRenderer, flow, contentW, contentH, true, axes);
            node.state().setContentSize(width(content), height(content));
            assignVector(node, fallbackTextRenderer, contentX, contentY, contentW, contentH, axes);
            node.finishAssignment(axes);
            return;
        }
        if (flow == Flow.GRID) {
            long extent = gridLayout(node, fallbackTextRenderer, contentX, contentY, contentW, contentH, true, axes, true);
            node.state().setContentSize(width(extent), height(extent));
        } else if (flow == Flow.ROW || flow == Flow.COLUMN) {
            assignLinear(node, fallbackTextRenderer, contentX, contentY, contentW, contentH, flow, axes);
        } else {
            assignStack(node, fallbackTextRenderer, contentX, contentY, contentW, contentH, flow != null, axes);
        }
        node.finishAssignment(axes);
    }

    private static UiVirtualViewport virtualLayout(UiNode node) {
        UiVirtualViewport virtual = node.state().existingVirtualViewport();
        if (virtual == null || !virtual.windowLayout()) return null;
        if (node.type() != UiNodeType.SCROLL || scrollsX(node) != virtual.horizontal()
                || scrollsY(node) == virtual.horizontal()) {
            throw new IllegalStateException("Virtual layout requires a single-axis SCROLL viewport");
        }
        if (node.children().size() > UiVirtualViewport.MAX_WINDOW_ITEMS) {
            throw new IllegalStateException("Materialized virtual window exceeds item limit");
        }
        return virtual;
    }

    private static int virtualItem(UiVirtualViewport virtual, UiNode child) {
        int item = virtual.indexOf(child.key());
        UiStyle style = child.style();
        if (item < 0 || style.absolute() || style.marginLeft() != 0.0f || style.marginRight() != 0.0f
                || style.marginTop() != 0.0f || style.marginBottom() != 0.0f) {
            throw new IllegalStateException("Virtual item roots require a known key, flow position and zero outer margins");
        }
        return item;
    }

    private long measureVirtual(UiNode node, UiVirtualViewport virtual, TextRenderer fallback,
                                float innerW, float innerH, boolean allocated, int axes) {
        boolean horizontal = virtual.horizontal();
        int slotAxes = axes | (horizontal ? DEFINITE_X : DEFINITE_Y);
        float cross = 0.0f;
        float crossLimit = horizontal ? innerH : innerW;
        boolean natural = virtual.naturalMeasurement() && Float.isFinite(crossLimit) && definite(axes, !horizontal);
        int previous = -1;
        for (UiNode child : node.children()) {
            int item = virtualItem(virtual, child);
            if (item <= previous) throw new IllegalStateException("Virtual item roots must follow index order");
            previous = item;
            long measured;
            if (natural) measured = measureNaturalVirtual(child, fallback, crossLimit, horizontal, allocated);
            else {
                float extent = virtual.extentAt(item);
                float w = horizontal ? extent : innerW, h = horizontal ? innerH : extent;
                measured = measure(child, fallback, w, h, allocated, slotAxes, w, h, slotAxes);
            }
            cross = Math.max(cross, horizontal ? height(measured) : width(measured));
        }
        float main = (float) virtual.contentExtent();
        return horizontal ? size(main, cross) : size(cross, main);
    }

    private static void observeVirtualMeasurementEnvironment(UiNode node) {
        node.environment(UiEnvironment.LOCALE);
        node.environment(UiEnvironment.DENSITY);
        node.environment(UiEnvironment.TYPOGRAPHY);
        node.environment(UiEnvironment.PREVIEW);
    }

    /** Natural main axis is indefinite: percentages/fill on that axis use intrinsic sizing. */
    private long measureNaturalVirtual(UiNode child, TextRenderer fallback, float cross,
                                       boolean horizontal, boolean allocated) {
        observeVirtualMeasurementEnvironment(child);
        int crossAxis = horizontal ? DEFINITE_Y : DEFINITE_X;
        float w = horizontal ? UiLayoutProposal.UNBOUNDED : cross;
        float h = horizontal ? cross : UiLayoutProposal.UNBOUNDED;
        return measure(child, fallback, w, h, allocated, crossAxis, w, h, crossAxis);
    }

    private void measureVirtualExtents(UiNode node, UiVirtualViewport virtual, TextRenderer fallback,
                                       float viewportW, float viewportH) {
        boolean horizontal = virtual.horizontal();
        float cross = horizontal ? viewportH : viewportW;
        float viewport = horizontal ? viewportW : viewportH;
        observeVirtualMeasurementEnvironment(node);
        boolean contextChanged = virtual.beginMeasurementContext(cross, Fonts.generation(), node.environmentRevision(), fallback);
        int count = node.children().size();
        if (count == 0) return;
        if (virtualMeasurementItems == null || virtualMeasurementItems.length < count) {
            int capacity = Math.max(16, Integer.highestOneBit(count - 1) << 1);
            virtualMeasurementItems = new int[capacity];
            virtualMeasurementExtents = new float[capacity];
        }
        // Validate the actual slot cross constraint before any extent update. Root aspect
        // ratio and cross-size overrides that shrink/expand the slot are not supported.
        for (int i = 0; i < count; i++) {
            UiNode child = node.children().get(i);
            if (!virtual.acceptsNaturalItemStyle(child.style())) {
                throw new IllegalArgumentException("Natural virtual item root must accept the full cross-axis slot");
            }
        }
        long generation = virtual.generation();
        for (int i = 0; i < count; i++) {
            UiNode child = node.children().get(i);
            if (contextChanged) child.invalidateLayout();
            // Intrinsic measurement is retained separately from any constrained allocation.
            // A scroll-only pass can reuse the same proposal without measuring descendants.
            long measured = measureNaturalVirtual(child, fallback, cross, horizontal, false);
            virtualMeasurementItems[i] = virtual.indexOf(child.key());
            virtualMeasurementExtents[i] = Math.max(UiVirtualViewport.MIN_ITEM_EXTENT,
                    horizontal ? width(measured) : height(measured));
        }
        long previous = virtual.geometryRevision();
        if (!virtual.measureBatch(generation, virtualMeasurementItems, virtualMeasurementExtents, count, viewport)) {
            throw new IllegalStateException("Virtual collection changed during natural measurement");
        }
        if (virtual.geometryRevision() != previous) {
            // The final slots are assigned now, but an ancestor's earlier intrinsic measure
            // may have used estimates. Keep its invalidation past finishAssignment().
            if (unstableInputs == null) unstableInputs = new ArrayList<>();
            unstableInputs.add(node);
        }
    }

    /** Item roots are allocated slots, not a second flex/grid flow. Their descendants
     * use ordinary retained layout. Missing off-window slots never create nodes. */
    private void assignVirtual(UiNode node, UiVirtualViewport virtual, TextRenderer fallback,
                               float x, float y, float viewportW, float viewportH, int axes) {
        boolean horizontal = virtual.horizontal();
        boolean natural = virtual.naturalMeasurement();
        int slotAxes = natural ? DEFINITE_X | DEFINITE_Y : axes | (horizontal ? DEFINITE_X : DEFINITE_Y);
        // Validate the materialized order before publishing child geometry.
        int previous = -1;
        for (UiNode child : node.children()) {
            int item = virtualItem(virtual, child);
            if (item <= previous) throw new IllegalStateException("Virtual item roots must follow index order");
            previous = item;
        }
        if (natural) measureVirtualExtents(node, virtual, fallback, viewportW, viewportH);
        float scroll = horizontal ? node.state().scrollX() : node.state().scrollY();
        for (UiNode child : node.children()) {
            int item = virtual.indexOf(child.key());
            float extent = virtual.extentAt(item);
            // Subtract in double precision before narrowing to the local float offset.
            float start = (float) (virtual.startOf(item) - scroll);
            float w = horizontal ? extent : viewportW, h = horizontal ? viewportH : extent;
            if (!natural) measure(child, fallback, w, h, true, slotAxes, w, h, slotAxes);
            assign(child, fallback, horizontal ? x + start : x, horizontal ? y : y + start, w, h, slotAxes);
        }
        float main = (float) virtual.contentExtent();
        node.state().setContentSize(horizontal ? main : viewportW, horizontal ? viewportH : main);
    }

    /** Vector children share the full viewport by default; authored coordinates come from viewBox props. */
    private void assignVector(UiNode node,
                              TextRenderer fallbackTextRenderer,
                              float x,
                              float y,
                              float width,
                              float height, int axes) {
        for (UiNode child : node.children()) {
            UiStyle childStyle = child.style();
            if (childStyle.absolute()) {
                assignAbsolute(child, fallbackTextRenderer, x, y, width, height,
                        measureChild(child, fallbackTextRenderer, Flow.STACK, width, height, false, false, true, axes), axes);
            } else {
                int fit = fitAxes(childStyle);
                long measured = fit != 0 ? measureChild(child, fallbackTextRenderer, Flow.STACK, width, height,
                        false, false, true, axes) : 0L;
                float w = childStyle.resolveWidth(definite(fit, true) ? width(measured) : width, width, definite(axes, true));
                float h = childStyle.resolveHeight(definite(fit, false) ? height(measured) : height, height, definite(axes, false));
                int authored = explicitAxes(childStyle, axes);
                int childAxes = (axes & ~fit) | authored;
                if (childStyle.aspectRatio() > 0.0f) {
                    int drive = fit != 0 ? childAxes : authored;
                    long resolved = ratioBox(childStyle, w, h, width, height, axes, drive, width, height);
                    w = width(resolved);
                    h = height(resolved);
                    childAxes |= ratioAxes(childStyle, drive);
                }
                assign(child, fallbackTextRenderer, x, y, w, h, childAxes);
            }
        }
    }

    private long gridLayout(UiNode node, TextRenderer fallback, float x, float y,
                            float viewportW, float viewportH, boolean allocated, int axes, boolean arrange) {
        UiStyle style = node.style();
        UiGridTemplate template = style.grid();
        int columns = template.columns().size();
        int count = 0;
        boolean customPlacement = false, spans = false;
        for (UiNode child : node.children()) {
            UiStyle cs = child.style();
            if (cs.absolute()) continue;
            count++;
            customPlacement |= !cs.gridPlacement().isAutomatic();
            spans |= cs.gridPlacement().hasSpan();
        }
        int placementMark = customPlacement ? gridPlacement.open(count, spans) : -1;
        int mark = -1;
        float gap = style.gap();
        boolean definiteW = definite(axes, true) && Float.isFinite(viewportW);
        boolean definiteH = definite(axes, false) && Float.isFinite(viewportH);
        boolean scrollX = scrollsX(node), scrollY = scrollsY(node);
        try {
            int rows = customPlacement ? gridPlacement.place(placementMark, node.children(), columns, template.rows().size())
                    : template.rowCount(count);
            mark = grid.open(columns + rows);
            int rowStart = mark + columns;
            int index = 0;
            for (UiNode child : node.children()) {
                if (child.style().absolute()) {
                    if (!allocated && !child.hasDetachedAppliedSnapshot())
                        measureChild(child, fallback, Flow.STACK, viewportW, viewportH, false, false, false, axes);
                    continue;
                }
                int cell = gridPlacement.cell(placementMark, index++, columns);
                int column = UiGridPlacementArena.column(cell), row = UiGridPlacementArena.row(cell);
                var placement = child.style().gridPlacement();
                int cs = placement.columnSpan(), rs = placement.rowSpan();
                if (!needsGridContribution(template, true, column, cs, definiteW, scrollX)) continue;
                float w = Float.POSITIVE_INFINITY;
                float h = fixedGridSpan(template, false, row, rs, gap);
                int cellAxes = Float.isFinite(h) ? DEFINITE_Y : 0;
                long measured = measureGridChild(child, fallback, w, h, allocated, cellAxes, UiAlign.START);
                float contribution = width(measured) + child.style().marginX();
                if (cs == 1) grid.contribute(mark + column, contribution);
                else gridPlacement.storeContribution(placementMark, index - 1, contribution);
            }
            for (int c = 0; c < columns; c++) {
                grid.prepare(mark + c, template.columns().get(c), definiteW, scrollX);
            }
            if (spans) contributeGridSpans(node, placementMark, mark, columns, gap, true);
            float extentW = grid.solve(mark, columns, viewportW, gap, definiteW);
            float free = (definiteW || arrange) && Float.isFinite(viewportW) ? Math.max(0.0f, viewportW - extentW) : 0.0f;
            float extraGap = style.justify() == UiJustify.BETWEEN && columns > 1 ? free / (columns - 1) : 0.0f;
            index = 0;
            for (UiNode child : node.children()) {
                UiStyle cs = child.style();
                if (cs.absolute()) continue;
                int cell = gridPlacement.cell(placementMark, index++, columns);
                int column = UiGridPlacementArena.column(cell), row = UiGridPlacementArena.row(cell);
                var placement = cs.gridPlacement();
                int columnSpan = placement.columnSpan(), rowSpan = placement.rowSpan();
                boolean columnMeasured = needsGridContribution(template, true, column, columnSpan, definiteW, scrollX);
                boolean rowNeedsContent = needsGridContribution(template, false, row, rowSpan, definiteH, scrollY);
                // Mutable Java inputs must establish a fresh intrinsic baseline. Detached
                // children in fully predetermined tracks can defer measurement to assignment.
                if (!rowNeedsContent && (allocated || columnMeasured || child.hasDetachedAppliedSnapshot())) continue;
                float w = grid.spanSize(mark + column, columnSpan, extraGap);
                float h = fixedGridSpan(template, false, row, rowSpan, gap);
                int cellAxes = (definiteW || fixedGridTracks(template, true, column, columnSpan) ? DEFINITE_X : 0)
                        | (Float.isFinite(h) ? DEFINITE_Y : 0);
                long measured = measureGridChild(child, fallback, w, h, allocated || columnMeasured, cellAxes, style.align());
                if (!rowNeedsContent) continue;
                float childH = height(measured);
                if (cs.aspectRatio() > 0.0f && !cs.hasDefiniteHeight(definite(cellAxes, false))) {
                    float childW = childWidth(child, w, style.align(), width(measured), w, cellAxes);
                    if (cs.hasDefiniteWidth(definite(cellAxes, true))
                            || (style.align() == UiAlign.STRETCH && definite(cellAxes, true) && cs.widthPolicy() != UiSizingPolicy.FIT)) {
                        childH = cs.resolveHeight(Math.min(Math.max(0.0f, h - cs.marginY()),
                                ratioCross(childW, cs.aspectRatio(), true)), h, definite(cellAxes, false));
                    }
                }
                float contribution = childH + cs.marginY();
                if (rowSpan == 1) grid.contribute(rowStart + row, contribution);
                else gridPlacement.storeContribution(placementMark, index - 1, contribution);
            }
            for (int row = 0; row < rows; row++) grid.prepare(rowStart + row, template.row(row), definiteH, scrollY);
            if (spans) contributeGridSpans(node, placementMark, rowStart, columns, gap, false);
            float extentH = grid.solve(rowStart, rows, viewportH, gap, definiteH);
            if (!arrange) return size(extentW, extentH);
            // Track coordinates are shared by every item. The grid's justify aligns the
            // track group horizontally; item align controls both cell axes.
            float offset = justifyOffset(style.justify(), free);
            float actualW = extentW, actualH = extentH;
            index = 0;
            for (UiNode child : node.children()) {
                UiStyle cs = child.style();
                if (cs.absolute()) {
                    assignAbsolute(child, fallback, x, y, viewportW, viewportH,
                            measureChild(child, fallback, Flow.STACK, viewportW, viewportH, false, false, true, axes), axes);
                    continue;
                }
                int cell = gridPlacement.cell(placementMark, index++, columns);
                int column = UiGridPlacementArena.column(cell), row = UiGridPlacementArena.row(cell);
                var placement = cs.gridPlacement();
                int columnSpan = placement.columnSpan(), rowSpan = placement.rowSpan();
                float w = grid.spanSize(mark + column, columnSpan, extraGap);
                float h = grid.spanSize(rowStart + row, rowSpan, 0.0f);
                int cellAxes = (definiteW || fixedGridTracks(template, true, column, columnSpan) ? DEFINITE_X : 0)
                        | (definiteH || fixedGridTracks(template, false, row, rowSpan) ? DEFINITE_Y : 0);
                long measured = measureGridChild(child, fallback, w, h, true, cellAxes, style.align());
                float cw = childWidth(child, w, style.align(), width(measured), w, cellAxes);
                float ch = childHeight(child, h, style.align(), height(measured), h, cellAxes);
                int authored = explicitAxes(cs, cellAxes);
                int stretch = style.align() == UiAlign.STRETCH ? cellAxes & ~fitAxes(cs) : 0;
                int drive = authored != 0 ? authored : stretch == (DEFINITE_X | DEFINITE_Y) ? 0 : stretch;
                if (cs.aspectRatio() > 0.0f) {
                    long resolved = ratioBox(cs, cw, ch, w, h, cellAxes, drive,
                            Math.max(0.0f, w - cs.marginX()), Math.max(0.0f, h - cs.marginY()));
                    cw = width(resolved); ch = height(resolved);
                }
                float cx = offset + grid.start(mark + column) + column * extraGap;
                float cy = grid.start(rowStart + row);
                float left = alignedStart(cx + cs.marginLeft(), w - cs.marginX(), cw, style.align());
                float top = alignedStart(cy + cs.marginTop(), h - cs.marginY(), ch, style.align());
                assign(child, fallback, x + left, y + top, cw, ch, ratioAxes(cs, authored | stretch));
                actualW = Math.max(actualW, left + cw + cs.marginRight());
                actualH = Math.max(actualH, top + ch + cs.marginBottom());
            }
            return size(actualW, actualH);
        } finally {
            if (mark >= 0) grid.close(mark);
            if (placementMark >= 0) gridPlacement.close(placementMark);
        }
    }

    private void contributeGridSpans(UiNode node, int placementMark, int trackMark,
                                     int columns, float gap, boolean horizontal) {
        int index = 0;
        for (UiNode child : node.children()) {
            UiStyle style = child.style();
            if (style.absolute()) continue;
            var placement = style.gridPlacement();
            int span = horizontal ? placement.columnSpan() : placement.rowSpan();
            int item = index++;
            if (span == 1) continue;
            float contribution = gridPlacement.takeContribution(placementMark, item);
            if (contribution <= 0.0f) continue;
            int cell = gridPlacement.cell(placementMark, item, columns);
            int start = horizontal ? UiGridPlacementArena.column(cell) : UiGridPlacementArena.row(cell);
            grid.contributeSpan(trackMark + start, span, contribution, gap);
        }
    }

    private static UiGridTrack gridTrack(UiGridTemplate template, boolean horizontal, int index) {
        return horizontal ? template.columns().get(index) : template.row(index);
    }

    private static boolean needsGridContribution(UiGridTemplate template, boolean horizontal, int start,
                                                 int count, boolean definite, boolean scroll) {
        for (int i = start; i < start + count; i++) {
            UiGridTrack track = gridTrack(template, horizontal, i);
            if (!track.fixed() && (track.fraction() == 0.0f || !definite || scroll)) return true;
        }
        return false;
    }

    private static boolean fixedGridTracks(UiGridTemplate template, boolean horizontal, int start, int count) {
        for (int i = start; i < start + count; i++) {
            if (!gridTrack(template, horizontal, i).fixed()) return false;
        }
        return true;
    }

    private static float fixedGridSpan(UiGridTemplate template, boolean horizontal, int start, int count, float gap) {
        double extent = (double) gap * (count - 1);
        for (int i = start; i < start + count; i++) {
            UiGridTrack track = gridTrack(template, horizontal, i);
            if (!track.fixed()) return Float.POSITIVE_INFINITY;
            extent += track.min();
        }
        if (!(extent >= 0.0) || extent > Float.MAX_VALUE) throw new IllegalArgumentException("Invalid fixed grid span");
        return (float) extent;
    }

    private long measureGridChild(UiNode child, TextRenderer fallback, float w, float h,
                                  boolean allocated, int cellAxes, UiAlign align) {
        UiStyle style = child.style();
        int stretch = align == UiAlign.STRETCH ? cellAxes & ~fitAxes(style) : 0;
        return measure(child, fallback, Math.max(0.0f, w - style.marginX()),
                Math.max(0.0f, h - style.marginY()), allocated, stretch, w, h, cellAxes);
    }

    private void prepareFlexSlot(int slot, UiStyle style, boolean row, float viewportW, float viewportH,
                                 int axes, boolean growing) {
        float basis = flex.size(slot);
        float edge = growing ? Float.MAX_VALUE : 0.0f;
        float bound = row ? style.resolveWidth(edge, viewportW, definite(axes, true))
                : style.resolveHeight(edge, viewportH, definite(axes, false));
        double capacity = growing ? (double) bound - basis : (double) basis - Math.max(0.0f, bound);
        double weight = growing ? style.grow() : (double) style.shrink() * basis;
        flex.set(slot, basis, weight, Math.max(0.0, capacity));
    }

    private void assignLinear(UiNode node, TextRenderer fallbackTextRenderer,
                              float x, float y, float viewportW, float viewportH, Flow flow, int axes) {
        if (wrapsFlex(node, flow)) {
            assignWrappedLinear(node, fallbackTextRenderer, x, y, viewportW, viewportH, flow, axes);
            return;
        }
        boolean row = flow == Flow.ROW;
        boolean scrollX = scrollsX(node), scrollY = scrollsY(node);
        int flowCount = 0;
        for (UiNode child : node.children()) if (!child.style().absolute()) flowCount++;
        int mark = flex.open(flowCount);
        try {
            // Re-propose the allocated viewport to descendants before distributing their bases.
            // Keep the intrinsic measurement intact for any later parent allocation.
            double occupied = 0.0;
            float naturalCross = 0.0f;
            boolean ratioChildren = false;
            int slot = mark;
            for (UiNode child : node.children()) {
                UiStyle style = child.style();
                if (style.absolute()) continue;
                long measured = measureChild(child, fallbackTextRenderer, flow, viewportW, viewportH,
                        scrollX, scrollY, true, axes);
                float main = mainBasis(style, row, row ? viewportW : viewportH, axes,
                        row ? width(measured) : height(measured));
                float cross = row ? height(measured) : width(measured);
                ratioChildren |= row && wrapsAllocatedText(child);
                if (derivesCross(style, row, axes)) {
                    ratioChildren = true;
                    cross = ratioLinearCross(style, row, main, row ? viewportH : viewportW, row ? scrollY : scrollX, axes);
                }
                flex.prepare(slot++, main, cross);
                occupied += (double) main + (row ? style.marginX() : style.marginY());
                naturalCross = Math.max(naturalCross, cross + (row ? style.marginY() : style.marginX()));
            }
            float baseGap = flowCount > 1 ? node.style().gap() : 0.0f;
            occupied += (double) baseGap * Math.max(0, flowCount - 1);
            float naturalMain = (float) Math.max(0.0, occupied);
            if (!Float.isFinite(naturalMain) || !Float.isFinite(naturalCross)) {
                throw new IllegalArgumentException("Non-finite flow extent for UI node " + node.key());
            }
            float naturalW = row ? naturalMain : naturalCross;
            float naturalH = row ? naturalCross : naturalMain;
            node.state().setContentSize(naturalW, naturalH);
            float width = scrollX ? Math.max(viewportW, naturalW) : viewportW;
            float height = scrollY ? Math.max(viewportH, naturalH) : viewportH;
            double delta = (row ? width : height) - occupied;
            slot = mark;
            boolean growing = delta >= 0.0;
            for (UiNode child : node.children()) {
                UiStyle style = child.style();
                if (style.absolute()) continue;
                prepareFlexSlot(slot++, style, row, viewportW, viewportH, axes, growing);
            }
            float free = flex.solve(mark, flowCount, delta);
            if (ratioChildren) {
                naturalCross = 0.0f;
                slot = mark;
                for (UiNode child : node.children()) {
                    UiStyle style = child.style();
                    if (style.absolute()) continue;
                    float cross = derivesCross(style, row, axes)
                            ? ratioLinearCross(style, row, flex.size(slot), row ? viewportH : viewportW, row ? scrollY : scrollX, axes)
                            : row && wrapsAllocatedText(child)
                                ? textRowCross(child, fallbackTextRenderer, flex.size(slot), viewportH, axes)
                                : flex.crossSize(slot);
                    naturalCross = Math.max(naturalCross, cross + (row ? style.marginY() : style.marginX()));
                    slot++;
                }
                if (!Float.isFinite(naturalCross)) throw new IllegalArgumentException("Non-finite ratio cross extent");
                if (row) {
                    naturalH = naturalCross;
                    height = scrollY ? Math.max(viewportH, naturalH) : viewportH;
                } else {
                    naturalW = naturalCross;
                    width = scrollX ? Math.max(viewportW, naturalW) : viewportW;
                }
                node.state().setContentSize(naturalW, naturalH);
            }
            UiJustify justify = node.style().justify();
            float cursor = (row ? x : y) + justifyLeading(justify, free, flowCount);
            float gap = baseGap + justifyExtraGap(justify, free, flowCount);
            UiAlign containerAlign = node.style().align();
            slot = mark;
            for (UiNode child : node.children()) {
                UiStyle style = child.style();
                if (style.absolute()) {
                    assignAbsolute(child, fallbackTextRenderer, x, y, viewportW, viewportH,
                            measureChild(child, fallbackTextRenderer, flow, viewportW, viewportH, scrollX, scrollY, true, axes), axes);
                    continue;
                }
                float main = flex.size(slot);
                float crossBasis = flex.crossSize(slot++);
                UiAlign align = style.alignSelf() != null ? style.alignSelf() : containerAlign;
                boolean stretchCross = align == UiAlign.STRETCH && (row ? height == viewportH : width == viewportW);
                boolean definiteAllocation = row ? width == viewportW : height == viewportH;
                boolean ratioCross = derivesCross(style, row, axes);
                int childAxes = linearChildAxes(style, row, axes, definiteAllocation, stretchCross && !ratioCross);
                if (ratioCross && definite(childAxes, row)) childAxes = ratioAxes(style, childAxes);
                if (row) {
                    if (!ratioCross && wrapsAllocatedText(child)) {
                        crossBasis = textRowCross(child, fallbackTextRenderer, main, viewportH, axes);
                    }
                    float cross = ratioCross
                            ? ratioLinearCross(style, true, main, viewportH, scrollY, axes)
                            : childHeight(child, height, align, crossBasis, viewportH, axes);
                    assign(child, fallbackTextRenderer, cursor + style.marginLeft(),
                            alignedStart(y + style.marginTop(), height - style.marginY(), cross, align), main, cross, childAxes);
                    cursor += main + style.marginX() + gap;
                } else {
                    float cross = ratioCross
                            ? ratioLinearCross(style, false, main, viewportW, scrollX, axes)
                            : childWidth(child, width, align, crossBasis, viewportW, axes);
                    assign(child, fallbackTextRenderer,
                            alignedStart(x + style.marginLeft(), width - style.marginX(), cross, align),
                            cursor + style.marginTop(), cross, main, childAxes);
                    cursor += main + style.marginY() + gap;
                }
            }
        } finally {
            flex.close(mark);
        }
    }

    private void assignWrappedLinear(UiNode node, TextRenderer fallbackTextRenderer,
                                     float x, float y, float viewportW, float viewportH, Flow flow, int axes) {
        boolean row = flow == Flow.ROW;
        UiStyle container = node.style();
        boolean scrollX = scrollsX(node), scrollY = scrollsY(node);
        float gap = container.gap(), lineGap = container.lineGap();
        var children = node.children();
        int flowCount = 0;
        for (UiNode child : children) if (!child.style().absolute()) flowCount++;
        int mark = flex.open(flowCount);
        int lineMark = wrapLines.open(flowCount);
        try {
            float capacity = row ? viewportW : viewportH;
            boolean bounded = Float.isFinite(capacity);
            float lineMain = 0.0f, lineCross = 0.0f;
            int lineStart = 0, lineCount = 0, lines = 0, flowIndex = 0;
            float maxLineMain = 0.0f;
            boolean ratioChildren = false;
            for (UiNode child : children) {
                UiStyle style = child.style();
                if (style.absolute()) continue;
                long measured = measureChild(child, fallbackTextRenderer, flow, viewportW, viewportH,
                        scrollX, scrollY, true, axes);
                float main = mainBasis(style, row, row ? viewportW : viewportH, axes,
                        row ? width(measured) : height(measured));
                float cross = row ? height(measured) : width(measured);
                ratioChildren |= row && wrapsAllocatedText(child);
                if (derivesCross(style, row, axes)) {
                    ratioChildren = true;
                    cross = ratioLinearCross(style, row, main, row ? viewportH : viewportW,
                            row ? scrollY : scrollX, axes);
                }
                flex.prepare(mark + flowIndex, main, cross);
                float outerMain = main + (row ? style.marginX() : style.marginY());
                float outerCross = cross + (row ? style.marginY() : style.marginX());
                if (lineCount > 0 && bounded && (double) lineMain + gap + outerMain > capacity) {
                    wrapLines.line(lineMark + lines, lineStart, lineCount, lineMain, lineCross);
                    maxLineMain = Math.max(maxLineMain, lineMain);
                    lines++;
                    lineStart = flowIndex;
                    lineCount = 1;
                    lineMain = outerMain;
                    lineCross = outerCross;
                } else {
                    if (lineCount > 0) lineMain += gap;
                    lineMain += outerMain;
                    lineCross = Math.max(lineCross, outerCross);
                    lineCount++;
                }
                flowIndex++;
            }
            if (lineCount > 0) {
                wrapLines.line(lineMark + lines, lineStart, lineCount, lineMain, lineCross);
                maxLineMain = Math.max(maxLineMain, lineMain);
                lines++;
            }
            float naturalMain = maxLineMain;
            float targetMain = row ? (scrollX ? Math.max(viewportW, naturalMain) : viewportW)
                    : (scrollY ? Math.max(viewportH, naturalMain) : viewportH);
            int childPos = 0;
            for (int line = 0; line < lines; line++) {
                int lineSlot = lineMark + line;
                int start = wrapLines.start(lineSlot), count = wrapLines.count(lineSlot);
                double delta = (double) targetMain - wrapLines.main(lineSlot);
                boolean growing = delta >= 0.0;
                for (int i = 0; i < count; i++) {
                    childPos = nextFlowChild(children, childPos);
                    UiNode child = children.get(childPos++);
                    prepareFlexSlot(mark + start + i, child.style(), row, viewportW, viewportH, axes, growing);
                }
                float free = flex.solve(mark + start, count, delta);
                wrapLines.free(lineSlot, free);
            }
            if (ratioChildren) {
                childPos = 0;
                for (int line = 0; line < lines; line++) {
                    int lineSlot = lineMark + line;
                    int start = wrapLines.start(lineSlot), count = wrapLines.count(lineSlot);
                    float lineCrossFinal = 0.0f;
                    for (int i = 0; i < count; i++) {
                        childPos = nextFlowChild(children, childPos);
                        UiNode child = children.get(childPos++);
                        UiStyle style = child.style();
                        int slot = mark + start + i;
                        float cross = derivesCross(style, row, axes)
                                ? ratioLinearCross(style, row, flex.size(slot),
                                row ? viewportH : viewportW, row ? scrollY : scrollX, axes)
                                : row && wrapsAllocatedText(child)
                                    ? textRowCross(child, fallbackTextRenderer, flex.size(slot), viewportH, axes)
                                    : flex.crossSize(slot);
                        lineCrossFinal = Math.max(lineCrossFinal, cross + (row ? style.marginY() : style.marginX()));
                    }
                    wrapLines.cross(lineSlot, lineCrossFinal);
                }
            }
            double totalCross = 0.0;
            for (int line = 0; line < lines; line++) {
                if (line > 0) totalCross += lineGap;
                totalCross += wrapLines.cross(lineMark + line);
            }
            float naturalW = row ? naturalMain : (float) totalCross;
            float naturalH = row ? (float) totalCross : naturalMain;
            if (!Float.isFinite(naturalW) || !Float.isFinite(naturalH))
                throw new IllegalArgumentException("Non-finite flow extent for UI node " + node.key());
            node.state().setContentSize(naturalW, naturalH);
            float width = scrollX ? Math.max(viewportW, naturalW) : viewportW;
            float height = scrollY ? Math.max(viewportH, naturalH) : viewportH;
            float freeCross = Math.max(0.0f, (row ? height : width) - (float) totalCross);
            float crossOffset = 0.0f, extraPerLine = 0.0f, extraLineGap = 0.0f;
            switch (container.alignContent()) {
                case CENTER -> crossOffset = freeCross * 0.5f;
                case END -> crossOffset = freeCross;
                case STRETCH -> { if (lines > 0 && freeCross > 0.0f) extraPerLine = freeCross / lines; }
                case BETWEEN -> { if (lines > 1 && freeCross > 0.0f) extraLineGap = freeCross / (lines - 1); }
                case AROUND -> {
                    if (lines > 0 && freeCross > 0.0f) {
                        crossOffset = freeCross / (2.0f * lines);
                        extraLineGap = freeCross / lines;
                    }
                }
                case EVENLY -> {
                    if (lines > 0 && freeCross > 0.0f) {
                        crossOffset = freeCross / (lines + 1.0f);
                        extraLineGap = freeCross / (lines + 1.0f);
                    }
                }
                default -> { }
            }
            float crossCursor = (row ? y : x) + crossOffset;
            for (int line = 0; line < lines; line++) {
                int lineSlot = lineMark + line;
                wrapLines.position(lineSlot, crossCursor);
                crossCursor += wrapLines.cross(lineSlot) + extraPerLine + lineGap + extraLineGap;
            }
            UiJustify justify = container.justify();
            UiAlign containerAlign = container.align();
            boolean crossFitsViewport = row ? height == viewportH : width == viewportW;
            boolean definiteMainAllocation = row ? targetMain == viewportW : targetMain == viewportH;
            int lineCursor = 0;
            flowIndex = 0;
            float cursor = 0.0f, step = gap;
            for (UiNode child : children) {
                UiStyle style = child.style();
                if (style.absolute()) {
                    assignAbsolute(child, fallbackTextRenderer, x, y, viewportW, viewportH,
                            measureChild(child, fallbackTextRenderer, flow, viewportW, viewportH,
                                    scrollX, scrollY, true, axes), axes);
                    continue;
                }
                while (lineCursor + 1 < lines
                        && flowIndex >= wrapLines.start(lineMark + lineCursor) + wrapLines.count(lineMark + lineCursor)) {
                    lineCursor++;
                }
                int lineSlot = lineMark + lineCursor;
                int start = wrapLines.start(lineSlot), count = wrapLines.count(lineSlot);
                if (flowIndex == start) {
                    float free = wrapLines.free(lineSlot);
                    cursor = (row ? x : y) + justifyLeading(justify, free, count);
                    step = gap + justifyExtraGap(justify, free, count);
                }
                int slot = mark + flowIndex;
                float main = flex.size(slot);
                float crossBasis = flex.crossSize(slot);
                float effectiveCross = wrapLines.cross(lineSlot) + extraPerLine;
                float linePosition = wrapLines.position(lineSlot);
                UiAlign align = style.alignSelf() != null ? style.alignSelf() : containerAlign;
                boolean stretchCross = align == UiAlign.STRETCH && crossFitsViewport;
                boolean ratioCross = derivesCross(style, row, axes);
                int childAxes = linearChildAxes(style, row, axes, definiteMainAllocation, stretchCross && !ratioCross);
                if (ratioCross && definite(childAxes, row)) childAxes = ratioAxes(style, childAxes);
                if (row) {
                    if (!ratioCross && wrapsAllocatedText(child)) {
                        crossBasis = textRowCross(child, fallbackTextRenderer, main, viewportH, axes);
                    }
                    float cross = ratioCross
                            ? ratioLinearCross(style, true, main, viewportH, scrollY, axes)
                            : childHeight(child, effectiveCross, align, crossBasis, viewportH, axes);
                    assign(child, fallbackTextRenderer, cursor + style.marginLeft(),
                            alignedStart(linePosition + style.marginTop(), effectiveCross - style.marginY(), cross, align),
                            main, cross, childAxes);
                    cursor += main + style.marginX() + step;
                } else {
                    float cross = ratioCross
                            ? ratioLinearCross(style, false, main, viewportW, scrollX, axes)
                            : childWidth(child, effectiveCross, align, crossBasis, viewportW, axes);
                    assign(child, fallbackTextRenderer,
                            alignedStart(linePosition + style.marginLeft(), effectiveCross - style.marginX(), cross, align),
                            cursor + style.marginTop(), cross, main, childAxes);
                    cursor += main + style.marginY() + step;
                }
                flowIndex++;
            }
        } finally {
            wrapLines.close(lineMark);
            flex.close(mark);
        }
    }

    private static int nextFlowChild(java.util.List<UiNode> children, int index) {
        while (children.get(index).style().absolute()) index++;
        return index;
    }

    private static boolean isDepthStack(UiNode node) {
        return node != null && node.type() == UiNodeType.STACK && node.props().bool("depthStack", false);
    }

    private static float depthExtent(UiNode node, String key, float fallback) {
        if (!(node.props().get(key) instanceof Number number)) return fallback;
        float value = number.floatValue();
        return Float.isFinite(value) ? Math.max(0.0f, value) : fallback;
    }

    private void addUnstableLayoutInput(UiNode node) {
        if (unstableInputs == null) unstableInputs = new ArrayList<>();
        if (!unstableInputs.contains(node)) unstableInputs.add(node);
    }

    private void markDepthMotionActive(UiNode node) {
        node.state().markLayoutMotionActive();
        addUnstableLayoutInput(node);
    }

    private static long depthDurationMs(UiNode node) {
        float value = depthExtent(node, "depthDurationMs", 400.0f);
        return (long) Math.min(60000.0f, Math.round(value));
    }

    private static EasingCurve depthCurve(UiNode node) {
        Object raw = node.props().get("depthEasing");
        return UiEasing.parse(raw instanceof String value ? value : null).curve();
    }

    private float depthTopDistance(UiNode stack, UiNode item, float target, long durationMs, EasingCurve curve) {
        long duration = item.environment(UiEnvironment.REDUCED_MOTION) ? 0L : durationMs;
        float value = item.state().layoutMotion("depth:top", target, duration, curve, layoutNowNanos);
        if (Math.abs(value - target) > 1e-4f) markDepthMotionActive(stack);
        return value;
    }

    private long measureDepthItem(UiNode child, TextRenderer fallback, float innerW,
                                  float innerH, boolean allocated, int axes) {
        return measureChild(child, fallback, Flow.COLUMN, innerW, innerH, false, false, allocated, axes);
    }

    private static float clamp01Depth(float value) {
        return Math.max(0.0f, Math.min(1.0f, Float.isFinite(value) ? value : 0.0f));
    }

    private record DepthMetrics(float[] natural, float[] distances, float totalHeight, float contentWidth) { }

    private DepthMetrics depthMetrics(UiNode node, TextRenderer fallback, float innerW, float innerH,
                                      boolean allocated, int axes) {
        int count = node.children().size();
        float[] natural = new float[count];
        float[] distances = new float[count];
        float contentW = 0.0f;
        for (int i = 0; i < count; i++) {
            UiNode child = node.children().get(i);
            long measured = measureDepthItem(child, fallback, innerW, innerH, allocated, axes);
            natural[i] = height(measured);
            contentW = Math.max(contentW, width(measured));
        }
        float gap = depthExtent(node, "depthGap", 12.0f);
        float peek = depthExtent(node, "depthPeek", 12.0f);
        float corner = depthExtent(node, "depthCornerRadius", 0.0f);
        float expand = clamp01Depth(UiReactiveVisual.target(node, "depthExpanded"));
        long duration = depthDurationMs(node);
        EasingCurve curve = depthCurve(node);
        float targetTotal = 0.0f;
        if (count > 0) {
            int last = count - 1;
            float[] collapsedDistances = new float[count];
            float[] expandedDistances = new float[count];
            float[] targetDistances = new float[count];
            collapsedDistances[last] = natural[last];
            expandedDistances[last] = natural[last];
            for (int i = last - 1; i >= 0; i--) {
                collapsedDistances[i] = Math.max(collapsedDistances[i + 1] + peek, natural[i] + corner);
                expandedDistances[i] = expandedDistances[i + 1] + natural[i] + gap;
            }
            for (int i = 0; i < count; i++) {
                targetDistances[i] = collapsedDistances[i]
                        + (expandedDistances[i] - collapsedDistances[i]) * expand;
            }
            targetTotal = targetDistances[0];
            for (int i = 0; i < count; i++) {
                distances[i] = depthTopDistance(node, node.children().get(i), targetDistances[i], duration, curve);
            }
        }
        return new DepthMetrics(natural, distances, targetTotal, contentW);
    }

    private long measureDepthStack(UiNode node, TextRenderer fallback, float innerW, float innerH,
                                   boolean allocated, int axes) {
        if (node.children().isEmpty()) return size(0.0f, 0.0f);
        DepthMetrics metrics = depthMetrics(node, fallback, innerW, innerH, allocated, axes);
        return size(metrics.contentWidth(), metrics.totalHeight());
    }

    private void assignDepthStack(UiNode node, TextRenderer fallback, float x, float y,
                                  float viewportW, float viewportH, int axes) {
        int count = node.children().size();
        if (count == 0) {
            node.state().setContentSize(0.0f, 0.0f);
            return;
        }
        DepthMetrics metrics = depthMetrics(node, fallback, viewportW, viewportH, true, axes);
        float contentBottom = y + viewportH;
        int childAxes = axes | DEFINITE_X | DEFINITE_Y;
        for (int i = count - 1; i >= 0; i--) {
            UiNode child = node.children().get(i);
            float top = contentBottom - metrics.distances()[i];
            assign(child, fallback, x, top, viewportW, metrics.natural()[i], childAxes);
        }
        node.state().setContentSize(viewportW, metrics.totalHeight());
    }

    private void assignStack(UiNode node, TextRenderer fallbackTextRenderer, float x, float y,
                             float viewportW, float viewportH, boolean container, int axes) {
        if (node.children().isEmpty()) {
            if (container) node.state().setContentSize(0.0f, 0.0f);
            return;
        }
        boolean scrollX = scrollsX(node), scrollY = scrollsY(node);
        long natural = measureChildren(node, fallbackTextRenderer, Flow.STACK, viewportW, viewportH, true, axes);
        if (container) node.state().setContentSize(width(natural), height(natural));
        float width = scrollX ? Math.max(viewportW, width(natural)) : viewportW;
        float height = scrollY ? Math.max(viewportH, height(natural)) : viewportH;
        for (UiNode child : node.children()) {
            UiStyle style = child.style();
            long measured = measureChild(child, fallbackTextRenderer, Flow.STACK, viewportW, viewportH,
                    scrollX, scrollY, true, axes);
            if (style.absolute()) {
                assignAbsolute(child, fallbackTextRenderer, x, y, viewportW, viewportH, measured, axes);
                continue;
            }
            float childW = childWidth(child, width, node.style().align(), width(measured), viewportW, axes);
            float childH = style.resolveHeight(Math.min(Math.max(0.0f, height - style.marginY()), height(measured)), viewportH, definite(axes, false));
            int authored = explicitAxes(style, axes);
            int stretch = node.style().align() == UiAlign.STRETCH && width == viewportW ? axes & DEFINITE_X & ~fitAxes(style) : 0;
            int drive = authored != 0 ? authored : stretch;
            if (style.aspectRatio() > 0.0f) {
                long resolved = ratioBox(style, childW, childH, viewportW, viewportH, axes, drive,
                        Math.max(0.0f, width - style.marginX()), Math.max(0.0f, height - style.marginY()));
                childW = width(resolved);
                childH = height(resolved);
            }
            float childX = alignedStart(x + style.marginLeft(), width - style.marginX(), childW, node.style().align());
            float childY = stackedY(node.style().justify(), y + style.marginTop(), height - style.marginY(), childH);
            int childAxes = ratioAxes(style, authored | stretch);
            assign(child, fallbackTextRenderer, childX, childY, childW, childH, childAxes);
        }
    }

    private void assignAbsolute(UiNode child,
                                TextRenderer fallbackTextRenderer,
                                float x,
                                float y,
                                float width,
                                float height, long measured, int axes) {
        UiStyle style = child.style();
        Float left = style.offsetX();
        Float top = style.offsetY();
        Float right = style.offsetRight();
        Float bottom = style.offsetBottom();

        float horizontalInsets = style.marginX()
                + (left != null ? left : 0.0f)
                + (right != null ? right : 0.0f);
        float verticalInsets = style.marginY()
                + (top != null ? top : 0.0f)
                + (bottom != null ? bottom : 0.0f);

        float childW;
        if (style.hasDefiniteWidth(definite(axes, true))) {
            childW = style.resolveWidth(width(measured), width, definite(axes, true));
        } else if (left != null && right != null) {
            childW = style.resolveWidth(Math.max(0.0f, width - horizontalInsets), width, definite(axes, true));
        } else {
            childW = style.resolveWidth(Math.min(Math.max(0.0f, width - style.marginX()), width(measured)), width, definite(axes, true));
        }

        float childH;
        if (style.hasDefiniteHeight(definite(axes, false))) {
            childH = style.resolveHeight(height(measured), height, definite(axes, false));
        } else if (top != null && bottom != null) {
            childH = style.resolveHeight(Math.max(0.0f, height - verticalInsets), height, definite(axes, false));
        } else {
            childH = style.resolveHeight(Math.min(Math.max(0.0f, height - style.marginY()), height(measured)), height, definite(axes, false));
        }

        int childAxes = explicitAxes(style, axes);
        if (left != null && right != null) childAxes |= axes & DEFINITE_X;
        if (top != null && bottom != null) childAxes |= axes & DEFINITE_Y;
        if (style.aspectRatio() > 0.0f) {
            long resolved = ratioBox(style, childW, childH, width, height, axes, childAxes,
                    Math.max(0.0f, width - horizontalInsets), Math.max(0.0f, height - verticalInsets));
            childW = width(resolved);
            childH = height(resolved);
        }
        float childX = left != null
                ? x + style.marginLeft() + left
                : right != null
                ? x + width - style.marginRight() - right - childW
                : x + style.marginLeft();
        float childY = top != null
                ? y + style.marginTop() + top
                : bottom != null
                ? y + height - style.marginBottom() - bottom - childH
                : y + style.marginTop();

        assign(child, fallbackTextRenderer, childX, childY, childW, childH, ratioAxes(style, childAxes));
    }

    private enum Flow {
        ROW,
        COLUMN,
        STACK,
        GRID
    }
}
