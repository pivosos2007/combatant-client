/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.track;

/** Immutable scalar playback with finite or repeating analytic timing. */
public sealed interface ScalarTimedTrack permits ScalarTween, ScalarKeyframe {
    PlaybackTiming timing();
    /** Samples relative time; NaN denotes an absent contribution. */
    float sample(long elapsedNanos);
    /** Last directed endpoint, independently of fill. */
    float terminalValue();
}
