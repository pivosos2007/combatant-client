/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.ui.material.UiMaterialContract;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Detached editor metadata from a host-admitted current definition. No shader path,
 * texture request, native value object or capability token is exposed to V8. The
 * host owns the publication revision and must re-admit subsequent material edits. */
public final class UiScriptMaterialMetadata {
    private UiScriptMaterialMetadata() { }

    public static <T> Map<String, Object> describe(UiMaterialContract.Admission<T> admission) {
        var definition = Objects.requireNonNull(admission, "owner admission").requireCurrent();
        var parameters = new ArrayList<Map<String, Object>>();
        for (var parameter : definition.parameters()) {
            String kind = UiScriptMaterials.kind(parameter);
            if (kind == null) continue;
            Object defaultValue = detachedValue(parameter.value(definition.defaults()), parameter.name());
            var record = new LinkedHashMap<String, Object>();
            record.put("name", parameter.name());
            record.put("unit", parameter.unit().name());
            record.put("kind", kind);
            record.put("defaultValue", defaultValue);
            if ("int".equals(kind)) {
                var intRange = parameter.intRange();
                if (intRange == null) throw new IllegalArgumentException("Missing material integer range: " + parameter.name());
                record.put("range", List.of(intRange.min(), intRange.max()));
            } else {
                var range = parameter.range();
                record.put("range", range == null ? null : List.of(range.min(), range.max()));
            }
            // Null denotes an unbounded native schema; Map.copyOf does not admit null.
            parameters.add(Collections.unmodifiableMap(record));
        }
        var inputs = definition.requiredInputs(definition.defaults());
        var result = Map.<String, Object>of(
                "id", definition.key().id().toString(),
                "parameters", List.copyOf(parameters),
                "defaultInputs", Map.of("lighting", inputs.lighting().name(),
                        "explicitBackdrop", inputs.explicitBackdrop(), "materialTexture", inputs.materialTexture()));
        admission.requireCurrent();
        return result;
    }

    private static Object detachedValue(Object value, String name) {
        if (value instanceof Float f) {
            if (!Float.isFinite(f)) throw new IllegalArgumentException("Nonfinite material default: " + name);
            return f;
        }
        if (value instanceof UiMaterialContract.Vector2 v) return List.of(v.x(), v.y());
        if (value instanceof UiMaterialContract.Vector3 v) return List.of(v.x(), v.y(), v.z());
        if (value instanceof UiMaterialContract.Vector4 v) return List.of(v.x(), v.y(), v.z(), v.w());
        return value;
    }
}
