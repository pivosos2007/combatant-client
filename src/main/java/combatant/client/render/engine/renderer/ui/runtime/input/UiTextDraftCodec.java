/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;

import java.util.regex.Pattern;

/** Exact scalar text representation. This is syntax/type validation, not model range policy. */
enum UiTextDraftCodec {
    TEXT(String.class), INT32(Integer.class), INT64(Long.class), FLOAT32(Float.class), FLOAT64(Double.class);

    // Bound parsing independently of the editor's draft/history limits.
    private static final int MAX_NUMERIC_UNITS = 256;
    private static final Pattern INTEGER = Pattern.compile("[+-]?[0-9]+");
    private static final Pattern DECIMAL = Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?");
    private final Class<?> type;

    UiTextDraftCodec(Class<?> type) { this.type = type; }

    static UiTextDraftCodec forType(Class<?> type) {
        if (type == String.class) return TEXT;
        if (type == Integer.class) return INT32;
        if (type == Long.class) return INT64;
        if (type == Float.class) return FLOAT32;
        if (type == Double.class) return FLOAT64;
        return null;
    }

    /** Locale-independent round-trippable representation of the accepted model scalar. */
    String format(Object value) {
        if (!type.isInstance(value)) return null;
        if (value instanceof Float f && !Float.isFinite(f)
                || value instanceof Double d && !Double.isFinite(d)) return null;
        return value.toString();
    }

    /** Null denotes an incomplete or invalid proposal. No partial parse or lossy integer cast. */
    UiSettingEditCommand.Value decode(String draft) {
        if (draft == null) return null;
        if (this == TEXT) return new UiSettingEditCommand.Text(draft);
        if (draft.isEmpty() || draft.length() > MAX_NUMERIC_UNITS) return null;
        if (!(this == INT32 || this == INT64 ? INTEGER : DECIMAL).matcher(draft).matches()) return null;
        try {
            return switch (this) {
                case INT32 -> new UiSettingEditCommand.Int32(Integer.parseInt(draft));
                case INT64 -> new UiSettingEditCommand.Int64(Long.parseLong(draft));
                case FLOAT32 -> {
                    float value = Float.parseFloat(draft);
                    yield Float.isFinite(value) && (value != 0f || zeroMantissa(draft))
                            ? new UiSettingEditCommand.Float32(value) : null;
                }
                case FLOAT64 -> {
                    double value = Double.parseDouble(draft);
                    yield Double.isFinite(value) && (value != 0d || zeroMantissa(draft))
                            ? new UiSettingEditCommand.Float64(value) : null;
                }
                case TEXT -> throw new AssertionError("Non-numeric codec");
            };
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    /** Distinguish an authored signed zero from a nonzero value rounded all the way to zero. */
    private static boolean zeroMantissa(String draft) {
        for (int i = 0; i < draft.length(); i++) {
            char ch = draft.charAt(i);
            if (ch == 'e' || ch == 'E') break;
            if (ch >= '1' && ch <= '9') return false;
        }
        return true;
    }
}
