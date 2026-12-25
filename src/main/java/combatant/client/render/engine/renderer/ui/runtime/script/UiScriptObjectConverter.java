/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiAuthoringContract;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.debug.UiRuntimeValidation;
import combatant.client.render.engine.renderer.ui.runtime.style.UiInlineStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// TODO: Lower script component descriptions and event references into the same validated native component/node contracts. Preserve stable identity and report invalid props with source/component context.
public final class UiScriptObjectConverter {
    private static final Set<String> RESERVED_NODE_KEYS = UiAuthoringContract.reservedNodeKeys();

    public UiNodeSpec convert(Object value) {
        if (value instanceof Map<?, ?> map) {
            return node(map);
        }
        if (value instanceof Iterable<?> iterable) {
            List<UiNodeSpec> children = new ArrayList<>();
            appendChildren(iterable, children, "root");
            return fragment(children);
        }
        throw new IllegalArgumentException("UI script render must return a node object or fragment/iterable of nodes.");
    }

    UiNodeSpec fragment(List<UiNodeSpec> children) {
        UiScriptScalarDeclaration.validateNestedKeys(children);
        return UiNodeSpec.fromDetachedSnapshot("root", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT, "",
                UiInlineStyle.EMPTY, Map.of(), Map.of(), children);
    }

    private UiNodeSpec node(Map<?, ?> map) {
        map = UiScriptSnapshot.capture(mapObject(map));
        validateChildrenField(map);
        return nodeFields(map, children(map.get("children")));
    }

    interface Fields {
        Object get(String field);
        boolean containsKey(String field);
        /** Reserves positions for overridden shorthand keys; the caller must merge explicit props next. */
        Map<String, Object> shorthandProps(Map<String, Object> explicit);
    }

    static boolean isShorthand(String key) {
        return !RESERVED_NODE_KEYS.contains(key);
    }

    private record MapFields(Map<?, ?> map) implements Fields {
        @Override public Object get(String field) { return map.get(field); }
        @Override public boolean containsKey(String field) { return map.containsKey(field); }
        @Override public Map<String, Object> shorthandProps(Map<String, Object> explicit) {
            Map<String, Object> props = null;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() == null) continue;
                String key = String.valueOf(entry.getKey());
                if (isShorthand(key)) {
                    if (props == null) props = new LinkedHashMap<>();
                    props.put(key, explicit.containsKey(key) ? null : entry.getValue());
                }
            }
            return props;
        }
    }

    UiNodeSpec nodeFields(Map<?, ?> map, List<UiNodeSpec> children) {
        return nodeFields(new MapFields(map), children);
    }

    /** Fields belong to the caller; nested values and children must be immutable snapshots. */
    UiNodeSpec nodeFields(Fields map, List<UiNodeSpec> children) {
        validateFieldShape(map, "type", String.class);
        validateFieldShape(map, "key", String.class);
        validateFieldShape(map, "class", String.class);
        validateFieldShape(map, "className", String.class);
        validateMapField(map, "style");
        validateMapField(map, "props");
        validateMapField(map, "events");
        validateMapField(map, "meta");

        UiNodeType type = nodeType(string(map.get("type"), "panel"));
        Map<String, Object> explicitProps = mapObject(map.get("props"));
        Map<String, Object> props = map.shorthandProps(explicitProps);
        if (!explicitProps.isEmpty()) {
            if (props == null) props = new LinkedHashMap<>(explicitProps.size());
            // Explicit props override shorthand fields, including explicit null values.
            mergeRecord(props, explicitProps);
        }
        Map<String, Object> metadata = UiScriptScalarDeclaration.prepareAuthoredSlot(mapObject(map.get("meta")), props);
        UiScriptScalarDeclaration.validateNestedKeys(children);
        Map<String, Object> style = inlineStyle(map, type);

        return UiNodeSpec.fromDetachedSnapshot(
                string(map.get("key"), ""),
                type,
                props == null ? UiProps.EMPTY : UiProps.fromDetachedSnapshot(Collections.unmodifiableMap(props)),
                UiStyle.DEFAULT,
                styleClass(map),
                style.isEmpty() ? UiInlineStyle.EMPTY : new UiInlineStyle(style),
                events(map),
                metadata,
                children
        );
    }

    private List<UiNodeSpec> children(Object value) {
        if (value == null) return List.of();
        List<UiNodeSpec> children = new ArrayList<>();
        appendChildren(value, children, "children");
        return children.isEmpty() ? List.of() : children;
    }

    void appendChildren(Object value, List<UiNodeSpec> out, String path) {
        if (value == null || value instanceof Boolean) return;
        if (value instanceof Map<?, ?> childMap) {
            out.add(node(childMap));
            return;
        }
        if (value instanceof String text) {
            out.add(nodeFields(Map.of("type", "text", "text", text), List.of()));
            return;
        }
        if (value instanceof Number number) {
            out.add(nodeFields(Map.of("type", "text", "text", String.valueOf(number)), List.of()));
            return;
        }
        if (value instanceof Iterable<?> iterable) {
            // Child index paths are only consumed by strict validation diagnostics.
            // Avoid allocating one path string per child in normal UI tree conversion.
            boolean validate = UiRuntimeValidation.enabled();
            int index = 0;
            for (Object child : iterable) {
                appendChildren(child, out, validate ? path + "[" + index + "]" : path);
                index++;
            }
            return;
        }
        if (UiRuntimeValidation.enabled()) {
            throw UiRuntimeValidation.invalid(
                    "UI " + path + " must be a node, iterable, false, or null; got "
                            + value.getClass().getSimpleName() + "."
            );
        }
    }

    private static Map<String, String> events(Fields node) {
        Map<String, String> events = eventMap(node.get("events"));
        for (Map.Entry<String, String> alias : UiAuthoringContract.eventAliases().entrySet()) {
            events = directEvent(node, events, alias.getKey(), alias.getValue());
        }
        return events.isEmpty() ? Map.of() : events;
    }

    private static Map<String, String> eventMap(Object value) {
        if (!(value instanceof Map<?, ?> raw) || raw.isEmpty()) return Map.of();
        Map<String, String> events = new LinkedHashMap<>(raw.size());
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            if (entry.getKey() == null) continue;
            if (entry.getValue() instanceof String action) {
                events.put(String.valueOf(entry.getKey()), action);
            } else if (entry.getValue() != null && UiRuntimeValidation.enabled()) {
                throw UiRuntimeValidation.invalid(
                        "UI event '" + entry.getKey() + "' must name a String action, got "
                                + entry.getValue().getClass().getSimpleName() + "."
                );
            }
        }
        return events.isEmpty() ? Map.of() : events;
    }

    private static Map<String, String> directEvent(Fields node, Map<String, String> events,
                                                    String field, String eventName) {
        if (!node.containsKey(field)) return events;
        Object value = node.get(field);
        if (value == null) return events;
        if (value instanceof String action) {
            if (events.isEmpty()) events = new LinkedHashMap<>();
            events.put(eventName, action);
        } else if (UiRuntimeValidation.enabled()) {
            throw UiRuntimeValidation.invalid(
                    "UI node field '" + field + "' must name a String action, got "
                            + value.getClass().getSimpleName() + "."
            );
        }
        return events;
    }

    private static String styleClass(Fields node) {
        String className = string(node.get("className"), "").trim();
        String classValue = string(node.get("class"), "").trim();
        if (className.isEmpty()) return classValue;
        if (classValue.isEmpty()) return className;
        return className + " " + classValue;
    }

    private static Map<String, Object> inlineStyle(Fields node, UiNodeType type) {
        Map<String, Object> style = null;
        for (Map.Entry<String, String> promotion : UiAuthoringContract.promotedStyles().entrySet()) {
            String sourceKey = promotion.getKey();
            if (!node.containsKey(sourceKey)) continue;

            Object value = node.get(sourceKey);
            if (style == null) style = new LinkedHashMap<>();
            if ("align".equals(sourceKey)
                    && type == UiNodeType.TEXT
                    && value instanceof String text
                    && ("left".equalsIgnoreCase(text) || "right".equalsIgnoreCase(text)
                    || "center".equalsIgnoreCase(text) || "end".equalsIgnoreCase(text))) {
                style.put("textAlign", value);
                continue;
            }
            style.put(promotion.getValue(), value);
        }

        // Explicit style is last, matching browser/CSS precedence over convenience aliases.
        Map<String, Object> explicitStyle = mapObject(node.get("style"));
        if (!explicitStyle.isEmpty()) {
            if (style == null) return explicitStyle;
            mergeRecord(style, explicitStyle);
        }
        return style != null ? style : Map.of();
    }

    private static void mergeRecord(Map<String, Object> target, Map<String, Object> source) {
        if (source instanceof UiScriptValueVector.Record record) record.copyInto(target);
        else target.putAll(source);
    }

    private static Map<String, Object> mapObject(Object value) {
        // A decoded record already owns immutable String keys and detached typed values.
        // Avoid an intermediate boxed map; each final consumer performs its own required copy.
        if (value instanceof UiScriptValueVector.Record record) return record;
        if (!(value instanceof Map<?, ?> raw) || raw.isEmpty()) return Map.of();
        Map<String, Object> map = new LinkedHashMap<>(raw.size());
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            if (entry.getKey() != null) {
                map.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        return map;
    }

    private static UiNodeType nodeType(String raw) {
        String canonical = UiAuthoringContract.canonicalNodeType(raw);
        if (!UiAuthoringContract.isKnownNodeType(canonical)) {
            throw UiRuntimeValidation.invalid(
                    "Unknown UI node type '" + raw + "'. Known types: " + UiAuthoringContract.nodeTypes()
            );
        }
        return UiNodeType.valueOf(canonical.toUpperCase(Locale.ROOT));
    }

    private static void validateFieldShape(Fields map, String field, Class<?> expectedType) {
        if (!UiRuntimeValidation.enabled() || !map.containsKey(field)) return;
        Object value = map.get(field);
        if (value == null || expectedType.isInstance(value)) return;
        throw UiRuntimeValidation.invalid(
                "UI node field '" + field + "' must be " + expectedType.getSimpleName() + ", got " + value.getClass().getSimpleName() + "."
        );
    }

    private static void validateMapField(Fields map, String field) {
        if (!UiRuntimeValidation.enabled() || !map.containsKey(field)) return;
        Object value = map.get(field);
        if (value == null || value instanceof Map<?, ?>) return;
        throw UiRuntimeValidation.invalid(
                "UI node field '" + field + "' must be an object/map, got " + value.getClass().getSimpleName() + "."
        );
    }

    private static void validateChildrenField(Map<?, ?> map) {
        if (!UiRuntimeValidation.enabled() || !map.containsKey("children")) return;
        Object value = map.get("children");
        if (value == null || value instanceof Boolean || value instanceof Map<?, ?> || value instanceof Iterable<?>) return;
        throw UiRuntimeValidation.invalid(
                "UI node field 'children' must be a node, iterable, false, or null; got "
                        + value.getClass().getSimpleName() + "."
        );
    }

    private static String string(Object value, String fallback) {
        return value instanceof String s ? s : fallback;
    }
}
