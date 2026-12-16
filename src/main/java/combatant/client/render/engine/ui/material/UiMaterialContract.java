/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.ui.material;

import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Immutable typed material definitions and authoring-time value validation. */
public final class UiMaterialContract {
    private UiMaterialContract() {}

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

    /** A validated CPU material snapshot. The value and declared inputs are immutable;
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

    /**
     * Owner-local authoring and publication authority for one exact definition.
     * The current-definition supplier must return null when the owner or its generation is no longer live.
     * Both callbacks run on the owner's publication thread; neither is a GPU resource lease.
     */
    public static final class Admission<T> {
        private final Definition<T> definition;
        private final Supplier<? extends Definition<T>> currentDefinition;
        private final Predicate<Inputs> inputPolicy;

        public Admission(Definition<T> definition, Supplier<? extends Definition<T>> currentDefinition,
                         Predicate<Inputs> inputPolicy) {
            this.definition = Objects.requireNonNull(definition, "definition");
            this.currentDefinition = Objects.requireNonNull(currentDefinition, "current definition");
            this.inputPolicy = Objects.requireNonNull(inputPolicy, "input policy");
        }

        public Definition<T> requireCurrent() {
            if (currentDefinition.get() != definition) {
                throw new IllegalArgumentException("Stale or foreign material definition: " + definition.key().id());
            }
            return definition;
        }

        public Instance<T> instantiate(Map<String, ?> overrides) {
            Instance<T> instance = requireCurrent().instantiate(overrides);
            requireInstance(instance);
            return instance;
        }

        /** Re-admits an existing value before publication, including values created by native Java callers. */
        public void requireInstance(Instance<T> instance) {
            Objects.requireNonNull(instance, "instance");
            if (instance.definition() != requireCurrent()) {
                throw new IllegalArgumentException("Foreign material instance: " + instance.definition().key().id());
            }
            if (!inputPolicy.test(instance.requiredInputs())) {
                throw new IllegalArgumentException("Material inputs not admitted: " + definition.key().id());
            }
            requireCurrent();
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

}
