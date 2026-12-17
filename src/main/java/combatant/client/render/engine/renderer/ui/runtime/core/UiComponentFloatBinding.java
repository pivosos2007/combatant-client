/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.runtime.OwnerScope;

import java.util.List;
import java.util.Objects;
import java.util.function.DoubleSupplier;
import java.util.function.Function;

/** Owner-thread, revision-driven native property publication for a retained logical component.
 * A source revision or a replacement of the target storage makes the binding pending.
 * A projection must be a pure native function of the supplied value. No V8 callbacks are admitted.
 */
public final class UiComponentFloatBinding implements AutoCloseable {
    private final Thread thread = Thread.currentThread();
    private UiRuntime runtime;
    private UiComponentIdentity component;
    private UiComponentIdentity.Cell source;
    private UiComponentIdentity.StateSubscription receipt;
    private DoubleSupplier projection;
    private String property;
    private final UiScalarProperty contract;
    private final boolean lateGeometryPaint;
    private UiNode node;
    private UiProps props;
    private long treeRevision;
    private int slot = -1;
    private int secondSlot = -1;
    private float lastPublishedOutput;
    private float lastPublishedSecondOutput;
    private UiComponentIdentity.DoublePairValueCell sizeSource;
    private boolean scopedScalar;
    private boolean publishing;
    private UiComponentPublicationQueue publicationQueue;
    private boolean publicationPending;
    private boolean publicationRouteDirty;
    private UiComponentFloatBinding predecessor;
    private UiComponentFloatBinding reservedSuccessor;

    private UiComponentFloatBinding(UiRuntime runtime, UiComponentIdentity component, UiNode node,
            UiComponentIdentity.Cell source, UiComponentIdentity.StateSubscription receipt,
            String property, UiScalarProperty contract, DoubleSupplier projection) {
        this.contract = contract;
        this.lateGeometryPaint = contract == UiScalarProperty.RUNTIME_OPACITY
                && source.dependsOnGeometry() && !source.dependsOnHostOperator();
        this.runtime = runtime;
        this.component = component;
        this.node = node;
        this.source = source;
        this.receipt = receipt;
        this.property = property;
        this.projection = projection;
        this.treeRevision = runtime.treeRevision();
    }

    static <C extends UiComponentIdentity.Cell> UiComponentFloatBinding create(UiRuntime runtime,
            UiComponentIdentity component, UiNode target, UiComponentIdentity.StateKey<C> source,
            String property, UiScalarProperty contract, Function<C, DoubleSupplier> projection) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(projection, "projection");
        if (property == null || property.isBlank() || "disabled".equals(property) || "stateValues".equals(property))
            throw new IllegalArgumentException("Invalid UI float property binding");
        requireFloat(target, property, contract);
        UiComponentPublicationQueue.requireAvailable(target, property, null, null);
        long tree = runtime.treeRevision();
        var cell = component.state(source);
        if (cell.dependsOnGeometry() && contract != UiScalarProperty.RUNTIME_OPACITY)
            throw new IllegalArgumentException("UI layout geometry can only feed a typed paint destination");
        if (contract != null) {
            if (!(cell instanceof UiComponentIdentity.DoubleValueCell number))
                throw new IllegalArgumentException("Typed UI scalar destination requires a numeric state cell");
            contract.requireSource(number);
        }
        var sampler = Objects.requireNonNull(projection.apply(cell), "sampler");
        requireUnchangedAdmission(runtime, component, tree);
        requireFloat(target, property, contract);
        UiComponentPublicationQueue.requireAvailable(target, property, null, null);
        var owner = component.owner();
        var receipt = cell.subscribe(owner);
        var binding = new UiComponentFloatBinding(runtime, component, target, cell, receipt, property, contract, sampler);
        try { return owner.own(binding); }
        catch (RuntimeException | Error failure) {
            binding.close();
            throw failure;
        }
    }

    /**
     * Validates the current output of a prospective scoped scalar without acquiring a
     * destination, subscription or retained expression key. The owner must repeat validation
     * at admission because input values can change between preparation and publication.
     *
     * @param component mounted component owning the input keys
     * @param program compiled single-output expression
     * @param inputs native double state keys in program input order
     * @param destination typed destination whose unit the output must satisfy
     * @throws IllegalArgumentException if the program or current output is invalid
     * @throws IllegalStateException if the component cannot create a scoped expression
     */
    public static void validateInitialScalarOutput(UiComponentIdentity component, UiScalarExpression program,
            List<UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell>> inputs, UiScalarProperty destination) {
        var cell = component.scopedScalarExpression(program, inputs);
        destination.requireSource(cell);
        finiteFloat(cell.get());
    }

    /** Replaceable pure scalar, scoped by a caller-owned child lifetime. No retained state key
     * or permanent owner-stack entry is created for the private expression cell.
     */
    static UiComponentFloatBinding createScopedScalar(UiRuntime runtime, UiComponentIdentity component,
            UiNode target, UiComponentIdentity.ProgramDoubleCell cell, UiScalarProperty contract,
            combatant.client.runtime.OwnerScope scope) {
        UiComponentPublicationQueue.requireAvailable(target, contract.property(), null, null);
        contract.requireSource(cell);
        // Validate the initial output before acquiring a writer or its subscription.
        finiteFloat(cell.get());
        var receipt = cell.subscribe(scope);
        var binding = new UiComponentFloatBinding(runtime, component, target, cell, receipt,
                contract.property(), contract, cell::get);
        binding.scopedScalar = true;
        try { return scope.own(binding); }
        catch (RuntimeException | Error failure) {
            binding.close();
            throw failure;
        }
    }

    /** Reserves a successor for this exact scalar destination. The successor owns its input
     * receipt and queue entries but cannot publish until the predecessor transfers the claim.
     * Closing either the successor scope or the predecessor cancels an uncommitted reservation.
     */
    public UiComponentFloatBinding reserveScopedReplacement(UiScalarExpression program,
            List<UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell>> inputs, OwnerScope scope) {
        checkThread();
        Objects.requireNonNull(scope, "scope").requireOpen();
        if (!isActive() || contract == null || sizeSource != null || publicationQueue == null
                || reservedSuccessor != null || publishing)
            throw new IllegalStateException("Scalar writer cannot reserve a replacement");
        var queue = publicationQueue;
        queue.requireIdle();
        var target = runtime.componentStateRoot(component);
        long tree = runtime.treeRevision();
        requireUnchangedAdmission(runtime, component, tree);
        if (target == null) throw new IllegalStateException("Scalar replacement target retired");
        requireFloat(target, property, contract);
        UiComponentPublicationQueue.requireAvailable(target, property, null, this);
        var cell = component.scopedScalarExpression(program, inputs);
        contract.requireSource(cell);
        finiteFloat(cell.get());
        var subscription = cell.subscribe(scope);
        var successor = new UiComponentFloatBinding(runtime, component, target, cell, subscription,
                property, contract, cell::get);
        successor.scopedScalar = true;
        try {
            successor.predecessor = this;
            reservedSuccessor = successor;
            scope.own(successor);
            queue.register(component, successor);
            return successor;
        } catch (RuntimeException | Error failure) {
            successor.close();
            throw failure;
        }
    }

    /** Validates a reserved destination, evaluates its current output and reserves pending
     * publication work without retiring the predecessor. Call on the document owner thread,
     * outside publication draining. The returned transfer is only valid for this owner turn.
     *
     * @return a prepared transfer for this exact reservation, state revision and prop storage
     * @throws IllegalStateException if the reservation, owner or target is stale
     * @throws IllegalArgumentException if the destination or current output is invalid
     */
    public PreparedTransfer prepareReservedReplacement(UiComponentFloatBinding successor) {
        validateReservedReplacement(successor);
        // A dormant successor may have received new inputs since reservation.
        finiteFloat(successor.projection.getAsDouble());
        // Reserve pending work before retiring the previous receipt. A drain may have
        // skipped the dormant successor since it was registered.
        publicationQueue.prepareActivation(successor);
        return new PreparedTransfer(this, successor, component.revision(), successor.node.props());
    }

    private void validateReservedReplacement(UiComponentFloatBinding successor) {
        checkThread();
        if (successor == null || successor != reservedSuccessor || successor.predecessor != this
                || !isActive() || publishing || publicationQueue == null
                || successor.publicationQueue != publicationQueue || successor.receipt == null
                || !successor.receipt.isActive())
            throw new IllegalStateException("Scalar replacement reservation stale");
        publicationQueue.requireIdle();
        // Unlike registration or ordinary publication, an existing reservation may be
        // validated at the terminal native journal boundary, before the tree revision advances.
        if (!runtime.canTransferPreparedScalar() || runtime.treeRevision() != successor.treeRevision
                || !component.acceptsInput())
            throw new IllegalStateException("Scalar replacement changed during transfer");
        if (!successor.node.componentIdentities().contains(component)
                || !runtime.isScalarReservationTargetCurrent(successor.node, component.instanceId()))
            throw new IllegalStateException("Scalar replacement target changed");
        requireFloat(successor.node, successor.property, successor.contract);
    }

    /** A prepared scalar transfer. The owner must prepare the complete batch before committing
     * any transfer, without intervening state/tree mutations or publication drains. This token
     * neither owns nor extends the reservation lifetime; close the successor to abort.
     */
    public static final class PreparedTransfer {
        private UiComponentFloatBinding previous, next;
        private UiProps storage;
        private final long componentRevision;

        private PreparedTransfer(UiComponentFloatBinding previous, UiComponentFloatBinding next,
                                 long componentRevision, UiProps storage) {
            this.previous = previous;
            this.next = next;
            this.componentRevision = componentRevision;
            this.storage = storage;
        }

        /**
         * Checks the exact prepared receipt, component revision and prop storage without
         * consuming the token or transferring the destination. Batch owners use this after
         * their final admission predicate and before committing any transfer. No expression
         * evaluation or publication work is performed here.
         *
         * @throws IllegalStateException if already consumed or preparation has been invalidated
         * @throws IllegalArgumentException if the destination is no longer a valid finite float
         */
        public void validateCurrent() {
            var predecessor = previous;
            var successor = next;
            if (predecessor == null) throw new IllegalStateException("Scalar transfer already consumed");
            predecessor.validateReservedReplacement(successor);
            if (predecessor.component.revision() != componentRevision || successor.node.props() != storage
                    || !successor.publicationPending())
                throw new IllegalStateException("Scalar transfer preparation changed");
        }

        /** Transfers the prepared receipt without evaluating its expression again or allocating
         * publication work. A stale token leaves the predecessor active.
         *
         * @throws IllegalStateException if already consumed or preparation has been invalidated
         * @throws IllegalArgumentException if the destination is no longer a valid finite float
         */
        public void commit() {
            var predecessor = previous;
            var successor = next;
            if (predecessor == null) throw new IllegalStateException("Scalar transfer already consumed");
            predecessor.checkThread();
            // Every owner-side attempt consumes the token, including rejection.
            try {
                validateCurrent();
            } finally {
                previous = next = null;
                storage = null;
            }
            predecessor.transferReservedReplacement(successor);
        }
    }

    /** Validates and transfers a single reservation in the same owner turn. */
    public void commitReservedReplacement(UiComponentFloatBinding successor) {
        prepareReservedReplacement(successor).commit();
    }

    private void transferReservedReplacement(UiComponentFloatBinding successor) {
        if (slot >= 0 && source instanceof UiComponentIdentity.ProgramDoubleCell && !source.dependsOnHostOperator()) {
            // Preserve the last accepted destination across transfer, without acknowledging the new input receipt.
            successor.node = node;
            successor.props = props;
            successor.treeRevision = treeRevision;
            successor.slot = slot;
            successor.lastPublishedOutput = lastPublishedOutput;
        }
        reservedSuccessor = null;
        close();
        successor.predecessor = null;
    }

    /** Pair publication uses one receipt and one worklist entry, not two independent writers. */
    static UiComponentFloatBinding createSize(UiRuntime runtime, UiComponentIdentity component, UiNode target,
            UiComponentIdentity.StateKey<? extends UiComponentIdentity.DoublePairValueCell> source) {
        var width = UiScalarProperty.INTRINSIC_WIDTH;
        var height = UiScalarProperty.INTRINSIC_HEIGHT;
        requireFloat(target, width.property(), width);
        requireFloat(target, height.property(), height);
        UiComponentPublicationQueue.requireAvailable(target, width.property(), height.property(), null);
        long tree = runtime.treeRevision();
        var cell = component.state(Objects.requireNonNull(source, "source"));
        if (cell.unit() != width.unit()) throw new IllegalArgumentException("UI size binding requires logical px");
        if (cell.dependsOnGeometry()) throw new IllegalArgumentException("UI layout geometry cannot feed intrinsic size");
        requireUnchangedAdmission(runtime, component, tree);
        UiComponentPublicationQueue.requireAvailable(target, width.property(), height.property(), null);
        var owner = component.owner();
        var receipt = cell.subscribe(owner);
        var binding = new UiComponentFloatBinding(runtime, component, target, cell, receipt,
                width.property(), width, cell::x);
        binding.sizeSource = cell;
        try { return owner.own(binding); }
        catch (RuntimeException | Error failure) {
            binding.close();
            throw failure;
        }
    }

    /** Owner-side publication preflight on the current committed root, independent of whether
     * the next authored tree adds or replaces the property slot. Only the exact previously
     * admitted writer may be excluded. No state cells or subscriptions are created.
     */
    public static void requireScalarDestinationAvailable(UiNode target, UiScalarProperty destination,
            UiComponentFloatBinding replacing) {
        UiComponentPublicationQueue.requireAvailable(Objects.requireNonNull(target, "target"),
                Objects.requireNonNull(destination, "destination").property(), null, replacing);
    }

    boolean claims(String destination) {
        return property.equals(destination) || sizeSource != null
                && UiScalarProperty.INTRINSIC_HEIGHT.property().equals(destination);
    }

    private static void requireUnchangedAdmission(UiRuntime runtime, UiComponentIdentity component, long tree) {
        if (!runtime.canPublishComponentState() || runtime.treeRevision() != tree || !component.acceptsInput())
            throw new IllegalStateException("UI component changed during property binding admission");
    }

    void validateRegistration() {
        checkThread();
        requireUnchangedAdmission(runtime, component, treeRevision);
        if (runtime.componentStateRoot(component) != node)
            throw new IllegalStateException("UI property binding target changed during admission");
        // A scoped writer may reserve a destination introduced by the pending document.
        // Immediate scoped bindings validate it on entry, staged ones at candidate commit.
        if (!scopedScalar || predecessor != null) requireFloat(node, property, contract);
        if (sizeSource != null) {
            var height = UiScalarProperty.INTRINSIC_HEIGHT;
            requireFloat(node, height.property(), height);
        }
        UiComponentPublicationQueue.requireAvailable(node, property,
                sizeSource == null ? null : UiScalarProperty.INTRINSIC_HEIGHT.property(), predecessor);
    }

    void attachPublicationQueue(UiComponentPublicationQueue queue) {
        checkThread();
        if (publicationQueue != null || receipt == null)
            throw new IllegalStateException("Invalid UI binding queue registration");
        publicationQueue = queue;
    }

    UiComponentIdentity.Cell[] publicationInputs() {
        checkThread();
        return source.publicationInputs();
    }

    boolean isDirectSource(UiComponentIdentity.Cell input) { return source == input; }

    /** Only compiler-controlled paint expressions may execute after layout. */
    boolean lateGeometryPaint() { return lateGeometryPaint; }

    void markPublicationRouteDirty() { publicationRouteDirty = true; }

    boolean publicationRouteDirty() { return publicationRouteDirty; }

    void clearPublicationRouteDirty() { publicationRouteDirty = false; }

    boolean markPublicationPending() {
        if (publicationPending) return false;
        publicationPending = true;
        return true;
    }

    boolean publicationPending() { return publicationPending; }

    void clearPublicationPending() { publicationPending = false; }

    public boolean isActive() {
        checkThread();
        return predecessor == null && receipt != null && receipt.isActive();
    }

    /** Reconciliation-only: bridge the effective value of a live scoped writer into fresh
     * candidate storage. Do not evaluate the program or acknowledge an input revision. A dormant
     * successor, retired writer or incompatible destination must not modify the candidate.
     */
    void preserveScopedOutput(UiNode target, UiProps previous) {
        if (!scopedScalar || !isActive() || slot < 0) return;
        if (contract != UiScalarProperty.RUNTIME_OPACITY
                && !UiPropLayoutDependency.affectsLayout(target.type(), property)) return;
        if (!(previous.get(property) instanceof Float effective) || !Float.isFinite(effective)
                || !(target.props().get(property) instanceof Number authored)
                || !Float.isFinite(authored.floatValue())) return;
        target.stageScopedScalar(property, effective);
    }

    /** Publishes only on a pending revision or new native storage. Returns actual value change.
     * A normal writer may overwrite this value between publications; destination claims exclude
     * only other reactive bindings. A failed projection or rejected publication leaves the receipt pending.
     */
    public boolean publish() {
        checkThread();
        if (publishing) throw new IllegalStateException("Reentrant UI component property publication");
        if (!isActive()) return false;
        UiRuntime document = runtime;
        if (!document.canPublishComponentState()) return false;
        publishing = true;
        try {
            // Install the active dependency route before any derived evaluation or projection.
            // Even an equal output or failed expression must remain subscribed to its new inputs.
            if (publicationQueue != null) publicationQueue.refreshInputs(this);
            long tree = document.treeRevision();
            UiNode target = tree == treeRevision ? node : document.componentStateRoot(component);
            if (target == null) { close(); return false; }
            UiProps storage = target.props();
            boolean rebound = target != node || storage != props || slot < 0;
            var subscription = receipt;
            var mapper = projection;
            var pair = sizeSource;
            // Geometry may be unavailable across a compatible root replacement. Retain the
            // previous compiled publication without evaluating or acknowledging the new input.
            if (source.dependsOnGeometry() && !(publicationQueue != null
                    ? publicationQueue.geometryInputsReady(this)
                    : UiComponentPublicationQueue.geometryInputsReady(source.publicationInputs()))) {
                return rebound && restoreLastPublication(document, subscription, target, storage, tree, pair);
            }
            if (!rebound && !subscription.hasChanges()) {
                // A compatible keyed reorder needs no write or projection.
                if (currentOrRequeue(document, subscription, target, storage, tree)) treeRevision = tree;
                return false;
            }
            if (!currentOrRequeue(document, subscription, target, storage, tree)) return false;
            var height = UiScalarProperty.INTRINSIC_HEIGHT;
            if (rebound) {
                requireFloat(target, property, contract);
                if (pair != null) requireFloat(target, height.property(), height);
            }
            long revision;
            float output;
            float secondOutput = 0;
            try {
                revision = subscription.revision();
                if (!currentOrRequeue(document, subscription, target, storage, tree)) return false;
                output = finiteFloat(mapper.getAsDouble());
                if (pair != null) {
                    if (!currentOrRequeue(document, subscription, target, storage, tree)) return false;
                    secondOutput = finiteFloat(pair.y());
                    if (output < 0 || secondOutput < 0)
                        throw new IllegalArgumentException("UI intrinsic size pair must be non-negative");
                }
            } catch (IllegalArgumentException failure) {
                if (rebound) restoreLastPublication(document, subscription, target, storage, tree, pair);
                throw failure;
            }
            if (!currentOrRequeue(document, subscription, target, storage, tree)) return false;
            if (subscription.revision() != revision || !currentOrRequeue(document, subscription, target, storage, tree))
                return false;
            int resolved = rebound ? target.bindDynamicProperty(property) : slot;
            int secondResolved = pair == null ? -1 : rebound ? target.bindDynamicProperty(height.property()) : secondSlot;
            // Validate and resolve both lanes before either write. Intrinsic size properties
            // have no synchronous user callback; layout observes the pair at the next boundary.
            boolean changed = target.patchIndexedFloat(resolved, output);
            if (pair != null) changed |= target.patchIndexedFloat(secondResolved, secondOutput);
            node = target;
            props = target.props();
            treeRevision = tree;
            slot = resolved;
            secondSlot = secondResolved;
            lastPublishedOutput = output;
            lastPublishedSecondOutput = secondOutput;
            subscription.acknowledge(revision);
            return changed;
        } finally { publishing = false; }
    }

    private boolean restoreLastPublication(UiRuntime document, UiComponentIdentity.StateSubscription subscription,
            UiNode target, UiProps storage, long tree, UiComponentIdentity.DoublePairValueCell pair) {
        if (slot < 0 || contract == null || source.dependsOnHostOperator()
                || (pair == null ? !(source instanceof UiComponentIdentity.ProgramDoubleCell)
                        : !(pair instanceof UiComponentIdentity.ProgramDoublePairCell) || secondSlot < 0)
                || !currentOrRequeue(document, subscription, target, storage, tree)) return false;
        requireFloat(target, property, contract);
        var height = UiScalarProperty.INTRINSIC_HEIGHT;
        if (pair != null) requireFloat(target, height.property(), height);
        // Resolve both destinations before restoring either lane of the last accepted pair.
        int resolved = target.bindDynamicProperty(property);
        int secondResolved = pair == null ? -1 : target.bindDynamicProperty(height.property());
        boolean changed = target.patchIndexedFloat(resolved, lastPublishedOutput);
        if (pair != null) changed |= target.patchIndexedFloat(secondResolved, lastPublishedSecondOutput);
        node = target;
        props = target.props();
        treeRevision = tree;
        slot = resolved;
        secondSlot = secondResolved;
        return changed;
    }

    private boolean currentOrRequeue(UiRuntime document, UiComponentIdentity.StateSubscription subscription,
            UiNode target, UiProps storage, long tree) {
        if (runtime != document || receipt != subscription || !subscription.isActive()
                || !document.canPublishComponentState() || document.treeRevision() != tree) return false;
        if (target.props() == storage) return true;
        // A same-tree storage replacement has no source or tree invalidation to retry this work.
        if (publicationQueue != null) publicationQueue.enqueue(this);
        return false;
    }

    private static float finiteFloat(double value) {
        if (!Double.isFinite(value) || Math.abs(value) > Float.MAX_VALUE)
            throw new IllegalArgumentException("UI property projection outside finite float range");
        return (float) value;
    }

    static void requireFloat(UiNode node, String property, UiScalarProperty contract) {
        if (contract != null) contract.requireTarget(node);
        if (!(node.props().get(property) instanceof Float value) || !Float.isFinite(value))
            throw new IllegalArgumentException("UI binding requires an existing finite Float: " + property);
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("UI property binding owner thread required");
    }

    @Override public void close() {
        checkThread();
        var staged = reservedSuccessor;
        reservedSuccessor = null;
        if (staged != null) staged.close();
        var previous = predecessor;
        predecessor = null;
        if (previous != null && previous.reservedSuccessor == this) previous.reservedSuccessor = null;
        var retired = receipt;
        var queue = publicationQueue;
        publicationQueue = null;
        if (queue != null) queue.unregister(component, this);
        receipt = null;
        runtime = null;
        component = null;
        source = null;
        projection = null;
        sizeSource = null;
        property = null;
        node = null;
        props = null;
        slot = secondSlot = -1;
        if (retired != null) retired.close();
    }
}
