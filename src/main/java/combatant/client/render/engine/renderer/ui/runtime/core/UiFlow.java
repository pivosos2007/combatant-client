/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.List;
import java.util.Objects;

/** Row/column specialization of a passive container; no independent layout solver. */
@FunctionalInterface
public interface UiFlow<S extends UiFlow.Snapshot> extends UiContainer<S> {
    enum Direction {
        ROW(UiNodeType.ROW), COLUMN(UiNodeType.COLUMN);

        private final UiNodeType type;
        Direction(UiNodeType type) { this.type = type; }
        public UiNodeType nodeType() { return type; }
    }

    @Override
    default UiNodeType nodeType(S snapshot) { return snapshot.direction().nodeType(); }

    interface Snapshot extends UiContainer.Snapshot {
        Direction direction();
    }

    record State(String key, Direction direction, List<UiNodeSpec> children) implements Snapshot {
        public State {
            Objects.requireNonNull(key, "flow key");
            Objects.requireNonNull(direction, "flow direction");
            children = List.copyOf(children);
        }
    }
}
