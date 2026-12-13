/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Owner-scoped registry of immutable, typed material definitions/presets. A definition describes
 * values and inputs, not a geometry family or a GPU pipeline. Registry writes publish an entire
 * snapshot; render/authoring lookups do not lock or allocate an intermediate map.
 */
public final class UiMaterialRegistry {
    public record Key<T>(Identifier id, Class<T> valueType) {
        public Key {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(valueType, "valueType");
        }
    }

    public enum Unit { SCALAR, FRACTION, LOGICAL_PX, DEGREES, NANOMETRES, ARGB, VALUE }

    public record FloatRange(float min, float max) {
        public FloatRange {
            if (!Float.isFinite(min) || !Float.isFinite(max) || min > max) {
                throw new IllegalArgumentException("Invalid material parameter range");
            }
        }
    }

    /** Parameter metadata is a CPU value contract, independent of GPU layout. */
    public record Parameter<T, V>(String name, Class<V> valueType, Unit unit,
                                  FloatRange range, Function<T, V> read, boolean writable) {
        public Parameter(String name, Class<V> valueType, Unit unit,
                         FloatRange range, Function<T, V> read) {
            this(name, valueType, unit, range, read, false);
        }

        public Parameter {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Empty material parameter name");
            Objects.requireNonNull(valueType, "valueType");
            Objects.requireNonNull(unit, "unit");
            Objects.requireNonNull(read, "read");
            if (range != null && valueType != Float.class) throw new IllegalArgumentException("Range requires Float");
        }

        public V value(T instance) {
            return validate(read.apply(instance));
        }

        private V validate(Object candidate) {
            if (!valueType.isInstance(candidate)) {
                throw new IllegalArgumentException("Material parameter " + name + " requires " + valueType.getName());
            }
            V value = valueType.cast(candidate);
            if (range != null) {
                float f = Float.class.cast(value);
                if (!Float.isFinite(f) || f < range.min() || f > range.max()) {
                    throw new IllegalArgumentException("Material parameter outside range: " + name);
                }
            }
            return value;
        }

        public static <T> Parameter<T, Float> floating(String name, Unit unit, float min, float max,
                                                       Function<T, Float> read) {
            return new Parameter<>(name, Float.class, unit, new FloatRange(min, max), read);
        }

        public static <T, V> Parameter<T, V> value(String name, Class<V> type, Unit unit, Function<T, V> read) {
            return new Parameter<>(name, type, unit, null, read);
        }

        public static <T> Parameter<T, Float> writableFloating(String name, Unit unit, float min, float max,
                                                               Function<T, Float> read) {
            return new Parameter<>(name, Float.class, unit, new FloatRange(min, max), read, true);
        }

        public static <T, V> Parameter<T, V> writableValue(String name, Class<V> type, Unit unit, Function<T, V> read) {
            return new Parameter<>(name, type, unit, null, read, true);
        }
    }

    /** Complete, validated parameter values for one construction, including unchanged base values. */
    public static final class Values {
        private final Map<String, Object> values;
        private Values(Map<String, Object> values) { this.values = Map.copyOf(values); }

        public <V> V get(String name, Class<V> type) {
            Object value = values.get(name);
            if (!type.isInstance(value))
                throw new IllegalArgumentException("No material parameter " + name + " of type " + type.getName());
            return type.cast(value);
        }

        public float floating(String name) { return get(name, Float.class); }
    }

    /** Constructs a new immutable typed value in one operation. Factories may derive read-only
     * fields, but must preserve every resolved writable value. They must not mutate the base. */
    @FunctionalInterface
    public interface Factory<T> {
        T create(T base, Values values);
    }

    /** A validated CPU material snapshot. The value and declared inputs survive registry changes;
     * GPU resources and lowering admission are resolved by the current renderer at submission. */
    public static final class Instance<T> {
        private final Definition<T> definition;
        private final T value;
        private final Inputs requiredInputs;

        private Instance(Definition<T> definition, T value, Inputs requiredInputs) {
            this.definition = definition;
            this.value = value;
            this.requiredInputs = requiredInputs;
        }

        public Definition<T> definition() { return definition; }
        public T value() { return value; }
        public Inputs requiredInputs() { return requiredInputs; }

        public Instance<T> with(Map<String, ?> overrides) {
            Objects.requireNonNull(overrides, "overrides");
            return overrides.isEmpty() ? this : definition.instantiate(value, overrides);
        }
    }

    /** Input declaration, not a capture command. An explicit backdrop uses the existing UiBackdropRequest. */
    public record Inputs(UiMaterialLightingSpec.Source lighting, boolean explicitBackdrop, boolean materialTexture) {
        public static final Inputs NONE = new Inputs(UiMaterialLightingSpec.Source.NONE, false, false);
        public static final Inputs BACKDROP = new Inputs(UiMaterialLightingSpec.Source.NONE, true, false);
        public Inputs { Objects.requireNonNull(lighting, "lighting"); }
    }

    public record Definition<T>(Key<T> key, T defaults, List<Parameter<T, ?>> parameters,
                                Function<T, Inputs> inputs, Factory<T> factory) {
        public Definition(Key<T> key, T defaults, List<Parameter<T, ?>> parameters,
                          Function<T, Inputs> inputs) {
            this(key, defaults, parameters, inputs, null);
        }

        public Definition {
            Objects.requireNonNull(key, "key");
            defaults = key.valueType().cast(Objects.requireNonNull(defaults, "defaults"));
            parameters = List.copyOf(parameters);
            Objects.requireNonNull(inputs, "inputs");
            var names = new HashSet<String>();
            for (Parameter<T, ?> parameter : parameters) {
                if (!names.add(parameter.name())) throw new IllegalArgumentException("Duplicate parameter " + parameter.name());
                if (parameter.writable() && factory == null)
                    throw new IllegalArgumentException("Writable material parameter requires a factory: " + parameter.name());
                parameter.value(defaults);
            }
            Objects.requireNonNull(inputs.apply(defaults), "default inputs");
        }

        public Inputs requiredInputs(T value) {
            return Objects.requireNonNull(inputs.apply(key.valueType().cast(Objects.requireNonNull(value, "value"))), "inputs");
        }

        /** Resolve overrides at the authoring boundary, never while packing draw vertices. */
        public Instance<T> instantiate(Map<String, ?> overrides) {
            return instantiate(defaults, overrides);
        }

        private Instance<T> instantiate(T base, Map<String, ?> overrides) {
            var requested = new HashMap<>(Objects.requireNonNull(overrides, "overrides"));
            if (requested.isEmpty()) return new Instance<>(this, base, requiredInputs(base));
            var resolved = new HashMap<String, Object>();
            int matched = 0;
            for (Parameter<T, ?> parameter : parameters) {
                String name = parameter.name();
                if (requested.containsKey(name)) {
                    if (!parameter.writable()) throw new IllegalArgumentException("Read-only material parameter: " + name);
                    resolved.put(name, parameter.validate(requested.get(name)));
                    matched++;
                } else {
                    resolved.put(name, parameter.value(base));
                }
            }
            if (matched != requested.size()) {
                for (String name : requested.keySet()) {
                    if (!resolved.containsKey(name)) throw new IllegalArgumentException("Unknown material parameter: " + name);
                }
            }
            T candidate = key.valueType().cast(Objects.requireNonNull(factory.create(base, new Values(resolved)), "material factory result"));
            // Constructors may clamp or couple values. Reject changes to any resolved writable
            // field. Read-only fields may be derived, but must still satisfy their own schema.
            for (Parameter<T, ?> parameter : parameters) {
                Object actual = parameter.value(candidate);
                if (parameter.writable() && !Objects.equals(actual, resolved.get(parameter.name())))
                    throw new IllegalArgumentException("Material factory did not preserve parameter: " + parameter.name());
            }
            return new Instance<>(this, candidate, requiredInputs(candidate));
        }
    }

    private record Entry(Object owner, Definition<?> definition) {}
    private record Snapshot(Map<Identifier, Entry> byId, List<Definition<?>> definitions) {}
    private volatile Snapshot snapshot = new Snapshot(Map.of(), List.of());

    /** One canonical definition and its aliases, copied before publication. */
    public record Registration(Definition<?> definition, List<Identifier> aliases) {
        public Registration {
            Objects.requireNonNull(definition, "definition");
            aliases = List.copyOf(aliases);
        }
    }

    private boolean validatingReplacement;

    private void requireWritable() {
        if (validatingReplacement) throw new IllegalStateException("Reentrant material registry mutation during validation");
    }

    private static void append(Object owner, Registration registration, Map<Identifier, Entry> byId,
                               List<Definition<?>> definitions) {
        var definition = registration.definition();
        var entry = new Entry(owner, definition);
        if (byId.putIfAbsent(definition.key().id(), entry) != null)
            throw new IllegalArgumentException("Material id already registered: " + definition.key().id());
        for (Identifier alias : registration.aliases()) {
            if (byId.putIfAbsent(alias, entry) != null)
                throw new IllegalArgumentException("Material alias already registered: " + alias);
        }
        definitions.add(definition);
    }

    /** All aliases are installed atomically. No replacement/shadowing of another owner is permitted. */
    public synchronized <T> void register(Object owner, Definition<T> definition, Identifier... aliases) {
        requireWritable();
        Objects.requireNonNull(owner, "owner");
        var old = snapshot;
        var next = new HashMap<>(old.byId());
        var definitions = new ArrayList<>(old.definitions());
        append(owner, new Registration(definition, List.of(aliases)), next, definitions);
        snapshot = new Snapshot(Map.copyOf(next), List.copyOf(definitions));
    }

    /** Replace one owner's entire definition/alias set. The validator sees the immutable candidate
     * list (including other owners), but ordinary lookups continue to see the old snapshot until
     * validation succeeds. Reentrant writes are forbidden; failures publish nothing. */
    public synchronized void replaceOwner(Object owner, List<Registration> registrations,
                                         Consumer<List<Definition<?>>> validate) {
        requireWritable();
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(validate, "validate");
        var old = snapshot;
        var next = new HashMap<>(old.byId());
        next.entrySet().removeIf(entry -> entry.getValue().owner() == owner);
        var definitions = new ArrayList<Definition<?>>();
        for (Definition<?> definition : old.definitions()) {
            if (next.containsKey(definition.key().id())) definitions.add(definition);
        }
        for (Registration registration : List.copyOf(registrations))
            append(owner, registration, next, definitions);
        var candidate = new Snapshot(Map.copyOf(next), List.copyOf(definitions));
        validatingReplacement = true;
        try {
            validate.accept(candidate.definitions());
            snapshot = candidate;
        } finally {
            validatingReplacement = false;
        }
    }

    /** Returns null for absent or differently typed definitions; never coerces a material value. */
    public <T> Definition<T> find(Key<T> key) {
        Objects.requireNonNull(key, "key");
        return find(key.id(), key.valueType());
    }

    public <T> Definition<T> find(Identifier id, Class<T> valueType) {
        if (id == null) return null;
        Entry entry = snapshot.byId().get(id);
        if (entry == null || entry.definition().key().valueType() != valueType) return null;
        // The exact Class token is checked above. A definition is never registered under a different type.
        @SuppressWarnings("unchecked") Definition<T> result = (Definition<T>) entry.definition();
        return result;
    }

    /** Strict typed creation; unknown IDs and mismatched types never select a fallback preset. */
    public <T> Instance<T> instantiate(Key<T> key, Map<String, ?> overrides) {
        Definition<T> definition = find(key);
        if (definition == null) throw new IllegalArgumentException("Unknown or differently typed material: " + key.id());
        return definition.instantiate(overrides);
    }

    /** Alias-aware schema lookup for authoring without a Java class token. */
    public Definition<?> find(Identifier id) {
        if (id == null) return null;
        Entry entry = snapshot.byId().get(id);
        return entry == null ? null : entry.definition();
    }

    /** Authoring ingress can resolve a canonical definition without a Java class token. */
    public Instance<?> instantiate(Identifier id, Map<String, ?> overrides) {
        Definition<?> definition = find(id);
        if (definition == null) throw new IllegalArgumentException("Unknown material: " + id);
        return definition.instantiate(overrides);
    }

    /** Stable canonical list; aliases do not duplicate definitions. */
    public List<Definition<?>> definitions() { return snapshot.definitions(); }

    /** Remove definitions and all aliases by owner identity. Existing immutable values are unaffected. */
    public synchronized int unregisterOwner(Object owner) {
        requireWritable();
        Objects.requireNonNull(owner, "owner");
        var old = snapshot;
        var next = new HashMap<>(old.byId());
        next.entrySet().removeIf(entry -> entry.getValue().owner() == owner);
        if (next.size() == old.byId().size()) return 0;
        var definitions = new ArrayList<Definition<?>>();
        for (Definition<?> definition : old.definitions()) {
            if (next.containsKey(definition.key().id())) definitions.add(definition);
        }
        snapshot = new Snapshot(Map.copyOf(next), List.copyOf(definitions));
        return old.definitions().size() - definitions.size();
    }
}
