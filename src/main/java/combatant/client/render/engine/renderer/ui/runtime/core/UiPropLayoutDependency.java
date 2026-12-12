/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Map;
import java.util.Objects;

/**
 * The prop portion of the {@code UiLayoutEngine} dependency graph.
 *
 * <p>The layout engine reads text and effective backend for TEXT nodes, and intrinsicWidth /
 * intrinsicHeight only for intrinsically-sized leaf nodes. All other props are
 * paint, hit-test, or animation data; changes to them must not invalidate layout.
 * Keep this classifier aligned with the reads in UiLayoutEngine.measure().</p>
 */
// TODO: Track dependencies of component properties, intrinsic measurements and modifiers so paint-only changes do not trigger document relayout.
public final class UiPropLayoutDependency {
    private UiPropLayoutDependency() { }

    public static boolean requiresLayout(UiNodeType type, UiProps before,
                                         Map<String, ?> patch) {
        if (type == UiNodeType.TEXT) {
            return changed("text", before, patch) || changed("textBackend", before, patch)
                    || changed("backend", before, patch);
        }
        return intrinsic(type) && (changed("intrinsicWidth", before, patch)
                || changed("intrinsicHeight", before, patch));
    }

    public static boolean affectsLayout(UiNodeType type, String property) {
        if (type == UiNodeType.TEXT) return "text".equals(property) || "textBackend".equals(property)
                || "backend".equals(property);
        return intrinsic(type) && ("intrinsicWidth".equals(property) || "intrinsicHeight".equals(property));
    }

    /** Compares complete effective props, including removals and runtime overrides. */
    public static boolean requiresLayoutForReplacement(UiNodeType type, UiProps before, UiProps after) {
        if (type == UiNodeType.TEXT) {
            return !sameLayoutValue(before.get("text"), after.get("text"))
                    || !sameLayoutValue(before.get("textBackend"), after.get("textBackend"))
                    || !sameLayoutValue(before.get("backend"), after.get("backend"));
        }
        return intrinsic(type) && (!sameLayoutValue(before.get("intrinsicWidth"), after.get("intrinsicWidth"))
                || !sameLayoutValue(before.get("intrinsicHeight"), after.get("intrinsicHeight")));
    }

    /** Mutable Number implementations can change their measured value without a property write. */
    public static boolean cacheableInputs(UiNodeType type, UiProps props) {
        if (type == UiNodeType.TEXT) {
            Object text = props.get("text");
            Object backend = props.get("backend"), textBackend = props.get("textBackend");
            return sameLayoutValue(text, text) && sameLayoutValue(backend, backend)
                    && sameLayoutValue(textBackend, textBackend);
        }
        if (!intrinsic(type)) return true;
        Object width = props.get("intrinsicWidth");
        Object height = props.get("intrinsicHeight");
        return sameLayoutValue(width, width) && sameLayoutValue(height, height);
    }

    private static boolean intrinsic(UiNodeType type) {
        return switch (type) {
            case IMAGE, SVG, SHAPE, CONNECTOR, PATH, ITEM, SPACER, DIVIDER,
                 INPUT, INPUT_TEXT, CHECKBOX, SLIDER -> true;
            default -> false;
        };
    }

    private static boolean sameLayoutValue(Object before, Object after) {
        // Never skip measurement based on identity of an arbitrary mutable Number.
        return (before == null || before instanceof String || before instanceof Integer
                || before instanceof Float || before instanceof Double || before instanceof Long
                || before instanceof Short || before instanceof Byte) && Objects.equals(before, after);
    }

    private static boolean changed(String key, UiProps before, Map<String, ?> patch) {
        return patch.containsKey(key) && !Objects.equals(before.get(key), patch.get(key));
    }
}
