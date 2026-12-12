/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiContainer;
import combatant.client.render.engine.renderer.ui.runtime.core.UiFlow;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiStack;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/** Script-backed empty container shells, using the existing synchronous lane-owned component path. */
public final class UiScriptContainers {
    private static final Set<String> RESERVED = Set.of("key", "containerType", "children", "slots",
            "events", "interactive", "pointerEvents", "disabled", "stateValues", "modifiers");

    private UiScriptContainers() { }

    public static <S extends UiContainer.Snapshot> UiContainer<S> panel(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return snapshot -> render(presentation, context.apply(snapshot), snapshot.key(), UiNodeType.PANEL);
    }

    public static <S extends UiFlow.Snapshot> UiFlow<S> flow(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return snapshot -> render(presentation, context.apply(snapshot), snapshot.key(), snapshot.direction().nodeType());
    }

    public static <S extends UiContainer.Snapshot> UiStack<S> stack(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return snapshot -> render(presentation, context.apply(snapshot), snapshot.key(), UiNodeType.STACK);
    }

    private static UiNodeSpec render(UiScriptComponent presentation, UiScriptRenderContext context,
                                     String key, UiNodeType type) {
        Objects.requireNonNull(context, "script context");
        Map<String, Object> props = UiScriptPresentation.authoredProps(context, RESERVED, "container");
        props.put("key", key);
        props.put("containerType", switch (type) {
            case PANEL -> "panel";
            case ROW -> "row";
            case COLUMN -> "column";
            case STACK -> "stack";
            default -> throw new IllegalArgumentException("Unsupported container type: " + type);
        });
        // Child specs can contain native assets and must not be sent across the script boundary.
        return UiScriptPresentation.render(presentation, context, props);
    }
}
