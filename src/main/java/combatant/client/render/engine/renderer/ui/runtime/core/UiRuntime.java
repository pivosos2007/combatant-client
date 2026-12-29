/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.input.InputKeys;
import combatant.client.render.engine.text.Fonts;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import combatant.client.render.engine.renderer.ui.runtime.action.UiActionRegistry;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeDiagnostics;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import combatant.client.render.engine.renderer.ui.runtime.error.UiErrorPolicy;
import combatant.client.render.engine.renderer.ui.runtime.input.UiInputDispatcher;
import combatant.client.render.engine.renderer.ui.runtime.input.UiKeyboardEvent;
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
    private final UiDeclarativeAnimation declarativeMotion = new UiDeclarativeAnimation();
    private Object2ObjectOpenHashMap<String, ObjectArrayList<UiNode>> nodesByKey = new Object2ObjectOpenHashMap<>();
    private UiErrorPolicy errorPolicy = UiErrorPolicy.KEEP_LAST_SUCCESSFUL;
    private UiNodeSpec lastAuthoredSnapshot, lastResolvedSnapshot;
    private long resolvedStyleRevision = -1, resolvedFontGeneration = Long.MIN_VALUE;
    private UiDocument document;
    private UiNode root;
    private UiPortalLayer portalLayer;
    private VirtualFocusRequest pendingVirtualFocus;
    private VirtualRepeat virtualRepeat;
    private long virtualFocusSerial;

    private record VirtualRepeat(VirtualFocusRequest request, long serial, int physicalKey) { }

    // One explicit navigation intent, never a retained row or worker-owned state.
    private record VirtualFocusRequest(long rootId, long ownerId, String key,
                                       UiVirtualViewport.FocusTarget target,
                                       java.lang.ref.WeakReference<UiVirtualViewport> viewport,
                                       long generation, long focusEpoch, long ownershipEpoch) { }
    private TextRenderer lastLayoutTextRenderer;
    private long lastLayoutFontGeneration = Long.MIN_VALUE;
    private float lastLayoutX;
    private float lastLayoutY;
    private float lastLayoutWidth;
    private float lastLayoutHeight;
    private boolean hasLayout;
    private boolean propPatchRequiresLayout;
    // Only the revision and terminal liveness flags are observed by the script lane.
    private volatile long treeRevision;
    private long layoutRevision;
    private long renderProgramRevision;
    private final Thread ownerThread = Thread.currentThread();
    private boolean updatingTree;
    private UiReconciler.Transaction preparedScalarTransaction;
    private volatile boolean releaseRequested;
    private volatile boolean released;
    private UiEnvironment documentEnvironment = UiEnvironment.EMPTY;
    private long environmentPaintRevision;
    private long environmentBehaviorRevision;
    private boolean environmentLayoutDirty;
    private UiComponentPublicationQueue componentPublications;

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

    long environmentBehaviorRevision() { return environmentBehaviorRevision; }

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

    /** Retain a primitive state-to-property writer for an existing finite Float on the logical component root.
     * Automatically publishes at the next committed layout/render boundary; explicit publish remains available.
     * It is an ordinary property writer, not a persistent animation lease or a second scheduler.
     */
    public UiComponentFloatBinding bindComponentFloat(UiComponentIdentity component,
            UiComponentIdentity.StateKey<? extends UiComponentIdentity.LongValueCell> source,
            String property, java.util.function.LongToDoubleFunction projection) {
        java.util.Objects.requireNonNull(projection, "projection");
        return bindComponentValue(component, source, property, null, cell -> () -> projection.applyAsDouble(cell.get()));
    }

    /** Explicit trusted host projection for dimensionless floating-point state only.
     * Unit-bearing programs must use bindComponentScalar, with arithmetic in the expression compiler.
     */
    public UiComponentFloatBinding bindComponentDouble(UiComponentIdentity component,
            UiComponentIdentity.StateKey<? extends UiComponentIdentity.DoubleValueCell> source,
            String property, java.util.function.DoubleUnaryOperator projection) {
        java.util.Objects.requireNonNull(projection, "projection");
        return bindComponentValue(component, source, property, null, cell -> {
            if (cell.unit() != UiScalarExpression.Unit.SCALAR)
                throw new IllegalArgumentException("Unit-bearing state requires a typed UI scalar destination");
            return () -> projection.applyAsDouble(cell.get());
        });
    }

    /** Cold admission preflight: validate ownership and the actual typed native slot without allocating state. */
    public void validateComponentScalarTarget(UiComponentIdentity component, UiScalarProperty destination) {
        java.util.Objects.requireNonNull(destination, "destination");
        UiComponentFloatBinding.requireFloat(requireComponentStateRoot(component), destination.property(), destination);
    }

    /** Publish a canonical scalar without a host conversion callback. The destination unit and
     * native consumer are checked at admission and the consumer is rechecked on root replacement.
     */
    public UiComponentFloatBinding bindComponentScalar(UiComponentIdentity component,
            UiComponentIdentity.StateKey<? extends UiComponentIdentity.DoubleValueCell> source,
            UiScalarProperty destination) {
        java.util.Objects.requireNonNull(destination, "destination");
        return bindComponentValue(component, source, destination.property(), destination, cell -> cell::get);
    }

    /** Trusted owner-side replaceable scalar. The supplied scope must be a child lifetime
     * owned and closed by the logical component; the writer and its receipt belong to it.
     * The transient expression is never entered in the component declaration state table.
     */
    public UiComponentFloatBinding bindScopedComponentScalar(UiComponentIdentity component,
            UiScalarExpression program,
            java.util.List<UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell>> inputs,
            UiScalarProperty destination, combatant.client.runtime.OwnerScope scope) {
        validateComponentScalarTarget(component, destination);
        return reserveScopedComponentScalar(component, program, inputs, destination, scope);
    }

    /** Reserves a claim before reconciliation can introduce the destination slot.
     * The owner must validate the candidate slot or close the scope before publication drains. */
    public UiComponentFloatBinding reserveScopedComponentScalar(UiComponentIdentity component,
            UiScalarExpression program,
            java.util.List<UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell>> inputs,
            UiScalarProperty destination, combatant.client.runtime.OwnerScope scope) {
        var target = requireComponentStateRoot(component);
        java.util.Objects.requireNonNull(destination, "destination");
        java.util.Objects.requireNonNull(scope, "scope").requireOpen();
        var cell = component.scopedScalarExpression(program, inputs);
        return registerComponentBinding(component,
                UiComponentFloatBinding.createScopedScalar(this, component, target, cell, destination, scope));
    }

    /** Acquire a read-only reference to a committed logical component in this document.
     * The same reference survives compatible root replacements; no native node is exported.
     */
    public UiComponentIdentity.GeometryReference componentGeometry(UiComponentIdentity component) {
        requireComponentStateRoot(component);
        return component.layoutGeometryReference();
    }

    /** Declare a geometry input owned by the consumer, with both endpoints in this document.
     * Retain the returned key with the consumer's declaration; it cannot be used by another owner.
     */
    public UiComponentIdentity.StateKey<UiComponentIdentity.ReferencedGeometryCell> componentGeometryInput(
            UiComponentIdentity consumer, UiComponentIdentity.GeometryReference reference,
            UiComponentIdentity.GeometryAxis axis) {
        return componentGeometryInput(consumer, reference, java.util.Objects.requireNonNull(axis, "axis").metric());
    }

    /** Declare one logical geometry metric owned by the consumer, with both endpoints in this document. */
    public UiComponentIdentity.StateKey<UiComponentIdentity.ReferencedGeometryCell> componentGeometryInput(
            UiComponentIdentity consumer, UiComponentIdentity.GeometryReference reference,
            UiComponentIdentity.GeometryMetric metric) {
        requireComponentStateRoot(consumer);
        var source = java.util.Objects.requireNonNull(reference, "reference").sourceComponent();
        if (source == null) throw new IllegalArgumentException("UI geometry source retired");
        requireComponentStateRoot(source);
        return UiComponentIdentity.referencedGeometryState(consumer.instanceId(), reference, metric);
    }

    /** Publish both intrinsic dimensions together, using one owner-local pair and receipt. */
    public UiComponentFloatBinding bindComponentSize(UiComponentIdentity component,
            UiComponentIdentity.StateKey<? extends UiComponentIdentity.DoublePairValueCell> source) {
        var target = requireComponentStateRoot(component);
        return registerComponentBinding(component, UiComponentFloatBinding.createSize(this, component, target, source));
    }

    /** Boolean-to-float mapping for native numeric properties; no coercion of semantic disabled state. */
    public UiComponentFloatBinding bindComponentBoolean(UiComponentIdentity component,
            UiComponentIdentity.StateKey<UiComponentIdentity.BooleanCell> source,
            String property, float whenTrue, float whenFalse) {
        if (!Float.isFinite(whenTrue) || !Float.isFinite(whenFalse))
            throw new IllegalArgumentException("Non-finite UI boolean projection");
        return bindComponentValue(component, source, property, null, cell -> () -> cell.get() ? whenTrue : whenFalse);
    }

    /** Registers one native effect for a stable mounted declaration. Setup runs on the next
     * ordinary owner publication boundary, not during admission or reconciliation. Up to 32
     * distinct stored or pure computed state dependencies are admitted; an empty set runs once
     * per registration. Computed dependencies restart only on an effective revision change.
     * Clear the returned slot before rebinding. Geometry and host operators are not admitted.
     * Setup and cleanup must be owner-local; no callback crosses the script transport.
     */
    public UiComponentIdentity.EffectCell bindComponentEffect(UiComponentIdentity component,
            UiComponentIdentity.StateKey<UiComponentIdentity.EffectCell> effect,
            java.util.List<? extends UiComponentIdentity.StateKey<? extends UiComponentIdentity.Cell>> dependencies,
            java.util.function.Consumer<combatant.client.runtime.OwnerScope> setup) {
        requireComponentStateRoot(component);
        var slot = component.state(effect);
        if (componentPublications == null) componentPublications = new UiComponentPublicationQueue();
        slot.track(componentPublications, component, dependencies, setup);
        return slot;
    }

    private <C extends UiComponentIdentity.Cell> UiComponentFloatBinding bindComponentValue(
            UiComponentIdentity component, UiComponentIdentity.StateKey<C> source, String property,
            UiScalarProperty contract, java.util.function.Function<C, java.util.function.DoubleSupplier> projection) {
        var target = requireComponentStateRoot(component);
        return registerComponentBinding(component,
                UiComponentFloatBinding.create(this, component, target, source, property, contract, projection));
    }

    private UiNode requireComponentStateRoot(UiComponentIdentity component) {
        if (!canPublishComponentState()) throw new IllegalStateException("UI component state is not publishable");
        java.util.Objects.requireNonNull(component, "component");
        UiNode target = componentStateRoot(component);
        if (target == null || !component.acceptsInput())
            throw new IllegalArgumentException("Component is not active in this document");
        return target;
    }

    private UiComponentFloatBinding registerComponentBinding(UiComponentIdentity component, UiComponentFloatBinding binding) {
        try {
            if (componentPublications == null) componentPublications = new UiComponentPublicationQueue();
            componentPublications.register(component, binding);
            return binding;
        } catch (RuntimeException | Error failure) {
            binding.close();
            throw failure;
        }
    }

    boolean canPublishComponentState() {
        requireOwnerThread();
        return !released && !releaseRequested && !updatingTree;
    }

    /** Existing owner update boundary: a stable document performs no binding or tree traversal. */
    int flushComponentStateBindings() {
        if (componentPublications == null || !canPublishComponentState()) return 0;
        return componentPublications.drain(this);
    }

    /** Completed layout/portal geometry may reach paint this frame, without another layout. */
    int flushGeometryPaintBindings() {
        if (componentPublications == null || !canPublishComponentState()) return 0;
        return componentPublications.drainGeometryPaint(this);
    }

    void reportComponentPublicationFailure(RuntimeException failure) {
        FailureBoundary.requireRecoverable(failure);
        String message = failure.getMessage();
        diagnostics.counters().setLastError(message == null || message.isBlank() ? failure.toString() : message);
        if (UiRuntimeValidation.enabled() || errorPolicy == UiErrorPolicy.THROW) throw failure;
    }

    UiNode componentStateRoot(UiComponentIdentity component) {
        return findComponentRoot(root, component);
    }

    private void applyEnvironmentEffects(int effects, boolean layoutAlreadyInvalidated) {
        if ((effects & UiEnvironment.LAYOUT) != 0) {
            if (!layoutAlreadyInvalidated) layoutRevision++;
            environmentLayoutDirty = true;
        }
        if ((effects & UiEnvironment.PAINT) != 0) environmentPaintRevision++;
        if ((effects & UiEnvironment.BEHAVIOR) != 0) environmentBehaviorRevision++;
    }


    public UiRuntime() {
        this.textRenderer = new UiTextRenderer();
        this.layoutEngine = new UiLayoutEngine(textRenderer);
        this.assetRegistry = new UiAssetRegistry();
        this.renderer = new UiRenderer(textRenderer, assetRegistry);
        this.reconciler = new UiReconciler();
        this.actionRegistry = new UiActionRegistry();
        this.inputDispatcher = new UiInputDispatcher(actionRegistry, diagnostics.counters(), this::navigateVirtualCollection);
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
        setTree(spec, null, null, 0.0f, null);
    }

    /** Owner-side publication with a final admission check while reconciliation is reversible.
     * The check must not mutate the runtime, expose provisional nodes or run script/refresh callbacks.
     * A false result rolls back the candidate without changing the committed tree or its revisions.
     * Returns false on denial or a recoverable reconciliation failure (reported in diagnostics).
     */
    public boolean trySetTree(UiNodeSpec spec, java.util.function.BooleanSupplier admission) {
        java.util.Objects.requireNonNull(admission);
        return trySetTreeCandidate(spec, ignored -> admission.getAsBoolean());
    }

    /**
     * Runs a trusted native admission check against the actual reconciled candidate, after
     * render-program preparation and before any topology or lifecycle publication. Unlike
     * {@link #root()}, the argument is the candidate root even when the document root changes.
     * The argument is borrowed only for this call: never mutate or retain it, publish state,
     * refresh a source, run author callbacks, or invoke script from the predicate.
     *
     * @param spec authored root, or null to remove the document tree
     * @param admission read-only owner-side predicate, called with the nullable candidate root
     * @return true only if the candidate is published; false restores the reconciliation journal
     */
    public boolean trySetTreeCandidate(UiNodeSpec spec, java.util.function.Predicate<UiNode> admission) {
        return setTree(spec, null, null, 0.0f, java.util.Objects.requireNonNull(admission));
    }

    /**
     * Same-turn scalar receipt commit on a retained logical root. Reserve all writers before
     * calling this method. After render-program preparation and the read-only admission,
     * the terminal transfer may validate and commit existing reservations against the
     * provisional storage. A false result must leave predecessor receipts untouched.
     * Neither callback may render, lay out, refresh sources, write state, register new
     * writers, request teardown or invoke author code. The transfer is the final veto:
     * there is no further external admission callback after a successful transfer.
     * A document-root replacement must retain a semantic prefix. The terminal transfer
     * verifies the exact retained owner for each receipt and its candidate destination.
     * The old root remains authoritative for reservations until publication.
     *
     * @param spec authored candidate root
     * @param admission read-only lease check
     * @param transfer terminal same-turn receipt transaction, true on success
     * @return true if receipts and native candidate pass admission and the tree is published
     */
    public boolean trySetTreeWithPreparedScalars(UiNodeSpec spec, java.util.function.Predicate<UiNode> admission,
            java.util.function.Predicate<UiNode> transfer) {
        return setTree(spec, null, null, 0.0f, java.util.Objects.requireNonNull(admission),
                java.util.Objects.requireNonNull(transfer));
    }

    /** Checks the exact journal candidate and predecessor revision inside the terminal transfer. */
    public boolean isPreparedScalarCommitCurrent(UiNode candidate, long revision) {
        requireOwnerThread();
        return preparedScalarTransaction != null && candidate != null
                && candidate == preparedScalarTransaction.root() && isTreePublicationCurrent(revision);
    }

    /** Owner-thread receipt validation. During a terminal scalar transaction the candidate
     * is authoritative for membership, but a predecessor root proven by that exact journal
     * may still own reservations. Outside the transaction detached roots are never admitted.
     * This does not authorize registration, publication or access from a script lane.
     */
    public boolean isScalarReservationTargetCurrent(UiNode target, long ownerId) {
        requireOwnerThread();
        if (target == null || releaseRequested || released) return false;
        UiComponentIdentity owner = null;
        for (var identity : target.componentIdentities()) {
            if (identity.instanceId() == ownerId && identity.isMounted()) {
                owner = identity;
                break;
            }
        }
        if (owner == null) return false;
        var transaction = preparedScalarTransaction;
        if (transaction == null) return belongsToTree(target, root);
        // Retained native targets need only the ordinary parent-chain membership check.
        if (belongsToTree(target, transaction.root())) return true;
        var candidate = findComponentRoot(transaction.root(), owner);
        return candidate != null && belongsToTree(candidate, transaction.root())
                && transaction.retainsScalarTarget(target, candidate, ownerId);
    }

    /** Only an already reserved scalar transfer may use this exception to the tree-update fence. */
    boolean canTransferPreparedScalar() {
        requireOwnerThread();
        return canPublishComponentState() || preparedScalarTransaction != null && !releaseRequested && !released;
    }

    /**
     * Restores a retiring scalar's authored fallback in the active journal, without
     * mutating predecessor prop storage or retiring its writer. All targets must have
     * been validated against the retained candidate before staging any fallback.
     * Call only from the terminal prepared-scalar transaction before transfer preparation.
     *
     * @throws IllegalStateException outside that transaction or for a foreign target
     */
    public void stagePreparedScalarFallback(UiNode target, UiScalarProperty destination, float value) {
        requireOwnerThread();
        var transaction = preparedScalarTransaction;
        if (transaction == null || !isTreePublicationCurrent(treeRevision) || target == null
                || !belongsToTree(target, transaction.root()))
            throw new IllegalStateException("Scalar fallback outside retained native transaction");
        UiComponentFloatBinding.requireFloat(target, destination.property(), destination);
        transaction.stageScalarFallback(target, destination.property(), value);
    }

    /**
     * Publishes an indexed window through the existing tree transaction. A staged source
     * replacement becomes visible only after provisional reconciliation and render-program
     * construction succeed. Worker tickets never own the candidate index.
     */
    public void setVirtualTree(UiNode owner, UiVirtualViewport.Window ticket, UiNodeSpec spec, float overscan) {
        requireOwnerThread();
        if (liveVirtualViewport(owner) == null || ticket == null) throw new IllegalArgumentException("Invalid virtual owner or ticket");
        setTree(spec, owner, ticket, overscan, null);
    }

    /** Same admission boundary as trySetTree, including the provisional virtual index. */
    public boolean trySetVirtualTree(UiNode owner, UiVirtualViewport.Window ticket, UiNodeSpec spec, float overscan,
                                     java.util.function.BooleanSupplier admission) {
        java.util.Objects.requireNonNull(admission);
        return trySetVirtualTreeCandidate(owner, ticket, spec, overscan, ignored -> admission.getAsBoolean());
    }

    /**
     * Candidate-aware admission for an indexed window, with the same borrowed-root contract
     * as {@link #trySetTreeCandidate}. Denial also preserves the committed virtual index.
     */
    public boolean trySetVirtualTreeCandidate(UiNode owner, UiVirtualViewport.Window ticket, UiNodeSpec spec,
            float overscan, java.util.function.Predicate<UiNode> admission) {
        requireOwnerThread();
        if (liveVirtualViewport(owner) == null || ticket == null) throw new IllegalArgumentException("Invalid virtual owner or ticket");
        return setTree(spec, owner, ticket, overscan, java.util.Objects.requireNonNull(admission));
    }

    /**
     * Indexed-window variant of {@link #trySetTreeWithPreparedScalars}. The retained scroll
     * owner and actual rows are validated and the replacement index is prepared before the
     * terminal scalar transfer. Denial leaves the committed index, tree and receipts intact.
     * The index is published in the same owner turn, before component disposal callbacks.
     *
     * @return true only after the prepared receipts and the indexed tree are admitted
     */
    public boolean trySetVirtualTreeWithPreparedScalars(UiNode owner, UiVirtualViewport.Window ticket,
            UiNodeSpec spec, float overscan, java.util.function.Predicate<UiNode> admission,
            java.util.function.Predicate<UiNode> transfer) {
        requireOwnerThread();
        if (liveVirtualViewport(owner) == null || ticket == null) throw new IllegalArgumentException("Invalid virtual owner or ticket");
        return setTree(spec, owner, ticket, overscan, java.util.Objects.requireNonNull(admission),
                java.util.Objects.requireNonNull(transfer));
    }

    private boolean setTree(UiNodeSpec spec, UiNode virtualOwner, UiVirtualViewport.Window ticket, float overscan,
                            java.util.function.Predicate<UiNode> admission) {
        return setTree(spec, virtualOwner, ticket, overscan, admission, null);
    }

    private boolean setTree(UiNodeSpec spec, UiNode virtualOwner, UiVirtualViewport.Window ticket, float overscan,
                            java.util.function.Predicate<UiNode> admission,
                            java.util.function.Predicate<UiNode> transfer) {
        requireOwnerThread();
        if (released || releaseRequested) throw new IllegalStateException("UI document is released");
        if (updatingTree) throw new IllegalStateException("UI tree update is already active");
        UiVirtualViewport virtual = virtualOwner == null ? null : liveVirtualViewport(virtualOwner);
        if (virtualOwner != null && virtual == null) throw new IllegalArgumentException("Retired virtual owner");
        float viewport = virtual == null ? 0.0f : virtualViewportExtent(virtualOwner, virtual);
        var focusRequest = pendingVirtualFocus;
        boolean published = false;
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
                // Finish building the tape before checking the final owner lease. The old tape
                // references live nodes and must survive any veto or preparation failure.
                boolean renderChanged = transaction.renderProgramChanged();
                java.util.function.BooleanSupplier finalAdmission = () -> {
                    if (releaseRequested || admission != null && !admission.test(next) || releaseRequested) return false;
                    if (transfer == null) return true;
                    if (next == null || root == null || (next != root
                            && UiComponentIdentity.sharedPrefix(root.componentIdentities(), next.componentIdentities()) == 0))
                        return false;
                    preparedScalarTransaction = transaction;
                    try { return transfer.test(next); }
                    finally { preparedScalarTransaction = null; }
                };
                boolean admitted = renderChanged ? renderer.tryCompile(next, finalAdmission)
                        : finalAdmission.getAsBoolean();
                if (!admitted) {
                    diagnostics.counters().setLastError("");
                    return false;
                }
                if (renderChanged) renderProgramRevision++;
                if (nextIndex != null) {
                    nodesByKey = nextIndex;
                    diagnostics.counters().setNodeCount(nodeCount);
                }
                // All fallible preparation has completed; publish the index before
                // lifecycle callbacks can observe the committed row roots.
                if (virtualCommit != null) virtualCommit.publish();
                boolean layoutChanged = transaction.layoutChanged() || virtualCommit != null;
                if (layoutChanged) layoutRevision++;
                // Scalar removal can replace storage even when the authored snapshot was skipped.
                if (!unchanged || transaction.scalarFallbackChanged()) treeRevision++;
                root = next;
                applyEnvironmentEffects(transaction.commit(documentEnvironment), layoutChanged);
                if (!releaseRequested) declarativeMotion.sync(root);
            }
            if (!releaseRequested) {
                inputDispatcher.commitTree(root);
                published = true;
            }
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
                // Publication-driven portal and focus updates are commit effects, not rollback
                // effects. An independently stale opening is checked by the next normal
                // layout/paint/input boundary; a denied candidate must not retire its lease.
                if (published) {
                    if (portalLayer != null) portalLayer.prune();
                    completeVirtualFocus(focusRequest, virtualOwner, ticket);
                }
            }
        }
        return published;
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

    /** Preserve the direct-row opt-in for existing native callers. */
    public boolean setVirtualKeyboardNavigation(UiNode owner, boolean enabled) {
        return setVirtualKeyboardNavigation(owner, enabled ? UiVirtualViewport.FocusTarget.ROW_ROOT : null);
    }

    /**
     * Opt into axis-aware navigation for an exact row-relative focus path. Null disables it.
     * Only the scroll owner or the declared target may originate collection navigation;
     * unrelated descendants, explicit keyboard routes and native editors retain their input.
     */
    public boolean setVirtualKeyboardNavigation(UiNode owner, UiVirtualViewport.FocusTarget target) {
        requireOwnerThread();
        var virtual = liveVirtualViewport(owner);
        if (virtual == null || !owner.style().clip() || !virtual.windowLayout()
                || !inputDispatcher.hasCommittedRoot(root)) return false;
        if (java.util.Objects.equals(virtual.keyboardTarget(), target)) return true;
        virtual.setKeyboardTarget(target);
        virtualFocusSerial++;
        virtualRepeat = null;
        if (pendingVirtualFocus != null && pendingVirtualFocus.viewport().get() == virtual) {
            pendingVirtualFocus = null;
        }
        return true;
    }

    private boolean navigateVirtualCollection(UiNode focused, UiKeyboardEvent event) {
        requireOwnerThread();
        UiNode owner = focused, row = null;
        UiVirtualViewport virtual = null;
        // Walk only the bounded declared row path. The nearest opted-in viewport owns
        // admission; an unrelated descendant must not fall through to an outer collection.
        for (int depth = 0; owner != null && depth <= UiVirtualViewport.FocusTarget.MAX_DEPTH + 1; depth++) {
            virtual = liveVirtualViewport(owner);
            if (virtual != null && virtual.keyboardTarget() != null) break;
            row = owner;
            owner = owner.parent();
            virtual = null;
        }
        if (virtual == null || !owner.style().clip() || !virtual.windowLayout()) return false;
        var target = virtual.keyboardTarget();
        if (focused != owner && (row == null || virtualRow(owner, row.key()) != row
                || virtual.indexOf(row.key()) < 0 || target.resolve(row) != focused)) return false;
        var direction = switch (event.physicalKey()) {
            case InputKeys.HOME -> UiVirtualViewport.Navigation.FIRST;
            case InputKeys.END -> UiVirtualViewport.Navigation.LAST;
            case InputKeys.LEFT -> virtual.horizontal() ? UiVirtualViewport.Navigation.PREVIOUS : null;
            case InputKeys.RIGHT -> virtual.horizontal() ? UiVirtualViewport.Navigation.NEXT : null;
            case InputKeys.UP -> !virtual.horizontal() ? UiVirtualViewport.Navigation.PREVIOUS : null;
            case InputKeys.DOWN -> !virtual.horizontal() ? UiVirtualViewport.Navigation.NEXT : null;
            default -> null;
        };
        if (direction == null) return false;
        String cursor = focused == owner ? null : row.key();
        var pending = pendingVirtualFocus;
        if (focused == owner && pending != null && target.equals(pending.target()) && pending.viewport().get() == virtual
                && pending.rootId() == root.runtimeId() && pending.ownerId() == owner.runtimeId()
                && pending.generation() == virtual.generation()
                && pending.focusEpoch() == inputDispatcher.controlFocusEpoch()
                && pending.ownershipEpoch() == inputDispatcher.controlOwnershipEpoch()) cursor = pending.key();
        var repeat = virtualRepeat;
        if (event.repeat()) {
            if (repeat == null || repeat.physicalKey() != event.physicalKey()
                    || repeat.serial() != virtualFocusSerial) return false;
            var admitted = repeat.request();
            if (root == null || admitted.rootId() != root.runtimeId() || admitted.ownerId() != owner.runtimeId()
                    || admitted.viewport().get() != virtual || !target.equals(admitted.target())
                    || admitted.generation() != virtual.generation() || virtual.pendingGeneration() != 0
                    || admitted.focusEpoch() != inputDispatcher.controlFocusEpoch()
                    || admitted.ownershipEpoch() != inputDispatcher.controlOwnershipEpoch()
                    || !admitted.key().equals(cursor) || !virtual.itemEnabled(cursor)) return false;
            // Do not race a worker publication or issue an unbounded queue of window requests.
            if (focused == owner) return pending == admitted;
            if (pending != null) return false;
        } else {
            virtualRepeat = null;
        }
        var candidate = virtual.navigationKey(virtual.selection(), cursor, direction);
        if (candidate == null) return !event.repeat();
        if (event.repeat() && candidate.equals(cursor)) return true;
        long serial = virtualFocusSerial, beforeFocus = inputDispatcher.controlFocusEpoch();
        long ownership = inputDispatcher.controlOwnershipEpoch(), generation = virtual.generation();
        var documentRoot = root;
        if (!requestVirtualFocus(owner, candidate, target)) return !event.repeat();
        long afterFocus = inputDispatcher.controlFocusEpoch();
        if (virtualFocusSerial != serial + 1 || root != documentRoot || liveVirtualViewport(owner) != virtual
                || virtual.generation() != generation || virtual.pendingGeneration() != 0
                || inputDispatcher.controlOwnershipEpoch() != ownership || afterFocus - beforeFocus > 1
                || !target.equals(virtual.keyboardTarget())) return !event.repeat();
        var request = pendingVirtualFocus;
        if (request == null) {
            request = new VirtualFocusRequest(root.runtimeId(), owner.runtimeId(), candidate, target,
                    new java.lang.ref.WeakReference<>(virtual), generation, afterFocus, ownership);
        }
        virtualRepeat = new VirtualRepeat(request, virtualFocusSerial, event.physicalKey());
        return true;
    }

    /** Existing native callers target the direct row root. */
    public boolean requestVirtualFocus(UiNode owner, String key) {
        return requestVirtualFocus(owner, key, UiVirtualViewport.FocusTarget.ROW_ROOT);
    }

    /**
     * Explicit owner-turn navigation to a row-relative focus target. An off-window
     * request parks keyboard focus on the scroll owner until matching publication.
     * Missing or ambiguous paths never fall back to another control or the row root.
     */
    public boolean requestVirtualFocus(UiNode owner, String key, UiVirtualViewport.FocusTarget path) {
        requireOwnerThread();
        java.util.Objects.requireNonNull(path, "focus target");
        if (updatingTree || released || releaseRequested) return false;
        pendingVirtualFocus = null;
        virtualRepeat = null;
        long serial = ++virtualFocusSerial;
        var virtual = liveVirtualViewport(owner);
        if (virtual == null || !owner.style().clip() || !virtual.windowLayout()
                || virtual.pendingGeneration() != 0 || !virtual.itemEnabled(key)) return false;
        float extent = virtualViewportExtent(owner, virtual);
        if (!Float.isFinite(extent) || extent <= 0.0f) return false;
        var documentRoot = root;
        long generation = virtual.generation();
        var row = virtualRow(owner, key);
        var target = row == null ? owner : path.resolve(row);
        if (target == null || !inputDispatcher.focusNavigationTarget(documentRoot, target)
                || virtualFocusSerial != serial || root != documentRoot || liveVirtualViewport(owner) != virtual
                || virtual.generation() != generation || virtual.pendingGeneration() != 0 || !virtual.itemEnabled(key)
                || virtualViewportExtent(owner, virtual) != extent || virtualRow(owner, key) != row
                || row != null && path.resolve(row) != target) return false;
        if (!virtual.scrollToKey(key, UiVirtualViewport.Alignment.NEAREST, extent, true)) return false;
        if (row == null) {
            pendingVirtualFocus = new VirtualFocusRequest(root.runtimeId(), owner.runtimeId(), key, path,
                    new java.lang.ref.WeakReference<>(virtual), generation,
                    inputDispatcher.controlFocusEpoch(), inputDispatcher.controlOwnershipEpoch());
        }
        return true;
    }

    /** Explicit cancellation does not change scroll offsets or the current keyboard focus. */
    public void cancelVirtualFocus() {
        requireOwnerThread();
        pendingVirtualFocus = null;
        virtualRepeat = null;
        virtualFocusSerial++;
    }

    private static UiNode virtualRow(UiNode owner, String key) {
        for (var child : owner.children()) {
            if (key.equals(child.key())) return child;
        }
        return null;
    }

    private void completeVirtualFocus(VirtualFocusRequest request, UiNode owner, UiVirtualViewport.Window ticket) {
        // A callback may have published another tree or requested a new navigation intent.
        if (request == null || pendingVirtualFocus != request) return;
        pendingVirtualFocus = null;
        var repeat = virtualRepeat;
        boolean carriesRepeat = repeat != null && repeat.request() == request && repeat.serial() == virtualFocusSerial;
        if (carriesRepeat) virtualRepeat = null;
        if (root == null || owner == null || ticket == null || root.runtimeId() != request.rootId()
                || owner.runtimeId() != request.ownerId() || ticket.generation() != request.generation()
                || inputDispatcher.controlFocusEpoch() != request.focusEpoch()
                || inputDispatcher.controlOwnershipEpoch() != request.ownershipEpoch()
                || inputDispatcher.state().focusedNode() != owner || !owner.state().focusVisible()) return;
        var virtual = liveVirtualViewport(owner);
        if (virtual == null || virtual != request.viewport().get() || virtual.generation() != request.generation()
                || virtual.pendingGeneration() != 0 || !virtual.itemEnabled(request.key())) return;
        var row = virtualRow(owner, request.key());
        var target = request.target().resolve(row);
        if (target == null || !inputDispatcher.focusNavigationTarget(root, target)) return;
        // Renew only the exact pending lease which just transferred to its declared target.
        if (carriesRepeat && virtualRepeat == null && virtualFocusSerial == repeat.serial()
                && root != null && root.runtimeId() == request.rootId() && liveVirtualViewport(owner) == virtual
                && virtual.generation() == request.generation() && virtual.pendingGeneration() == 0
                && request.target().equals(virtual.keyboardTarget())
                && inputDispatcher.controlOwnershipEpoch() == request.ownershipEpoch()
                && inputDispatcher.controlFocusEpoch() == request.focusEpoch() + 1
                && request.target().resolve(virtualRow(owner, request.key())) == target) {
            var moved = new VirtualFocusRequest(request.rootId(), request.ownerId(), request.key(), request.target(),
                    request.viewport(), request.generation(), inputDispatcher.controlFocusEpoch(), request.ownershipEpoch());
            virtualRepeat = new VirtualRepeat(moved, repeat.serial(), repeat.physicalKey());
        }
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
        pendingVirtualFocus = null;
        virtualRepeat = null;
        virtualFocusSerial++;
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
            declarativeMotion.clear();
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
        flushComponentStateBindings();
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
        flushGeometryPaintBindings();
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
        if (patched != 0) inputDispatcher.pruneInactive();
        diagnostics.counters().addPatchNanos(System.nanoTime() - start);
        diagnostics.counters().setPropPatchCount(patched);
        return patched;
    }

    /**
     * Retarget an existing finite Float property on a live native node.
     * An explicit normal writer or a tree revision change revokes the animation lease.
     */
    public void animateFloatProperty(UiNode node, String property, float target, long durationMs,
                                     combatant.client.runtime.animation.easing.EasingCurve curve, long nowNanos) {
        requireOwnerThread();
        if (released || releaseRequested || updatingTree || node == null || !belongsToTree(node, root))
            throw new IllegalArgumentException("Animation target is not a live document node");
        root.state().ensureMotionScope(nowNanos).animateProperty(this, node, property, target,
                UiMotionScope.durationNanos(durationMs), curve, nowNanos);
    }

    /** Starts or explicitly replaces a shared scalar playback on an existing finite Float property. */
    public void playFloatProperty(UiNode node, String property,
                                  combatant.client.runtime.animation.track.ScalarPlayback playback, long nowNanos) {
        requireOwnerThread();
        if (released || releaseRequested || updatingTree || node == null || !belongsToTree(node, root))
            throw new IllegalArgumentException("Animation target is not a live document node");
        root.state().ensureMotionScope(nowNanos).playProperty(this, node, property, playback, nowNanos);
    }

    /** Retargets a live physical property activation at the accepted owner boundary. */
    public boolean retargetFloatProperty(UiNode node, String property,
                                         combatant.client.runtime.animation.track.ScalarRetarget instruction, long nowNanos) {
        requireOwnerThread();
        if (released || releaseRequested || updatingTree || node == null || !belongsToTree(node, root))
            throw new IllegalArgumentException("Animation target is not a live document node");
        return root.state().ensureMotionScope(nowNanos).retargetProperty(this, node, property, instruction, nowNanos);
    }

    /** Cancels a current property lease, optionally restoring its pre-admission base value. */
    public boolean cancelFloatProperty(UiNode node, String property, boolean restoreBase, long nowNanos) {
        requireOwnerThread();
        if (released || releaseRequested || updatingTree || node == null || !belongsToTree(node, root)) return false;
        return root.state().ensureMotionScope(nowNanos).cancelProperty(this, node, property, restoreBase, nowNanos);
    }

    /** Binds one shared timeline to an exclusive group of native finite Float properties. */
    public UiFloatTimeline playFloatTimeline(
            combatant.client.runtime.animation.timeline.ScalarTimeline timeline,
            combatant.client.runtime.animation.timeline.TimelineOutputBindings routing,
            java.util.List<UiFloatTimeline.Target> targets, long nowNanos) {
        requireOwnerThread();
        if (released || releaseRequested || updatingTree || root == null)
            throw new IllegalStateException("Animation document is not live");
        return root.state().ensureMotionScope(nowNanos).playTimeline(this, timeline, routing, targets, nowNanos);
    }

    boolean isLiveAnimationTarget(UiNode node) {
        return !released && !releaseRequested && !updatingTree && node != null && belongsToTree(node, root);
    }

    /** Owner-thread sampling hook for materialized animations; render() calls this before layout. */
    int advanceDeclarativeMotion(long nowNanos) {
        requireOwnerThread();
        if (released || releaseRequested || root == null) return 0;
        return declarativeMotion.advance(root, nowNanos);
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

    /**
     * Tests a committed tree revision against the current document lifetime without entering
     * the owner thread. Safe on a script lane; this observation does not authorize access to
     * nodes or guarantee that the revision remains current after the call.
     * @param revision the native revision captured by the document owner
     * @return true if the revision still matches and teardown has not been requested
     */
    public boolean isTreePublicationCurrent(long revision) {
        return treeRevision == revision && !releaseRequested && !released;
    }
    public long layoutRevision() { return layoutRevision; }
    public long renderProgramRevision() { return renderProgramRevision; }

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
            for (int i = 0, n = nodes.size(); i < n; i++) {
                UiNode node = nodes.get(i);
                if (node.patchProps(patch)) {
                    if (node.lastPatchChangedLayout()) propPatchRequiresLayout = true;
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
            for (int i = 0, n = nodes.size(); i < n; i++) {
                UiNode node = nodes.get(i);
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
        flushComponentStateBindings();
        if (released || releaseRequested) return;
        long start = System.nanoTime();
        if (root != null) declarativeMotion.advance(root, start);
        UiNode paintRoot = root;
        UiState motionRoot = paintRoot == null ? null : paintRoot.state();
        if (motionRoot != null) motionRoot.beginMotionFrame(start);
        boolean layoutMotionActive = motionRoot != null && motionRoot.takeLayoutMotionActive();
        try {
            if (hasLayout) {
                long fontGeneration = Fonts.generation();
                boolean scrollChanged = UiScrollRuntime.tick(paintRoot, start);
                if (scrollChanged || layoutMotionActive || environmentLayoutDirty
                        || fontGeneration != lastLayoutFontGeneration
                        || paintRoot != null && paintRoot.assignmentDirty()) {
                    if (context != null && context.textRenderer() != null) lastLayoutTextRenderer = context.textRenderer();
                    layoutEngine.layout(paintRoot, lastLayoutTextRenderer, lastLayoutX, lastLayoutY, lastLayoutWidth, lastLayoutHeight);
                    lastLayoutFontGeneration = fontGeneration;
                    environmentLayoutDirty = false;
                }
            }
            inputDispatcher.setCoordinateTransform(context != null ? context.transform() : null);
            if (afterScrollLayout != null) afterScrollLayout.run();
            if (released || releaseRequested || root != paintRoot) return;
            if (hasLayout && portalLayer != null) portalLayer.refresh(lastLayoutTextRenderer);
            if (released || releaseRequested || root != paintRoot) return;
            flushGeometryPaintBindings();
            if (released || releaseRequested || root != paintRoot) return;
            inputDispatcher.pruneInactive();
            renderer.render(paintRoot, context);
            diagnostics.counters().setRenderNanos(System.nanoTime() - start);
        } finally {
            if (motionRoot != null) motionRoot.endMotionFrame();
        }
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
        var resolvedStyle = previous != null && resolved != null
                && spec.style() == previous.style()
                && spec.inlineStyle() == previous.inlineStyle()
                && spec.styleClass().equals(previous.styleClass())
                ? resolved.style() : styleResolver.resolve(spec);
        if (spec.isDetachedSnapshot()) {
            return UiNodeSpec.fromDetachedSnapshot(spec.key(), spec.type(), spec.props(), resolvedStyle,
                    spec.styleClass(), UiInlineStyle.EMPTY,
                    spec.events(), spec.metadata(), children);
        }
        return new UiNodeSpec(
                spec.key(),
                spec.type(),
                spec.props(),
                resolvedStyle,
                spec.styleClass(),
                spec.events(),
                spec.metadata(),
                children
        );
    }
}
