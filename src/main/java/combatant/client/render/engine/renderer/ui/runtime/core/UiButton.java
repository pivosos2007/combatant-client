/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Single native activation owner. Java and script presentations use the same controlled snapshot. */
@FunctionalInterface
public interface UiButton<S extends UiButton.Snapshot> extends UiControl<S> {
    @Override
    default UiNodeSpec render(S snapshot) {
        return ButtonContract.render(this, snapshot, null, null);
    }

    /** The currently supported native action references, not callbacks or mounted capabilities. */
    record Actions(String click, String secondaryClick, String auxiliaryClick) {
        public Actions {
            requireAction(click, false);
            requireAction(secondaryClick, true);
            requireAction(auxiliaryClick, true);
        }

        public Actions(String click) { this(click, null, null); }

        private static void requireAction(String action, boolean optional) {
            if (optional && action == null) return;
            if (action == null || action.isBlank()) throw new IllegalArgumentException("Blank button action reference");
        }

        public Map<String, String> events() {
            if (secondaryClick != null && auxiliaryClick != null) {
                return Map.of("click", click, "secondaryClick", secondaryClick, "auxiliaryClick", auxiliaryClick);
            }
            if (secondaryClick != null) return Map.of("click", click, "secondaryClick", secondaryClick);
            if (auxiliaryClick != null) return Map.of("click", click, "auxiliaryClick", auxiliaryClick);
            return Map.of("click", click);
        }

        boolean matches(Map<String, String> actual) {
            int size = 1 + (secondaryClick == null ? 0 : 1) + (auxiliaryClick == null ? 0 : 1);
            return actual.size() == size && click.equals(actual.get("click"))
                    && Objects.equals(secondaryClick, actual.get("secondaryClick"))
                    && Objects.equals(auxiliaryClick, actual.get("auxiliaryClick"));
        }
    }

    interface Snapshot extends UiControl.Snapshot {
        State activation();
        default String key() { return activation().key(); }
        @Override default boolean disabled() { return activation().disabled(); }
        @Override default boolean reducedMotion() { return activation().reducedMotion(); }
    }

    /** The parent-local authored key is not a mounted instance ID. */
    record State(String key, Actions actions, boolean disabled, boolean reducedMotion) implements Snapshot {
        public State {
            Objects.requireNonNull(key, "button key");
            Objects.requireNonNull(actions, "button actions");
        }
        @Override public State activation() { return this; }
    }

    /** Canonical state signals for the declared snapshot facet, not its runtime subtype. */
    static Map<String, Boolean> stateValues(Snapshot snapshot) {
        State activation = Objects.requireNonNull(snapshot.activation(), "button activation");
        return ButtonContract.stateValues(activation.disabled(), null, null);
    }

    static Map<String, Boolean> stateValues(UiToggle.Snapshot snapshot) {
        State activation = Objects.requireNonNull(snapshot.activation(), "toggle activation");
        return ButtonContract.stateValues(activation.disabled(), snapshot, null);
    }

    static Map<String, Boolean> stateValues(UiCheckbox.Snapshot snapshot) {
        State activation = Objects.requireNonNull(snapshot.activation(), "checkbox activation");
        return ButtonContract.stateValues(activation.disabled(), snapshot, snapshot);
    }
}

/** Validation of the returned declaration, not a second hit tester or action dispatcher. */
final class ButtonContract {
    private static final Set<UiNodeType> DECORATION_TYPES = EnumSet.of(UiNodeType.PANEL,
            UiNodeType.ROW, UiNodeType.COLUMN, UiNodeType.STACK, UiNodeType.TEXT, UiNodeType.IMAGE,
            UiNodeType.SVG, UiNodeType.SHAPE, UiNodeType.CONNECTOR, UiNodeType.VECTOR,
            UiNodeType.PATH, UiNodeType.ITEM, UiNodeType.SPACER, UiNodeType.DIVIDER);
    private static final int MAX_DECORATION_DEPTH = 256;
    private static final List<String> NATIVE_SIGNALS = List.of("hover", "press", "focus", "focusVisible");
    // The complete finite flag space is immutable and shared across declarations, like control.js.
    private static final List<Map<String, Boolean>> BUTTON_STATES = List.of(
            Map.of("disabled", false), Map.of("disabled", true));
    private static final List<Map<String, Boolean>> TOGGLE_STATES = List.of(
            Map.of("disabled", false, "selected", false), Map.of("disabled", true, "selected", false),
            Map.of("disabled", false, "selected", true), Map.of("disabled", true, "selected", true));
    private static final List<Map<String, Boolean>> CHECKBOX_STATES = List.of(
            Map.of("disabled", false, "selected", false, "indeterminate", false),
            Map.of("disabled", true, "selected", false, "indeterminate", false),
            Map.of("disabled", false, "selected", true, "indeterminate", false),
            Map.of("disabled", true, "selected", true, "indeterminate", false),
            Map.of("disabled", false, "selected", false, "indeterminate", true),
            Map.of("disabled", true, "selected", false, "indeterminate", true),
            Map.of("disabled", false, "selected", true, "indeterminate", true),
            Map.of("disabled", true, "selected", true, "indeterminate", true));

    private ButtonContract() { }

    static <S extends UiButton.Snapshot> UiNodeSpec render(UiButton<S> component, S snapshot,
                                                          UiToggle.Snapshot selected, UiCheckbox.Snapshot mixed) {
        Objects.requireNonNull(snapshot, "button snapshot");
        UiButton.State activation = Objects.requireNonNull(snapshot.activation(), "button activation");
        if (snapshot.disabled() != activation.disabled() || snapshot.reducedMotion() != activation.reducedMotion()) {
            throw new IllegalArgumentException("Conflicting button snapshot flags");
        }
        Map<String, Boolean> values = stateValues(activation.disabled(), selected, mixed);
        UiNodeSpec root = Objects.requireNonNull(component.present(snapshot), "control root");
        validate(root, activation, values);
        return root;
    }

    static Map<String, Boolean> stateValues(boolean disabled, UiToggle.Snapshot selected, UiCheckbox.Snapshot mixed) {
        int index = disabled ? 1 : 0;
        if (selected != null && selected.selected()) index += 2;
        if (mixed != null) return CHECKBOX_STATES.get(index + (mixed.indeterminate() ? 4 : 0));
        return selected != null ? TOGGLE_STATES.get(index) : BUTTON_STATES.get(index);
    }

    static void validate(UiNodeSpec root, UiButton.State activation, Map<String, Boolean> state) {
        UiProps props = root.props();
        Object pointer = props.get("pointerEvents");
        Object source = props.get("stateSource");
        if (root.type() != UiNodeType.BUTTON || !UiComponentRoots.localKey(root.key()).equals(activation.key())
                || !Boolean.TRUE.equals(props.get("interactive"))
                || !Boolean.valueOf(activation.disabled()).equals(props.get("disabled"))
                || (pointer != null && !"auto".equals(pointer))
                || (source != null && !"self".equals(source))
                || !state.equals(props.get("stateValues"))
                || !activation.actions().matches(root.events())) {
            throw new UiRuntimeException("Button presentation must preserve key, activation and controlled state");
        }
        if (activation.reducedMotion()) {
            Object rawMotions = props.get("stateMotions");
            if (!(rawMotions instanceof Map<?, ?> motions)) throw new UiRuntimeException("Reduced button motion is missing");
            for (String signal : NATIVE_SIGNALS) requireInstant(motions, signal);
            for (String signal : state.keySet()) requireInstant(motions, signal);
        }
        for (UiNodeSpec child : root.children()) validateDecoration(child, 0);
    }

    private static void requireInstant(Map<?, ?> motions, String signal) {
        if (!(motions.get(signal) instanceof Map<?, ?> motion)
                || !(motion.get("durationMs") instanceof Number duration) || duration.doubleValue() != 0.0) {
            throw new UiRuntimeException("Reduced button motion must be instantaneous: " + signal);
        }
    }

    static void validateDecoration(UiNodeSpec node, int depth) {
        if (depth >= MAX_DECORATION_DEPTH || node == null || !DECORATION_TYPES.contains(node.type())
                || !node.events().isEmpty() || !Boolean.FALSE.equals(node.props().get("interactive"))
                || !"none".equals(node.props().get("pointerEvents"))) {
            throw new UiRuntimeException("Button decoration must be passive and bounded");
        }
        for (UiNodeSpec child : node.children()) validateDecoration(child, depth + 1);
    }
}
