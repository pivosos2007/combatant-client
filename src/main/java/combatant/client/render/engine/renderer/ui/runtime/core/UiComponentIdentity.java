/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import combatant.client.runtime.OwnerScope;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.DoubleBinaryOperator;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Function;
import java.util.function.LongBinaryOperator;
import java.util.function.LongUnaryOperator;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/** Owner-thread component instance retained independently of its native root.
 * State and resource registration are available only after reconciliation commits.
 */
public final class UiComponentIdentity {
    private static final String PREFIX = "@component:";
    private static final AtomicLong NEXT_ID = new AtomicLong(1L);

    private static final int MAX_STATE_CELLS = 256;
    private static final int MAX_STATE_SUBSCRIPTIONS = 256;
    private enum Phase { PROVISIONAL, MOUNTED, RETIRED }

    private final long instanceId;
    private final String componentType;
    private final String localKey;
    private final Thread thread = Thread.currentThread();
    private volatile Phase phase = Phase.PROVISIONAL;
    private OwnerScope owner;
    private IdentityHashMap<StateKey<?>, Cell> cells;
    private long revision;
    private int derivedEvaluationDepth;
    private int pendingStateCells;
    private int stateSubscriptionCount;
    private UiComponentPublicationQueue publicationQueue;
    private long geometryRootId;
    private UiGeometrySnapshot geometry;
    private ArrayList<GeometryCell> geometryCells;
    private GeometryCell layoutWidthCell, layoutHeightCell, layoutXCell, layoutYCell;
    private GeometryReference geometryReference;
    private UiEnvironment environmentOverrides = UiEnvironment.EMPTY;
    private UiEnvironment environment = UiEnvironment.EMPTY;
    private int environmentReads;
    private long environmentRevision;

    /** Reads the environment of this logical component, before any inner component overrides. */
    public <T> T environment(UiEnvironment.Key<T> key) {
        requireMounted();
        T value = environment.get(key);
        environmentReads |= key.bit();
        return value;
    }

    public long environmentRevision() { requireMounted(); return environmentRevision; }

    boolean setEnvironmentOverrides(UiEnvironment overrides) {
        requireMounted();
        if (environmentOverrides.equals(overrides)) return false;
        environmentOverrides = overrides;
        return true;
    }

    UiEnvironment effectiveEnvironment() { return environment; }

    int refreshEnvironment(UiEnvironment inherited) {
        UiEnvironment next = inherited.overlay(environmentOverrides);
        int changed = environment.changedKeys(next);
        environment = next;
        if (changed == 0) return 0;
        environmentRevision++;
        return UiEnvironment.effects(changed & environmentReads);
    }


    private UiComponentIdentity(long instanceId, String componentType, String localKey) {
        this.instanceId = instanceId;
        this.componentType = componentType;
        this.localKey = localKey;
    }

    public long instanceId() { return instanceId; }
    public String componentType() { return componentType; }
    public String localKey() { return localKey; }
    public boolean isMounted() { return phase == Phase.MOUNTED; }

    /** Owner-thread input admission also honors an explicitly closed or quarantined scope. */
    public boolean acceptsInput() {
        return isMounted() && (owner == null || owner.isActive());
    }

    /** Borrowed scope: only reconciliation owns its disposal. */
    public OwnerScope owner() {
        requireMounted();
        if (owner == null) {
            owner = new OwnerScope(UiComponentIdentity.class, OwnerScope.Lifetime.DOCUMENT, this::isMounted);
        }
        return owner;
    }

    public long revision() { requireMounted(); return revision; }

    /**
     * Tests the capacity for additional state subscriptions without acquiring a receipt.
     * The count includes existing subscriptions of all component cells, including scoped
     * expression cells. Capacity may change before admission; this check is not a reservation.
     *
     * @param additional number of new subscriptions required concurrently
     * @return whether the mounted component currently has enough subscription capacity
     * @throws IllegalArgumentException if the count is negative
     * @throws IllegalStateException if called outside the mounted component's owner thread
     */
    public boolean hasStateSubscriptionCapacity(int additional) {
        requireMounted();
        if (additional < 0) throw new IllegalArgumentException("Negative UI subscription demand");
        return additional <= MAX_STATE_SUBSCRIPTIONS - stateSubscriptionCount;
    }

    /** State keys are stable declaration identities, shared by compatible component instances. */
    @SuppressWarnings("unchecked")
    public <C extends Cell> C state(StateKey<C> key) {
        requireMounted();
        Objects.requireNonNull(key);
        if (cells == null) cells = new IdentityHashMap<>();
        Cell existing = cells.get(key);
        if (existing != null) return (C) existing;
        if (derivedEvaluationDepth != 0) throw new IllegalStateException("UI derived state cannot allocate component cells");
        if (cells.size() + pendingStateCells >= MAX_STATE_CELLS)
            throw new IllegalStateException("UI component state capacity exhausted");
        pendingStateCells++;
        try {
            C created = key.factory.apply(this);
            cells.put(key, created);
            return created;
        } finally { pendingStateCells--; }
    }

    private void checkThread() {
        if (Thread.currentThread() != thread) throw new IllegalStateException("UI component owner thread required");
    }

    private void requireMounted() {
        checkThread();
        if (!isMounted() || (owner != null && owner.isClosed())) {
            throw new IllegalStateException("UI component is not mounted: " + instanceId);
        }
    }

    UiComponentPublicationQueue publicationQueue() {
        checkThread();
        return publicationQueue;
    }

    void attachPublicationQueue(UiComponentPublicationQueue queue) {
        requireMounted();
        if (publicationQueue != null && publicationQueue != queue)
            throw new IllegalStateException("UI component already has a publication document");
        publicationQueue = queue;
    }

    void detachPublicationQueue(UiComponentPublicationQueue queue) {
        checkThread();
        if (publicationQueue == queue) publicationQueue = null;
    }

    /** Commit only: a compatible component may outlive its primitive root. */
    void attachLayoutGeometry(long rootId, UiGeometrySnapshot snapshot) {
        checkThread();
        if (!isMounted() || geometryRootId == rootId) return;
        geometryRootId = rootId;
        updateLayoutGeometry(null);
        acceptLayoutGeometry(rootId, snapshot);
    }

    /** Completed native assignment only; never invoked by an external bounds correction. */
    void acceptLayoutGeometry(long rootId, UiGeometrySnapshot snapshot) {
        if (!isMounted() || geometryRootId != rootId) return;
        checkThread();
        updateLayoutGeometry(snapshot);
    }

    private void updateLayoutGeometry(UiGeometrySnapshot next) {
        var previous = geometry;
        if (java.util.Objects.equals(previous, next)) return;
        geometry = next;
        var before = previous == null ? null : previous.documentBounds();
        var after = next == null ? null : next.documentBounds();
        // Position/scroll-only changes do not dirty size expressions. Availability is an edge too.
        if (layoutWidthCell != null && (before == null || after == null
                || Float.compare(before.width(), after.width()) != 0)) layoutWidthCell.changed();
        if (layoutHeightCell != null && (before == null || after == null
                || Float.compare(before.height(), after.height()) != 0)) layoutHeightCell.changed();
        if (layoutXCell != null && (before == null || after == null
                || Float.compare(before.x(), after.x()) != 0)) layoutXCell.changed();
        if (layoutYCell != null && (before == null || after == null
                || Float.compare(before.y(), after.y()) != 0)) layoutYCell.changed();
        if (geometryCells != null) {
            for (int i = 0; i < geometryCells.size(); i++) {
                var cell = geometryCells.get(i);
                if (previous == null || next == null
                        || Float.compare((float) previous.metric(cell.metric),
                        (float) next.metric(cell.metric)) != 0) cell.changed();
            }
        }
        if (geometryReference != null) geometryReference.geometryChanged(previous, next);
    }

    /** Borrowed logical identity; acquisition is document-validated by UiRuntime. */
    GeometryReference layoutGeometryReference() {
        requireMounted();
        if (geometryReference == null) {
            var reference = new GeometryReference(this);
            owner().own(reference::detach);
            geometryReference = reference;
        }
        return geometryReference;
    }

    /** Reconciliation-only: publish a newly committed instance. */
    void mount() {
        checkThread();
        if (phase != Phase.PROVISIONAL) throw new IllegalStateException("Invalid UI component mount");
        phase = Phase.MOUNTED;
    }

    /** Reconciliation-only: invalidate before any user cleanup callback is invoked. */
    void markRetired() {
        checkThread();
        phase = Phase.RETIRED;
        if (geometryReference != null) {
            geometryReference.detach();
            geometryReference = null;
        }
    }

    /** Reconciliation-only: release retired state and scope once, on the owner thread. */
    void disposeRetired() {
        checkThread();
        if (phase != Phase.RETIRED) throw new IllegalStateException("UI component is not retired");
        if (cells != null) {
            for (Cell cell : cells.values()) cell.closeSubscriptions();
            for (Cell cell : cells.values()) cell.discard();
            cells.clear();
            cells = null;
        }
        geometry = null;
        if (geometryCells != null) {
            geometryCells.clear();
            geometryCells = null;
        }
        layoutWidthCell = layoutHeightCell = layoutXCell = layoutYCell = null;
        environmentOverrides = environment = UiEnvironment.EMPTY;
        environmentReads = 0;
        OwnerScope retired = owner;
        owner = null;
        if (retired != null) retired.close();
    }

    public static final class StateKey<C extends Cell> {
        private final Function<UiComponentIdentity, C> factory;
        private StateKey(Function<UiComponentIdentity, C> factory) { this.factory = factory; }
    }

    /** Creates a signed 32-bit state declaration with its own native revision. */
    public static StateKey<IntCell> intState(int initial) {
        return new StateKey<>(instance -> new IntCell(instance, initial));
    }

    /** Selects one int branch using a stored boolean. The inactive branch is not observed. */
    public static StateKey<SelectedIntCell> selectIntState(StateKey<BooleanCell> condition,
            StateKey<? extends IntValueCell> whenTrue, StateKey<? extends IntValueCell> whenFalse) {
        Objects.requireNonNull(condition, "condition");
        Objects.requireNonNull(whenTrue, "whenTrue");
        Objects.requireNonNull(whenFalse, "whenFalse");
        return new StateKey<>(instance -> new SelectedIntCell(instance, instance.state(condition),
                instance.state(whenTrue), instance.state(whenFalse)));
    }

    /** Selects one long branch using a stored boolean. The inactive branch is not observed. */
    public static StateKey<SelectedLongCell> selectLongState(StateKey<BooleanCell> condition,
            StateKey<? extends LongValueCell> whenTrue, StateKey<? extends LongValueCell> whenFalse) {
        Objects.requireNonNull(condition, "condition");
        Objects.requireNonNull(whenTrue, "whenTrue");
        Objects.requireNonNull(whenFalse, "whenFalse");
        return new StateKey<>(instance -> new SelectedLongCell(instance, instance.state(condition),
                instance.state(whenTrue), instance.state(whenFalse)));
    }

    /** Selects one float branch using a stored boolean. The inactive branch is not observed. */
    public static StateKey<SelectedFloatCell> selectFloatState(StateKey<BooleanCell> condition,
            StateKey<? extends FloatValueCell> whenTrue, StateKey<? extends FloatValueCell> whenFalse) {
        Objects.requireNonNull(condition, "condition");
        Objects.requireNonNull(whenTrue, "whenTrue");
        Objects.requireNonNull(whenFalse, "whenFalse");
        return new StateKey<>(instance -> new SelectedFloatCell(instance, instance.state(condition),
                instance.state(whenTrue), instance.state(whenFalse)));
    }

    /** Selects one boolean branch using a stored boolean. The inactive branch is not observed. */
    public static StateKey<SelectedBooleanCell> selectBooleanState(StateKey<BooleanCell> condition,
            StateKey<? extends BooleanValueCell> whenTrue, StateKey<? extends BooleanValueCell> whenFalse) {
        Objects.requireNonNull(condition, "condition");
        Objects.requireNonNull(whenTrue, "whenTrue");
        Objects.requireNonNull(whenFalse, "whenFalse");
        return new StateKey<>(instance -> new SelectedBooleanCell(instance, instance.state(condition),
                instance.state(whenTrue), instance.state(whenFalse)));
    }

    public static StateKey<LongCell> longState(long initial) {
        return new StateKey<>(instance -> new LongCell(instance, initial));
    }

    private static final StateKey<GeometryCell> LAYOUT_WIDTH = new StateKey<>(instance -> {
        var cell = new GeometryCell(instance, GeometryAxis.WIDTH);
        instance.layoutWidthCell = cell;
        return cell;
    });
    private static final StateKey<GeometryCell> LAYOUT_HEIGHT = new StateKey<>(instance -> {
        var cell = new GeometryCell(instance, GeometryAxis.HEIGHT);
        instance.layoutHeightCell = cell;
        return cell;
    });

    private static final StateKey<GeometryCell> LAYOUT_X = new StateKey<>(instance -> {
        var cell = new GeometryCell(instance, GeometryAxis.X);
        instance.layoutXCell = cell;
        return cell;
    });
    private static final StateKey<GeometryCell> LAYOUT_Y = new StateKey<>(instance -> {
        var cell = new GeometryCell(instance, GeometryAxis.Y);
        instance.layoutYCell = cell;
        return cell;
    });

    /** Read-only logical px, unavailable until the component root has completed layout.
     * X/Y use the coordinates supplied by native assignment (including layout scroll offsets),
     * not screen pixels or post-layout paint transforms. */
    public static StateKey<GeometryCell> layoutWidthState() { return LAYOUT_WIDTH; }
    public static StateKey<GeometryCell> layoutHeightState() { return LAYOUT_HEIGHT; }
    public static StateKey<GeometryCell> layoutXState() { return LAYOUT_X; }
    public static StateKey<GeometryCell> layoutYState() { return LAYOUT_Y; }

    private static final java.util.EnumMap<GeometryMetric, StateKey<GeometryCell>> GEOMETRY_STATES =
            geometryStates();

    private static java.util.EnumMap<GeometryMetric, StateKey<GeometryCell>> geometryStates() {
        var states = new java.util.EnumMap<GeometryMetric, StateKey<GeometryCell>>(GeometryMetric.class);
        states.put(GeometryMetric.X, LAYOUT_X);
        states.put(GeometryMetric.Y, LAYOUT_Y);
        states.put(GeometryMetric.WIDTH, LAYOUT_WIDTH);
        states.put(GeometryMetric.HEIGHT, LAYOUT_HEIGHT);
        for (var metric : GeometryMetric.values()) {
            if (states.containsKey(metric)) continue;
            states.put(metric, new StateKey<>(instance -> instance.metricGeometryCell(metric)));
        }
        return states;
    }

    /** Fine-grained logical geometry observable. Every metric uses logical pixels and is
     * unavailable until the component root has a valid completed layout assignment. */
    public static StateKey<GeometryCell> geometryState(GeometryMetric metric) {
        return GEOMETRY_STATES.get(Objects.requireNonNull(metric, "geometry metric"));
    }

    private GeometryCell metricGeometryCell(GeometryMetric metric) {
        var cell = new GeometryCell(this, metric);
        if (geometryCells == null) geometryCells = new ArrayList<>(4);
        geometryCells.add(cell);
        return cell;
    }

    /** Created only by the document after validating both committed endpoints. */
    static StateKey<ReferencedGeometryCell> referencedGeometryState(long consumerId,
            GeometryReference reference, GeometryAxis axis) {
        Objects.requireNonNull(axis, "axis");
        return referencedGeometryState(consumerId, reference, axis.metric());
    }

    static StateKey<ReferencedGeometryCell> referencedGeometryState(long consumerId,
            GeometryReference reference, GeometryMetric metric) {
        Objects.requireNonNull(metric, "geometry metric");
        return new StateKey<>(instance -> {
            if (instance.instanceId() != consumerId)
                throw new IllegalArgumentException("UI geometry input belongs to a different component");
            return new ReferencedGeometryCell(instance, reference, metric);
        });
    }

    /** Creates a binary32 state declaration without implicit conversion to binary64. */
    public static StateKey<FloatCell> floatState(float initial) {
        return new StateKey<>(instance -> new FloatCell(instance, initial));
    }

    public static StateKey<DoubleCell> doubleState(double initial) {
        return doubleState(initial, UiScalarExpression.Unit.SCALAR);
    }

    /** Values use canonical units. No implicit scale, angle or relative-length conversion. */
    public static StateKey<DoubleCell> doubleState(double initial, UiScalarExpression.Unit unit) {
        Objects.requireNonNull(unit, "unit");
        return new StateKey<>(instance -> new DoubleCell(instance, initial, unit));
    }

    /** One owner-local revision for both lanes of an explicitly unit-bearing pair. */
    public static StateKey<DoublePairCell> doublePairState(double x, double y, UiScalarExpression.Unit unit) {
        Objects.requireNonNull(unit, "unit");
        return new StateKey<>(instance -> new DoublePairCell(instance, x, y, unit));
    }

    /** Compose two existing scalar expressions with one coherent retained output revision. */
    public static StateKey<DerivedDoublePairCell> pairDoubleState(
            StateKey<? extends DoubleValueCell> x, StateKey<? extends DoubleValueCell> y) {
        Objects.requireNonNull(x, "x");
        Objects.requireNonNull(y, "y");
        return new StateKey<>(instance -> new DerivedDoublePairCell(instance, instance.state(x), instance.state(y)));
    }

    public static StateKey<BooleanCell> booleanState(boolean initial) {
        return new StateKey<>(instance -> new BooleanCell(instance, initial));
    }

    /** Stored ARGB8 color; all 32 bits are preserved exactly, including unsigned-style alpha. */
    public static StateKey<ColorCell> colorState(int argb) {
        return new StateKey<>(instance -> new ColorCell(instance, argb));
    }

    public static StateKey<Vector2Cell> vector2State(float x, float y) {
        return new StateKey<>(instance -> new Vector2Cell(instance, x, y));
    }

    public static StateKey<Vector3Cell> vector3State(float x, float y, float z) {
        return new StateKey<>(instance -> new Vector3Cell(instance, x, y, z));
    }

    public static StateKey<Vector4Cell> vector4State(float x, float y, float z, float w) {
        return new StateKey<>(instance -> new Vector4Cell(instance, x, y, z, w));
    }

    /** One replaceable resource scope per stable declaration key, sharing the component state capacity. */
    public static StateKey<EffectCell> effectState() {
        return new StateKey<>(EffectCell::new);
    }

    /** The default must be immutable; values are owner-local and never exported to V8. */
    public static <T> StateKey<ReferenceCell<T>> referenceState(Class<T> type, T initial) {
        Objects.requireNonNull(type).cast(initial);
        return new StateKey<>(instance -> new ReferenceCell<>(instance, type, initial));
    }

    /** Derived definitions are immutable and may refer only to previously declared owner-local long values.
     * Operators must be pure functions of their arguments; external mutable captures are not dependencies.
     */
    public static StateKey<DerivedLongCell> derivedLongState(StateKey<? extends LongValueCell> source,
                                                             LongUnaryOperator operator) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(operator, "operator");
        LongBinaryOperator expression = (a, ignored) -> operator.applyAsLong(a);
        return new StateKey<>(instance -> new DerivedLongCell(instance, instance.state(source), null, expression));
    }

    public static StateKey<DerivedLongCell> derivedLongState(StateKey<? extends LongValueCell> first,
                                                             StateKey<? extends LongValueCell> second,
                                                             LongBinaryOperator operator) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(second, "second");
        Objects.requireNonNull(operator, "operator");
        return new StateKey<>(instance -> new DerivedLongCell(instance, instance.state(first), instance.state(second), operator));
    }

    /** Pure double arithmetic over declared owner-local sources. IEEE values remain in state;
     * native property publication separately rejects non-finite or overflowing results.
     */
    public static StateKey<DerivedDoubleCell> derivedDoubleState(StateKey<? extends DoubleValueCell> source,
                                                                 DoubleUnaryOperator operator) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(operator, "operator");
        return new StateKey<>(instance -> new DerivedDoubleCell(instance, instance.state(source), null,
                (a, ignored) -> operator.applyAsDouble(a)));
    }

    public static StateKey<DerivedDoubleCell> derivedDoubleState(StateKey<? extends DoubleValueCell> first,
                                                                 StateKey<? extends DoubleValueCell> second,
                                                                 DoubleBinaryOperator operator) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(second, "second");
        Objects.requireNonNull(operator, "operator");
        return new StateKey<>(instance -> new DerivedDoubleCell(instance, instance.state(first),
                instance.state(second), operator));
    }

    /** Compile once, then retain independent scratch and input revisions per mounted instance. */
    public static StateKey<ProgramDoubleCell> scalarExpressionState(UiScalarExpression program,
            List<? extends StateKey<? extends DoubleValueCell>> inputs) {
        Objects.requireNonNull(program, "program");
        if (program.isPair()) throw new IllegalArgumentException("Pair program requires pair expression state");
        var definitions = List.copyOf(inputs);
        if (definitions.size() != program.inputCount()) throw new IllegalArgumentException("UI expression input count");
        return new StateKey<>(instance -> {
            var sources = new DoubleValueCell[definitions.size()];
            for (int i = 0; i < sources.length; i++) sources[i] = instance.state(definitions.get(i));
            return new ProgramDoubleCell(instance, program, sources);
        });
    }

    /** A replaceable writer owns this private program cell instead of publishing a declaration
     * key into the retained state table. Only its existing input cells are component state.
     * The caller must fence and dispose the sole subscription with its writer scope.
     */
    ProgramDoubleCell scopedScalarExpression(UiScalarExpression program,
            List<StateKey<DoubleCell>> inputs) {
        requireMounted();
        if (derivedEvaluationDepth != 0)
            throw new IllegalStateException("UI derived state cannot allocate component expressions");
        return scalarExpressionState(program, inputs).factory.apply(this);
    }

    /** Compile both homogeneous outputs together; shared registers execute only once. */
    public static StateKey<ProgramDoublePairCell> pairExpressionState(UiScalarExpression program,
            List<? extends StateKey<? extends DoubleValueCell>> inputs) {
        Objects.requireNonNull(program, "program");
        if (!program.isPair()) throw new IllegalArgumentException("Pair expression requires two outputs");
        var definitions = List.copyOf(inputs);
        if (definitions.size() != program.inputCount()) throw new IllegalArgumentException("UI expression input count");
        return new StateKey<>(instance -> {
            var sources = new DoubleValueCell[definitions.size()];
            for (int i = 0; i < sources.length; i++) sources[i] = instance.state(definitions.get(i));
            return new ProgramDoublePairCell(instance, program, sources);
        });
    }

    /** Read one lane of a retained pair with its original unit and independent result revision. */
    public static StateKey<PairLaneCell> pairLaneState(StateKey<? extends DoublePairValueCell> source, int lane) {
        Objects.requireNonNull(source, "source");
        if (lane != 0 && lane != 1) throw new IllegalArgumentException("UI pair lane index");
        return new StateKey<>(instance -> new PairLaneCell(instance, instance.state(source), lane));
    }

    /** Evaluate and subscribe only to the chosen branch and its controlling condition. */
    public static StateKey<SelectedDoubleCell> selectDoubleState(StateKey<BooleanCell> condition,
            StateKey<? extends DoubleValueCell> whenTrue, StateKey<? extends DoubleValueCell> whenFalse) {
        Objects.requireNonNull(condition, "condition");
        Objects.requireNonNull(whenTrue, "whenTrue");
        Objects.requireNonNull(whenFalse, "whenFalse");
        return new StateKey<>(instance -> new SelectedDoubleCell(instance, instance.state(condition),
                instance.state(whenTrue), instance.state(whenFalse)));
    }

    public abstract static class Cell {
        private final UiComponentIdentity instance;
        private long cellRevision;
        private boolean geometryDependent;
        private boolean hostOperatorDependent;
        private ArrayList<StateSubscription> subscriptions;
        private Cell(UiComponentIdentity instance) { this.instance = instance; }
        final void requireMounted() { instance.requireMounted(); }
        final void markGeometryDependent() { geometryDependent = true; }
        final boolean dependsOnGeometry() { return geometryDependent; }
        final boolean dependsOnHostOperator() { return hostOperatorDependent; }
        final void markHostOperatorDependent() { hostOperatorDependent = true; }
        // Both traits are conservative across conditional branches. Inactive host code must
        // never become callable after layout just because a selector changed this frame.
        final void inheritInputTraits(Cell... sources) {
            for (Cell source : sources) {
                if (source == null) continue;
                geometryDependent |= source.dependsOnGeometry();
                hostOperatorDependent |= source.dependsOnHostOperator();
            }
        }
        boolean geometryReady() { return !geometryDependent || instance.geometry != null; }
        final UiGeometrySnapshot requireGeometry() {
            requireMounted();
            if (instance.geometry == null) throw new IllegalStateException("UI layout geometry unavailable");
            return instance.geometry;
        }
        final void requireWritable() {
            requireMounted();
            if (instance.derivedEvaluationDepth != 0)
                throw new IllegalStateException("UI derived state cannot mutate its component");
        }
        /** Refreshes derived values before exposing their effective revision. */
        public final long revision() { requireMounted(); refresh(); return cellRevision; }
        /**
         * Register a revision cursor with a committed consumer scope. No callbacks run during
         * writes or derived evaluation. Read and acknowledge on the consumer's own update boundary.
         * A new subscription is pending once even if the source has never been changed.
         */
        public final StateSubscription subscribe(OwnerScope consumer) {
            requireWritable();
            Objects.requireNonNull(consumer, "consumer").requireOpen();
            if (this instanceof EffectCell) throw new IllegalArgumentException("UI effect is not data state");
            if (!instance.acceptsInput() || !consumer.isActive())
                throw new IllegalStateException("UI state subscription owner inactive");
            if (instance.stateSubscriptionCount >= MAX_STATE_SUBSCRIPTIONS)
                throw new IllegalStateException("UI component subscription capacity exhausted");
            var subscription = new StateSubscription(this, consumer);
            if (subscriptions == null) subscriptions = new ArrayList<>(1);
            subscriptions.add(subscription);
            instance.stateSubscriptionCount++;
            try {
                return consumer.own(subscription);
            } catch (RuntimeException | Error failure) {
                subscription.close();
                throw failure;
            }
        }

        private void closeSubscriptions() {
            while (subscriptions != null && !subscriptions.isEmpty()) subscriptions.getLast().close();
        }

        final long localRevision() { return cellRevision; }
        final long ownerRevision() { return instance.revision; }
        final void derivedChanged() { cellRevision++; }
        final void changed() {
            cellRevision++;
            instance.revision++;
            // The queue indexes declared transitive inputs, not every binding of this instance.
            if (instance.publicationQueue != null) instance.publicationQueue.invalidate(this);
        }
        final long evaluate(LongBinaryOperator operator, long a, long b) {
            instance.derivedEvaluationDepth++;
            try { return operator.applyAsLong(a, b); }
            finally { instance.derivedEvaluationDepth--; }
        }
        /** Registration or selector change: visit the active graph once, without evaluating operators. */
        final Cell[] publicationInputs() {
            requireMounted();
            var visited = new IdentityHashMap<Cell, Boolean>();
            var inputs = new ArrayList<Cell>();
            collectInputs(visited, inputs);
            return inputs.toArray(Cell[]::new);
        }

        void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            if (visited.put(this, Boolean.TRUE) == null) inputs.add(this);
        }
        final double evaluateDouble(DoubleBinaryOperator operator, double a, double b) {
            instance.derivedEvaluationDepth++;
            try { return operator.applyAsDouble(a, b); }
            finally { instance.derivedEvaluationDepth--; }
        }
        void refresh() { }
        void discard() { }
    }

    /**
     * Owner-thread, coalescing revision receipt. The source and consumer lifetimes both fence it.
     * This is a pull cursor for an existing update boundary, not a scheduler or an event journal.
     * Derived cells refresh only when observed; intermediate source values are not queued.
     */
    public static final class StateSubscription implements AutoCloseable {
        private final Thread thread = Thread.currentThread();
        private Cell source;
        private OwnerScope consumer;
        private long acknowledgedRevision;
        private boolean acknowledged;

        private StateSubscription(Cell source, OwnerScope consumer) {
            this.source = source;
            this.consumer = consumer;
        }

        public boolean isActive() {
            checkThread();
            return source != null && source.instance.acceptsInput() && consumer.isActive();
        }

        public boolean hasChanges() {
            if (!isActive()) return false;
            if (!acknowledged) return true;
            long current = source.revision();
            return isActive() && current != acknowledgedRevision;
        }

        /** Capture before consuming the value; a later write must not be acknowledged by this receipt. */
        public long revision() {
            long current = requireActive().revision();
            requireActive();
            return current;
        }

        /** Acknowledge only an observed revision that is still current. Failed work must not acknowledge. */
        public boolean acknowledge(long observedRevision) {
            Cell cell = requireActive();
            cell.requireWritable();
            if (cell.revision() != observedRevision) return false;
            // Derived evaluation can run user-defined pure native operators. Recheck the lifetime.
            if (!isActive()) return false;
            acknowledgedRevision = observedRevision;
            acknowledged = true;
            return true;
        }

        private Cell requireActive() {
            if (!isActive()) throw new IllegalStateException("UI state subscription inactive");
            return source;
        }

        private void checkThread() {
            if (Thread.currentThread() != thread) throw new IllegalStateException("UI state subscription owner thread required");
        }

        @Override public void close() {
            checkThread();
            Cell cell = source;
            if (cell == null) return;
            source = null;
            consumer = null;
            cell.subscriptions.remove(this);
            if (cell.subscriptions.isEmpty()) cell.subscriptions = null;
            cell.instance.stateSubscriptionCount--;
        }
    }

    /** Owner-thread effect slot with either a manual revision or a document-tracked activation. */
    public static final class EffectCell extends Cell {
        private final OwnerScope parent;
        private OwnerScope current;
        private long dependencyRevision;
        private boolean changing;
        private UiComponentPublicationQueue.TrackedEffect tracked;

        private EffectCell(UiComponentIdentity instance) {
            super(instance);
            parent = instance.owner();
            parent.own(this::retire);
        }

        /**
         * Install once per dependency revision; retire the previous scope before setup.
         * Setup registers resources on the borrowed scope and must not close it. A failed
         * setup closes partially registered resources and leaves the slot retryable.
         * Call only after commit, on an admitted owner boundary, never during speculative render.
         */
        public boolean update(long revision, Consumer<OwnerScope> setup) {
            requireWritable();
            Objects.requireNonNull(setup, "setup");
            requireChange();
            if (tracked != null) throw new IllegalStateException("Tracked UI effect cannot be manually updated");
            if (current != null && current.isActive() && dependencyRevision == revision) return false;
            return replaceActivation(revision, setup);
        }

        /** Registers dependencies without running setup. Only UiRuntime admits this owner route. */
        void track(UiComponentPublicationQueue queue, UiComponentIdentity component,
                List<? extends StateKey<? extends Cell>> dependencies, Consumer<OwnerScope> setup) {
            requireWritable();
            requireChange();
            Objects.requireNonNull(setup, "setup");
            if (tracked != null || current != null) throw new IllegalStateException("Clear existing UI effect before binding");
            if (dependencies.size() > 32) throw new IllegalArgumentException("UI effect dependency capacity");
            var keys = List.copyOf(dependencies);
            var inputs = new Cell[keys.size()];
            var unique = new IdentityHashMap<Cell, Boolean>();
            for (int i = 0; i < keys.size(); i++) {
                var input = component.state(keys.get(i));
                // Only owner-local stored data or pure computed values may be observed here.
                // Traits include inactive conditional branches: they cannot hide a host callback or geometry read.
                if (input.dependsOnGeometry() || input.dependsOnHostOperator()
                        || !(input instanceof IntValueCell || input instanceof LongValueCell || input instanceof FloatValueCell
                        || input instanceof DoubleValueCell || input instanceof DoublePairValueCell
                        || input instanceof BooleanValueCell || input instanceof ReferenceCell<?>))
                    throw new IllegalArgumentException("Tracked UI effect requires stored or pure computed state dependencies");
                if (unique.put(input, Boolean.TRUE) != null)
                    throw new IllegalArgumentException("Duplicate UI effect dependency");
                inputs[i] = input;
            }
            var next = new UiComponentPublicationQueue.TrackedEffect(queue, component, this, inputs, setup);
            tracked = next;
            try { queue.registerEffect(next); }
            catch (RuntimeException | Error failure) { tracked = null; throw failure; }
        }

        boolean ownsTracked(UiComponentPublicationQueue.TrackedEffect candidate) {
            return tracked == candidate;
        }

        void runTracked(UiComponentPublicationQueue.TrackedEffect candidate, Consumer<OwnerScope> setup) {
            requireWritable();
            requireChange();
            if (!ownsTracked(candidate)) throw new IllegalStateException("UI effect registration retired");
            // Dirty work is coalesced by the document; manual revision equality is not used.
            replaceActivation(0, setup);
        }

        private boolean replaceActivation(long revision, Consumer<OwnerScope> setup) {
            changing = true;
            try {
                closeCurrent();
                // Cleanup may retire the document or close its parent scope.
                requireMounted();
                if (!parent.isActive()) throw new IllegalStateException("UI component effect owner inactive");
                var next = new OwnerScope(EffectCell.class, OwnerScope.Lifetime.DOCUMENT, parent::isActive);
                current = next;
                try {
                    setup.accept(next);
                    requireMounted();
                    if (!next.isActive()) throw new IllegalStateException("UI component effect setup retired its scope");
                    dependencyRevision = revision;
                    return true;
                } catch (RuntimeException | Error failure) {
                    if (current == next) current = null;
                    try { next.close(); }
                    catch (RuntimeException | Error cleanup) {
                        if (cleanup != failure) failure.addSuppressed(cleanup);
                    }
                    throw failure;
                }
            } finally { changing = false; }
        }

        /** Retires the activation and any tracked registration, retaining the declaration slot. */
        public boolean clear() {
            requireWritable();
            requireChange();
            if (current == null && tracked == null) return false;
            changing = true;
            try {
                retire();
                return true;
            } finally { changing = false; }
        }

        private void requireChange() {
            if (changing) throw new IllegalStateException("Reentrant UI component effect change");
            if (!parent.isActive()) throw new IllegalStateException("UI component effect owner inactive");
        }

        private void retire() {
            var retired = tracked;
            tracked = null;
            if (retired != null) retired.queue.unregisterEffect(retired);
            closeCurrent();
        }

        private void closeCurrent() {
            var retired = current;
            current = null;
            if (retired != null) retired.close();
        }
    }

    /** Common primitive read contract for stored and derived long state. */
    public abstract static class LongValueCell extends Cell {
        private LongValueCell(UiComponentIdentity instance) { super(instance); }
        public abstract long get();

    }

    /** Lazy owner-local computation. The expression is evaluated only on a dependency revision change. */
    public static final class DerivedLongCell extends LongValueCell {
        private LongValueCell first;
        private LongValueCell second;
        private LongBinaryOperator operator;
        private long firstRevision, secondRevision, observedOwnerRevision, value;
        private boolean initialized, evaluating;

        private DerivedLongCell(UiComponentIdentity instance, LongValueCell first, LongValueCell second,
                                LongBinaryOperator operator) {
            super(instance);
            markHostOperatorDependent();
            this.first = first;
            this.second = second;
            this.operator = operator;
        }

        @Override public long get() { requireMounted(); refresh(); return value; }

        @Override void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            if (visited.put(this, Boolean.TRUE) != null) return;
            first.collectInputs(visited, inputs);
            if (second != null) second.collectInputs(visited, inputs);
        }

        @Override void refresh() {
            if (evaluating) throw new IllegalStateException("Cyclic UI derived state evaluation");
            long ownerRevision = ownerRevision();
            if (initialized && observedOwnerRevision == ownerRevision) return;
            evaluating = true;
            try {
                long a = first.get();
                long b = second == null ? 0L : second == first ? a : second.get();
                long ar = first.localRevision(), br = second == null ? 0L : second.localRevision();
                if (initialized && firstRevision == ar && secondRevision == br) {
                    observedOwnerRevision = ownerRevision;
                    return;
                }
                long next = evaluate(operator, a, b);
                requireMounted();
                // A failed expression never acknowledges the input revisions.
                if (initialized && value != next) derivedChanged();
                value = next;
                firstRevision = ar;
                secondRevision = br;
                observedOwnerRevision = ownerRevision;
                initialized = true;
            } finally { evaluating = false; }
        }

        @Override void discard() {
            first = second = null;
            operator = null;
        }
    }

    /** Shared primitive branch selection. The reader is an internal typed accessor, never an
     * author operator. Bits retain i64 and f32 identity without a binary64 conversion.
     */
    private static final class PrimitiveSelection<C extends Cell> {
        private final BooleanCell condition;
        private final C whenTrue, whenFalse;
        private final java.util.function.ToLongFunction<C> bits;
        private long observedOwnerRevision, value;
        private boolean initialized, evaluating;

        private PrimitiveSelection(BooleanCell condition, C whenTrue, C whenFalse,
                java.util.function.ToLongFunction<C> bits) {
            this.condition = condition;
            this.whenTrue = whenTrue;
            this.whenFalse = whenFalse;
            this.bits = bits;
        }

        private C selected() { return condition.get() ? whenTrue : whenFalse; }

        void collectInputs(Cell target, IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            if (visited.put(target, Boolean.TRUE) != null) return;
            condition.collectInputs(visited, inputs);
            selected().collectInputs(visited, inputs);
        }

        long read(Cell target) {
            if (evaluating) throw new IllegalStateException("Cyclic UI derived state evaluation");
            long ownerRevision = target.ownerRevision();
            if (initialized && observedOwnerRevision == ownerRevision) return value;
            evaluating = true;
            try {
                long next = bits.applyAsLong(selected());
                target.requireMounted();
                if (initialized && value != next) target.derivedChanged();
                value = next;
                observedOwnerRevision = ownerRevision;
                initialized = true;
                return value;
            } finally { evaluating = false; }
        }
    }

    /** Read-only primitive contract shared by stored and selected int state. */
    public abstract static class IntValueCell extends Cell {
        private IntValueCell(UiComponentIdentity instance) { super(instance); }
        public abstract int get();
    }

    /** Read-only primitive contract shared by stored and selected float state. */
    public abstract static class FloatValueCell extends Cell {
        private FloatValueCell(UiComponentIdentity instance) { super(instance); }
        public abstract float get();
    }

    /** Read-only primitive contract shared by stored and selected boolean state. */
    public abstract static class BooleanValueCell extends Cell {
        private BooleanValueCell(UiComponentIdentity instance) { super(instance); }
        public abstract boolean get();
    }

    /** Lazy int branch selection; only an effective value change advances its revision. */
    public static final class SelectedIntCell extends IntValueCell {
        private PrimitiveSelection<IntValueCell> selection;

        private SelectedIntCell(UiComponentIdentity instance, BooleanCell condition,
                IntValueCell whenTrue, IntValueCell whenFalse) {
            super(instance);
            inheritInputTraits(whenTrue, whenFalse);
            selection = new PrimitiveSelection<>(condition, whenTrue, whenFalse, IntValueCell::get);
        }

        @Override public int get() { requireMounted(); return (int) selection.read(this); }
        @Override void refresh() { selection.read(this); }
        @Override void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            selection.collectInputs(this, visited, inputs);
        }
        @Override void discard() { selection = null; }
    }

    /** Lazy long branch selection; only an effective value change advances its revision. */
    public static final class SelectedLongCell extends LongValueCell {
        private PrimitiveSelection<LongValueCell> selection;

        private SelectedLongCell(UiComponentIdentity instance, BooleanCell condition,
                LongValueCell whenTrue, LongValueCell whenFalse) {
            super(instance);
            inheritInputTraits(whenTrue, whenFalse);
            selection = new PrimitiveSelection<>(condition, whenTrue, whenFalse, LongValueCell::get);
        }

        @Override public long get() { requireMounted(); return selection.read(this); }
        @Override void refresh() { selection.read(this); }
        @Override void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            selection.collectInputs(this, visited, inputs);
        }
        @Override void discard() { selection = null; }
    }

    /** Lazy float branch selection; only an effective value change advances its revision. */
    public static final class SelectedFloatCell extends FloatValueCell {
        private PrimitiveSelection<FloatValueCell> selection;

        private SelectedFloatCell(UiComponentIdentity instance, BooleanCell condition,
                FloatValueCell whenTrue, FloatValueCell whenFalse) {
            super(instance);
            inheritInputTraits(whenTrue, whenFalse);
            selection = new PrimitiveSelection<>(condition, whenTrue, whenFalse, cell -> Float.floatToRawIntBits(cell.get()));
        }

        @Override public float get() { requireMounted(); return Float.intBitsToFloat((int) selection.read(this)); }
        @Override void refresh() { selection.read(this); }
        @Override void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            selection.collectInputs(this, visited, inputs);
        }
        @Override void discard() { selection = null; }
    }

    /** Lazy boolean branch selection; only an effective value change advances its revision. */
    public static final class SelectedBooleanCell extends BooleanValueCell {
        private PrimitiveSelection<BooleanValueCell> selection;

        private SelectedBooleanCell(UiComponentIdentity instance, BooleanCell condition,
                BooleanValueCell whenTrue, BooleanValueCell whenFalse) {
            super(instance);
            inheritInputTraits(whenTrue, whenFalse);
            selection = new PrimitiveSelection<>(condition, whenTrue, whenFalse, cell -> cell.get() ? 1L : 0L);
        }

        @Override public boolean get() { requireMounted(); return selection.read(this) != 0L; }
        @Override void refresh() { selection.read(this); }
        @Override void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            selection.collectInputs(this, visited, inputs);
        }
        @Override void discard() { selection = null; }
    }

    /** Stored signed 32-bit value. Equal writes do not advance the cell or owner revision. */
    public static final class IntCell extends IntValueCell {
        private int value;
        private IntCell(UiComponentIdentity instance, int value) { super(instance); this.value = value; }
        public int get() { requireMounted(); return value; }
        public boolean set(int next) {
            requireWritable();
            if (value == next) return false;
            value = next;
            changed();
            return true;
        }
    }

    public static final class LongCell extends LongValueCell {
        private long value;
        private LongCell(UiComponentIdentity instance, long value) { super(instance); this.value = value; }
        public long get() { requireMounted(); return value; }
        public boolean set(long next) {
            requireWritable();
            if (value == next) return false;
            value = next;
            changed();
            return true;
        }
    }

    /** Common primitive read contract for stored and computed floating-point values. */
    public abstract static class DoubleValueCell extends Cell {
        private final UiScalarExpression.Unit unit;
        private DoubleValueCell(UiComponentIdentity instance, UiScalarExpression.Unit unit) {
            super(instance);
            this.unit = Objects.requireNonNull(unit, "unit");
        }
        public final UiScalarExpression.Unit unit() { return unit; }
        public abstract double get();
    }

    public enum GeometryAxis {
        X, Y, WIDTH, HEIGHT;

        GeometryMetric metric() {
            return switch (this) {
                case X -> GeometryMetric.X;
                case Y -> GeometryMetric.Y;
                case WIDTH -> GeometryMetric.WIDTH;
                case HEIGHT -> GeometryMetric.HEIGHT;
            };
        }
    }

    /** Logical geometry observables. Coordinates use layout logical pixels; no screen projection. */
    public enum GeometryMetric {
        X, Y, WIDTH, HEIGHT,
        PARENT_X, PARENT_Y,
        CONTENT_X, CONTENT_Y, CONTENT_WIDTH, CONTENT_HEIGHT,
        VIEWPORT_WIDTH, VIEWPORT_HEIGHT,
        SCROLL_X, SCROLL_Y, MAX_SCROLL_X, MAX_SCROLL_Y,
        SCROLL_CONTENT_WIDTH, SCROLL_CONTENT_HEIGHT,
        PADDING_LEFT, PADDING_TOP, PADDING_RIGHT, PADDING_BOTTOM
    }

    /** Read-only borrowed reference to the logical component, not a particular native node.
     * A compatible root replacement temporarily makes geometry unavailable; retirement detaches
     * the reference before cleanup callbacks. Only owner-thread reads are admitted.
     */
    public static final class GeometryReference {
        private final Thread thread = Thread.currentThread();
        private UiComponentIdentity source;
        private ArrayList<ReferencedGeometryCell> consumers;

        private GeometryReference(UiComponentIdentity source) { this.source = source; }

        UiComponentIdentity sourceComponent() {
            if (Thread.currentThread() != thread)
                throw new IllegalStateException("UI geometry reference owner thread required");
            return source;
        }

        public boolean isAvailable() {
            var current = sourceComponent();
            return current != null && current.acceptsInput() && current.geometry != null;
        }

        private UiGeometrySnapshot requireSnapshot() {
            var current = sourceComponent();
            if (current == null || !current.acceptsInput() || current.geometry == null)
                throw new IllegalStateException("UI layout geometry reference unavailable");
            return current.geometry;
        }

        private void attach(ReferencedGeometryCell cell) {
            var current = sourceComponent();
            if (current == null || !current.acceptsInput())
                throw new IllegalStateException("UI geometry reference retired");
            if (consumers == null) consumers = new ArrayList<>();
            if (consumers.size() >= MAX_STATE_SUBSCRIPTIONS)
                throw new IllegalStateException("UI geometry reference capacity exhausted");
            consumers.add(cell);
        }

        private void remove(ReferencedGeometryCell cell) {
            if (consumers == null) return;
            consumers.remove(cell);
            if (consumers.isEmpty()) consumers = null;
        }

        private void geometryChanged(UiGeometrySnapshot before, UiGeometrySnapshot after) {
            if (consumers == null || source == null) return;
            for (int i = 0; i < consumers.size(); i++) {
                var cell = consumers.get(i);
                if (before == null || after == null
                        || Float.compare((float) before.metric(cell.metric),
                        (float) after.metric(cell.metric)) != 0)
                    cell.sourceChanged();
            }
        }

        private void detach() {
            sourceComponent();
            source = null;
            if (consumers == null) return;
            var retired = consumers;
            consumers = null;
            for (int i = 0; i < retired.size(); i++) retired.get(i).sourceRetired();
        }

        /** Immutable logical geometry snapshot in the current document. */
        public UiGeometrySnapshot snapshot() { return requireSnapshot(); }

        /** Immutable bounds in native layout logical coordinates; no paint/screen transform. */
        public UiBounds layoutBounds() { return requireSnapshot().documentBounds(); }
        public UiBounds documentBounds() { return requireSnapshot().documentBounds(); }
        public UiBounds parentBounds() { return requireSnapshot().parentBounds(); }
        public UiBounds contentBounds() { return requireSnapshot().contentBounds(); }
        public UiBounds localBounds() { return requireSnapshot().localBounds(); }
        public UiBounds localContentBounds() { return requireSnapshot().localContentBounds(); }
        public float paddingLeft() { return requireSnapshot().paddingLeft(); }
        public float paddingTop() { return requireSnapshot().paddingTop(); }
        public float paddingRight() { return requireSnapshot().paddingRight(); }
        public float paddingBottom() { return requireSnapshot().paddingBottom(); }
        public float viewportWidth() { return requireSnapshot().viewportWidth(); }
        public float viewportHeight() { return requireSnapshot().viewportHeight(); }
        public boolean scrollableX() { return requireSnapshot().scrollableX(); }
        public boolean scrollableY() { return requireSnapshot().scrollableY(); }
        public float scrollX() { return requireSnapshot().scrollX(); }
        public float scrollY() { return requireSnapshot().scrollY(); }
        public float maxScrollX() { return requireSnapshot().maxScrollX(); }
        public float maxScrollY() { return requireSnapshot().maxScrollY(); }
        public float scrollContentWidth() { return requireSnapshot().scrollContentWidth(); }
        public float scrollContentHeight() { return requireSnapshot().scrollContentHeight(); }

        private double metric(GeometryMetric metric) { return requireSnapshot().metric(metric); }
    }

    /** Consumer-owned revision edge. The value itself is always read from the source reference. */
    public static final class ReferencedGeometryCell extends DoubleValueCell {
        private final GeometryMetric metric;
        private GeometryReference reference;

        private ReferencedGeometryCell(UiComponentIdentity instance, GeometryReference reference, GeometryMetric metric) {
            super(instance, UiScalarExpression.Unit.LOGICAL_PX);
            this.metric = Objects.requireNonNull(metric, "geometry metric");
            markGeometryDependent();
            reference.attach(this);
            this.reference = reference;
            try { instance.owner().own(this::discard); }
            catch (RuntimeException | Error failure) { discard(); throw failure; }
        }

        @Override boolean geometryReady() { return reference != null && reference.isAvailable(); }
        public boolean isAvailable() { requireMounted(); return geometryReady(); }
        @Override public double get() {
            requireMounted();
            if (!geometryReady()) throw new IllegalStateException("UI referenced geometry unavailable");
            return reference.metric(metric);
        }

        private void sourceChanged() { changed(); }
        private void sourceRetired() {
            reference = null;
            changed();
        }
        @Override void discard() {
            var old = reference;
            reference = null;
            if (old != null) old.remove(this);
        }
    }

    /** The native layout is the only writer. Geometry cannot be overwritten by author state. */
    public static final class GeometryCell extends DoubleValueCell {
        private final GeometryMetric metric;

        private GeometryCell(UiComponentIdentity instance, GeometryAxis axis) {
            this(instance, Objects.requireNonNull(axis, "geometry axis").metric());
        }

        private GeometryCell(UiComponentIdentity instance, GeometryMetric metric) {
            super(instance, UiScalarExpression.Unit.LOGICAL_PX);
            this.metric = Objects.requireNonNull(metric, "geometry metric");
            markGeometryDependent();
        }

        public boolean isAvailable() { requireMounted(); return geometryReady(); }

        @Override public double get() {
            return requireGeometry().metric(metric);
        }
    }

    public static final class DerivedDoubleCell extends DoubleValueCell {
        private DoubleValueCell first, second;
        private DoubleBinaryOperator operator;
        private long firstRevision, secondRevision, observedOwnerRevision;
        private double value;
        private boolean initialized, evaluating;

        private DerivedDoubleCell(UiComponentIdentity instance, DoubleValueCell first,
                                  DoubleValueCell second, DoubleBinaryOperator operator) {
            super(instance, UiScalarExpression.Unit.SCALAR);
            // Arbitrary host functions have no unit contract; dimensional arithmetic uses the validated program.
            if (first.unit() != unit() || (second != null && second.unit() != unit()))
                throw new IllegalArgumentException("Unit-bearing state requires a typed UI scalar expression");
            if (first.dependsOnGeometry() || (second != null && second.dependsOnGeometry()))
                throw new IllegalArgumentException("UI geometry requires a compiled expression, not a host operator");
            markHostOperatorDependent();
            this.first = first;
            this.second = second;
            this.operator = operator;
        }

        @Override public double get() { requireMounted(); refresh(); return value; }

        @Override void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            if (visited.put(this, Boolean.TRUE) != null) return;
            first.collectInputs(visited, inputs);
            if (second != null) second.collectInputs(visited, inputs);
        }

        @Override void refresh() {
            if (evaluating) throw new IllegalStateException("Cyclic UI derived state evaluation");
            long ownerRevision = ownerRevision();
            if (initialized && observedOwnerRevision == ownerRevision) return;
            evaluating = true;
            try {
                double a = first.get();
                double b = second == null ? 0.0 : second == first ? a : second.get();
                long ar = first.localRevision(), br = second == null ? 0L : second.localRevision();
                if (initialized && firstRevision == ar && secondRevision == br) {
                    observedOwnerRevision = ownerRevision;
                    return;
                }
                double next = evaluateDouble(operator, a, b);
                requireMounted();
                if (initialized && Double.doubleToRawLongBits(value) != Double.doubleToRawLongBits(next))
                    derivedChanged();
                value = next;
                firstRevision = ar;
                secondRevision = br;
                observedOwnerRevision = ownerRevision;
                initialized = true;
            } finally { evaluating = false; }
        }

        @Override void discard() { first = second = null; operator = null; }
    }

    /** Shared primitive execution storage for scalar and pair programs. Retained by exactly one cell. */
    private static final class ExpressionExecution {
        final UiScalarExpression program;
        final DoubleValueCell[] sources;
        final double[] inputs, scratch;
        final long[] revisions;
        long observedOwnerRevision;
        boolean initialized, evaluating;

        ExpressionExecution(UiScalarExpression program, DoubleValueCell[] sources) {
            for (int i = 0; i < sources.length; i++) {
                if (sources[i].unit() != program.inputUnit(i))
                    throw new IllegalArgumentException("UI expression source unit mismatch at input " + i);
            }
            this.program = program;
            this.sources = sources;
            inputs = new double[sources.length];
            scratch = new double[program.registerCount()];
            revisions = new long[sources.length];
        }

        void collectInputs(Cell target, IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            if (visited.put(target, Boolean.TRUE) != null) return;
            for (var source : sources) source.collectInputs(visited, inputs);
        }

        boolean refresh(Cell target) {
            if (evaluating) throw new IllegalStateException("Cyclic UI derived state evaluation");
            long ownerRevision = target.ownerRevision();
            if (initialized && observedOwnerRevision == ownerRevision) return false;
            evaluating = true;
            try {
                boolean dirty = !initialized;
                for (int i = 0; i < sources.length; i++) {
                    inputs[i] = sources[i].get();
                    target.requireMounted();
                    dirty |= revisions[i] != sources[i].localRevision();
                }
                if (dirty) {
                    program.execute(inputs, scratch);
                    // No input receipt is advanced until every output has been computed successfully.
                    for (int i = 0; i < sources.length; i++) revisions[i] = sources[i].localRevision();
                    initialized = true;
                }
                observedOwnerRevision = ownerRevision;
                return dirty;
            } finally { evaluating = false; }
        }
    }

    /** Pure arithmetic without host callbacks in the program, using the existing revision graph. */
    public static final class ProgramDoubleCell extends DoubleValueCell {
        private ExpressionExecution execution;
        private double value;

        private ProgramDoubleCell(UiComponentIdentity instance, UiScalarExpression program, DoubleValueCell[] sources) {
            super(instance, program.resultUnit());
            inheritInputTraits(sources);
            execution = new ExpressionExecution(program, sources);
        }

        @Override public double get() { requireMounted(); refresh(); return value; }

        @Override void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            execution.collectInputs(this, visited, inputs);
        }

        @Override void refresh() {
            var active = execution;
            boolean initialized = active.initialized;
            if (!active.refresh(this)) return;
            double next = active.program.lastResult(active.scratch);
            if (initialized && Double.doubleToRawLongBits(value) != Double.doubleToRawLongBits(next)) derivedChanged();
            value = next;
        }

        @Override void discard() { execution = null; }
    }

    public static final class SelectedDoubleCell extends DoubleValueCell {
        private BooleanCell condition;
        private DoubleValueCell whenTrue, whenFalse, selected;
        private long selectedRevision, observedOwnerRevision;
        private double value;
        private boolean initialized, evaluating;

        private SelectedDoubleCell(UiComponentIdentity instance, BooleanCell condition,
                DoubleValueCell whenTrue, DoubleValueCell whenFalse) {
            super(instance, whenTrue.unit());
            if (whenFalse.unit() != unit()) throw new IllegalArgumentException("UI selection branch unit mismatch");
            // Include even the inactive branch in the admission contract, unlike the dirty index.
            inheritInputTraits(whenTrue, whenFalse);
            this.condition = condition;
            this.whenTrue = whenTrue;
            this.whenFalse = whenFalse;
        }

        @Override public double get() { requireMounted(); refresh(); return value; }

        @Override void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            if (visited.put(this, Boolean.TRUE) != null) return;
            condition.collectInputs(visited, inputs);
            (condition.get() ? whenTrue : whenFalse).collectInputs(visited, inputs);
        }

        @Override void refresh() {
            if (evaluating) throw new IllegalStateException("Cyclic UI derived state evaluation");
            long ownerRevision = ownerRevision();
            if (initialized && observedOwnerRevision == ownerRevision) return;
            evaluating = true;
            try {
                var branch = condition.get() ? whenTrue : whenFalse;
                double next = branch.get();
                long revision = branch.localRevision();
                requireMounted();
                if (!initialized || selected != branch || selectedRevision != revision) {
                    if (initialized && Double.doubleToRawLongBits(value) != Double.doubleToRawLongBits(next))
                        derivedChanged();
                    value = next;
                    selected = branch;
                    selectedRevision = revision;
                    initialized = true;
                }
                observedOwnerRevision = ownerRevision;
            } finally { evaluating = false; }
        }

        @Override void discard() { condition = null; whenTrue = whenFalse = selected = null; }
    }

    /** Stored binary32 value; equality follows the raw IEEE 754 representation, like DoubleCell. */
    public static final class FloatCell extends FloatValueCell {
        private float value;
        private FloatCell(UiComponentIdentity instance, float value) { super(instance); this.value = value; }
        public float get() { requireMounted(); return value; }
        public boolean set(float next) {
            requireWritable();
            if (Float.floatToRawIntBits(value) == Float.floatToRawIntBits(next)) return false;
            value = next;
            changed();
            return true;
        }
    }

    public static final class DoubleCell extends DoubleValueCell {
        private double value;
        private DoubleCell(UiComponentIdentity instance, double value, UiScalarExpression.Unit unit) {
            super(instance, unit);
            this.value = value;
        }
        public double get() { requireMounted(); return value; }
        public boolean set(double next) {
            requireWritable();
            if (Double.doubleToRawLongBits(value) == Double.doubleToRawLongBits(next)) return false;
            value = next;
            changed();
            return true;
        }
    }

    public static final class BooleanCell extends BooleanValueCell {
        private boolean value;
        private BooleanCell(UiComponentIdentity instance, boolean value) { super(instance); this.value = value; }
        public boolean get() { requireMounted(); return value; }
        public boolean set(boolean next) {
            requireWritable();
            if (value == next) return false;
            value = next;
            changed();
            return true;
        }
    }

    /** Stored packed ARGB8 value with exact bit equality and no implicit color conversion. */
    public static final class ColorCell extends Cell {
        private int argb;
        private ColorCell(UiComponentIdentity instance, int argb) { super(instance); this.argb = argb; }
        public int get() { requireMounted(); return argb; }
        public boolean set(int next) {
            requireWritable();
            if (argb == next) return false;
            argb = next;
            changed();
            return true;
        }
    }

    private static float finiteComponent(float value, String component) {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Nonfinite UI vector component: " + component);
        return value;
    }

    /** Stored finite float pair with raw IEEE bit equality and no per-read boxing. */
    public static final class Vector2Cell extends Cell {
        private float x, y;
        private Vector2Cell(UiComponentIdentity instance, float x, float y) {
            super(instance);
            this.x = finiteComponent(x, "x");
            this.y = finiteComponent(y, "y");
        }
        public float x() { requireMounted(); return x; }
        public float y() { requireMounted(); return y; }
        public boolean set(float nextX, float nextY) {
            requireWritable();
            float nx = finiteComponent(nextX, "x");
            float ny = finiteComponent(nextY, "y");
            if (Float.floatToRawIntBits(x) == Float.floatToRawIntBits(nx)
                    && Float.floatToRawIntBits(y) == Float.floatToRawIntBits(ny)) return false;
            x = nx;
            y = ny;
            changed();
            return true;
        }
    }

    public static final class Vector3Cell extends Cell {
        private float x, y, z;
        private Vector3Cell(UiComponentIdentity instance, float x, float y, float z) {
            super(instance);
            this.x = finiteComponent(x, "x");
            this.y = finiteComponent(y, "y");
            this.z = finiteComponent(z, "z");
        }
        public float x() { requireMounted(); return x; }
        public float y() { requireMounted(); return y; }
        public float z() { requireMounted(); return z; }
        public boolean set(float nextX, float nextY, float nextZ) {
            requireWritable();
            float nx = finiteComponent(nextX, "x");
            float ny = finiteComponent(nextY, "y");
            float nz = finiteComponent(nextZ, "z");
            if (Float.floatToRawIntBits(x) == Float.floatToRawIntBits(nx)
                    && Float.floatToRawIntBits(y) == Float.floatToRawIntBits(ny)
                    && Float.floatToRawIntBits(z) == Float.floatToRawIntBits(nz)) return false;
            x = nx;
            y = ny;
            z = nz;
            changed();
            return true;
        }
    }

    public static final class Vector4Cell extends Cell {
        private float x, y, z, w;
        private Vector4Cell(UiComponentIdentity instance, float x, float y, float z, float w) {
            super(instance);
            this.x = finiteComponent(x, "x");
            this.y = finiteComponent(y, "y");
            this.z = finiteComponent(z, "z");
            this.w = finiteComponent(w, "w");
        }
        public float x() { requireMounted(); return x; }
        public float y() { requireMounted(); return y; }
        public float z() { requireMounted(); return z; }
        public float w() { requireMounted(); return w; }
        public boolean set(float nextX, float nextY, float nextZ, float nextW) {
            requireWritable();
            float nx = finiteComponent(nextX, "x");
            float ny = finiteComponent(nextY, "y");
            float nz = finiteComponent(nextZ, "z");
            float nw = finiteComponent(nextW, "w");
            if (Float.floatToRawIntBits(x) == Float.floatToRawIntBits(nx)
                    && Float.floatToRawIntBits(y) == Float.floatToRawIntBits(ny)
                    && Float.floatToRawIntBits(z) == Float.floatToRawIntBits(nz)
                    && Float.floatToRawIntBits(w) == Float.floatToRawIntBits(nw)) return false;
            x = nx;
            y = ny;
            z = nz;
            w = nw;
            changed();
            return true;
        }
    }

    /** Homogeneous two-lane value, with no boxed vector allocation on read or write. */
    public abstract static class DoublePairValueCell extends Cell {
        private final UiScalarExpression.Unit unit;
        private double x, y;

        private DoublePairValueCell(UiComponentIdentity instance, double x, double y, UiScalarExpression.Unit unit) {
            super(instance);
            this.unit = unit;
            this.x = x;
            this.y = y;
        }

        public final UiScalarExpression.Unit unit() { return unit; }
        public final double x() { requireMounted(); refresh(); return x; }
        public final double y() { requireMounted(); refresh(); return y; }

        final boolean storePair(double nextX, double nextY) {
            if (Double.doubleToRawLongBits(x) == Double.doubleToRawLongBits(nextX)
                    && Double.doubleToRawLongBits(y) == Double.doubleToRawLongBits(nextY)) return false;
            x = nextX;
            y = nextY;
            return true;
        }
    }

    public static final class DoublePairCell extends DoublePairValueCell {
        private DoublePairCell(UiComponentIdentity instance, double x, double y, UiScalarExpression.Unit unit) {
            super(instance, x, y, unit);
        }

        public boolean set(double x, double y) {
            requireWritable();
            if (!storePair(x, y)) return false;
            changed();
            return true;
        }
    }

    public static final class DerivedDoublePairCell extends DoublePairValueCell {
        private DoubleValueCell first, second;
        private long observedOwnerRevision;
        private boolean initialized, evaluating;

        private DerivedDoublePairCell(UiComponentIdentity instance, DoubleValueCell first, DoubleValueCell second) {
            super(instance, 0, 0, first.unit());
            if (first.unit() != second.unit()) throw new IllegalArgumentException("UI pair source unit mismatch");
            inheritInputTraits(first, second);
            this.first = first;
            this.second = second;
        }

        @Override void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            if (visited.put(this, Boolean.TRUE) != null) return;
            first.collectInputs(visited, inputs);
            second.collectInputs(visited, inputs);
        }

        @Override void refresh() {
            if (evaluating) throw new IllegalStateException("Cyclic UI derived state evaluation");
            long ownerRevision = ownerRevision();
            if (initialized && ownerRevision == observedOwnerRevision) return;
            evaluating = true;
            try {
                double x = first.get();
                requireMounted();
                double y = second.get();
                requireMounted();
                if (storePair(x, y) && initialized) derivedChanged();
                observedOwnerRevision = ownerRevision;
                initialized = true;
            } finally { evaluating = false; }
        }

        @Override void discard() { first = second = null; }
    }

    /** Two compiled lanes share one evaluation, input receipt and accepted value revision. */
    public static final class ProgramDoublePairCell extends DoublePairValueCell {
        private ExpressionExecution execution;

        private ProgramDoublePairCell(UiComponentIdentity instance, UiScalarExpression program, DoubleValueCell[] sources) {
            super(instance, 0, 0, program.resultUnit());
            inheritInputTraits(sources);
            execution = new ExpressionExecution(program, sources);
        }

        @Override void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            execution.collectInputs(this, visited, inputs);
        }

        @Override void refresh() {
            var active = execution;
            boolean initialized = active.initialized;
            if (!active.refresh(this)) return;
            if (storePair(active.program.firstResult(active.scratch), active.program.lastResult(active.scratch))
                    && initialized) derivedChanged();
        }

        @Override void discard() { execution = null; }
    }

    public static final class PairLaneCell extends DoubleValueCell {
        private DoublePairValueCell source;
        private final int lane;
        private long observedOwnerRevision;
        private boolean initialized, evaluating;
        private double value;

        private PairLaneCell(UiComponentIdentity instance, DoublePairValueCell source, int lane) {
            super(instance, source.unit());
            inheritInputTraits(source);
            this.source = source;
            this.lane = lane;
        }

        @Override public double get() { requireMounted(); refresh(); return value; }

        @Override void collectInputs(IdentityHashMap<Cell, Boolean> visited, ArrayList<Cell> inputs) {
            if (visited.put(this, Boolean.TRUE) == null) source.collectInputs(visited, inputs);
        }

        @Override void refresh() {
            if (evaluating) throw new IllegalStateException("Cyclic UI derived state evaluation");
            long ownerRevision = ownerRevision();
            if (initialized && observedOwnerRevision == ownerRevision) return;
            evaluating = true;
            try {
                double next = lane == 0 ? source.x() : source.y();
                requireMounted();
                if (initialized && Double.doubleToRawLongBits(value) != Double.doubleToRawLongBits(next)) derivedChanged();
                value = next;
                initialized = true;
                observedOwnerRevision = ownerRevision;
            } finally { evaluating = false; }
        }

        @Override void discard() { source = null; }
    }

    public static final class ReferenceCell<T> extends Cell {
        private final Class<T> type;
        private T value;
        private ReferenceCell(UiComponentIdentity instance, Class<T> type, T value) {
            super(instance);
            this.type = type;
            this.value = value;
        }
        public T get() { requireMounted(); return value; }
        /** Reference identity comparison; mutate immutable values by replacement. */
        public boolean set(T next) {
            requireWritable();
            type.cast(next);
            if (value == next) return false;
            value = next;
            changed();
            return true;
        }
        @Override void discard() { value = null; }
    }

    /** Returns the compatible, shared prefix of two chains, without allocating a set. */
    public static int sharedPrefix(List<UiComponentIdentity> previous, List<UiComponentIdentity> next) {
        int count = 0;
        int limit = Math.min(previous.size(), next.size());
        while (count < limit && previous.get(count) == next.get(count)) count++;
        return count;
    }

    public static boolean isSemanticKey(String key) { return key.startsWith(PREFIX); }

    /** Returns the first semantic segment, or the unchanged native key. Validates the entire chain. */
    public static String siblingKey(String key) {
        if (!isSemanticKey(key)) return key;
        int firstEnd = segmentEnd(key, 0);
        int end = firstEnd;
        while (end < key.length()) end = segmentEnd(key, end);
        return firstEnd == key.length() ? key : key.substring(0, firstEnd);
    }

    /**
     * Predicts whether replacement of a native root transfers the exact mounted instance.
     * Like reconciliation, only an unbroken compatible prefix can survive. This read-only
     * query allocates no component identities, state cells or resource scopes.
     *
     * @param key candidate semantic key
     * @param previous committed component chain, outermost first
     * @param instanceId exact mounted owner to test
     * @return whether the owner belongs to the compatible prefix
     */
    public static boolean retainsInstance(String key, List<UiComponentIdentity> previous, long instanceId) {
        if (!isSemanticKey(key)) return false;
        int offset = 0;
        for (var old : previous) {
            if (offset >= key.length()) return false;
            int typeStart = offset + PREFIX.length();
            if (!key.startsWith(PREFIX, offset)) throw invalid();
            int typeEnd = fieldEnd(key, typeStart, true);
            int end = fieldEnd(key, typeEnd, false);
            if (!old.matches(field(key, typeStart, typeEnd), field(key, typeEnd, end))) return false;
            if (old.instanceId == instanceId) return true;
            offset = end;
        }
        return false;
    }

    private boolean matches(String type, String local) {
        return isMounted() && componentType.equals(type) && localKey.equals(local);
    }

    static List<UiComponentIdentity> reconcile(String key, List<UiComponentIdentity> previous) {
        if (!isSemanticKey(key)) return List.of();
        ArrayList<UiComponentIdentity> next = new ArrayList<>();
        boolean compatible = true;
        int offset = 0;
        while (offset < key.length()) {
            int typeStart = offset + PREFIX.length();
            if (!key.startsWith(PREFIX, offset)) throw invalid();
            int typeEnd = fieldEnd(key, typeStart, true);
            int end = fieldEnd(key, typeEnd, false);
            String type = field(key, typeStart, typeEnd);
            String local = field(key, typeEnd, end);
            int index = next.size();
            UiComponentIdentity old = index < previous.size() ? previous.get(index) : null;
            compatible = compatible && old != null && old.matches(type, local);
            next.add(compatible ? old : new UiComponentIdentity(NEXT_ID.getAndIncrement(), type, local));
            offset = end;
        }
        return List.copyOf(next);
    }

    private static int segmentEnd(String key, int offset) {
        if (!key.startsWith(PREFIX, offset)) throw invalid();
        return fieldEnd(key, fieldEnd(key, offset + PREFIX.length(), true), false);
    }

    /** Both lengths count UTF-16 code units, matching the authoring encoder. */
    private static int fieldEnd(String key, int start, boolean type) {
        int cursor = start, length = 0;
        while (cursor < key.length()) {
            int digit = key.charAt(cursor) - '0';
            if (digit < 0 || digit > 9) break;
            if (length > (Integer.MAX_VALUE - digit) / 10) throw invalid();
            length = length * 10 + digit;
            cursor++;
        }
        if (cursor == start || cursor >= key.length() || key.charAt(cursor) != ':'
                || (cursor - start > 1 && key.charAt(start) == '0')
                || (type && length == 0) || length >= key.length() - cursor - 1) throw invalid();
        int delimiter = cursor + 1 + length;
        if (key.charAt(delimiter) != ':') throw invalid();
        if (type) {
            int i = cursor + 1;
            while (i < delimiter && authoringWhitespace(key.charAt(i))) i++;
            if (i == delimiter) throw invalid();
        }
        return delimiter + 1;
    }

    private static boolean authoringWhitespace(char c) {
        return c == 0x0009 || c == 0x000A || c == 0x000B || c == 0x000C || c == 0x000D
                || c == 0x0020 || c == 0x00A0 || c == 0x1680 || (c >= 0x2000 && c <= 0x200A)
                || c == 0x2028 || c == 0x2029 || c == 0x202F || c == 0x205F || c == 0x3000 || c == 0xFEFF;
    }

    private static String field(String key, int start, int end) {
        return key.substring(key.indexOf(':', start) + 1, end - 1);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Malformed reserved UI component key");
    }
}
