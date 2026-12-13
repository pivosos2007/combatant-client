/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.timeline;

import combatant.client.runtime.animation.track.PlaybackTiming;

/** Marker crossing is independent of sampling and uses exact integer elapsed time. */
final class TimelineMarkerTraversal {
    private TimelineMarkerTraversal() { }

    static int collect(ScalarTimeline timeline, long previous, long current, TimelineMarkerBuffer output) {
        if (previous == current || timeline.program().markerCount() == 0) {
            output.clear();
            return 0;
        }
        boolean forward = current > previous;
        long low = forward ? previous + 1 : current;
        long high = forward ? current : previous - 1;
        PlaybackTiming timing = timeline.timing();
        low = Math.max(low, timing.delayNanos());
        if (!timing.infinite()) high = Math.min(high, timing.endNanos());
        if (low > high) {
            output.clear();
            return 0;
        }
        // Preflight bounds the work by capacity, and leaves the old batch untouched on overflow.
        int count = traverse(timeline, low, high, forward, output, false);
        traverse(timeline, low, high, forward, output, true);
        output.publish(count);
        return count;
    }

    private static int traverse(ScalarTimeline timeline, long low, long high, boolean forward,
                                TimelineMarkerBuffer output, boolean write) {
        PlaybackTiming timing = timeline.timing();
        TimelineProgram program = timeline.program();
        long duration = timing.durationNanos();
        long delay = timing.delayNanos();
        long first = 0L, last;
        if (duration == 0L) {
            last = timing.iterations() - 1;
            if (timing.iterations() > output.capacity() / program.markerCount()) throw capacityExceeded();
        } else {
            long lowerActive = low - delay;
            first = lowerActive / duration;
            // Include the preceding iteration's endpoint at an exact shared boundary.
            if (first > 0 && lowerActive % duration == 0) first--;
            last = (high - delay) / duration;
            if (!timing.infinite()) last = Math.min(last, timing.iterations() - 1);
            if (first > last) return 0;
        }
        int count = 0;
        long iteration = forward ? first : last;
        long end = forward ? last : first;
        while (true) {
            long start = delay + iteration * duration;
            long from = Math.max(0L, low - start);
            long to = Math.min(duration, high - start);
            if (from <= to) {
                boolean reversed = timing.isReversed(iteration);
                long localLow = reversed ? duration - to : from;
                long localHigh = reversed ? duration - from : to;
                int begin = program.lowerMarker(localLow);
                int limit = program.upperMarker(localHigh);
                int length = limit - begin;
                if (length > output.capacity() - count) throw capacityExceeded();
                if (write) {
                    boolean ascending = forward != reversed;
                    for (int j = 0; j < length; j++) {
                        int index = ascending ? begin + j : limit - 1 - j;
                        long position = program.markerTimeNanos(index);
                        long eventTime = start + (reversed ? duration - position : position);
                        output.write(count + j, program.markerId(index), index, iteration, eventTime);
                    }
                }
                count += length;
            }
            if (iteration == end) return count;
            iteration += forward ? 1L : -1L;
        }
    }

    private static IllegalArgumentException capacityExceeded() {
        return new IllegalArgumentException("Marker crossing batch exceeds capacity");
    }
}
