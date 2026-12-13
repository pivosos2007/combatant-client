/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.List;
import java.util.Objects;

/** Two independent native activation owners around a passive numeric display. */
@FunctionalInterface
public interface UiStepper<S extends UiStepper.Snapshot> extends UiValueControl<Double, S> {
    enum Arrangement { INLINE, STACKED }

    /** Fixed for the declaration's lifetime; changing arrangement moves activation owners. */
    default Arrangement arrangement() { return Arrangement.INLINE; }

    interface Snapshot extends UiValueControl.Snapshot<Double> {
        String key();
        Actions actions();
        boolean canIncrement();
        boolean canDecrement();
    }

    record Actions(String increment, String decrement) {
        public Actions {
            if (increment == null || increment.isBlank() || decrement == null || decrement.isBlank()) {
                throw new IllegalArgumentException("Stepper requires both action references");
            }
        }
    }

    /** Finite binary64 display value, or null for unset. Availability is supplied by the host. */
    record State(String key, Double value, Actions actions, boolean disabled, boolean readOnly,
                 boolean reducedMotion, boolean canIncrement, boolean canDecrement) implements Snapshot {
        public State {
            Objects.requireNonNull(key, "stepper key");
            Objects.requireNonNull(actions, "stepper actions");
            StepperContract.requireValue(value);
        }
    }

    @Override
    default UiNodeSpec render(S snapshot) {
        StepperContract.requireSnapshot(snapshot);
        Arrangement arrangement = Objects.requireNonNull(arrangement(), "stepper arrangement");
        return StepperContract.validate(UiValueControl.super.render(snapshot), snapshot, arrangement, null);
    }
}

final class StepperContract {
    private StepperContract() { }

    static void requireSnapshot(UiStepper.Snapshot snapshot) {
        Objects.requireNonNull(snapshot, "stepper snapshot");
        Objects.requireNonNull(snapshot.key(), "stepper key");
        Objects.requireNonNull(snapshot.actions(), "stepper actions");
        requireValue(snapshot.value());
    }

    static UiNodeSpec validate(UiNodeSpec root, UiStepper.Snapshot snapshot,
                               UiStepper.Arrangement arrangement, UiButton.State focus) {
        String key = snapshot.key();
        UiStepper.Actions actions = snapshot.actions();
        boolean blocked = snapshot.disabled() || snapshot.readOnly();
        boolean reduced = snapshot.reducedMotion();
        var increment = new UiButton.State("increment", new UiButton.Actions(actions.increment()),
                blocked || !snapshot.canIncrement(), reduced);
        var decrement = new UiButton.State("decrement", new UiButton.Actions(actions.decrement()),
                blocked || !snapshot.canDecrement(), reduced);
        requireShell(root, key, UiNodeType.ROW);
        List<UiNodeSpec> children = root.children();
        if (arrangement == UiStepper.Arrangement.INLINE) {
            if (children.size() != 3) throw new UiRuntimeException("Inline stepper requires decrement, value and increment");
            validateButton(children.get(0), decrement);
            validateValue(children.get(1), focus);
            validateButton(children.get(2), increment);
        } else {
            if (children.size() != 2) throw new UiRuntimeException("Stacked stepper requires value and steps");
            validateValue(children.get(0), focus);
            UiNodeSpec group = children.get(1);
            requireShell(group, "steps", UiNodeType.COLUMN);
            if (group.children().size() != 2) throw new UiRuntimeException("Stacked stepper requires two buttons");
            validateButton(group.children().get(0), increment);
            validateButton(group.children().get(1), decrement);
        }
        return root;
    }

    private static void validateValue(UiNodeSpec node, UiButton.State focus) {
        if (focus == null) ButtonContract.validateDecoration(node, 0);
        else validateButton(node, focus);
    }

    static void requireValue(Double value) {
        if (value != null && !Double.isFinite(value)) throw new IllegalArgumentException("Nonfinite stepper value");
    }

    private static void validateButton(UiNodeSpec node, UiButton.State state) {
        ButtonContract.validate(node, state, UiButton.stateValues(state));
    }

    private static void requireShell(UiNodeSpec node, String key, UiNodeType type) {
        ContainerContract.validatePassiveShell(node, key, type);
        ContainerContract.validateChildren(node.children());
    }
}
