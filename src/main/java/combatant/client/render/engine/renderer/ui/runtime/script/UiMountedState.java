/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.StateKey;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.LongCell;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.DoubleCell;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.BooleanCell;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity.ReferenceCell;

import java.util.Objects;

/** Owner-affine projection of existing native component cells into the typed source pipeline.
 * Only detached snapshots cross lanes. The definition and its keys are declaration identities;
 * creating a new definition per render would allocate new state, not reuse existing state.
 */
public final class UiMountedState {
    private UiMountedState() { }

    public sealed interface Field permits LongField, DoubleField, BooleanField, EnvironmentField {
        String name();
        UiScriptDataStore.Kind kind();
    }

    public record LongField(String name, StateKey<LongCell> key) implements Field {
        public LongField { Objects.requireNonNull(name); Objects.requireNonNull(key); }
        @Override public UiScriptDataStore.Kind kind() { return UiScriptDataStore.Kind.LONG; }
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

    public enum WriteResult { APPLIED, UNCHANGED, STALE, INACTIVE, WRONG_TYPE, READ_ONLY, UNKNOWN_FIELD }

    /** This capability is owner-local; action handlers capture it once, never serialize it. */
    public static final class Binding {
        private final UiComponentIdentity instance;
        private final Definition definition;
        private final UiScriptSources.ReadView view;
        private long projectedStateRevision = -1, projectedEnvironmentRevision = -1;

        private Binding(UiComponentIdentity instance, Definition definition) {
            this.instance = instance;
            this.definition = definition;
            // Resolve declaration keys before creating the owner registration.
            for (Field field : definition.fields) {
                switch (field) {
                    case LongField slot -> instance.state(slot.key());
                    case DoubleField slot -> instance.state(slot.key());
                    case BooleanField slot -> instance.state(slot.key());
                    case EnvironmentField ignored -> { }
                }
            }
            view = UiScriptSources.registerMounted(instance.owner(), definition.schema, this::refresh).view();
        }

        public long instanceId() { return instance.instanceId(); }
        public UiScriptSources.ReadView view() { return view; }

        private void refresh(UiScriptSources.Registration source, UiScriptDataStore.Snapshot previous) {
            long stateRevision = instance.revision(), environmentRevision = instance.environmentRevision();
            if (projectedStateRevision == stateRevision && projectedEnvironmentRevision == environmentRevision) return;
            try (var update = source.begin(previous.revision())) {
                for (int i = 0; i < definition.fields.length; i++) {
                    switch (definition.fields[i]) {
                        case LongField slot -> update.setLong(i, instance.state(slot.key()).get());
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

        private WriteResult validate(long expectedInstance, long expectedRevision, int field, Class<? extends Field> type) {
            var current = view.snapshot();
            if (current == null) return WriteResult.INACTIVE;
            if (expectedInstance != instanceId() || expectedRevision != current.revision()) return WriteResult.STALE;
            if (field < 0 || field >= definition.fields.length) return WriteResult.UNKNOWN_FIELD;
            if (definition.fields[field] instanceof EnvironmentField) return WriteResult.READ_ONLY;
            return type.isInstance(definition.fields[field]) ? null : WriteResult.WRONG_TYPE;
        }

        private WriteResult publish(boolean changed) {
            if (!changed) return WriteResult.UNCHANGED;
            view.snapshot(); // A successful owner edit invalidates existing field subscriptions now.
            return WriteResult.APPLIED;
        }

        /** Expected revision is the projected snapshot revision, not the native cell revision.
         * All edits are addressed to the captured binding's declaration-local numeric field ID.
         */
        public WriteResult writeLong(long expectedInstance, long expectedRevision, int field, long value) {
            WriteResult error = validate(expectedInstance, expectedRevision, field, LongField.class);
            if (error != null) return error;
            return publish(instance.state(((LongField) definition.fields[field]).key()).set(value));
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
