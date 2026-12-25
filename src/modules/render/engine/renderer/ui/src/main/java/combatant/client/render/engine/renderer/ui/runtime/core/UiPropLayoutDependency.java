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
 * Classifies effective prop dependencies of native layout measurement. Text nodes depend on
 * text and backend selectors; selected intrinsic leaf types depend on their requested extents.
 * This does not classify style changes or apply invalidation to the node tree. Other props may
 * require paint, input or other runtime work even when this classifier returns false.
 * Keep the property set aligned with the measurement path when introducing new native props.
 */
public final class UiPropLayoutDependency {
    private UiPropLayoutDependency() { }

    /**
     * Tests only keys present in a proposed prop patch, using value equality against current props.
     * A missing key is not a removal; complete replacements use {@link #requiresLayoutForReplacement}.
     * @return whether the patch contains a changed layout dependency for this node type
     */
    public static boolean requiresLayout(UiNodeType type, UiProps before,
                                         Map<String, ?> patch) {
        if (type == UiNodeType.TEXT) {
            return changed("text", before, patch) || changed("textBackend", before, patch)
                    || changed("backend", before, patch);
        }
        if (type == UiNodeType.STACK && depthStackProperty(before, patch)) return true;
        return intrinsic(type) && (changed("intrinsicWidth", before, patch)
                || changed("intrinsicHeight", before, patch));
    }

    /** @return whether this key can affect measurement for the given node type, regardless of its value */
    public static boolean affectsLayout(UiNodeType type, String property) {
        if (type == UiNodeType.TEXT) return "text".equals(property) || "textBackend".equals(property)
                || "backend".equals(property);
        if (type == UiNodeType.STACK && isDepthLayoutProperty(property)) return true;
        return intrinsic(type) && ("intrinsicWidth".equals(property) || "intrinsicHeight".equals(property));
    }

    /**
     * Compares complete effective props, including removals and runtime overrides. Only null,
     * strings and supported immutable numeric wrappers can establish equality for a dependency;
     * an arbitrary mutable value is conservatively treated as changed even with the same identity.
     * @return whether the replacement requires layout according to this prop classifier
     */
    public static boolean requiresLayoutForReplacement(UiNodeType type, UiProps before, UiProps after) {
        if (type == UiNodeType.TEXT) {
            return !sameLayoutValue(before.get("text"), after.get("text"))
                    || !sameLayoutValue(before.get("textBackend"), after.get("textBackend"))
                    || !sameLayoutValue(before.get("backend"), after.get("backend"));
        }
        if (type == UiNodeType.STACK && before.bool("depthStack", false) != after.bool("depthStack", false))
            return true;
        if (type == UiNodeType.STACK && (before.bool("depthStack", false) || after.bool("depthStack", false))) {
            for (String key : DEPTH_LAYOUT_PROPERTIES) {
                if (!sameLayoutValue(before.get(key), after.get(key))) return true;
            }
        }
        return intrinsic(type) && (!sameLayoutValue(before.get("intrinsicWidth"), after.get("intrinsicWidth"))
                || !sameLayoutValue(before.get("intrinsicHeight"), after.get("intrinsicHeight")));
    }

    private static final String[] DEPTH_LAYOUT_PROPERTIES = {
            "depthStack", "depthGap", "depthPeek", "depthDurationMs", "depthEasing", "stateValues"
    };

    private static boolean isDepthLayoutProperty(String property) {
        if (property == null) return false;
        for (String key : DEPTH_LAYOUT_PROPERTIES) if (key.equals(property)) return true;
        return false;
    }

    private static boolean depthStackProperty(UiProps before, Map<String, ?> patch) {
        if (patch.containsKey("depthStack") || before.bool("depthStack", false)
                || Boolean.TRUE.equals(patch.get("depthStack"))) {
            for (String key : DEPTH_LAYOUT_PROPERTIES) {
                if (changed(key, before, patch)) return true;
            }
        }
        return false;
    }

    /**
     * Determines whether the current measurement inputs belong to the immutable value whitelist.
     * A false result prevents reuse based solely on unchanged prop identity, since mutable Java
     * values can change between measurements without a property write. A true result does not
     * establish validity of the complete layout cache (style, fonts and other inputs are separate).
     */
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
