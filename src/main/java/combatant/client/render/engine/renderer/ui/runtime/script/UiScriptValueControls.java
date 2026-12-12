/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiColorControl;
import combatant.client.render.engine.renderer.ui.runtime.core.UiCollectionKeys;
import combatant.client.render.engine.renderer.ui.runtime.core.UiSelect;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComboBox;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNumberField;
import combatant.client.render.engine.renderer.ui.runtime.core.UiStepper;
import combatant.client.render.engine.renderer.ui.runtime.core.UiSlider;
import combatant.client.render.engine.renderer.ui.runtime.core.UiTextControl;
import combatant.client.render.engine.renderer.ui.runtime.core.UiTextField;
import combatant.client.render.engine.renderer.ui.runtime.core.UiSearchField;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/** Synchronous value presentations over a borrowed lane-owned script instance. */
public final class UiScriptValueControls {
    private static final Set<String> STEPPER_FIELDS = Set.of("key", "value", "disabled", "readOnly", "reducedMotion",
            "canIncrement", "canDecrement", "onIncrement", "onDecrement", "arrangement", "interactive",
            "pointerEvents", "stateValues", "stateMotions", "stateSource", "events", "modifiers");

    private static final Set<String> SLIDER_FIELDS = Set.of("key", "value", "min", "max", "disabled", "readOnly",
            "reducedMotion", "onClick", "onSecondaryClick", "onAuxiliaryClick", "interactive", "pointerEvents",
            "selected", "indeterminate", "stateValues", "stateMotions", "stateSource", "events", "modifiers");

    private static final Set<String> TEXT_FIELDS = Set.of("key", "value", "text", "onFocus", "onClear", "canClear",
            "disabled", "readOnly", "reducedMotion", "onClick", "onSecondaryClick", "onAuxiliaryClick",
            "interactive", "pointerEvents", "selected", "indeterminate", "stateValues", "stateMotions",
            "stateSource", "events", "modifiers");

    private static final Set<String> SELECT_FIELDS = Set.of("key", "value", "selected", "items", "open", "onToggle",
            "selectedText", "query", "onFocus", "disabled", "readOnly", "reducedMotion", "virtualId",
            "onClick", "onSecondaryClick", "onAuxiliaryClick", "interactive", "pointerEvents", "stateValues",
            "stateMotions", "stateSource", "events", "modifiers", "children", "slots");

    private static final Set<String> COLOR_FIELDS = Set.of("key", "value", "channel", "hueHint", "supportsAlpha",
            "disabled", "readOnly", "reducedMotion", "onClick", "onSecondaryClick", "onAuxiliaryClick",
            "interactive", "pointerEvents", "selected", "indeterminate", "stateValues", "stateMotions",
            "stateSource", "events", "modifiers");

    private UiScriptValueControls() { }

    /** Passes resolved ARGB bits, not a ColorValue object, rainbow mode or writable binding. */
    public static <S extends UiColorControl.Snapshot> UiColorControl<S> color(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return snapshot -> {
            UiScriptRenderContext input = Objects.requireNonNull(context.apply(snapshot), "script context");
            Map<String, Object> props = UiScriptPresentation.authoredProps(input, COLOR_FIELDS, "color control");
            props.put("key", snapshot.key());
            props.put("value", snapshot.value());
            props.put("channel", snapshot.channel().scriptName());
            props.put("hueHint", snapshot.hueHint());
            props.put("supportsAlpha", snapshot.supportsAlpha());
            props.put("disabled", snapshot.disabled());
            props.put("readOnly", snapshot.readOnly());
            props.put("reducedMotion", snapshot.reducedMotion());
            props.put("onClick", snapshot.onClick());
            return UiScriptPresentation.render(presentation, input, props);
        };
    }

    /** Null virtualId is eager; otherwise it must match the JS definition and native index. */
    public static <K, S extends UiSelect.Snapshot<K>> UiSelect<K, S> select(String virtualId,
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        requireSelectionDefinition(virtualId, presentation, context);
        return new UiSelect<>() {
            @Override public String virtualId() { return virtualId; }
            @Override public UiNodeSpec present(S snapshot) {
                return renderSelection(presentation, context.apply(snapshot), snapshot);
            }
        };
    }

    public static <K, S extends UiComboBox.Snapshot<K>> UiComboBox<K, S> comboBox(String virtualId,
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        requireSelectionDefinition(virtualId, presentation, context);
        return new UiComboBox<>() {
            @Override public String virtualId() { return virtualId; }
            @Override public UiNodeSpec present(S snapshot) {
                return renderSelection(presentation, context.apply(snapshot), snapshot);
            }
        };
    }

    private static void requireSelectionDefinition(String virtualId, UiScriptComponent presentation, Function<?, ?> context) {
        if (virtualId != null) UiCollectionKeys.requireNonblank(virtualId, "Virtual collection ID");
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
    }

    private static UiNodeSpec renderSelection(UiScriptComponent presentation, UiScriptRenderContext input,
                                              UiSelect.Snapshot<?> snapshot) {
        Objects.requireNonNull(input, "script context");
        Map<String, Object> props = UiScriptPresentation.authoredProps(input, SELECT_FIELDS, "selection control");
        props.put("key", snapshot.key());
        props.put("selected", snapshot.selected());
        props.put("open", snapshot.open());
        props.put("onToggle", snapshot.onToggle());
        props.put("disabled", snapshot.disabled());
        props.put("readOnly", snapshot.readOnly());
        props.put("reducedMotion", snapshot.reducedMotion());
        if (snapshot instanceof UiComboBox.Snapshot<?> combo) {
            props.put("selectedText", combo.selectedText());
            props.put("query", combo.query());
            props.put("onFocus", combo.onFocus());
        }
        if (!snapshot.open()) {
            props.put("items", List.of());
        } else {
            var items = Objects.requireNonNull(snapshot.items(), "select items");
            var rows = new ArrayList<Map<String, Object>>(items.size());
            for (var item : items) {
                Map<String, Object> row = new LinkedHashMap<>(item.fields());
                row.put("id", item.id());
                row.put("disabled", item.disabled());
                row.put("onClick", item.actions().click());
                if (item.actions().secondaryClick() != null) row.put("onSecondaryClick", item.actions().secondaryClick());
                if (item.actions().auxiliaryClick() != null) row.put("onAuxiliaryClick", item.actions().auxiliaryClick());
                rows.add(row);
            }
            props.put("items", rows);
        }
        return UiScriptPresentation.render(presentation, input, props);
    }

    public static <S extends UiTextField.Snapshot> UiTextField<S> textField(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return snapshot -> renderText(presentation, context.apply(snapshot), snapshot);
    }

    public static <S extends UiSearchField.Snapshot> UiSearchField<S> searchField(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return snapshot -> renderText(presentation, context.apply(snapshot), snapshot);
    }

    private static UiNodeSpec renderText(UiScriptComponent presentation, UiScriptRenderContext input,
                                         UiTextControl.Snapshot<String> snapshot) {
        Objects.requireNonNull(input, "script context");
        Map<String, Object> props = UiScriptPresentation.authoredProps(input, TEXT_FIELDS, "text control");
        props.put("key", snapshot.key());
        props.put("value", snapshot.value());
        props.put("text", snapshot.text());
        props.put("onFocus", snapshot.onFocus());
        props.put("disabled", snapshot.disabled());
        props.put("readOnly", snapshot.readOnly());
        props.put("reducedMotion", snapshot.reducedMotion());
        if (snapshot instanceof UiSearchField.Snapshot search) {
            props.put("onClear", search.onClear());
            props.put("canClear", search.canClear());
        }
        return UiScriptPresentation.render(presentation, input, props);
    }

    /** A single native activation owner; the script renders the controlled range, not a draft. */
    public static <S extends UiSlider.Snapshot> UiSlider<S> slider(
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return snapshot -> {
            UiScriptRenderContext input = Objects.requireNonNull(context.apply(snapshot), "script context");
            Map<String, Object> props = UiScriptPresentation.authoredProps(input, SLIDER_FIELDS, "slider");
            props.put("key", snapshot.key());
            props.put("value", snapshot.value());
            props.put("min", snapshot.bounds().min());
            props.put("max", snapshot.bounds().max());
            props.put("disabled", snapshot.disabled());
            props.put("readOnly", snapshot.readOnly());
            props.put("reducedMotion", snapshot.reducedMotion());
            props.put("onClick", snapshot.onClick());
            return UiScriptPresentation.render(presentation, input, props);
        };
    }

    /**
     * The module returns the shared stepper's root for the fixed arrangement. The context
     * may add presentation props but cannot override host values or activation references.
     * Rendering performs no model writes or owner publication.
     */
    public static <S extends UiStepper.Snapshot> UiStepper<S> stepper(UiStepper.Arrangement arrangement,
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(arrangement, "stepper arrangement");
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return new UiStepper<>() {
            @Override public Arrangement arrangement() { return arrangement; }

            @Override public UiNodeSpec present(S snapshot) {
                return renderStepper(presentation, context.apply(snapshot), snapshot);
            }
        };
    }

    public static <S extends UiNumberField.Snapshot> UiNumberField<S> numberField(UiStepper.Arrangement arrangement,
            UiScriptComponent presentation, Function<? super S, UiScriptRenderContext> context) {
        Objects.requireNonNull(arrangement, "number field arrangement");
        Objects.requireNonNull(presentation, "script presentation");
        Objects.requireNonNull(context, "script context projection");
        return new UiNumberField<>() {
            @Override public UiStepper.Arrangement arrangement() { return arrangement; }

            @Override public UiNodeSpec present(S snapshot) {
                return renderStepper(presentation, context.apply(snapshot), snapshot);
            }
        };
    }

    private static UiNodeSpec renderStepper(UiScriptComponent presentation, UiScriptRenderContext input,
                                            UiStepper.Snapshot snapshot) {
        Objects.requireNonNull(input, "script context");
        Map<String, Object> props = UiScriptPresentation.authoredProps(input, STEPPER_FIELDS, "numeric control");
        if (snapshot instanceof UiNumberField.Snapshot && (props.containsKey("text") || props.containsKey("onFocus"))) {
            throw new IllegalArgumentException("Reserved number field prop: text/onFocus");
        }
        props.put("key", snapshot.key());
        props.put("value", snapshot.value());
        props.put("disabled", snapshot.disabled());
        props.put("readOnly", snapshot.readOnly());
        props.put("reducedMotion", snapshot.reducedMotion());
        props.put("canIncrement", snapshot.canIncrement());
        props.put("canDecrement", snapshot.canDecrement());
        props.put("onIncrement", snapshot.actions().increment());
        props.put("onDecrement", snapshot.actions().decrement());
        if (snapshot instanceof UiNumberField.Snapshot field) {
            props.put("text", field.text());
            props.put("onFocus", field.onFocus());
        }
        return UiScriptPresentation.render(presentation, input, props);
    }
}
