/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiButton;
import combatant.client.render.engine.renderer.ui.runtime.core.UiControl;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiTextControl;
import combatant.client.render.engine.renderer.ui.runtime.core.UiValueControl;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Common synchronous presentation boundary; does not own the engine, instance or publication. */
final class UiScriptPresentation {
    static final Set<String> CONTROL_FIELDS = Set.of("key", "disabled", "reducedMotion", "selected",
            "indeterminate", "onClick", "onSecondaryClick", "onAuxiliaryClick", "stateValues",
            "stateMotions", "stateSource", "interactive", "pointerEvents", "events", "modifiers");
    private static final Set<String> VALUE_FIELDS = extendFields(CONTROL_FIELDS, "value", "readOnly");

    private UiScriptPresentation() { }

    /** Extend at declaration time; every value control reserves the same activation fields. */
    static Set<String> valueFields(String... fields) {
        return extendFields(VALUE_FIELDS, fields);
    }

    static Set<String> extendFields(Set<String> base, String... fields) {
        var result = new HashSet<>(base);
        for (String field : fields) result.add(field);
        return Set.copyOf(result);
    }

    static Map<String, Object> controlProps(UiScriptRenderContext context, Set<String> reserved, String family,
                                            String key, UiControl.Snapshot snapshot) {
        Map<String, Object> props = authoredProps(Objects.requireNonNull(context, "script context"), reserved, family);
        props.put("key", key);
        props.put("disabled", snapshot.disabled());
        props.put("reducedMotion", snapshot.reducedMotion());
        return props;
    }

    static Map<String, Object> valueProps(UiScriptRenderContext context, Set<String> reserved, String family,
                                          String key, UiValueControl.Snapshot<?> snapshot) {
        Map<String, Object> props = controlProps(context, reserved, family, key, snapshot);
        props.put("readOnly", snapshot.readOnly());
        return props;
    }

    static void putActions(Map<String, Object> props, UiButton.Actions actions) {
        props.put("onClick", actions.click());
        if (actions.secondaryClick() != null) props.put("onSecondaryClick", actions.secondaryClick());
        if (actions.auxiliaryClick() != null) props.put("onAuxiliaryClick", actions.auxiliaryClick());
    }

    static void putText(Map<String, Object> props, UiTextControl.Snapshot<?> snapshot) {
        props.put("text", snapshot.text());
        props.put("onFocus", snapshot.onFocus());
    }

    static Map<String, Object> authoredProps(UiScriptRenderContext context, Set<String> reserved, String family) {
        Map<String, Object> authored = context.props().values();
        // Reserve room for the largest current host facet. Iterate a live props view
        // only once; its entrySet may materialize indexed runtime slots.
        var result = LinkedHashMap.<String, Object>newLinkedHashMap(Math.addExact(authored.size(), 12));
        for (var entry : authored.entrySet()) {
            String name = entry.getKey();
            if (name == null || reserved.contains(name)) {
                throw new IllegalArgumentException("Reserved " + family + " prop: " + name);
            }
            result.put(name, entry.getValue());
        }
        return result;
    }

    static UiNodeSpec render(UiScriptComponent presentation, UiScriptRenderContext context, Map<String, Object> props) {
        UiProps detached = UiProps.fromDetachedSnapshot(UiScriptSnapshot.capture(props));
        return presentation.render(new UiScriptRenderContext(context.frame(), context.time(), context.delta(),
                context.width(), context.height(), detached));
    }
}
