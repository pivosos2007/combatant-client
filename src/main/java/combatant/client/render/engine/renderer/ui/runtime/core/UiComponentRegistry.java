/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Host-scoped authoring definitions with a common typed context. Does not own mounted state or engines. */
public final class UiComponentRegistry<C> {
    private record Entry<C>(String prefix, UiComponent<? super C> component) { }

    private final Map<String, Entry<C>> components = new LinkedHashMap<>();

    public void register(String type, UiComponent<? super C> component) {
        String prefix = UiComponentRoots.prefix(type);
        Objects.requireNonNull(component, "component");
        if (components.putIfAbsent(type, new Entry<>(prefix, component)) != null) {
            throw new UiRuntimeException("Duplicate UI component: " + type);
        }
    }

    /** Obtain the definition for composition, without adding a semantic identity yet. */
    public UiComponent<? super C> get(String type) {
        return require(type).component();
    }

    /** Instantiate the definition under its registered type and the caller's parent-local key. */
    public UiNodeSpec create(String type, String localKey, C context) {
        Entry<C> entry = require(type);
        return UiComponentRoots.identify(entry.prefix(), localKey, entry.component().render(context));
    }

    private Entry<C> require(String type) {
        Entry<C> entry = components.get(type);
        if (entry == null) throw new UiRuntimeException("Unknown UI component: " + type);
        return entry;
    }
}
