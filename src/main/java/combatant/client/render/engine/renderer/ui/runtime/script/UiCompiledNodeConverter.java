/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.style.UiInlineStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Fast conversion of VM node maps into detached {@link UiNodeSpec} trees. Compiled nodes use a
 * fixed layout produced by compiled UI builtins and are already sanitized, so this path avoids
 * the generic authoring converter's deep snapshot copies and shorthand merging.
 */
final class UiCompiledNodeConverter {
    UiNodeSpec convert(Object value) {
        if (value instanceof UiNodeSpec spec) return spec;
        if (value instanceof Map<?, ?> map) return node(map);
        if (value instanceof Iterable<?> iterable) return fragment(children(iterable));
        throw new IllegalArgumentException("Compiled UI render must return a node object or fragment.");
    }

    private UiNodeSpec fragment(List<UiNodeSpec> children) {
        return UiNodeSpec.fromDetachedSnapshot("root", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT, "",
                UiInlineStyle.EMPTY, Map.of(), Map.of(), children);
    }

    private UiNodeSpec node(Map<?, ?> raw) {
        String typeName = string(raw.get("type"), "panel");
        UiNodeType type;
        try {
            type = UiNodeType.valueOf(typeName.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("Unknown compiled UI node type: " + typeName, failure);
        }
        String key = string(raw.get("key"), "");
        String styleClass = string(raw.get("class"), "");
        Map<String, Object> props = map(raw.get("props"));
        Map<String, Object> style = map(raw.get("style"));
        Map<String, Object> metadata = map(raw.get("meta"));
        Map<String, String> events = events(raw.get("events"));
        List<UiNodeSpec> children = children(raw.get("children"));
        Map<String, Object> preparedMetadata = metadata.isEmpty() ? Map.of()
                : UiScriptScalarDeclaration.prepareAuthoredSlot(metadata, props);
        UiProps nodeProps = props.isEmpty() ? UiProps.EMPTY
                : UiProps.fromDetachedSnapshot(Collections.unmodifiableMap(props));
        UiInlineStyle inline = style.isEmpty() ? UiInlineStyle.EMPTY : new UiInlineStyle(style);
        return UiNodeSpec.fromDetachedSnapshot(key, type, nodeProps, UiStyle.DEFAULT, styleClass, inline,
                events, preparedMetadata, children);
    }

    private List<UiNodeSpec> children(Object value) {
        if (value == null) return List.of();
        if (value instanceof UiNodeSpec spec) return List.of(spec);
        if (value instanceof Map<?, ?> map) return List.of(node(map));
        if (value instanceof String || value instanceof Number) return List.of(text(String.valueOf(value)));
        if (value instanceof Iterable<?> iterable) {
            List<UiNodeSpec> out = new ArrayList<>();
            for (Object child : iterable) appendChild(out, child);
            return out.isEmpty() ? List.of() : Collections.unmodifiableList(out);
        }
        if (value instanceof Boolean) return List.of();
        throw new IllegalArgumentException("Invalid compiled UI child: " + value.getClass().getSimpleName());
    }

    private void appendChild(List<UiNodeSpec> out, Object child) {
        if (child == null || child instanceof Boolean) return;
        if (child instanceof UiNodeSpec spec) { out.add(spec); return; }
        if (child instanceof Map<?, ?> map) { out.add(node(map)); return; }
        if (child instanceof String || child instanceof Number) { out.add(text(String.valueOf(child))); return; }
        if (child instanceof Iterable<?> iterable) {
            for (Object item : iterable) appendChild(out, item);
            return;
        }
        throw new IllegalArgumentException("Invalid compiled UI child: " + child.getClass().getSimpleName());
    }

    private static UiNodeSpec text(String text) {
        return UiNodeSpec.fromDetachedSnapshot("", UiNodeType.TEXT, UiProps.of("text", text), UiStyle.DEFAULT, "",
                UiInlineStyle.EMPTY, Map.of(), Map.of(), List.of());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        if (value == null) return Map.of();
        if (!(value instanceof Map<?, ?> raw)) throw new IllegalArgumentException("Compiled UI field must be an object");
        return raw.isEmpty() ? Map.of() : (Map<String, Object>) raw;
    }

    private static Map<String, String> events(Object value) {
        if (!(value instanceof Map<?, ?> raw) || raw.isEmpty()) return Map.of();
        Map<String, String> out = new LinkedHashMap<>(raw.size());
        for (var entry : raw.entrySet()) {
            Object event = entry.getValue();
            if (event instanceof String action) out.put(String.valueOf(entry.getKey()), action);
            else if (combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation.enabled())
                throw new IllegalArgumentException("Compiled UI event must be a string action");
        }
        return out.isEmpty() ? Map.of() : Collections.unmodifiableMap(out);
    }

    private static String string(Object value, String fallback) {
        return value instanceof String text ? text : fallback;
    }
}
