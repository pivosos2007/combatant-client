/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import combatant.client.render.engine.renderer.ui.runtime.style.UiInlineStyle;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Declarative description of a node, separate from runtime interaction state.
 *
 * <p>A spec does not store runtime state. Hover, focus, scroll, animations,
 * bounds, and measured size live in {@link UiNode}. The reconciler can reuse a
 * runtime node when {@link #type()} and {@link #key()} match.</p>
 *
 * <p>Fields:</p>
 * <ul>
 *     <li>{@code key} - stable reconciliation key.</li>
 *     <li>{@code type} - node layout/render behavior type.</li>
 *     <li>{@code props} - node data such as text, asset, value, or item.</li>
 *     <li>{@code style} - resolved style or direct Java style.</li>
 *     <li>{@code styleClass} - utility token string.</li>
 *     <li>{@code inlineStyle} - sparse script-authored style layered over the resolved base.</li>
 *     <li>{@code events} - map event name -> action ref.</li>
 *     <li>{@code metadata} - extra data for debug/tools.</li>
 *     <li>{@code children} - child specs.</li>
 * </ul>
 **/
// TODO: Support reusable component composition, modifiers, content slots and stable identity while preserving immutable declarative specifications. Keep mutable interaction state out of node specs.
public final class UiNodeSpec {
    private final String key;
    private final UiNodeType type;
    private final UiProps props;
    private final UiStyle style;
    private final String styleClass;
    private final UiInlineStyle inlineStyle;
    private final Map<String, String> events;
    private final Map<String, Object> metadata;
    private final List<UiNodeSpec> children;
    private final boolean hasSubtreeMetadata;
    private final boolean detachedSnapshot;

    public UiNodeSpec(String key,
                      UiNodeType type,
                      UiProps props,
                      UiStyle style,
                      String styleClass,
                      List<UiNodeSpec> children) {
        this(key, type, props, style, styleClass, UiInlineStyle.EMPTY, Map.of(), Map.of(), children);
    }

    public UiNodeSpec(String key,
                      UiNodeType type,
                      UiProps props,
                      UiStyle style,
                      String styleClass,
                      Map<String, String> events,
                      Map<String, ?> metadata,
                      List<UiNodeSpec> children) {
        this(key, type, props, style, styleClass, UiInlineStyle.EMPTY, events, metadata, children);
    }

    public UiNodeSpec(String key,
                      UiNodeType type,
                      UiProps props,
                      UiStyle style,
                      String styleClass,
                      UiInlineStyle inlineStyle,
                      Map<String, String> events,
                      Map<String, ?> metadata,
                      List<UiNodeSpec> children) {
        this(key, type, props, style, styleClass, inlineStyle, events, metadata, children, false);
    }

    /**
     * Transfers deeply immutable props, inline-style values, metadata and child snapshots.
     * Callers must detach all nested values before this boundary. The outer containers are copied.
     * This contract permits sharing the result across worker and UI-owner threads and revisions.
     */
    public static UiNodeSpec fromDetachedSnapshot(String key, UiNodeType type, UiProps props, UiStyle style,
                                                  String styleClass, UiInlineStyle inlineStyle,
                                                  Map<String, String> events, Map<String, ?> metadata,
                                                  List<UiNodeSpec> children) {
        if (props != UiProps.EMPTY && !props.isDetachedSnapshot()) throw new IllegalArgumentException("Mutable snapshot props");
        for (UiNodeSpec child : children) {
            if (!child.isDetachedSnapshot()) throw new IllegalArgumentException("Mutable snapshot child");
        }
        return new UiNodeSpec(key, type, props, style, styleClass, inlineStyle, events, metadata, children, true);
    }

    private UiNodeSpec(String key, UiNodeType type, UiProps props, UiStyle style, String styleClass,
                       UiInlineStyle inlineStyle, Map<String, String> events, Map<String, ?> metadata,
                       List<UiNodeSpec> children, boolean detachedSnapshot) {
        this.detachedSnapshot = detachedSnapshot;
        this.key = key != null ? key : "";
        this.type = type != null ? type : UiNodeType.PANEL;
        this.props = props != null ? props : UiProps.EMPTY;
        this.style = style != null ? style : UiStyle.DEFAULT;
        this.styleClass = styleClass != null ? styleClass : "";
        this.inlineStyle = inlineStyle != null ? inlineStyle : UiInlineStyle.EMPTY;
        this.events = events == null || events.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new Object2ObjectOpenHashMap<>(events));
        this.metadata = metadata == null || metadata.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(copyMetadata(metadata));
        this.children = children == null || children.isEmpty() ? List.of() : Collections.unmodifiableList(new ObjectArrayList<>(children));
        boolean anyMetadata = !this.metadata.isEmpty();
        if (!anyMetadata) {
            for (int i = 0, size = this.children.size(); i < size; i++) {
                if (this.children.get(i).hasSubtreeMetadata) {
                    anyMetadata = true;
                    break;
                }
            }
        }
        this.hasSubtreeMetadata = anyMetadata;
    }

    public boolean hasSubtreeMetadata() { return hasSubtreeMetadata; }

    public boolean isDetachedSnapshot() { return detachedSnapshot; }

    public static UiNodeSpec node(String key, UiNodeType type, UiStyle style, UiNodeSpec... children) {
        return new UiNodeSpec(key, type, UiProps.EMPTY, style, "", Arrays.asList(children));
    }

    public static UiNodeSpec root(UiNodeSpec... children) {
        return node("root", UiNodeType.ROOT, UiStyle.DEFAULT, children);
    }

    public static UiNodeSpec panel(String key, UiStyle style, UiNodeSpec... children) {
        return node(key, UiNodeType.PANEL, style, children);
    }

    public static UiNodeSpec row(String key, UiStyle style, UiNodeSpec... children) {
        return node(key, UiNodeType.ROW, style, children);
    }

    public static UiNodeSpec column(String key, UiStyle style, UiNodeSpec... children) {
        return node(key, UiNodeType.COLUMN, style, children);
    }

    public static UiNodeSpec stack(String key, UiStyle style, UiNodeSpec... children) {
        return node(key, UiNodeType.STACK, style, children);
    }

    public static UiNodeSpec text(String key, String text, UiStyle style) {
        return new UiNodeSpec(key, UiNodeType.TEXT, UiProps.of("text", text), style, "", List.of());
    }

    public static UiNodeSpec spacer(String key, UiStyle style) {
        return node(key, UiNodeType.SPACER, style);
    }

    private static Object2ObjectOpenHashMap<String, Object> copyMetadata(Map<String, ?> metadata) {
        Object2ObjectOpenHashMap<String, Object> copy = new Object2ObjectOpenHashMap<>(metadata.size());
        for (Map.Entry<String, ?> entry : metadata.entrySet()) {
            copy.put(entry.getKey(), entry.getValue());
        }
        copy.trim();
        return copy;
    }

    /**
     * Stable key for reconciliation. Empty key falls back to list position.
     */
    public String key() {
        return key;
    }

    /**
     * Node type: row, column, text, image, scroll, and so on.
     */
    public UiNodeType type() {
        return type;
    }

    /**
     * Data props visible to renderers, input, and asset providers.
     */
    public UiProps props() {
        return props;
    }

    /**
     * Resolved style.
     */
    public UiStyle style() {
        return style;
    }

    /**
     * Class string with utility tokens.
     */
    public String styleClass() {
        return styleClass;
    }

    /**
     * Sparse inline style authored by script nodes. It is applied after utility classes.
     */
    public UiInlineStyle inlineStyle() {
        return inlineStyle;
    }

    /**
     * Event bindings, for example {@code click -> "inventory.open"}.
     */
    public Map<String, String> events() {
        return events;
    }

    /**
     * Extra data for tooling/debug.
     */
    public Map<String, Object> metadata() {
        return metadata;
    }

    /**
     * Declarative children.
     */
    public List<UiNodeSpec> children() {
        return children;
    }
}
