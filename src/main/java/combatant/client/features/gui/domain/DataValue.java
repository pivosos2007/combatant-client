/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Immutable typed data tree for structured setting values and custom editors. */
public sealed interface DataValue permits DataValue.NullValue, DataValue.Bool, DataValue.Number,
        DataValue.Text, DataValue.ListValue, DataValue.ObjectValue {

    NullValue NULL = new NullValue();

    record NullValue() implements DataValue {
    }

    record Bool(boolean value) implements DataValue {
    }

    record Number(double value) implements DataValue {
        public Number {
            if (!Double.isFinite(value)) throw new IllegalArgumentException("Data number must be finite");
        }
    }

    record Text(String value) implements DataValue {
        public Text {
            Objects.requireNonNull(value, "value");
        }
    }

    record ListValue(List<DataValue> values) implements DataValue {
        public ListValue {
            values = List.copyOf(Objects.requireNonNull(values, "values"));
            for (DataValue value : values) Objects.requireNonNull(value, "list element");
        }
    }

    record ObjectValue(Map<String, DataValue> fields) implements DataValue {
        public ObjectValue {
            Objects.requireNonNull(fields, "fields");
            LinkedHashMap<String, DataValue> copy = new LinkedHashMap<>();
            for (Map.Entry<String, DataValue> entry : fields.entrySet()) {
                if (entry.getKey() == null || entry.getKey().isBlank()) {
                    throw new IllegalArgumentException("Data field name must not be blank");
                }
                copy.put(entry.getKey(), Objects.requireNonNull(entry.getValue(), "field value"));
            }
            fields = java.util.Collections.unmodifiableMap(copy);
        }
    }

    default Object toJava() {
        return switch (this) {
            case NullValue ignored -> null;
            case Bool bool -> bool.value();
            case Number number -> number.value();
            case Text text -> text.value();
            case ListValue list -> {
                List<Object> out = new ArrayList<>(list.values().size());
                for (DataValue value : list.values()) out.add(value.toJava());
                yield out;
            }
            case ObjectValue object -> {
                LinkedHashMap<String, Object> out = new LinkedHashMap<>();
                for (Map.Entry<String, DataValue> entry : object.fields().entrySet()) {
                    out.put(entry.getKey(), entry.getValue().toJava());
                }
                yield out;
            }
        };
    }

    static DataValue fromJava(Object value) {
        if (value == null) return NULL;
        if (value instanceof DataValue data) return data;
        if (value instanceof Boolean bool) return new Bool(bool);
        if (value instanceof java.lang.Number number) return new Number(number.doubleValue());
        if (value instanceof String text) return new Text(text);
        if (value instanceof List<?> list) {
            List<DataValue> values = new ArrayList<>(list.size());
            for (Object element : list) values.add(fromJava(element));
            return new ListValue(values);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, DataValue> fields = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                fields.put(String.valueOf(entry.getKey()), fromJava(entry.getValue()));
            }
            return new ObjectValue(fields);
        }
        throw new IllegalArgumentException("Unsupported structured data value: " + value.getClass().getName());
    }
}
