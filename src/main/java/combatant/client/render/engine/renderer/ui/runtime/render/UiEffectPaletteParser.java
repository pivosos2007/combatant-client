/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.ui.material.UiEffectPalette;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.List;

/** Resolves authored effect palette props into the typed palette value object. */
final class UiEffectPaletteParser {
    private UiEffectPaletteParser() { }

    static UiEffectPalette read(UiProps props, int fallbackColor, float... defaultParams) {
        List<Object> entries = entries(props == null ? null : props.get("effectPalette"));
        if (entries.isEmpty()) entries = entries(props == null ? null : props.get("effectColors"));
        int[] colors;
        if (entries.isEmpty()) {
            colors = new int[]{fallbackColor};
        } else {
            colors = new int[Math.min(UiEffectPalette.SLOTS, entries.size())];
            int count = 0;
            for (Object entry : entries) {
                if (entry == null || count >= colors.length) continue;
                colors[count++] = UiRenderColors.raw(entry, fallbackColor);
            }
            if (count == 0) colors = new int[]{fallbackColor};
            else if (count < colors.length) colors = java.util.Arrays.copyOf(colors, count);
        }
        return UiEffectPalette.of(colors, params(props, defaultParams));
    }

    static float[] params(UiProps props, float... defaults) {
        float[] out = new float[UiEffectPalette.PARAMS];
        for (int i = 0; i < UiEffectPalette.PARAMS; i++) {
            out[i] = defaults != null && i < defaults.length ? defaults[i] : 0.0f;
        }
        List<Object> values = entries(props == null ? null : props.get("effectParams"));
        for (int i = 0; i < Math.min(UiEffectPalette.PARAMS, values.size()); i++) {
            out[i] = number(values.get(i), out[i]);
        }
        return out;
    }

    private static List<Object> entries(Object raw) {
        if (raw == null) return List.of();
        if (raw instanceof CharSequence text) {
            String value = text.toString().trim();
            if (value.isEmpty()) return List.of();
            if (value.contains(",") || value.contains(" ") || value.contains(";")) {
                List<Object> out = new ArrayList<>();
                for (String part : value.split("[,;\\s]+")) {
                    if (!part.isBlank()) out.add(part);
                }
                return List.copyOf(out);
            }
            return List.of(value);
        }
        if (raw instanceof Iterable<?> iterable) {
            List<Object> out = new ArrayList<>();
            for (Object item : iterable) out.add(item);
            return List.copyOf(out);
        }
        if (raw.getClass().isArray()) {
            int length = Array.getLength(raw);
            List<Object> out = new ArrayList<>(length);
            for (int i = 0; i < length; i++) out.add(Array.get(raw, i));
            return List.copyOf(out);
        }
        return List.of(raw);
    }

    private static float number(Object value, float fallback) {
        if (value instanceof Number n) return n.floatValue();
        if (value instanceof CharSequence text) {
            try {
                float parsed = Float.parseFloat(text.toString().trim());
                return Float.isFinite(parsed) ? parsed : fallback;
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
