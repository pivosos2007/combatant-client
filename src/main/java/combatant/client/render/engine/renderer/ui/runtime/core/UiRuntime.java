/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.render.engine.text.Fonts;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeDiagnostics;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy;
import combatant.client.render.engine.renderer.ui.runtime.input.UiInputDispatcher;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPortalLayer;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiLayoutEngine;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiScrollRuntime;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiDiffStats;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderContext;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderer;
import combatant.client.render.engine.renderer.ui.runtime.render.UiTextRenderer;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyleCache;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyleResolver;
import combatant.client.render.engine.renderer.ui.runtime.style.UiInlineStyle;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.runtime.error.FailureBoundary;

import java.util.Map;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.HashMap;

/**
 * Owns the current runtime UI tree and the base services around it.
 *
 * <p>The runtime holds reconciliation, layout, rendering, input dispatch,
 * action registry, asset registry, style cache, and diagnostics. It has no
 * dependency on a concrete HUD element, screen, module, or config system.</p>
 */
// TODO: Support component-scoped invalidation, state updates, bindings and lifecycle management. Reconcile only affected subtrees, preserve retained state and separate structural, layout and paint invalidation. Own overlay and action cleanup at document teardown.
public final class UiRuntime {
    private final UiTextRenderer textRenderer;
    private final UiLayoutEngine layoutEngine;
    private final UiRenderer renderer;
    private final UiReconciler reconciler;
    private final UiActionRegistry actionRegistry;
    private final UiAssetRegistry assetRegistry;
    private final UiInputDispatcher inputDispatcher;
    private final UiStyleCache styleCache;
    private final UiStyleResolver styleResolver;
    private final UiRuntimeDiagnostics diagnostics = new UiRuntimeDiagnostics();
    private Object2ObjectOpenHashMap<String, ObjectArrayList<UiNode>> nodesByKey = new Object2ObjectOpenHashMap<>();
    private UiErrorPolicy errorPolicy = UiErrorPolicy.KEEP_LAST_SUCCESSFUL;
    private UiNodeSpec lastAuthoredSnapshot, lastResolvedSnapshot;
    private long resolvedStyleRevision = -1, resolvedFontGeneration = Long.MIN_VALUE;
    private UiDocument document;
    private UiNode root;
    private UiPortalLayer portalLayer;
    private TextRenderer lastLayoutTextRenderer;
    private long lastLayoutFontGeneration = Long.MIN_VALUE;
    private float lastLayoutX;
    private float lastLayoutY;
    private float lastLayoutWidth;
    private float lastLayoutHeight;
    private boolean hasLayout;
    private boolean propPatchRequiresLayout;
    private long treeRevision;
    private long layoutRevision;
    private long renderProgramRevision;
    private long legacyPropRevision;
    private final Thread ownerThread = Thread.currentThread();
    private boolean updatingTree;
    private boolean releaseRequested;
    private boolean released;
    private UiEnvironment documentEnvironment = UiEnvironment.EMPTY;
    private long environmentPaintRevision;
    private boolean environmentLayoutDirty;

    /** Document-level overrides. Host changes are owner-thread transactions, never per-frame polling. */
    public void setEnvironment(UiEnvironment overrides) {
        requireEnvironmentMutation();
        java.util.Objects.requireNonNull(overrides);
        if (documentEnvironment.equals(overrides)) return;
        documentEnvironment = overrides;
        if (root != null) applyEnvironmentEffects(root.refreshEnvironmentTree(overrides, false), false);
    }

    /** Replaces a mounted component's overrides, including an explicit reset via EMPTY. */
    public void setComponentEnvironment(UiComponentIdentity component, UiEnvironment overrides) {
        requireEnvironmentMutation();
        java.util.Objects.requireNonNull(component);
        java.util.Objects.requireNonNull(overrides);
        UiNode target = findComponentRoot(root, component);
        if (target == null || !component.isMounted()) throw new IllegalArgumentException("Component is not mounted in this document");
        if (!component.setEnvironmentOverrides(overrides)) return;
        UiEnvironment parent = target.parent() == null ? documentEnvironment : target.parent().effectiveEnvironment();
        applyEnvironmentEffects(target.refreshEnvironmentTree(parent, false), false);
    }

    /** Changes only when an observed paint-affecting environment key changes. */
    public long environmentPaintRevision() { return environmentPaintRevision; }

    private void requireEnvironmentMutation() {
        requireOwnerThread();
        if (released || releaseRequested || updatingTree) throw new IllegalStateException("UI environment is not mutable");
    }

    private static UiNode findComponentRoot(UiNode node, UiComponentIdentity component) {
        if (node == null) return null;
        for (int i = 0; i < node.componentIdentities().size(); i++) {
            if (node.componentIdentities().get(i) == component) return node;
        }
        for (int i = 0; i < node.children().size(); i++) {
            UiNode found = findComponentRoot(node.children().get(i), component);
            if (found != null) return found;
        }
        return null;
    }

    private void applyEnvironmentEffects(int effects, boolean layoutAlreadyInvalidated) {
        if ((effects & UiEnvironment.LAYOUT) != 0) {
            if (!layoutAlreadyInvalidated) layoutRevision++;
            environmentLayoutDirty = true;
        }
        if ((effects & UiEnvironment.PAINT) != 0) environmentPaintRevision++;
    }


    public UiRuntime() {
        this.textRenderer = new UiTextRenderer();
        this.layoutEngine = new UiLayoutEngine(textRenderer);
        this.assetRegistry = new UiAssetRegistry();
        this.renderer = new UiRenderer(textRenderer, assetRegistry);
        this.reconciler = new UiReconciler();
        this.actionRegistry = new UiActionRegistry();
        this.inputDispatcher = new UiInputDispatcher(actionRegistry, diagnostics.counters());
        this.styleCache = new UiStyleCache();
        this.styleResolver = new UiStyleResolver(styleCache);
    }

    private static int countNodes(UiNode node) {
        if (node == null) return 0;
        int count = 1;
        for (UiNode child : node.children()) {
            count += countNodes(child);
        }
        return count;
    }

    /**
     * Replaces the current document and applies its root spec.
     */
    public void setDocument(UiDocument document) {
        setTree(document != null ? document.root() : null);
        String error = diagnostics.counters().lastError();
        if (!released && (error == null || error.isBlank())) this.document = document;
    }

    public void setTree(UiNodeSpec spec) {
        setTree(spec, null, null, 0.0f);
    }

    /**
     * Publishes an indexed window through the existing tree transaction. A staged source
     * replacement becomes visible only after provisional reconciliation and render-program
     * construction succeed. Worker tickets never own the candidate index.
     */
    public void setVirtualTree(UiNode owner, UiVirtualViewport.Window ticket, UiNodeSpec spec, float overscan) {
        requireOwnerThread();
        if (liveVirtualViewport(owner) == null || ticket == null) throw new IllegalArgumentException("Invalid virtual owner or ticket");
        setTree(spec, owner, ticket, overscan);
    }

    private void setTree(UiNodeSpec spec, UiNode virtualOwner, UiVirtualViewport.Window ticket, float overscan) {
        requireOwnerThread();
        if (released || releaseRequested) throw new IllegalStateException("UI document is released");
        if (updatingTree) throw new IllegalStateException("UI tree update is already active");
        UiVirtualViewport virtual = virtualOwner == null ? null : liveVirtualViewport(virtualOwner);
        if (virtualOwner != null && virtual == null) throw new IllegalArgumentException("Retired virtual owner");
        float viewport = virtual == null ? 0.0f : virtualViewportExtent(virtualOwner, virtual);
        inputDispatcher.beginTreeUpdate();
        updatingTree = true;
        try {
            long styleRevision = styleCache.revision(), fontGeneration = Fonts.generation();
            boolean sameEnvironment = resolvedStyleRevision == styleRevision && resolvedFontGeneration == fontGeneration;
            UiTreeValidator.validate(spec);
            long styleStart = System.nanoTime();
            UiNodeSpec resolved = resolveStyles(spec, sameEnvironment ? lastAuthoredSnapshot : null,
                    sameEnvironment ? lastResolvedSnapshot : null);
            diagnostics.counters().setStyleNanos(System.nanoTime() - styleStart);
            long reconcileStart = System.nanoTime();
            boolean unchanged = root != null && root.hasAppliedSnapshot(resolved);
            try (var transaction = reconciler.begin(root, resolved)) {
                UiNode next = transaction.root();
                UiVirtualViewport.ReplacementCommit virtualCommit = null;
                if (virtual != null) {
                    if (!belongsToTree(virtualOwner, next) || virtualOwner.state().existingVirtualViewport() != virtual
                            || !virtualOwner.style().clip()
                            || UiScrollRuntime.scrollsX(virtualOwner) != virtual.horizontal()
                            || UiScrollRuntime.scrollsY(virtualOwner) == virtual.horizontal()
                            || virtualViewportExtent(virtualOwner, virtual) != viewport) {
                        throw new IllegalArgumentException("Virtual owner changed during reconciliation");
                    }
                    virtualCommit = virtual.prepareWindowCommit(ticket, virtualOwner.children(), viewport, overscan);
                }
                Object2ObjectOpenHashMap<String, ObjectArrayList<UiNode>> nextIndex = null;
                int nodeCount = 0;
                if (transaction.topologyChanged()) {
                    nextIndex = new Object2ObjectOpenHashMap<>();
                    indexNode(next, nextIndex);
                    nodeCount = countNodes(next);
                }
                // The old tape references live nodes and remains valid for paint/layout-only changes.
                // compile publishes its tape only after construction succeeds.
                if (transaction.renderProgramChanged()) {
                    renderer.compile(next);
                    renderProgramRevision++;
                }
                if (nextIndex != null) {
                    nodesByKey = nextIndex;
                    diagnostics.counters().setNodeCount(nodeCount);
                }
                // All fallible preparation has completed; publish the index before
                // lifecycle callbacks can observe the committed row roots.
                if (virtualCommit != null) virtualCommit.publish();
                boolean layoutChanged = transaction.layoutChanged() || virtualCommit != null;
                if (layoutChanged) layoutRevision++;
                // Dynamic prop slots still rebind after authored changes, even with stable topology.
                if (!unchanged) treeRevision++;
                root = next;
                applyEnvironmentEffects(transaction.commit(documentEnvironment), layoutChanged);
            }
            if (!releaseRequested) inputDispatcher.commitTree(root);
            diagnostics.counters().setReconcileNanos(System.nanoTime() - reconcileStart);
            diagnostics.counters().setLastError("");
            lastAuthoredSnapshot = spec != null && spec.isDetachedSnapshot() ? spec : null;
            lastResolvedSnapshot = lastAuthoredSnapshot != null ? resolved : null;
            resolvedStyleRevision = styleRevision; resolvedFontGeneration = fontGeneration;
        } catch (RuntimeException e) {
            FailureBoundary.requireRecoverable(e);
            String message = e.getMessage();
            diagnostics.counters().setLastError(message == null || message.isBlank() ? e.toString() : message);
            if (UiRuntimeValidation.enabled() || errorPolicy == UiErrorPolicy.THROW) throw e;
        } finally {
            updatingTree = false;
            try {
                if (releaseRequested) releaseDocument();
            } finally {
                inputDispatcher.endTreeUpdate();
                if (portalLayer != null) portalLayer.prune();
            }
        }
    }

    /**
     * Last document passed through {@link #setDocument(UiDocument)}.
     */
    public UiDocument document() {
        return document;
    }

    /**
     * Current root runtime node after reconciliation.
     */
    public UiNode root() {
        return root;
    }

    /** Samples an immutable materialization request after layout on the document owner. */
    public UiVirtualViewport.Window requestVirtualWindow(UiNode node, float overscan) {
        requireOwnerThread();
        UiVirtualViewport virtual = liveVirtualViewport(node);
        if (virtual == null) throw new IllegalStateException("Virtual viewport is not a live scroll owner");
        return virtual.requestWindow(virtualViewportExtent(node, virtual), overscan);
    }

    /**
     * Preflight for a detached worker response. A caller must commit the same validated
     * children through setVirtualTree on this owner thread before another owner update.
     * This method never waits on or invokes the script worker.
     */
    public boolean acceptsVirtualWindow(UiNode node, UiVirtualViewport.Window request,
                                        java.util.List<UiNodeSpec> children, float overscan) {
        requireOwnerThread();
        UiVirtualViewport virtual = liveVirtualViewport(node);
        return virtual != null && virtual.acceptsWindow(request, children,
                virtualViewportExtent(node, virtual), overscan);
    }

    private static float virtualViewportExtent(UiNode node, UiVirtualViewport virtual) {
        return virtual.horizontal() ? UiScrollRuntime.viewportWidth(node) : UiScrollRuntime.viewportHeight(node);
    }

    private UiVirtualViewport liveVirtualViewport(UiNode node) {
        if (node == null || root == null || released || releaseRequested || updatingTree) return null;
        UiVirtualViewport virtual = node.state().existingVirtualViewport();
        if (virtual == null || node.type() != UiNodeType.SCROLL
                || UiScrollRuntime.scrollsX(node) != virtual.horizontal()
                || UiScrollRuntime.scrollsY(node) == virtual.horizontal()) return null;
        return belongsToTree(node, root) ? virtual : null;
    }

    private static boolean belongsToTree(UiNode node, UiNode treeRoot) {
        for (UiNode current = node; current != null; ) {
            if (current == treeRoot) return true;
            UiNode parent = current.parent();
            if (parent == null || !parent.children().contains(current)) return false;
            current = parent;
        }
        return false;
    }

    /**
     * Statistics from the last reconciliation pass.
     */
    public UiDiffStats lastDiffStats() {
        return reconciler.lastStats();
    }

    /**
     * Cache for parsed class-string styles.
     */
    public UiStyleCache styleCache() {
        return styleCache;
    }

    /**
     * Registry for string action references.
     */
    public UiActionRegistry actions() {
        return actionRegistry;
    }

    /**
     * Registry for dynamic asset providers.
     */
    public UiAssetRegistry assets() {
        return assetRegistry;
    }

    /**
     * Input dispatcher for hover, click, scroll, and focus state.
     */
    public UiInputDispatcher input() {
        return inputDispatcher;
    }

    /** Installs an owner-side retained surface effect policy. Null restores the inactive path.
     * The resolver receives transformed bounds; it must return only declarations supported
     * by the node's draw families. Neither layout nor input ownership is changed. */
    public void setEffectResolver(UiRenderer.EffectResolver resolver) {
        requireEnvironmentMutation();
        renderer.setEffectResolver(resolver);
    }

    /** Lazy document-local portal owner. No allocation or traversal for documents without portals. */
    public UiPortalLayer portalLayer() {
        requireOwnerThread();
        if (released || releaseRequested) throw new IllegalStateException("UI document is released");
        if (portalLayer == null) portalLayer = new UiPortalLayer(this, layoutEngine);
        return portalLayer;
    }

    /** Retires input and action ownership without destroying the retained tree. */
    public void releaseInput() {
        try {
            inputDispatcher.commitTree(null);
        } finally {
            var portals = portalLayer;
            portalLayer = null;
            try {
                if (portals != null) portals.close();
            } finally { actionRegistry.clear(); }
        }
    }

    private void requireOwnerThread() {
        if (Thread.currentThread() != ownerThread) throw new IllegalStateException("UI document owner thread required");
    }

    /** Terminal owner-thread teardown; a request during reconciliation drains at the transaction boundary.
     * Component disposal does not depend on style resolution, layout or render-program compilation.
     */
    public void releaseDocument() {
        requireOwnerThread();
        if (released) return;
        if (updatingTree) {
            releaseRequested = true;
            releaseInput();
            return;
        }
        try (var transaction = reconciler.begin(root, null)) {
            released = true;
            releaseRequested = false;
            root = null;
            document = null;
            nodesByKey.clear();
            lastAuthoredSnapshot = lastResolvedSnapshot = null;
            documentEnvironment = UiEnvironment.EMPTY;
            environmentLayoutDirty = false;
            hasLayout = false;
            lastLayoutTextRenderer = null;
            propPatchRequiresLayout = false;
            treeRevision++;
            layoutRevision++;
            diagnostics.counters().setNodeCount(0);
            try {
                try { releaseInput(); }
                finally { inputDispatcher.releaseCombatantInput(); }
            } finally {
                transaction.commit();
            }
        } finally {
            if (released) {
                try {
                    actionRegistry.clear();
                } finally {
                    try {
                        assetRegistry.clear();
                    } finally {
                        renderer.setEffectResolver(null);
                        renderer.compile(null);
                        renderProgramRevision++;
                    }
                }
            }
        }
    }

    /**
     * Diagnostics counters and tree dumping.
     */
    public UiRuntimeDiagnostics diagnostics() {
        return diagnostics;
    }

    public void setErrorPolicy(UiErrorPolicy errorPolicy) {
        this.errorPolicy = errorPolicy != null ? errorPolicy : UiErrorPolicy.KEEP_LAST_SUCCESSFUL;
    }

    public void layout(TextRenderer fallbackTextRenderer, float x, float y, float width, float height) {
        if (released || releaseRequested) return;
        long start = System.nanoTime();
        layoutEngine.layout(root, fallbackTextRenderer, x, y, width, height);
        environmentLayoutDirty = false;
        lastLayoutTextRenderer = fallbackTextRenderer;
        lastLayoutFontGeneration = Fonts.generation();
        lastLayoutX = x;
        lastLayoutY = y;
        lastLayoutWidth = width;
        lastLayoutHeight = height;
        hasLayout = true;
        if (portalLayer != null) portalLayer.refresh(fallbackTextRenderer);
        diagnostics.counters().setLayoutNanos(System.nanoTime() - start);
    }

    /**
     * Patches props on existing runtime nodes matched by stable keys.
     *
     * <p>This is the cheap path for script templates whose structure did not
     * change but text/progress/value props did. It avoids JS execution, object
     * conversion, style resolution, and reconciliation.</p>
     */
    public int patchPropsByKey(Map<String, ? extends Map<String, ?>> patches) {
        propPatchRequiresLayout = false;
        if (root == null || patches == null || patches.isEmpty()) {
            diagnostics.counters().setPropPatchCount(0);
            return 0;
        }
        long start = System.nanoTime();
        int patched = patchPropsByKeyIndexed(patches);
        // A map-based patch may overwrite a cached typed slot. Invalidate
        // optimistic value equality so the next typed write restores it.
        if (patched != 0) {
            legacyPropRevision++;
            inputDispatcher.pruneInactive();
        }
        diagnostics.counters().addPatchNanos(System.nanoTime() - start);
        diagnostics.counters().setPropPatchCount(patched);
        return patched;
    }

    /** Applies a dynamic property patch and returns the number of changed properties. */
    public int applyDynamicProps(UiDynamicPatchBuffer patches) {
        propPatchRequiresLayout = false;
        if (root == null || patches == null) {
            diagnostics.counters().setPropPatchCount(0);
            return 0;
        }
        long start = System.nanoTime();
        patches.applyProps(this);
        if (patches.propChanges() != 0) inputDispatcher.pruneInactive();
        propPatchRequiresLayout = patches.requiresLayout();
        diagnostics.counters().addPatchNanos(System.nanoTime() - start);
        diagnostics.counters().setPropPatchCount(patches.propChanges());
        return patches.propChanges();
    }

    public int applyDynamicBounds(UiDynamicPatchBuffer patches) {
        if (root == null || patches == null) {
            diagnostics.counters().setBoundsPatchCount(0);
            return 0;
        }
        long start = System.nanoTime();
        patches.applyBounds(this);
        diagnostics.counters().addPatchNanos(System.nanoTime() - start);
        diagnostics.counters().setBoundsPatchCount(patches.boundsChanges());
        return patches.boundsChanges();
    }

    /** Monotonically increasing revision of the retained UI tree after reconciliation. */
    public long treeRevision() { return treeRevision; }
    public long layoutRevision() { return layoutRevision; }
    public long renderProgramRevision() { return renderProgramRevision; }
    long legacyPropRevision() { return legacyPropRevision; }

    List<UiNode> nodesForDynamicPatch(String key, String kind) {
        ObjectArrayList<UiNode> nodes = nodesByKey.get(key);
        validatePatchTarget(key, nodes, kind);
        return nodes != null ? nodes : List.of();
    }

    /** True only when the latest prop patch changed a value read by UiLayoutEngine. */
    public boolean lastPropPatchRequiresLayout() {
        return propPatchRequiresLayout;
    }

    public int patchBoundsByKey(Map<String, UiBounds> patches) {
        if (root == null || patches == null || patches.isEmpty()) {
            diagnostics.counters().setBoundsPatchCount(0);
            return 0;
        }
        long start = System.nanoTime();
        int patched = patchBoundsByKeyIndexed(patches);
        diagnostics.counters().addPatchNanos(System.nanoTime() - start);
        diagnostics.counters().setBoundsPatchCount(patched);
        return patched;
    }

    private int patchPropsByKeyIndexed(Map<String, ? extends Map<String, ?>> patches) {
        int patched = 0;
        for (Map.Entry<String, ? extends Map<String, ?>> entry : patches.entrySet()) {
            String key = entry.getKey();
            Map<String, ?> patch = entry.getValue();
            if (key == null || key.isBlank() || patch == null || patch.isEmpty()) continue;
            ObjectArrayList<UiNode> nodes = nodesByKey.get(key);
            validatePatchTarget(key, nodes, "props");
            if (nodes == null || nodes.isEmpty()) continue;
            for (UiNode node : nodes) {
                // Check the small set of layout dependencies BEFORE mutating the
                // runtime-owned prop slots. No per-frame props/map allocation.
                boolean geometryChanged = !propPatchRequiresLayout
                        && UiPropLayoutDependency.requiresLayout(node.type(), node.props(), patch);
                if (node.patchProps(patch)) {
                    if (geometryChanged) propPatchRequiresLayout = true;
                    patched++;
                }
            }
        }
        return patched;
    }

    private int patchBoundsByKeyIndexed(Map<String, UiBounds> patches) {
        int patched = 0;
        for (Map.Entry<String, UiBounds> entry : patches.entrySet()) {
            String key = entry.getKey();
            UiBounds bounds = entry.getValue();
            if (key == null || key.isBlank() || bounds == null) continue;
            ObjectArrayList<UiNode> nodes = nodesByKey.get(key);
            validatePatchTarget(key, nodes, "bounds");
            if (nodes == null || nodes.isEmpty()) continue;
            for (UiNode node : nodes) {
                if (!bounds.equals(node.bounds())) {
                    node.setBounds(bounds);
                    patched++;
                }
            }
        }
        return patched;
    }

    private static void validatePatchTarget(String key, ObjectArrayList<UiNode> nodes, String patchKind) {
        if (!UiRuntimeValidation.enabled()) return;
        if (nodes == null || nodes.isEmpty()) {
            UiRuntimeValidation.warnOnce(
                    "missing-patch:" + patchKind + ":" + key,
                    "UI " + patchKind + " patch targets missing key '" + key + "'."
            );
            return;
        }
        if (nodes.size() > 1) {
            throw UiRuntimeValidation.invalid(
                    "UI " + patchKind + " patch key '" + key + "' is ambiguous: " + nodes.size() + " runtime nodes share it."
            );
        }
    }

    private static void indexNode(UiNode node, Object2ObjectOpenHashMap<String, ObjectArrayList<UiNode>> index) {
        if (node == null) return;
        String key = node.key();
        if (key != null && !key.isBlank()) {
            ObjectArrayList<UiNode> list = index.get(key);
            if (list == null) {
                list = new ObjectArrayList<>(1);
                index.put(key, list);
            }
            list.add(node);
        }
        for (UiNode child : node.children()) {
            indexNode(child, index);
        }
    }

    public void render(UiRenderContext context) {
        render(context, null);
    }

    /**
     * Invokes paint-only retained-node updates after the smooth-scroll layout,
     * but before drawing. Callers that animate node bounds must use this phase:
     * applying patches before render() lets the scroll tick erase them for one frame.
     * This callback must not reconcile the tree or trigger another layout pass.
     */
    public void render(UiRenderContext context, Runnable afterScrollLayout) {
        if (released || releaseRequested) return;
        // Deliver asynchronous control receipts before layout or draw submission. A model
        // observer may release or replace this document synchronously during the owner pump.
        inputDispatcher.pumpControls();
        if (released || releaseRequested) return;
        long start = System.nanoTime();
        if (hasLayout) {
            long fontGeneration = Fonts.generation();
            boolean scrollChanged = UiScrollRuntime.tick(root, System.nanoTime());
            if (scrollChanged || environmentLayoutDirty || fontGeneration != lastLayoutFontGeneration) {
                if (context != null && context.textRenderer() != null) lastLayoutTextRenderer = context.textRenderer();
                layoutEngine.layout(root, lastLayoutTextRenderer, lastLayoutX, lastLayoutY, lastLayoutWidth, lastLayoutHeight);
                lastLayoutFontGeneration = fontGeneration;
                environmentLayoutDirty = false;
            }
        }
        inputDispatcher.setCoordinateTransform(context != null ? context.transform() : null);
        if (afterScrollLayout != null) afterScrollLayout.run();
        if (released || releaseRequested) return;
        if (hasLayout && portalLayer != null) portalLayer.refresh(lastLayoutTextRenderer);
        if (released || releaseRequested) return;
        inputDispatcher.pruneInactive();
        renderer.render(root, context);
        diagnostics.counters().setRenderNanos(System.nanoTime() - start);
    }

    private UiNodeSpec resolveStyles(UiNodeSpec spec, UiNodeSpec previous, UiNodeSpec resolved) {
        if (spec == null) return null;
        if (spec.isDetachedSnapshot() && spec == previous) return resolved;
        IdentityHashMap<UiNodeSpec, UiNodeSpec> oldChildren = null;
        Map<String, UiNodeSpec> oldKeys = null;
        if (previous != null && resolved != null && !previous.children().isEmpty()) {
            oldChildren = new IdentityHashMap<>(previous.children().size());
            oldKeys = new HashMap<>(previous.children().size());
            for (int i = 0; i < previous.children().size(); i++) {
                UiNodeSpec child = previous.children().get(i);
                oldChildren.put(child, resolved.children().get(i));
                if (!child.key().isBlank()) oldKeys.put(child.key(), child);
            }
        }
        ObjectArrayList<UiNodeSpec> children = new ObjectArrayList<>(spec.children().size());
        for (int i = 0; i < spec.children().size(); i++) {
            UiNodeSpec child = spec.children().get(i);
            UiNodeSpec oldResolved = oldChildren == null ? null : oldChildren.get(child);
            UiNodeSpec old = oldResolved != null ? child : null;
            if (old == null && oldKeys != null) {
                old = child.key().isBlank()
                        ? (i < previous.children().size() ? previous.children().get(i) : null)
                        : oldKeys.get(child.key());
                if (old != null && (old.type() != child.type() || !old.key().equals(child.key()))) old = null;
                oldResolved = old == null ? null : oldChildren.get(old);
            }
            children.add(resolveStyles(child, old, oldResolved));
        }
        children.trim();
        if (spec.isDetachedSnapshot()) {
            return UiNodeSpec.fromDetachedSnapshot(spec.key(), spec.type(), spec.props(), styleResolver.resolve(spec),
                    spec.styleClass(), UiInlineStyle.EMPTY,
                    spec.events(), spec.metadata(), children);
        }
        return new UiNodeSpec(
                spec.key(),
                spec.type(),
                spec.props(),
                styleResolver.resolve(spec),
                spec.styleClass(),
                spec.events(),
                spec.metadata(),
                children
        );
    }
}
