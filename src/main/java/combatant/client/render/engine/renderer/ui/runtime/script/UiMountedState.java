/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentFloatBinding;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiScalarExpression;
import combatant.client.render.engine.renderer.ui.runtime.core.UiScalarProperty;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.ProgramDoubleCell;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.StateKey;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.IntCell;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.LongCell;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.FloatCell;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.DoubleCell;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.BooleanCell;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.ReferenceCell;

import combatant.client.runtime.OwnerScope;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;

/** Owner-affine projection of existing native component cells into the typed source pipeline.
 * Only detached snapshots cross lanes. The definition and its keys are declaration identities;
 * creating a new definition per render would allocate new state, not reuse existing state.
 */
public final class UiMountedState {
    private UiMountedState() { }

    /** The prospective batch cannot acquire all required subscriptions concurrently. */
    static final class ScalarCapacityDeferred extends IllegalStateException {
        ScalarCapacityDeferred() {
            super("UI component subscription capacity exhausted before scalar publication");
        }
    }

    /** A prospective scalar failed arithmetic or finite-float validation before tree mutation. */
    static final class InitialScalarOutputRejected extends IllegalArgumentException {
        InitialScalarOutputRejected(IllegalArgumentException cause) {
            super(cause.getMessage(), cause);
        }
    }

    public sealed interface Field permits IntField, LongField, FloatField, DoubleField, BooleanField, EnvironmentField {
        String name();
        UiScriptDataStore.Kind kind();
    }

    public record IntField(String name, StateKey<IntCell> key) implements Field {
        public IntField { Objects.requireNonNull(name); Objects.requireNonNull(key); }
        @Override public UiScriptDataStore.Kind kind() { return UiScriptDataStore.Kind.INT; }
    }

    public record LongField(String name, StateKey<LongCell> key) implements Field {
        public LongField { Objects.requireNonNull(name); Objects.requireNonNull(key); }
        @Override public UiScriptDataStore.Kind kind() { return UiScriptDataStore.Kind.LONG; }
    }

    public record FloatField(String name, StateKey<FloatCell> key) implements Field {
        public FloatField { Objects.requireNonNull(name); Objects.requireNonNull(key); }
        @Override public UiScriptDataStore.Kind kind() { return UiScriptDataStore.Kind.FLOAT; }
    }

    public record DoubleField(String name, StateKey<DoubleCell> key) implements Field {
        public DoubleField { Objects.requireNonNull(name); Objects.requireNonNull(key); }
        @Override public UiScriptDataStore.Kind kind() { return UiScriptDataStore.Kind.DOUBLE; }
    }

    public record BooleanField(String name, StateKey<BooleanCell> key) implements Field {
        public BooleanField { Objects.requireNonNull(name); Objects.requireNonNull(key); }
        @Override public UiScriptDataStore.Kind kind() { return UiScriptDataStore.Kind.BOOLEAN; }
    }

    public enum EnvironmentValue { THEME, LOCALE, DENSITY, TYPOGRAPHY, REDUCED_MOTION, PREVIEW }

    /** Read-only effective values of this logical component, not its innermost native root. */
    public record EnvironmentField(String name, EnvironmentValue value) implements Field {
        public EnvironmentField { Objects.requireNonNull(name); Objects.requireNonNull(value); }
        @Override public UiScriptDataStore.Kind kind() {
            return switch (value) {
                case REDUCED_MOTION, PREVIEW -> UiScriptDataStore.Kind.BOOLEAN;
                default -> UiScriptDataStore.Kind.VALUE;
            };
        }
    }

    public static final class Definition {
        private final Field[] fields;
        private final UiScriptDataStore.Schema schema;
        private final StateKey<ReferenceCell<Binding>> binding = UiComponentIdentity.referenceState(Binding.class, null);

        public Definition(Field... fields) {
            Objects.requireNonNull(fields);
            // Leave room for other native cells in the component's 256-cell budget.
            if (fields.length == 0 || fields.length > 128) throw new IllegalArgumentException("Mounted state field count");
            this.fields = fields.clone();
            var schemaFields = new UiScriptDataStore.Field[fields.length];
            for (int i = 0; i < fields.length; i++) {
                Field field = Objects.requireNonNull(this.fields[i]);
                schemaFields[i] = new UiScriptDataStore.Field(field.name(), field.kind());
            }
            schema = new UiScriptDataStore.Schema(schemaFields);
        }

        public UiScriptDataStore.Schema schema() { return schema; }

        /** Cold declaration: map validated scalar program input indices to this schema's native
         * double cells. No snapshot read or script callback participates in expression execution.
         * Retain the returned declaration across renders, just like this Definition.
         */
        public ScalarBinding scalarBinding(UiScalarProperty destination, UiScalarExpression program,
                                           int... inputFields) {
            Objects.requireNonNull(destination, "destination");
            Objects.requireNonNull(program, "program");
            Objects.requireNonNull(inputFields, "input fields");
            if (program.isPair() || program.inputCount() != inputFields.length
                    || program.resultUnit() != destination.unit()) {
                throw new IllegalArgumentException("Incompatible mounted scalar program");
            }
            var inputs = new ArrayList<StateKey<DoubleCell>>(inputFields.length);
            for (int field : inputFields) {
                if (field < 0 || field >= fields.length || !(fields[field] instanceof DoubleField slot)) {
                    throw new IllegalArgumentException("Mounted scalar input is not a double field: " + field);
                }
                inputs.add(slot.key());
            }
            return new ScalarBinding(this, destination, UiComponentIdentity.scalarExpressionState(program, inputs));
        }

        /** Bind after reconciliation commit. Reusing the same definition and logical identity
         * reuses the source generation, including when the primitive root is replaced.
         * Closing the source registry permanently retires the old view.
         */
        public Binding bind(UiComponentIdentity instance) {
            Objects.requireNonNull(instance);
            var cell = instance.state(binding);
            Binding current = cell.get();
            if (current != null) return current;
            if (!instance.acceptsInput()) throw new IllegalStateException("Mounted state owner inactive");
            var created = new Binding(instance, this);
            cell.set(created);
            return created;
        }
    }

    /** Immutable owner-side declaration, not a lane capability or a new wire schema. */
    public static final class ScalarBinding {
        private final Definition definition;
        private final UiScalarProperty destination;
        private final StateKey<ProgramDoubleCell> expression;
        private final StateKey<ReferenceCell<BoundScalar>> admission =
                UiComponentIdentity.referenceState(BoundScalar.class, null);

        private ScalarBinding(Definition definition, UiScalarProperty destination,
                              StateKey<ProgramDoubleCell> expression) {
            this.definition = definition;
            this.destination = destination;
            this.expression = expression;
        }
    }

    private record BoundScalar(UiRuntime runtime, UiComponentFloatBinding writer) { }

    public enum WriteResult { APPLIED, UNCHANGED, STALE, INACTIVE, WRONG_TYPE, READ_ONLY, UNKNOWN_FIELD }

    /** One typed owner-local edit, addressed by the captured definition's numeric field ID. */
    public sealed interface Edit permits IntEdit, LongEdit, FloatEdit, DoubleEdit, BooleanEdit {
        int field();
    }

    public record IntEdit(int field, int value) implements Edit { }
    public record LongEdit(int field, long value) implements Edit { }
    public record FloatEdit(int field, float value) implements Edit { }
    public record DoubleEdit(int field, double value) implements Edit { }
    public record BooleanEdit(int field, boolean value) implements Edit { }

    /** This capability is owner-local; action handlers capture it once, never serialize it. */
    public static final class Binding {
        private final UiComponentIdentity instance;
        private final Definition definition;
        private final UiScriptSources.ReadView view;
        private long projectedStateRevision = -1, projectedEnvironmentRevision = -1;
        private EnumMap<UiScalarProperty, DetachedAdmission> detachedScalars;

        private record DetachedAdmission(String localId, UiScriptScalarDeclaration descriptor, UiRuntime runtime,
                                         OwnerScope scope, UiComponentFloatBinding writer) { }

        private Binding(UiComponentIdentity instance, Definition definition) {
            this.instance = instance;
            this.definition = definition;
            // Resolve declaration keys before creating the owner registration.
            for (Field field : definition.fields) {
                switch (field) {
                    case IntField slot -> instance.state(slot.key());
                    case LongField slot -> instance.state(slot.key());
                    case FloatField slot -> instance.state(slot.key());
                    case DoubleField slot -> instance.state(slot.key());
                    case BooleanField slot -> instance.state(slot.key());
                    case EnvironmentField ignored -> { }
                }
            }
            view = UiScriptSources.registerMounted(instance.owner(), definition.schema, this::refresh, this).view();
        }

        public long instanceId() { return instance.instanceId(); }
        public UiScriptSources.ReadView view() { return view; }

        /** Owner-side admission after the native tree commits. Reuses one writer per declaration
         * and logical instance. A retired writer is not silently resurrected. The writer is owned
         * by the native component, not by the detached source view or a V8 publication.
         */
        public UiComponentFloatBinding bindScalar(UiRuntime runtime, ScalarBinding declaration) {
            Objects.requireNonNull(runtime, "runtime");
            Objects.requireNonNull(declaration, "declaration");
            if (declaration.definition != definition)
                throw new IllegalArgumentException("Mounted scalar declaration belongs to another schema");
            if (!instance.acceptsInput() || view.snapshot() == null)
                throw new IllegalStateException("Mounted state owner inactive");
            var admission = instance.state(declaration.admission);
            BoundScalar current = admission.get();
            if (current != null) {
                if (current.runtime() != runtime)
                    throw new IllegalArgumentException("Mounted scalar writer belongs to another document");
                if (!current.writer().isActive())
                    throw new IllegalStateException("Mounted scalar writer inactive");
                return current.writer();
            }
            var writer = runtime.bindComponentScalar(instance, declaration.expression, declaration.destination);
            try {
                admission.set(new BoundScalar(runtime, writer));
                return writer;
            } catch (RuntimeException | Error failure) {
                writer.close();
                throw failure;
            }
        }

        /** Checks the native revisions represented by the last refresh without reading cells.
         * Owner thread only; a dirty projection must be refreshed outside provisional reconciliation.
         * A revision change may affect fields outside the schema, so this check is conservative.
         */
        boolean projectionCurrent() {
            return instance.isMounted() && projectedStateRevision == instance.revision()
                    && projectedEnvironmentRevision == instance.environmentRevision();
        }

        boolean ownsRoot(UiNode root) {
            return instance.isMounted() && root != null && root.componentIdentities().contains(instance);
        }

        /** Checks the simultaneous demand for additions and replacement successors. Old
         * subscriptions remain live until the complete admission commits; removals cannot
         * be counted as free capacity during preparation.
         */
        void requireDetachedCapacity(int additionalWriters) {
            if (additionalWriters != 0 && !instance.hasStateSubscriptionCapacity(additionalWriters))
                throw new ScalarCapacityDeferred();
        }

        /** Validates source schema and ownership without acquiring a writer. For a new or
         * changed declaration, the pre-tree phase also checks its current arithmetic output.
         * An unchanged writer retains its existing dynamic error policy.
         */
        void validateDetachedMount(UiRuntime runtime, String localId, UiScriptScalarDeclaration descriptor,
                                   UiComponentFloatBinding previousWriter, boolean validateInitialOutput) {
            requireDetachedIdentityAvailable(localId, previousWriter);
            var inputs = detachedInputs(descriptor);
            var previous = detachedScalars == null ? null : detachedScalars.get(descriptor.destination());
            if (previous != null && (previous.runtime() != runtime
                    || !previous.descriptor().equals(descriptor) && previous.writer() != previousWriter))
                throw new IllegalArgumentException("Mounted scalar destination belongs to another admission");
            if (validateInitialOutput) {
                try {
                    UiComponentFloatBinding.validateInitialScalarOutput(instance, descriptor.program(), inputs,
                            descriptor.destination());
                } catch (IllegalArgumentException failure) {
                    throw new InitialScalarOutputRejected(failure);
                }
            }
        }

        /** An exact receipt is required to retain a writer across a publication boundary. */
        boolean ownsDetachedScalar(UiRuntime runtime, String localId, UiScriptScalarDeclaration descriptor,
                                   UiComponentFloatBinding writer) {
            var admission = detachedScalars == null ? null : detachedScalars.get(descriptor.destination());
            return admission != null && admission.writer() == writer && admission.runtime() == runtime
                    && Objects.equals(admission.localId(), localId) && admission.descriptor().equals(descriptor)
                    && writer.isActive();
        }

        /** IDs are local to this mounted source. The existing destination table bounds the
         * number of live identities; retiring its exact writer releases both claims.
         */
        private void requireDetachedIdentityAvailable(String localId, UiComponentFloatBinding replacing) {
            if (localId == null || detachedScalars == null) return;
            for (var admission : detachedScalars.values()) {
                if (localId.equals(admission.localId()) && admission.writer() != replacing)
                    throw new IllegalArgumentException("Mounted scalar identity already declared: " + localId);
            }
        }

        private ArrayList<StateKey<DoubleCell>> detachedInputs(UiScriptScalarDeclaration descriptor) {
            var program = descriptor.program();
            int[] fields = descriptor.inputFields();
            var inputs = new ArrayList<StateKey<DoubleCell>>(fields.length);
            for (int i = 0; i < fields.length; i++) {
                int field = fields[i];
                if (field < 0 || field >= definition.fields.length
                        || !(definition.fields[field] instanceof DoubleField slot)
                        || instance.state(slot.key()).unit() != program.inputUnit(i))
                    throw new IllegalArgumentException("Mounted scalar input field or unit mismatch: " + field);
                inputs.add(slot.key());
            }
            return inputs;
        }

        /** Detached writers share one component-owned cleanup registration. Each live destination
         * owns one child scope; retiring it releases the writer, receipt and private program.
         * Direct admission cannot replace a live program without the publication commit fence.
         */
        UiComponentFloatBinding bindDetachedScalar(UiRuntime runtime, UiScriptScalarDeclaration descriptor) {
            return bindDetachedScalar(runtime, null, descriptor);
        }

        UiComponentFloatBinding bindDetachedScalar(UiRuntime runtime, String localId,
                                                    UiScriptScalarDeclaration descriptor) {
            return bindDetachedScalar(runtime, localId, descriptor, false);
        }

        UiComponentFloatBinding bindDetachedScalar(UiRuntime runtime, String localId,
                                                    UiScriptScalarDeclaration descriptor, boolean preparingCandidate) {
            Objects.requireNonNull(runtime, "runtime");
            Objects.requireNonNull(descriptor, "descriptor");
            if (!instance.acceptsInput() || view.snapshot() == null)
                throw new IllegalStateException("Mounted state owner inactive");
            var destination = descriptor.destination();
            if (!preparingCandidate) runtime.validateComponentScalarTarget(instance, destination);
            var previous = detachedScalars == null ? null : detachedScalars.get(destination);
            if (previous != null) {
                if (!Objects.equals(previous.localId(), localId) || !previous.descriptor().equals(descriptor)
                        || previous.runtime() != runtime)
                    throw new IllegalArgumentException("Mounted scalar destination already declared");
                if (!previous.writer().isActive()) throw new IllegalStateException("Mounted scalar writer inactive");
                return previous.writer();
            }
            requireDetachedIdentityAvailable(localId, null);
            var inputs = detachedInputs(descriptor);
            if (detachedScalars == null) {
                detachedScalars = new EnumMap<>(UiScalarProperty.class);
            }
            var scope = new OwnerScope(UiMountedState.class, OwnerScope.Lifetime.DOCUMENT, instance::acceptsInput);
            try {
                var writer = preparingCandidate
                        ? runtime.reserveScopedComponentScalar(instance, descriptor.program(), inputs, destination, scope)
                        : runtime.bindScopedComponentScalar(instance, descriptor.program(), inputs, destination, scope);
                detachedScalars.put(destination, new DetachedAdmission(localId, descriptor, runtime, scope, writer));
                return writer;
            } catch (RuntimeException | Error failure) {
                scope.close();
                throw failure;
            }
        }

        /** Replaces one committed destination under the same declaration identity. Admission
         * failure leaves the previous receipt and effective property untouched.
         */
        UiComponentFloatBinding replaceDetachedScalar(UiRuntime runtime, String localId,
                UiScriptScalarDeclaration previousDescriptor, UiComponentFloatBinding previousWriter,
                UiScriptScalarDeclaration nextDescriptor) {
            validateReplacement(runtime, localId, previousDescriptor, previousWriter, nextDescriptor);
            if (previousDescriptor.equals(nextDescriptor)) return previousWriter;
            try (var prepared = reserveDetachedReplacement(runtime, localId, previousDescriptor,
                    previousWriter, nextDescriptor)) {
                prepared.prepareCommit();
                return prepared.commit();
            }
        }

        void requireNewDetachedScalar(UiScriptScalarDeclaration descriptor) {
            if (detachedScalars != null && detachedScalars.containsKey(descriptor.destination()))
                throw new IllegalArgumentException("Existing scalar requires an exact owner receipt");
        }

        private void validateReplacement(UiRuntime runtime, String localId,
                UiScriptScalarDeclaration previousDescriptor, UiComponentFloatBinding previousWriter,
                UiScriptScalarDeclaration nextDescriptor) {
            if (previousDescriptor.destination() != nextDescriptor.destination()
                    || !ownsDetachedScalar(runtime, localId, previousDescriptor, previousWriter)
                    || !instance.acceptsInput() || view.snapshot() == null)
                throw new IllegalArgumentException("Invalid scalar replacement receipt or destination");
        }

        PreparedReplacement reserveDetachedReplacement(UiRuntime runtime, String localId,
                UiScriptScalarDeclaration previousDescriptor, UiComponentFloatBinding previousWriter,
                UiScriptScalarDeclaration nextDescriptor) {
            validateReplacement(runtime, localId, previousDescriptor, previousWriter, nextDescriptor);
            if (previousDescriptor.equals(nextDescriptor))
                throw new IllegalArgumentException("Unchanged scalar must retain its receipt");
            var previous = detachedScalars.get(nextDescriptor.destination());
            var inputs = detachedInputs(nextDescriptor);
            var scope = new OwnerScope(UiMountedState.class, OwnerScope.Lifetime.DOCUMENT, instance::acceptsInput);
            try {
                var writer = previousWriter.reserveScopedReplacement(nextDescriptor.program(), inputs, scope);
                return new PreparedReplacement(previous,
                        new DetachedAdmission(localId, nextDescriptor, runtime, scope, writer));
            } catch (RuntimeException | Error failure) {
                scope.close();
                throw failure;
            }
        }

        /** Owner-local reservation. Closing before commit leaves the previous receipt in place. */
        final class PreparedReplacement implements AutoCloseable {
            private final DetachedAdmission previous;
            private final DetachedAdmission next;
            private UiComponentFloatBinding.PreparedTransfer transfer;
            private boolean finished;

            private PreparedReplacement(DetachedAdmission previous, DetachedAdmission next) {
                this.previous = previous;
                this.next = next;
            }

            UiComponentFloatBinding writer() { return next.writer(); }

            void prepareCommit() {
                if (finished || detachedScalars.get(next.descriptor().destination()) != previous)
                    throw new IllegalStateException("Scalar replacement receipt changed");
                transfer = previous.writer().prepareReservedReplacement(next.writer());
            }

            /** Rechecks the exact mounted receipt and its prepared native transfer without consuming either. */
            void validatePreparedCommit() {
                if (finished || transfer == null || detachedScalars.get(next.descriptor().destination()) != previous)
                    throw new IllegalStateException("Scalar replacement not prepared");
                transfer.validateCurrent();
            }

            UiComponentFloatBinding commit() {
                if (finished || transfer == null || detachedScalars.get(next.descriptor().destination()) != previous)
                    throw new IllegalStateException("Scalar replacement not prepared");
                transfer.commit();
                transfer = null;
                detachedScalars.put(next.descriptor().destination(), next);
                finished = true;
                previous.scope().close();
                return next.writer();
            }

            @Override public void close() {
                if (finished) return;
                finished = true;
                transfer = null;
                next.scope().close();
            }
        }

        /** Returns true only if the exact admission was removed and its scope closed. */
        boolean retireDetachedScalar(UiScriptScalarDeclaration descriptor, UiComponentFloatBinding writer) {
            if (detachedScalars == null || writer == null) return false;
            var admission = detachedScalars.get(descriptor.destination());
            if (admission == null || admission.writer() != writer || !admission.descriptor().equals(descriptor)) return false;
            detachedScalars.remove(descriptor.destination());
            admission.scope().close();
            return true;
        }

        /** Called by retirement of the exact source registration, including component teardown.
         * Cancels reserved successors with their predecessors; independent native bindings
         * remain component-owned. The last published property values are not rewritten.
         */
        void closeDetachedScalars() {
            if (detachedScalars == null) return;
            // Internal writer and receipt closes cannot invoke author callbacks.
            for (var admission : detachedScalars.values()) admission.scope().close();
            detachedScalars.clear();
        }

        private void refresh(UiScriptSources.Registration source, UiScriptDataStore.Snapshot previous) {
            long stateRevision = instance.revision(), environmentRevision = instance.environmentRevision();
            if (projectedStateRevision == stateRevision && projectedEnvironmentRevision == environmentRevision) return;
            try (var update = source.begin(previous.revision())) {
                for (int i = 0; i < definition.fields.length; i++) {
                    switch (definition.fields[i]) {
                        case IntField slot -> update.setInt(i, instance.state(slot.key()).get());
                        case LongField slot -> update.setLong(i, instance.state(slot.key()).get());
                        case FloatField slot -> update.setFloat(i, instance.state(slot.key()).get());
                        case DoubleField slot -> update.setDouble(i, instance.state(slot.key()).get());
                        case BooleanField slot -> update.setBoolean(i, instance.state(slot.key()).get());
                        case EnvironmentField slot -> writeEnvironment(update, i, slot.value());
                    }
                }
                update.commit();
            }
            projectedStateRevision = stateRevision;
            projectedEnvironmentRevision = environmentRevision;
        }

        private void writeEnvironment(UiScriptDataStore.Update update, int field, EnvironmentValue value) {
            switch (value) {
                case THEME -> update.setValue(field, instance.environment(UiEnvironment.THEME));
                case LOCALE -> update.setValue(field, instance.environment(UiEnvironment.LOCALE).toLanguageTag());
                case DENSITY -> update.setValue(field, instance.environment(UiEnvironment.DENSITY));
                case TYPOGRAPHY -> update.setValue(field, instance.environment(UiEnvironment.TYPOGRAPHY));
                case REDUCED_MOTION -> update.setBoolean(field, instance.environment(UiEnvironment.REDUCED_MOTION));
                case PREVIEW -> update.setBoolean(field, instance.environment(UiEnvironment.PREVIEW));
            }
        }

        private WriteResult validateRevision(long expectedInstance, long expectedRevision) {
            var current = view.snapshot();
            if (current == null) return WriteResult.INACTIVE;
            if (expectedInstance != instanceId() || expectedRevision != current.revision()) return WriteResult.STALE;
            return null;
        }

        private WriteResult validate(long expectedInstance, long expectedRevision, int field, Class<? extends Field> type) {
            WriteResult error = validateRevision(expectedInstance, expectedRevision);
            return error == null ? validateField(field, type) : error;
        }

        private WriteResult validateField(int field, Class<? extends Field> type) {
            if (field < 0 || field >= definition.fields.length) return WriteResult.UNKNOWN_FIELD;
            if (definition.fields[field] instanceof EnvironmentField) return WriteResult.READ_ONLY;
            return type.isInstance(definition.fields[field]) ? null : WriteResult.WRONG_TYPE;
        }

        private WriteResult publish(boolean changed) {
            if (!changed) return WriteResult.UNCHANGED;
            view.snapshot(); // A successful owner edit invalidates existing field subscriptions now.
            return WriteResult.APPLIED;
        }

        /**
         * Applies a bounded set of typed primitive edits to this exact mounted instance and
         * projected revision. Validates every field before changing any cell. A successful
         * batch publishes one detached snapshot; native dirty receipts are coalesced by the
         * existing owner worklist. Equal values preserve the previous snapshot and revision.
         *
         * <p>Aliases of the same state key may be read through multiple fields but cannot be
         * targeted twice in one batch. No user callbacks, computed values, or model edits are
         * admitted by this method. Each existing native cell retains its own revision.</p>
         *
         * @throws IllegalArgumentException if the batch exceeds the schema capacity or targets
         *         the same native cell more than once
         */
        public WriteResult writeBatch(long expectedInstance, long expectedRevision, List<? extends Edit> edits) {
            Objects.requireNonNull(edits, "edits");
            if (edits.size() > definition.fields.length)
                throw new IllegalArgumentException("Mounted state batch exceeds schema capacity");
            var batch = List.copyOf(edits);
            WriteResult error = validateRevision(expectedInstance, expectedRevision);
            if (error != null) return error;
            if (batch.isEmpty()) return WriteResult.UNCHANGED;
            var keys = new IdentityHashMap<StateKey<?>, Boolean>(batch.size());
            for (var edit : batch) {
                Class<? extends Field> type = switch (edit) {
                    case IntEdit ignored -> IntField.class;
                    case LongEdit ignored -> LongField.class;
                    case FloatEdit ignored -> FloatField.class;
                    case DoubleEdit ignored -> DoubleField.class;
                    case BooleanEdit ignored -> BooleanField.class;
                };
                error = validateField(edit.field(), type);
                if (error != null) return error;
                StateKey<?> key = switch (definition.fields[edit.field()]) {
                    case IntField slot -> slot.key();
                    case LongField slot -> slot.key();
                    case FloatField slot -> slot.key();
                    case DoubleField slot -> slot.key();
                    case BooleanField slot -> slot.key();
                    case EnvironmentField ignored -> throw new IllegalStateException("Validated writable field required");
                };
                if (keys.put(key, Boolean.TRUE) != null)
                    throw new IllegalArgumentException("Duplicate mounted state batch target");
            }
            // Binding construction resolves every declaration key. These setters only update
            // primitive storage and mark the existing worklist; no callback runs between them.
            boolean changed = false;
            for (var edit : batch) {
                changed |= switch (edit) {
                    case IntEdit value -> instance.state(((IntField) definition.fields[value.field()]).key()).set(value.value());
                    case LongEdit value -> instance.state(((LongField) definition.fields[value.field()]).key()).set(value.value());
                    case FloatEdit value -> instance.state(((FloatField) definition.fields[value.field()]).key()).set(value.value());
                    case DoubleEdit value -> instance.state(((DoubleField) definition.fields[value.field()]).key()).set(value.value());
                    case BooleanEdit value -> instance.state(((BooleanField) definition.fields[value.field()]).key()).set(value.value());
                };
            }
            return publish(changed);
        }

        /** Expected revision is the projected snapshot revision, not the native cell revision.
         * All edits are addressed to the captured binding's declaration-local numeric field ID.
         */
        public WriteResult writeInt(long expectedInstance, long expectedRevision, int field, int value) {
            WriteResult error = validate(expectedInstance, expectedRevision, field, IntField.class);
            if (error != null) return error;
            return publish(instance.state(((IntField) definition.fields[field]).key()).set(value));
        }

        public WriteResult writeLong(long expectedInstance, long expectedRevision, int field, long value) {
            WriteResult error = validate(expectedInstance, expectedRevision, field, LongField.class);
            if (error != null) return error;
            return publish(instance.state(((LongField) definition.fields[field]).key()).set(value));
        }

        public WriteResult writeFloat(long expectedInstance, long expectedRevision, int field, float value) {
            WriteResult error = validate(expectedInstance, expectedRevision, field, FloatField.class);
            if (error != null) return error;
            return publish(instance.state(((FloatField) definition.fields[field]).key()).set(value));
        }

        public WriteResult writeDouble(long expectedInstance, long expectedRevision, int field, double value) {
            WriteResult error = validate(expectedInstance, expectedRevision, field, DoubleField.class);
            if (error != null) return error;
            return publish(instance.state(((DoubleField) definition.fields[field]).key()).set(value));
        }

        public WriteResult writeBoolean(long expectedInstance, long expectedRevision, int field, boolean value) {
            WriteResult error = validate(expectedInstance, expectedRevision, field, BooleanField.class);
            if (error != null) return error;
            return publish(instance.state(((BooleanField) definition.fields[field]).key()).set(value));
        }
    }
}
