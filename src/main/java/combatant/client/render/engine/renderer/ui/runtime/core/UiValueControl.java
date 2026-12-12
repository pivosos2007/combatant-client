/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

/** A controlled value presentation; its snapshot does not confer write authority. */
@FunctionalInterface
public interface UiValueControl<T, S extends UiValueControl.Snapshot<T>> extends UiControl<S> {
    interface Snapshot<T> extends UiControl.Snapshot {
        T value();
        boolean readOnly();
    }

    /** Values must remain stable throughout rendering. Nullability belongs to the control family. */
    record State<T>(T value, boolean disabled, boolean readOnly, boolean reducedMotion) implements Snapshot<T> { }
}
