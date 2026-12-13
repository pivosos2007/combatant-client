/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.geometry;

/** Immutable centerline source for the shared path compiler. Describe exactly one path.
 * The envelope contains the unflattened curve, not stroke thickness or AA fringe.
 */
public interface UiPathSource extends UiShape {
    void describePath(Sink sink);

    default UiRect centerlineEnvelope() { return bounds(); }

    interface Sink {
        void polyline(UiPointSequence points, boolean closed);
        void spline(UiPointSequence points, boolean closed);
        void cubicBezier(UiPointSequence points);
    }
}
