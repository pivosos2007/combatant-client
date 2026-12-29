/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiOverflow;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.util.logging.DebugLog;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Live runtime node produced by reconciliation.
 *
 * <p>Unlike {@link UiNodeSpec}, this object stores mutable state: bounds,
 * parent/children links, hover/focus/scroll state, animations, measured size,
 * and local error text.</p>
 */
// TODO: Retain component identity, resolved properties and runtime-owned interaction state independently of declarative specifications. Preserve compatible state across reconciliation and expose the effective layout/render geometry to controls.
public final class UiNode {
    private static final AtomicLong NEXT_RUNTIME_ID = new AtomicLong(1L);

    private final long runtimeId;
    private final String key;
    private final UiNodeType type;
    private List<UiComponentIdentity> componentIdentities;
    private UiEnvironment environment = UiEnvironment.EMPTY;
    private int environmentReads;
    private long environmentRevision;

    /** Owner-thread native read. Dependencies are retained conservatively for this node's lifetime. */
    public <T> T environment(UiEnvironment.Key<T> key) {
        T value = environment.get(key);
        environmentReads |= key.bit();
        return value;
    }

    public long environmentRevision() { return environmentRevision; }

    UiEnvironment effectiveEnvironment() { return environment; }

    /** Owner commit only. A forced traversal initializes newly mounted native nodes. */
    public int refreshEnvironmentTree(UiEnvironment inherited, boolean force) {
        int effects = 0;
        UiEnvironment next = inherited;
        for (int i = 0; i < componentIdentities.size(); i++) {
            UiComponentIdentity identity = componentIdentities.get(i);
            effects |= identity.refreshEnvironment(next);
            next = identity.effectiveEnvironment();
        }
        int changed = environment.changedKeys(next);
        environment = next;
        if (changed != 0) {
            environmentRevision++;
            effects |= UiEnvironment.effects(changed & environmentReads);
        }
        if ((effects & UiEnvironment.LAYOUT) != 0) invalidateLayout();
        if (force || changed != 0) {
            for (int i = 0; i < children.size(); i++) {
                effects |= children.get(i).refreshEnvironmentTree(next, force);
            }
        }
        return effects;
    }

    private final String siblingKey;
    private final UiState state = new UiState(this);
    private final ObjectArrayList<UiNode> children = new ObjectArrayList<>();
    private UiProps props;
    private boolean runtimePropsPrepared;
    private boolean lastPatchChangedLayout;
    private UiStyle style;
    private int scrollAxes;
    private boolean scrollRelevant = true;
    private boolean scrollChildRelevant = true;
    private String styleClass;
    private Map<String, String> events = Map.of();
    private Map<String, Object> metadata = Map.of();
    private UiBounds bounds = UiBounds.ZERO;
    private UiNode parent;
    private String lastError;
    private float measuredWidth;
    private float measuredHeight;
    private float measuredContentWidth, measuredContentHeight;
    private float measuredProposalWidth = Float.NaN, measuredProposalHeight = Float.NaN;
    private long measuredMinimums;
    private int measuredDefiniteAxes;
    private AllocationMeasurement allocationMeasurement;
    private PreparedText intrinsicText, allocatedText, publishedText;
    private TextRenderer publishedTextFallback;

    /** Immutable request/result pair. The request's renderer is borrowed on the UI owner thread. */
    public record PreparedText(UiTextRenderer.LayoutRequest request, UiTextRenderer.TextLayout layout) { }

    /** Layout owner only. A constrained probe never replaces the published paint result. */
    public PreparedText measureText(UiTextRenderer renderer, TextRenderer fallback, float contentWidth,
                                    boolean allocated) {
        if (type != UiNodeType.TEXT) throw new IllegalStateException("Expected a text node");
        UiStyle effective = style;
        String backend = props.string("textBackend", props.string("backend", style.textBackend()));
        if (!java.util.Objects.equals(backend, style.textBackend())) {
            effective = UiStyle.builder(style).textBackend(backend).build();
        }
        var request = renderer.request(fallback, props.string("text", ""), effective, contentWidth,
                environment(UiEnvironment.LOCALE), environment(UiEnvironment.TYPOGRAPHY));
        PreparedText result = allocated ? allocatedText : intrinsicText;
        if (result == null || !result.request().equals(request)) {
            PreparedText other = allocated ? intrinsicText : allocatedText;
            if (other != null && other.request().equals(request)) result = other;
            else if (publishedText != null && publishedText.request().equals(request)) result = publishedText;
            else result = new PreparedText(request, renderer.layout(request));
        }
        if (allocated) allocatedText = result;
        else intrinsicText = result;
        return result;
    }

    /** Publishes only the actual assigned content width, not an intrinsic or flex/grid probe. */
    public void publishPreparedText(UiTextRenderer renderer, TextRenderer fallback, float contentWidth) {
        publishedText = measureText(renderer, fallback, contentWidth, true);
        publishedTextFallback = fallback;
    }

    /** Returns null while layout is dirty or the borrowed font generation is no longer current.
     * Paint must use a separate request for morphing font sizes or vector text. */
    public PreparedText preparedText() {
        if (publishedText == null || measureDirty() || assignmentDirty()
                || publishedText.request().fontGeneration() != Fonts.generation()) return null;
        return publishedText;
    }

    /** As {@link #preparedText()}, additionally requiring the same authored fallback renderer. */
    public PreparedText preparedText(TextRenderer fallback) {
        if (publishedTextFallback != fallback) return null;
        return preparedText();
    }

    private static final class AllocationMeasurement {
        float width = Float.NaN, height;
        long size, minimums;
        int axes;
    }
    private UiNodeSpec appliedSnapshot;
    private static final int MEASURE_DIRTY = 1, ASSIGN_DIRTY = 2;
    private int layoutDirty = MEASURE_DIRTY | ASSIGN_DIRTY;
    private int assignedDefiniteAxes = -1;
    // Only semantic roots remember their last completed layout assignment, not paint overrides.
    private UiBounds componentLayoutBounds;

    /** Geometry inputs changed on the owner thread; ancestors may depend on the result. */
    public void invalidateLayout() { invalidateLayout(MEASURE_DIRTY | ASSIGN_DIRTY); }

    public void invalidateAssignment() {
        // Repeated paint corrections before the next layout need not revisit dirty ancestors.
        for (UiNode node = this; node != null && !node.assignmentDirty(); node = node.parent) {
            node.layoutDirty |= ASSIGN_DIRTY;
        }
    }

    private void invalidateLayout(int flags) {
        for (UiNode node = this; node != null; node = node.parent) {
            node.layoutDirty |= flags;
            if ((flags & MEASURE_DIRTY) != 0) node.invalidateAllocationMeasurement();
        }
    }

    public boolean measureDirty() { return (layoutDirty & MEASURE_DIRTY) != 0; }
    public boolean assignmentDirty() { return (layoutDirty & ASSIGN_DIRTY) != 0; }
    /** True only for a clean measurement made under the same effective border-box limits. */
    public boolean hasMeasurementFor(float maxWidth, float maxHeight, long minimums, int axes) {
        return !measureDirty() && measuredProposalWidth == maxWidth && measuredProposalHeight == maxHeight
                && measuredMinimums == minimums && measuredDefiniteAxes == axes;
    }

    public float measuredContentWidth() { return measuredContentWidth; }
    public float measuredContentHeight() { return measuredContentHeight; }

    /** True when the intrinsic result has an established proposal. */
    public boolean hasIntrinsicMeasurement() {
        return !measureDirty() && !Float.isNaN(measuredProposalWidth);
    }

    /** Packed nonnegative float dimensions, or -1 when the allocation proposal is not cached. */
    public long allocationMeasurement(float width, float height, long minimums, int axes) {
        AllocationMeasurement cached = allocationMeasurement;
        return !measureDirty() && cached != null && cached.width == width && cached.height == height
                && cached.minimums == minimums && cached.axes == axes
                ? cached.size : -1L;
    }

    /** Layout owner only. A constrained result must not replace the parent-facing intrinsic basis. */
    public void cacheAllocationMeasurement(float width, float height, long minimums, int axes, long size) {
        if (allocationMeasurement == null) allocationMeasurement = new AllocationMeasurement();
        allocationMeasurement.width = width;
        allocationMeasurement.height = height;
        allocationMeasurement.minimums = minimums;
        allocationMeasurement.axes = axes;
        allocationMeasurement.size = size;
    }

    private void invalidateAllocationMeasurement() {
        if (allocationMeasurement != null) allocationMeasurement.width = Float.NaN;
    }

    public void finishMeasurement() {
        invalidateAllocationMeasurement();
        measuredProposalWidth = measuredProposalHeight = Float.NaN;
        layoutDirty &= ~MEASURE_DIRTY;
    }

    /** Retains the raw intrinsic content extent independently of the arranged viewport extent. */
    public void finishMeasurement(float maxWidth, float maxHeight, long minimums, int axes,
                                  float contentWidth, float contentHeight) {
        finishMeasurement();
        measuredProposalWidth = maxWidth;
        measuredProposalHeight = maxHeight;
        measuredMinimums = minimums;
        measuredDefiniteAxes = axes;
        measuredContentWidth = contentWidth;
        measuredContentHeight = contentHeight;
        invalidateAssignment();
    }

    public boolean hasAssignedDefiniteAxes(int axes) { return assignedDefiniteAxes == axes; }

    public void finishAssignment(int axes) {
        assignedDefiniteAxes = axes;
        layoutDirty &= ~ASSIGN_DIRTY;
        refreshScrollRelevant();
        if (!componentIdentities.isEmpty()) {
            componentLayoutBounds = bounds;
            var snapshot = geometrySnapshot();
            for (int i = 0; i < componentIdentities.size(); i++)
                componentIdentities.get(i).acceptLayoutGeometry(runtimeId, snapshot);
        }
    }

    private static boolean scrollsX(UiNode node) {
        UiOverflow overflow = node.style().overflow();
        return overflow == UiOverflow.SCROLL_X || overflow == UiOverflow.SCROLL
                || (node.type() == UiNodeType.SCROLL && overflow != UiOverflow.SCROLL_Y);
    }

    private static boolean scrollsY(UiNode node) {
        UiOverflow overflow = node.style().overflow();
        return overflow == UiOverflow.SCROLL_Y || overflow == UiOverflow.SCROLL
                || (node.type() == UiNodeType.SCROLL && overflow != UiOverflow.SCROLL_X);
    }

    private static boolean finite(float value) {
        return Float.isFinite(value);
    }

    /** Captures committed logical geometry for component observables; invalid assignments stay unavailable. */
    private UiGeometrySnapshot geometrySnapshot() {
        UiBounds document = componentLayoutBounds;
        if (document == null || !finite(document.x()) || !finite(document.y())
                || !finite(document.width()) || !finite(document.height())
                || document.width() < 0.0f || document.height() < 0.0f) return null;
        UiStyle style = this.style;
        float left = style.paddingLeft(), top = style.paddingTop();
        float right = style.paddingRight(), bottom = style.paddingBottom();
        float contentWidth = Math.max(0.0f, document.width() - left - right);
        float contentHeight = Math.max(0.0f, document.height() - top - bottom);
        float contentX = document.x() + left;
        float contentY = document.y() + top;
        UiBounds parent = document;
        if (parent != null && this.parent != null) {
            UiBounds outer = this.parent.bounds();
            if (!finite(outer.x()) || !finite(outer.y())) return null;
            parent = new UiBounds(document.x() - outer.x(), document.y() - outer.y(),
                    document.width(), document.height());
        }
        boolean sx = scrollsX(this), sy = scrollsY(this);
        float scrollX = state.scrollX(), scrollY = state.scrollY();
        float extentWidth = state.contentWidth(), extentHeight = state.contentHeight();
        float maxX = sx ? Math.max(0.0f, extentWidth - contentWidth) : 0.0f;
        float maxY = sy ? Math.max(0.0f, extentHeight - contentHeight) : 0.0f;
        if (!finite(left) || !finite(top) || !finite(right) || !finite(bottom)
                || !finite(contentWidth) || !finite(contentHeight) || !finite(contentX) || !finite(contentY)
                || !finite(parent.x()) || !finite(parent.y()) || !finite(scrollX) || !finite(scrollY)
                || !finite(extentWidth) || !finite(extentHeight) || !finite(maxX) || !finite(maxY)) return null;
        return new UiGeometrySnapshot(document, parent,
                new UiBounds(contentX, contentY, contentWidth, contentHeight),
                left, top, right, bottom, sx, sy, scrollX, scrollY, maxX, maxY, extentWidth, extentHeight);
    }

    public void finishAssignment() { finishAssignment(-1); }

    /** Layout-owned write; external bounds overrides must use setBounds. */
    public void applyLayoutBounds(UiBounds bounds) { this.bounds = bounds; }

    /** Only detached authored snapshots permit incremental comparison against prior values. */
    public boolean hasDetachedAppliedSnapshot() { return appliedSnapshot != null; }

    public boolean hasAppliedSnapshot(UiNodeSpec spec) {
        return spec != null && spec.isDetachedSnapshot() && appliedSnapshot == spec;
    }

    /** Before-image of reconciliation-owned fields, valid only during an owner-thread transaction.
     * Live props storage and interaction objects are retained by reference, not reconstructed.
     */
    public static final class ReconcileState {
        private final UiNode node;
        private final UiProps props;
        private final boolean runtimePropsPrepared;
        private final UiStyle style;
        private final String styleClass;
        private final Map<String, String> events;
        private final Map<String, Object> metadata;
        private final UiNodeSpec snapshot;
        private final UiNode parent;
        private final List<UiNode> children;
        private final int flags;

        private ReconcileState(UiNode node) {
            this.node = node;
            props = node.props;
            runtimePropsPrepared = node.runtimePropsPrepared;
            style = node.style;
            styleClass = node.styleClass;
            events = node.events;
            metadata = node.metadata;
            snapshot = node.appliedSnapshot;
            parent = node.parent;
            children = node.children.isEmpty() ? List.of() : new ObjectArrayList<>(node.children);
            flags = node.state.reconcileFlags();
        }

        public void restore() {
            node.props = props;
            node.runtimePropsPrepared = runtimePropsPrepared;
            node.style = style;
            node.refreshScrollAxes();
            node.styleClass = styleClass;
            node.events = events;
            node.metadata = metadata;
            node.appliedSnapshot = snapshot;
            node.parent = parent;
            node.children.clear();
            node.children.addAll(children);
            node.state.restoreReconcileFlags(flags);
        }
    }

    public ReconcileState captureReconcileState() {
        return new ReconcileState(this);
    }

    /** Called only after this node and its children have reconciled successfully. */
    public void markAppliedSnapshot(UiNodeSpec spec) {
        appliedSnapshot = spec.isDetachedSnapshot() ? spec : null;
    }

    private UiNode(String key, UiNodeType type, List<UiComponentIdentity> previousComponents) {
        this.runtimeId = NEXT_RUNTIME_ID.getAndIncrement();
        this.key = key != null ? key : "";
        this.type = type != null ? type : UiNodeType.PANEL;
        this.siblingKey = UiComponentIdentity.siblingKey(this.key);
        this.componentIdentities = UiComponentIdentity.reconcile(this.key, previousComponents);
    }

    public static UiNode create(UiNodeSpec spec) {
        return create(spec, null);
    }

    /** Reconciliation-only replacement; retains compatible logical identities, not native state. */
    public static UiNode create(UiNodeSpec spec, UiNode previousComponentRoot) {
        UiNode node = new UiNode(spec.key(), spec.type(),
                previousComponentRoot == null ? List.of() : previousComponentRoot.componentIdentities);
        node.updateFromSpec(spec);
        // The queue visits only identities on the new root. A retained outer component
        // must keep its scoped output even when the inner semantic suffix is replaced.
        if (previousComponentRoot != null && !node.componentIdentities.isEmpty())
            UiComponentPublicationQueue.preserveScopedOutputs(node, previousComponentRoot.props);
        return node;
    }

    public static UiNode fromSpec(UiNodeSpec spec) {
        UiNode node = create(spec);
        for (UiNodeSpec childSpec : spec.children()) {
            UiNode child = fromSpec(childSpec);
            child.parent = node;
            node.children.add(child);
        }
        return node;
    }

    /**
     * Unique runtime id. This is for debug/tooling, not reconciliation.
     */
    public long runtimeId() {
        return runtimeId;
    }

    /** Sibling matching key; semantic chains match by their outermost segment. */
    public String siblingKey() { return siblingKey; }

    /** Outermost-to-innermost logical identities of components sharing this native root. */
    public List<UiComponentIdentity> componentIdentities() { return componentIdentities; }

    /** Reconciliation-only: publish the new suffix and transfer geometry ownership at commit. */
    public void publishComponentIdentities(int retained) {
        for (int i = retained; i < componentIdentities.size(); i++) componentIdentities.get(i).mount();
        var snapshot = componentIdentities.isEmpty() ? null : geometrySnapshot();
        for (int i = 0; i < componentIdentities.size(); i++)
            componentIdentities.get(i).attachLayoutGeometry(runtimeId, snapshot);
    }

    /** Reconciliation-only: disable the removed suffix before cleanup callbacks. */
    public void invalidateComponentIdentities(int retained) {
        for (int i = componentIdentities.size() - 1; i >= retained; i--) componentIdentities.get(i).markRetired();
    }

    /** Reconciliation-only: detach the native root and release identities not transferred to its replacement. */
    public void disposeComponentIdentities(int retained) {
        var chain = componentIdentities;
        componentIdentities = List.of();
        environment = UiEnvironment.EMPTY;
        environmentReads = 0;
        for (int i = chain.size() - 1; i >= retained; i--) {
            try {
                chain.get(i).disposeRetired();
            } catch (RuntimeException failure) {
                FailureBoundary.requireRecoverable(failure);
                DebugLog.error("UI component disposal failed: " + chain.get(i).instanceId(), failure);
            }
        }
    }

    /**
     * Stable spec key.
     */
    public String key() {
        return key;
    }

    /**
     * Node type from the spec.
     */
    public UiNodeType type() {
        return type;
    }

    /**
     * Props from the current spec.
     */
    public UiProps props() {
        return props;
    }

    /**
     * Resolved style from the current spec.
     */
    public UiStyle style() {
        return style;
    }

    /**
     * Source class string for debug.
     */
    public String styleClass() {
        return styleClass;
    }

    /**
     * Event bindings from the current spec.
     */
    public Map<String, String> events() {
        return events;
    }

    /**
     * Metadata from the current spec.
     */
    public Map<String, Object> metadata() {
        return metadata;
    }

    /**
     * Bounds after the layout pass.
     */
    public UiBounds bounds() {
        return bounds;
    }

    /**
     * Parent node, or null for root.
     */
    public UiNode parent() {
        return parent;
    }

    /**
     * Mutable interaction/animation/scroll state.
     */
    public UiState state() {
        return state;
    }

    /**
     * Mutable children list updated by the reconciler.
     */
    public List<UiNode> children() {
        return children;
    }

    /** Returns whether the node belongs to the supplied live tree and can receive input.
     * A stale parent pointer alone does not establish membership.
     */
    public boolean isInputEligible(UiNode root) {
        if (root == null) return false;
        for (UiNode node = this; node != null; ) {
            if (!node.state.visible() || node.state.disabled()) return false;
            for (int i = 0; i < node.componentIdentities.size(); i++) {
                if (!node.componentIdentities.get(i).acceptsInput()) return false;
            }
            if (node == root) return true;
            UiNode parent = node.parent;
            if (parent == null || !parent.children.contains(node)) return false;
            node = parent;
        }
        return false;
    }

    /**
     * Last local node error.
     */
    public String lastError() {
        return lastError;
    }

    /**
     * Intrinsic/resolved width after measure and before assign.
     */
    public float measuredWidth() {
        return measuredWidth;
    }

    /**
     * Intrinsic/resolved height after measure and before assign.
     */
    public float measuredHeight() {
        return measuredHeight;
    }

    /**
     * Stores the result of the measure pass. Layout assignment reads these
     * values without measuring the subtree again.
     */
    public void setMeasuredSize(float measuredWidth, float measuredHeight) {
        this.measuredWidth = Math.max(0.0f, measuredWidth);
        this.measuredHeight = Math.max(0.0f, measuredHeight);
    }

    /**
     * Updates runtime bounds after layout assignment or animation correction.
     */
    public void setBounds(UiBounds bounds) {
        UiBounds next = bounds != null ? bounds : UiBounds.ZERO;
        if (!this.bounds.equals(next)) {
            this.bounds = next;
            invalidateAssignment();
        }
    }

    /**
     * Replaces props without touching style, children, or interaction state.
     */
    public void setProps(UiProps props) {
        UiProps previous = this.props;
        this.props = props != null ? props : UiProps.EMPTY;
        this.runtimePropsPrepared = false;
        invalidateLayout();
        syncDisabledState();
        if (previous != this.props) UiComponentPublicationQueue.invalidateStorage(this);
    }

    /**
     * Update dynamic props in a private, preallocated runtime map. Node specs are
     * never modified; the map is copied once on the first actual patch, not per frame.
     */
    public boolean patchProps(Map<String, ?> patch) {
        lastPatchChangedLayout = false;
        if (patch == null || patch.isEmpty()) return false;
        if (!runtimePropsPrepared) {
            if (!props.differsFrom(patch)) return false;
            props = props.runtimeCopy(patch.size());
            runtimePropsPrepared = true;
        }
        boolean layoutChanged = UiPropLayoutDependency.requiresLayout(type, props, patch);
        boolean changed = props.updateRuntime(patch);
        if (changed && layoutChanged) {
            invalidateLayout();
            lastPatchChangedLayout = true;
        }
        if (changed && (patch.containsKey("disabled") || patch.containsKey("stateValues"))) {
            syncDisabledState();
        }
        return changed;
    }

    /** Whether the most recent {@link #patchProps(Map)} call on this node changed layout inputs. */
    boolean lastPatchChangedLayout() {
        return lastPatchChangedLayout;
    }

    /** Bind a program property once per tree revision; render-thread-only. */
    int bindDynamicProperty(String property) {
        if (!runtimePropsPrepared) {
            props = props.runtimeCopy(4);
            runtimePropsPrepared = true;
        }
        return props.bindRuntimeSlot(property);
    }

    /** Rebinds only if the node replaced its property storage without a tree revision. */
    int resolveDynamicProperty(int slot, String property) {
        return runtimePropsPrepared && props.hasRuntimeSlot(slot, property) ? slot : bindDynamicProperty(property);
    }

    /** Typed program writes bypass String lookup and Map mutation entirely. */
    boolean patchIndexedProp(int slot, Object value) {
        boolean changed = props.updateRuntime(slot, value);
        if (changed && props.slotAffectsLayout(type, slot)) invalidateLayout();
        if (changed && props.slotAffectsDisabled(slot)) syncDisabledState();
        return changed;
    }

    boolean patchIndexedFloat(int slot, float value) {
        boolean changed = props.updateRuntimeFloat(slot, value);
        if (changed && props.slotAffectsLayout(type, slot)) invalidateLayout();
        if (changed && props.slotAffectsDisabled(slot)) syncDisabledState();
        return changed;
    }

    /** Animation-only lease write through the existing primitive slot and layout classifier. */
    boolean patchAnimatedFloat(UiProps expected, int slot, Object lease, float value) {
        if (props != expected || !props.updateAnimatedFloat(slot, lease, value)) return false;
        if (props.slotAffectsLayout(type, slot)) invalidateLayout();
        return true;
    }

    boolean patchIndexedInt(int slot, int value) {
        boolean changed = props.updateRuntimeInt(slot, value);
        if (changed && props.slotAffectsLayout(type, slot)) invalidateLayout();
        if (changed && props.slotAffectsDisabled(slot)) syncDisabledState();
        return changed;
    }

    boolean patchIndexedBoolean(int slot, boolean value) {
        boolean changed = props.updateRuntimeBoolean(slot, value);
        if (changed && props.slotAffectsLayout(type, slot)) invalidateLayout();
        if (changed && props.slotAffectsDisabled(slot)) syncDisabledState();
        return changed;
    }

    public boolean patchProp(String key, Object value) {
        if (key == null) return false;
        if (!runtimePropsPrepared) {
            if (java.util.Objects.equals(props.get(key), value) && props.containsKey(key)) return false;
            props = props.runtimeCopy(1);
            runtimePropsPrepared = true;
        }
        boolean changed = props.updateRuntime(key, value);
        if (changed && UiPropLayoutDependency.affectsLayout(type, key)) invalidateLayout();
        if (changed && ("disabled".equals(key) || "stateValues".equals(key))) syncDisabledState();
        return changed;
    }

    /** Patch a primitive numeric slot; unchanged floats do not allocate boxes. */
    public boolean patchFloatProp(String key, float value) {
        if (key == null) return false;
        if (!runtimePropsPrepared) {
            Object before = props.get(key);
            if (before instanceof Float f && Float.floatToIntBits(f) == Float.floatToIntBits(value)) return false;
            props = props.runtimeCopy(1);
            runtimePropsPrepared = true;
        }
        boolean changed = props.updateRuntimeFloat(key, value);
        if (changed && UiPropLayoutDependency.affectsLayout(type, key)) invalidateLayout();
        if (changed && ("disabled".equals(key) || "stateValues".equals(key))) syncDisabledState();
        return changed;
    }

    /** Patch a prebound integer slot without allocating on equal values. */
    public boolean patchIntProp(String key, int value) {
        if (key == null) return false;
        if (!runtimePropsPrepared) {
            Object before = props.get(key);
            if (before instanceof Integer i && i == value) return false;
            props = props.runtimeCopy(1);
            runtimePropsPrepared = true;
        }
        boolean changed = props.updateRuntimeInt(key, value);
        if (changed && UiPropLayoutDependency.affectsLayout(type, key)) invalidateLayout();
        if (changed && ("disabled".equals(key) || "stateValues".equals(key))) syncDisabledState();
        return changed;
    }

    public boolean patchBooleanProp(String key, boolean value) {
        if (key == null) return false;
        if (!runtimePropsPrepared) {
            Object before = props.get(key);
            if (before instanceof Boolean b && b == value) return false;
            props = props.runtimeCopy(1);
            runtimePropsPrepared = true;
        }
        boolean changed = props.updateRuntimeBoolean(key, value);
        if (changed && UiPropLayoutDependency.affectsLayout(type, key)) invalidateLayout();
        if (changed && ("disabled".equals(key) || "stateValues".equals(key))) syncDisabledState();
        return changed;
    }

    public void setParent(UiNode parent) {
        this.parent = parent;
    }

    public void setLastError(String lastError) {
        this.lastError = lastError;
    }

    /**
     * Copies spec fields into this runtime node without resetting state.
     */
    public void updateFromSpec(UiNodeSpec spec) {
        updateFromSpecProvisional(spec);
        invalidateLayout();
    }

    /** Reconciler-only update; layout invalidation is published on commit. */
    public void updateFromSpecProvisional(UiNodeSpec spec) {
        boolean keepRuntimeProps = runtimePropsPrepared && appliedSnapshot != null && spec.isDetachedSnapshot()
                && (appliedSnapshot.props() == spec.props()
                    || appliedSnapshot.props().values().equals(spec.props().values()));
        appliedSnapshot = null;
        if (!keepRuntimeProps) {
            var previous = this.props;
            this.props = spec.props();
            this.runtimePropsPrepared = false;
            UiComponentPublicationQueue.preserveScopedOutputs(this, previous);
        }
        this.style = spec.style();
        refreshScrollAxes();
        this.styleClass = spec.styleClass();
        this.events = spec.events();
        this.metadata = spec.metadata();
        syncDisabledState();
    }

    /** Cached scroll axes resolved from type and overflow: bit 0 horizontal, bit 1 vertical. */
    public int scrollAxes() {
        return scrollAxes;
    }

    /** True when this node or any descendant can scroll or holds retained scroll state. */
    public boolean scrollRelevant() {
        return scrollRelevant;
    }

    /** True when at least one direct child subtree contains scrolling nodes or state. */
    public boolean scrollChildRelevant() {
        return scrollChildRelevant;
    }

    private void refreshScrollAxes() {
        scrollRelevant = true;
        UiStyle current = style;
        if (current == null) {
            scrollAxes = 0;
            return;
        }
        UiOverflow overflow = current.overflow();
        int axes = overflow == UiOverflow.SCROLL_X || overflow == UiOverflow.SCROLL
                || type == UiNodeType.SCROLL && overflow != UiOverflow.SCROLL_Y ? 1 : 0;
        if (overflow == UiOverflow.SCROLL_Y || overflow == UiOverflow.SCROLL
                || type == UiNodeType.SCROLL && overflow != UiOverflow.SCROLL_X) axes |= 2;
        scrollAxes = axes;
        if (axes != 0) {
            scrollRelevant = true;
            scrollChildRelevant = true;
            for (UiNode ancestor = parent; ancestor != null; ancestor = ancestor.parent) {
                ancestor.scrollRelevant = true;
                ancestor.scrollChildRelevant = true;
            }
        }
    }

    private void refreshScrollRelevant() {
        var kids = children;
        boolean childRelevant = false;
        for (int i = 0, size = kids.size(); i < size; i++) {
            if (kids.get(i).scrollRelevant) {
                childRelevant = true;
                break;
            }
        }
        scrollChildRelevant = childRelevant;
        scrollRelevant = scrollAxes != 0 || state.hasAnyScrollState() || childRelevant;
    }

    /** Writes only into provisional storage, never the journaled live props. The reconciler
     * compares the completed candidate's layout inputs and publishes invalidation on commit.
     */
    void stageScopedScalar(String property, float value) {
        if (props.get(property) instanceof Float current
                && Float.floatToIntBits(current) == Float.floatToIntBits(value)) return;
        if (!runtimePropsPrepared) {
            props = props.runtimeCopy(1);
            runtimePropsPrepared = true;
        }
        props.updateRuntimeFloat(property, value);
    }

    /**
     * Reconciler-only fallback write after a before-image has been recorded, including for
     * skipped subtrees. Always copy on a changed value: the existing runtime-owned map
     * may still be the journal's live storage and contain active compiled slots.
     *
     * @return true if candidate storage was replaced; layout invalidation belongs to the journal
     */
    public boolean stageRetiredScalarFallback(String property, float value) {
        if (!Float.isFinite(value) || !(props.get(property) instanceof Float current))
            throw new IllegalArgumentException("Invalid scalar fallback");
        if (Float.floatToIntBits(current) == Float.floatToIntBits(value)) return false;
        props = props.runtimeCopy(1);
        runtimePropsPrepared = true;
        props.updateRuntimeFloat(property, value);
        return true;
    }

    private void syncDisabledState() {
        // Semantic disabled is owned by the component spec. Previously this
        // value existed only in stateValues (for colors), while UiState.disabled
        // was never synchronized. Disabled controls were therefore clickable
        // and indistinguishable from enabled ones to the cursor hit tester.
        boolean disabled = props.bool("disabled", false);
        Object values = props.get("stateValues");
        if (values instanceof Map<?, ?> states) {
            Object value = states.get("disabled");
            if (value instanceof Boolean b) disabled = b;
            else if (value instanceof Number n) disabled = n.floatValue() != 0.0f;
        }
        state.setDisabled(disabled);
        if (disabled) {
            state.setHovered(false);
            state.setActive(false);
            state.setFocused(false);
        }
    }

    /**
     * Replaces the children list and assigns parent for every child.
     */
    public void replaceChildren(List<UiNode> newChildren) {
        replaceChildrenProvisional(newChildren);
        invalidateLayout();
    }

    /** Reconciler-only topology write; ancestor invalidation is deferred to commit. */
    public void replaceChildrenProvisional(List<UiNode> newChildren) {
        appliedSnapshot = null;
        children.clear();
        if (newChildren == null) return;
        for (UiNode child : newChildren) {
            if (child == null) continue;
            child.setParent(this);
            children.add(child);
        }
    }

    /**
     * Returns whether this runtime node can be reused for the given spec.
     */
    public boolean sameIdentity(UiNodeSpec spec) {
        if (spec == null) return false;
        return type == spec.type() && key.equals(spec.key());
    }
}
