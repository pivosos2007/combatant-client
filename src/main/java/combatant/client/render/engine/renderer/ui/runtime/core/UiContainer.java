/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** A passive container with host-composed content and a replaceable Java or script shell. */
@FunctionalInterface
public interface UiContainer<S extends UiContainer.Snapshot> extends UiComponent<S> {
    /** Authors only the empty shell. The validated render path attaches the supplied children. */
    UiNodeSpec present(S snapshot);

    /** Structural primitive; native style and layout still determine actual geometry. */
    default UiNodeType nodeType(S snapshot) { return UiNodeType.PANEL; }

    @Override
    default UiNodeSpec render(S snapshot) {
        Objects.requireNonNull(snapshot, "container snapshot");
        String key = Objects.requireNonNull(snapshot.key(), "container key");
        List<UiNodeSpec> children = Objects.requireNonNull(snapshot.children(), "container children");
        UiNodeType type = Objects.requireNonNull(nodeType(snapshot), "container type");
        ContainerContract.validateChildren(children);
        UiNodeSpec shell = Objects.requireNonNull(present(snapshot), "container shell");
        ContainerContract.validateShell(shell, key, type);
        return UiComponentRoots.withChildren(shell, children);
    }

    /** Immutable for the duration of rendering. Child specifications never cross into the script VM. */
    interface Snapshot {
        String key();
        List<UiNodeSpec> children();
    }

    record State(String key, List<UiNodeSpec> children) implements Snapshot {
        public State {
            Objects.requireNonNull(key, "container key");
            children = List.copyOf(children);
        }
    }
}

/** Authoring validation only; does not participate in layout, hit testing or mount ownership. */
final class ContainerContract {
    private ContainerContract() { }

    static void validateChildren(List<UiNodeSpec> children) {
        HashSet<String> seen = null;
        String first = null;
        for (UiNodeSpec child : children) {
            String key = UiComponentIdentity.siblingKey(Objects.requireNonNull(child, "container child").key());
            if (key.isEmpty()) continue;
            if (first == null) {
                first = key;
                continue;
            }
            if (seen == null) {
                seen = new HashSet<>();
                seen.add(first);
            }
            if (!seen.add(key)) throw new UiRuntimeException("Duplicate container child key: " + key);
        }
    }

    static void validateShell(UiNodeSpec shell, String key, UiNodeType type) {
        validatePassiveShell(shell, key, type);
        if (!shell.children().isEmpty()) throw new UiRuntimeException("Container presentation must return an empty shell");
    }

    static void validatePassiveShell(UiNodeSpec shell, String key, UiNodeType type) {
        UiProps props = shell.props();
        Object disabled = props.get("disabled");
        Object values = props.get("stateValues");
        boolean blocked = disabled != null && !Boolean.FALSE.equals(disabled)
                || values != null && (!(values instanceof Map<?, ?> state)
                || state.containsKey("disabled") && !Boolean.FALSE.equals(state.get("disabled")));
        if (shell.type() != type || !UiComponentRoots.localKey(shell.key()).equals(key)
                || !shell.events().isEmpty()
                || !Boolean.FALSE.equals(props.get("interactive"))
                || !"none".equals(props.get("pointerEvents")) || blocked) {
            throw new UiRuntimeException("Container presentation must preserve type, key and passive shell");
        }
    }
}
