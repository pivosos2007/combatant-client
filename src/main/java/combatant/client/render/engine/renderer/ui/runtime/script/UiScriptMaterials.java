/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.ui.material.UiMaterialContract;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Resolves detached authoring values through a current, host-admitted material definition.
 * Resource selection and input capabilities remain native; no shader, texture or scene
 * binding is accepted from the script. Resolve at publication, not during draw packing. */
public final class UiScriptMaterials {
    private UiScriptMaterials() { }

    /** Decodes detached overrides under the owner-local native admission. */
    public static <T> UiMaterialContract.Instance<T> instantiate(UiMaterialContract.Admission<T> admission,
            Object declaration) {
        var definition = Objects.requireNonNull(admission, "owner admission").requireCurrent();
        if (!(declaration instanceof Map<?, ?> fields)) {
            throw new IllegalArgumentException("Material overrides require a detached record");
        }
        var decoded = new HashMap<String, Object>();
        for (var entry : fields.entrySet()) {
            if (!(entry.getKey() instanceof String name)) {
                throw new IllegalArgumentException("Material parameter name must be a string");
            }
            UiMaterialContract.Parameter<T, ?> match = null;
            for (var parameter : definition.parameters()) {
                if (parameter.name().equals(name)) {
                    match = parameter;
                    break;
                }
            }
            if (match == null) throw new IllegalArgumentException("Unknown material parameter: " + name);
            if (!match.writable()) throw new IllegalArgumentException("Read-only material parameter: " + name);
            decoded.put(name, decode(match, entry.getValue()));
        }
        // The native definition remains authoritative for ranges, cross-field constraints,
        // defaults, factory behavior and the resulting input requirements.
        return admission.instantiate(decoded);
    }

    static String kind(UiMaterialContract.Parameter<?, ?> parameter) {
        if (!parameter.writable()) return null;
        var type = parameter.valueType();
        var unit = parameter.unit();
        if (type == Float.class && unit != UiMaterialContract.Unit.ARGB && unit != UiMaterialContract.Unit.VALUE) {
            return "float";
        }
        if (type == Integer.class && unit == UiMaterialContract.Unit.ARGB) return "argb";
        if (type == Boolean.class && unit == UiMaterialContract.Unit.VALUE) return "bool";
        return null;
    }

    private static Object decode(UiMaterialContract.Parameter<?, ?> parameter, Object value) {
        String kind = kind(parameter);
        String name = parameter.name();
        if ("float".equals(kind)) {
            double number = finiteNumber(value, name);
            float narrowed = (float) number;
            if (!Float.isFinite(narrowed) || (narrowed == 0f && number != 0d)) throw invalid(name);
            return narrowed;
        }
        if ("argb".equals(kind)) {
            if (value instanceof String text) return parseArgb(text, name);
            double number = finiteNumber(value, name);
            if (number != Math.rint(number) || number < Integer.MIN_VALUE || number > 0xffffffffL) {
                throw invalid(name);
            }
            return (int) (long) number;
        }
        if ("bool".equals(kind) && value instanceof Boolean flag) return flag;
        throw invalid(name);
    }

    private static double finiteNumber(Object value, String name) {
        // Only ordinary detached numeric values, not BigInteger or arbitrary Number implementations.
        if (!(value instanceof Byte || value instanceof Short || value instanceof Integer ||
                value instanceof Long || value instanceof Float || value instanceof Double)) throw invalid(name);
        if (value instanceof Long n && (n < -9007199254740991L || n > 9007199254740991L)) throw invalid(name);
        double number = ((Number) value).doubleValue();
        if (!Double.isFinite(number)) throw invalid(name);
        return number;
    }

    private static int parseArgb(String value, String name) {
        int length = value.length();
        if ((length != 7 && length != 9) || value.charAt(0) != '#') throw invalid(name);
        int argb = 0;
        for (int i = 1; i < length; i++) {
            char c = value.charAt(i);
            int digit = c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10
                    : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
            if (digit < 0) throw invalid(name);
            argb = (argb << 4) | digit;
        }
        return length == 7 ? argb | 0xff000000 : argb;
    }

    private static IllegalArgumentException invalid(String name) {
        return new IllegalArgumentException("Unsupported or invalid script material parameter: " + name);
    }
}
