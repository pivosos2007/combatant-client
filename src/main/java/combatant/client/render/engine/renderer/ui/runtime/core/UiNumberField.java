/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Objects;

/** Controlled numeric display with a separate host focus request and native step actions. */
@FunctionalInterface
public interface UiNumberField<S extends UiNumberField.Snapshot> extends UiTextControl<Double, S> {
    default UiStepper.Arrangement arrangement() { return UiStepper.Arrangement.INLINE; }

    interface Snapshot extends UiStepper.Snapshot, UiTextControl.Snapshot<Double> { }

    /** Text may be temporarily invalid; only the host parses or commits it. */
    record State(String key, Double value, String text, String onFocus, UiStepper.Actions actions,
                 boolean disabled, boolean readOnly, boolean reducedMotion,
                 boolean canIncrement, boolean canDecrement) implements Snapshot {
        public State {
            Objects.requireNonNull(key, "number field key");
            Objects.requireNonNull(actions, "step actions");
            StepperContract.requireValue(value);
            Objects.requireNonNull(text, "number field text");
            if (onFocus == null || onFocus.isBlank()) throw new IllegalArgumentException("Blank number field focus action");
        }
    }

    @Override
    default UiNodeSpec render(S snapshot) {
        StepperContract.requireSnapshot(snapshot);
        var focus = TextControlContract.focus(snapshot, "");
        var arrangement = Objects.requireNonNull(arrangement(), "number field arrangement");
        return StepperContract.validate(UiTextControl.super.render(snapshot), snapshot, arrangement, focus);
    }
}
