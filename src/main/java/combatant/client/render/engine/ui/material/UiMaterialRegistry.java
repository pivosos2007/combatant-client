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

    /** Read-only schema of existing typed values; authoring conversion is not a GPU layout. */
    public record Parameter<T, V>(String name, Class<V> valueType, Unit unit,
                                  FloatRange range, Function<T, V> read) {
        public Parameter {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Empty material parameter name");
            Objects.requireNonNull(valueType, "valueType");
            Objects.requireNonNull(unit, "unit");
            Objects.requireNonNull(read, "read");
            if (range != null && valueType != Float.class) throw new IllegalArgumentException("Range requires Float");
        }

        public V value(T instance) {
            V value = valueType.cast(Objects.requireNonNull(read.apply(instance), name));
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
    }

    /** Input declaration, not a capture command. An explicit backdrop uses the existing UiBackdropRequest. */
    public record Inputs(UiMaterialLightingSpec.Source lighting, boolean explicitBackdrop, boolean materialTexture) {
        public static final Inputs NONE = new Inputs(UiMaterialLightingSpec.Source.NONE, false, false);
        public static final Inputs BACKDROP = new Inputs(UiMaterialLightingSpec.Source.NONE, true, false);
        public Inputs { Objects.requireNonNull(lighting, "lighting"); }
    }

    public record Definition<T>(Key<T> key, T defaults, List<Parameter<T, ?>> parameters,
                                Function<T, Inputs> inputs) {
        public Definition {
            Objects.requireNonNull(key, "key");
            defaults = key.valueType().cast(Objects.requireNonNull(defaults, "defaults"));
            parameters = List.copyOf(parameters);
            Objects.requireNonNull(inputs, "inputs");
            var names = new HashSet<String>();
            for (Parameter<T, ?> parameter : parameters) {
                if (!names.add(parameter.name())) throw new IllegalArgumentException("Duplicate parameter " + parameter.name());
                parameter.value(defaults);
            }
            Objects.requireNonNull(inputs.apply(defaults), "default inputs");
        }

        public Inputs requiredInputs(T value) {
            return Objects.requireNonNull(inputs.apply(key.valueType().cast(value)), "inputs");
        }
    }

    private record Entry(Object owner, Definition<?> definition) {}
    private record Snapshot(Map<Identifier, Entry> byId, List<Definition<?>> definitions) {}
    private volatile Snapshot snapshot = new Snapshot(Map.of(), List.of());

    /** All aliases are installed atomically. No replacement/shadowing of another owner is permitted. */
    public synchronized <T> void register(Object owner, Definition<T> definition, Identifier... aliases) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(definition, "definition");
        var ids = new HashSet<Identifier>();
        ids.add(definition.key().id());
        for (Identifier alias : aliases) {
            if (!ids.add(Objects.requireNonNull(alias, "alias"))) {
                throw new IllegalArgumentException("Duplicate material alias: " + alias);
            }
        }
        var old = snapshot;
        for (Identifier id : ids) {
            if (old.byId().containsKey(id)) throw new IllegalArgumentException("Material id already registered: " + id);
        }
        var next = new HashMap<>(old.byId());
        var entry = new Entry(owner, definition);
        for (Identifier id : ids) next.put(id, entry);
        var definitions = new ArrayList<>(old.definitions());
        definitions.add(definition);
        snapshot = new Snapshot(Map.copyOf(next), List.copyOf(definitions));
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

    /** Stable canonical list; aliases do not duplicate definitions. */
    public List<Definition<?>> definitions() { return snapshot.definitions(); }

    /** Remove definitions and all aliases by owner identity. Existing immutable values are unaffected. */
    public synchronized int unregisterOwner(Object owner) {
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
