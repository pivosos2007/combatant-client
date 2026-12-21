/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Controlled single selection; the host retains selection even outside the projected window. */
@FunctionalInterface
public interface UiSelectionControl<K, S extends UiSelectionControl.Snapshot<K>> extends UiValueControl<K, S> {
    interface Snapshot<K> extends UiValueControl.Snapshot<K> {
        String key();
        K selected();
        @Override default K value() { return selected(); }
        boolean open();
        String onToggle();
        /** Eager options or the current native window. Only read while open. */
        List<Option<K>> items();
    }

    /**
     * Snapshot data only. Extra presentation fields may contain detached transport-compatible
     * values and must stay stable during rendering; they cannot replace activation fields.
     */
    record Option<K>(K id, UiButton.Actions actions, boolean disabled, Map<String, ?> fields) {
        private static final Set<String> RESERVED = Set.of("id", "disabled", "onClick", "onSecondaryClick", "onAuxiliaryClick");
        public Option {
            UiCollectionKeys.encoded(id);
            Objects.requireNonNull(actions, "option actions");
            Objects.requireNonNull(fields, "option fields");
            for (String name : fields.keySet()) {
                if (name == null || RESERVED.contains(name)) throw new IllegalArgumentException("Reserved option field: " + name);
            }
            fields = fields.isEmpty() ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(fields));
        }

        public Option(K id, UiButton.Actions actions, boolean disabled) { this(id, actions, disabled, Map.of()); }
    }
}
