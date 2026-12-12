/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiButton;
import combatant.client.render.engine.renderer.ui.runtime.core.UiCheckbox;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiToggle;

import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Binds typed host snapshots to the existing script render context. The script module can use
 * control.defineButton or a kit role directly. No Java object, action callback or engine is exposed to V8.
 * Only the synchronous lane-owned path of UiScriptComponent is supported here.
 */
public final class UiScriptControls {
    private UiScriptControls() { }

    public static <S extends UiButton.Snapshot> UiButton<S> button(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return snapshot -> render(presentation, context.apply(snapshot), snapshot);
    }

    public static <S extends UiToggle.Snapshot> UiToggle<S> toggle(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        UiButton<S> button = button(presentation, context);
        return button::present;
    }

    public static <S extends UiCheckbox.Snapshot> UiCheckbox<S> checkbox(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        UiToggle<S> toggle = toggle(presentation, context);
        return toggle::present;
    }

    private static UiNodeSpec render(UiScriptComponent presentation, UiScriptRenderContext context,
                                     UiButton.Snapshot snapshot) {
        Objects.requireNonNull(context, "script context");
        UiButton.State activation = Objects.requireNonNull(snapshot.activation(), "button activation");
        Map<String, Object> props = UiScriptPresentation.controlProps(context, UiScriptPresentation.CONTROL_FIELDS,
                "control", activation.key(), activation);
        UiScriptPresentation.putActions(props, activation.actions());
        if (snapshot instanceof UiToggle.Snapshot selected) props.put("selected", selected.selected());
        if (snapshot instanceof UiCheckbox.Snapshot mixed) props.put("indeterminate", mixed.indeterminate());
        // Use the existing snapshot rules, including exact integral transport and nested detachment.
        return UiScriptPresentation.render(presentation, context, props);
    }
}
