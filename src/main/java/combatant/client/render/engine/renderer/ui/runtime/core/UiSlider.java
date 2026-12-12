/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

import java.util.Objects;

/**
 * Controlled range presentation using the existing native BUTTON activation contract.
 * Activation is a host request, not a value edit. Pointer dragging and keyboard value edits
 * require a separate native input contract.
 */
@FunctionalInterface
public interface UiSlider<S extends UiSlider.Snapshot> extends UiValueControl<Double, S> {
    interface Snapshot extends UiValueControl.Snapshot<Double> {
        String key();
        UiNumericRange bounds();
        String onClick();
    }

    record State(String key, Double value, UiNumericRange bounds, String onClick,
                 boolean disabled, boolean readOnly, boolean reducedMotion) implements Snapshot {
        public State {
            Objects.requireNonNull(key, "slider key");
            Objects.requireNonNull(bounds, "slider bounds");
            requireValue(value);
            requireAction(onClick);
        }
    }

    @Override
    default UiNodeSpec render(S snapshot) {
        Objects.requireNonNull(snapshot, "slider snapshot");
        String key = Objects.requireNonNull(snapshot.key(), "slider key");
        UiNumericRange bounds = Objects.requireNonNull(snapshot.bounds(), "slider bounds");
        requireValue(snapshot.value());
        String action = snapshot.onClick();
        requireAction(action);
        var activation = new UiButton.State(key, new UiButton.Actions(action),
                snapshot.disabled() || snapshot.readOnly() || bounds.degenerate(), snapshot.reducedMotion());
        UiNodeSpec root = UiValueControl.super.render(snapshot);
        ButtonContract.validate(root, activation, UiButton.stateValues(activation));
        return root;
    }

    private static void requireValue(Double value) {
        if (value == null || !Double.isFinite(value)) throw new IllegalArgumentException("Nonfinite slider value");
    }

    private static void requireAction(String action) {
        if (action == null || action.isBlank()) throw new IllegalArgumentException("Blank slider action");
    }
}
