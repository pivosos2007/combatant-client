/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Root UI specification with normalized version and immutable metadata.
 * The constructor substitutes a root node when none is supplied and copies the metadata map.
 */
// TODO: Support component-based document composition with scoped environment, overlay ownership, mount/unmount and deterministic disposal of document-owned resources.
public record UiDocument(String id, int version, UiNodeSpec root, Map<String, ?> metadata) {
    public UiDocument(String id, int version, UiNodeSpec root, Map<String, ?> metadata) {
        this.id = id != null ? id : "";
        this.version = Math.max(1, version);
        this.root = root != null ? root : UiNodeSpec.root();
        if (metadata == null || metadata.isEmpty()) {
            this.metadata = Map.of();
        } else {
            this.metadata = Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
        }
    }

    public static UiDocument of(String id, UiNodeSpec root) {
        return new UiDocument(id, 1, root, Map.of());
    }
}
