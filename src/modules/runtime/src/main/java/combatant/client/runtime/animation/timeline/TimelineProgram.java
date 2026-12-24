/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.timeline;

import combatant.client.runtime.animation.track.ScalarTimedTrack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Objects;

/**
 * Compiled finite composition in nanoseconds. Each leaf occurrence has a separate
 * output index in declaration (depth-first) order, including reused definitions.
 * Structural groups introduce offsets; rate nodes add local time domains. Neither changes leaf fill.
 */
public final class TimelineProgram {
    public static final int MAX_DEPTH = 64;
    public static final int MAX_LEAVES = 65_536;
    public static final int MAX_MARKERS = 65_536;
    public static final int MAX_NODES = 262_144;

    private final long durationNanos;
    private final long[] starts;
    private final ScalarTimedTrack[] tracks;
    private final long[] localStarts;
    private final int[] leafDomains;
    private final TimeDomain[] domains;
    private final long[] markerTimes;
    private final int[] markerIds;

    private TimelineProgram(long durationNanos, long[] starts, ScalarTimedTrack[] tracks,
                            long[] markerTimes, int[] markerIds, long[] localStarts,
                            int[] leafDomains, TimeDomain[] domains) {
        this.durationNanos = durationNanos;
        this.starts = starts;
        this.tracks = tracks;
        this.markerTimes = markerTimes;
        this.markerIds = markerIds;
        this.localStarts = localStarts;
        this.leafDomains = leafDomains;
        this.domains = domains;
    }

    /** Compiles bounded structural expansion; rejects overflowing durations or offsets. */
    public static TimelineProgram compile(TimelineNode root) {
        var compiler = new Compiler();
        try {
            long duration = compiler.emit(Objects.requireNonNull(root), 0L, 0, 1);
            compiler.markers.sort(Comparator.comparingLong(MarkerEntry::time));
            int markerCount = compiler.markers.size();
            long[] times = new long[markerCount];
            int[] ids = new int[markerCount];
            for (int i = 0; i < markerCount; i++) {
                MarkerEntry marker = compiler.markers.get(i);
                times[i] = marker.time();
                ids[i] = marker.id();
            }
            return new TimelineProgram(duration, Arrays.copyOf(compiler.starts, compiler.size),
                    Arrays.copyOf(compiler.tracks, compiler.size), times, ids,
                    Arrays.copyOf(compiler.localStarts, compiler.size),
                    Arrays.copyOf(compiler.leafDomains, compiler.size),
                    compiler.domains.toArray(TimeDomain[]::new));
        } catch (ArithmeticException overflow) {
            throw new IllegalArgumentException("Timeline duration or offset overflow", overflow);
        }
    }

    public int markerCount() { return markerIds.length; }
    public int markerId(int marker) { return markerIds[marker]; }
    public long markerTimeNanos(int marker) { return markerTimes[marker]; }

    int lowerMarker(long time) {
        int lo = 0, hi = markerTimes.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (markerTimes[mid] < time) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    int upperMarker(long time) {
        int lo = 0, hi = markerTimes.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (markerTimes[mid] <= time) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    public long durationNanos() { return durationNanos; }
    public int leafCount() { return tracks.length; }
    /** First root position at which the leaf local origin is reached or crossed. */
    public long leafStartNanos(int leaf) { return starts[leaf]; }
    public ScalarTimedTrack leafTrack(int leaf) { return tracks[leaf]; }

    /** Samples an individual leaf at a directed root position in [0, duration]. */
    public float sampleLeaf(int leaf, long positionNanos) {
        requirePosition(positionNanos);
        return tracks[leaf].sample(domainPosition(leafDomains[leaf], positionNanos) - localStarts[leaf]);
    }

    /**
     * Writes one value per leaf; NaN denotes no contribution. Child fill applies even
     * outside the child's structural group span. On a child sampling exception the
     * output prefix may have been written; callers must not publish that partial sample.
     */
    public void sampleInto(long positionNanos, float[] output, int offset) {
        requirePosition(positionNanos);
        Objects.checkFromIndexSize(offset, tracks.length, output.length);
        for (int i = 0; i < tracks.length; i++) {
            output[offset + i] = tracks[i].sample(domainPosition(leafDomains[i], positionNanos) - localStarts[i]);
        }
    }

    /** Scratch length for bulk sampling each local domain once. Slot zero is the root. */
    public int domainScratchSize() { return domains.length; }

    /**
     * Samples domains in parent-first order into caller-owned scratch; no allocation or
     * repeated ancestor evaluation. Scratch contents are overwritten on each call.
     */
    public void sampleInto(long positionNanos, float[] output, int offset, long[] domainScratch) {
        requirePosition(positionNanos);
        Objects.checkFromIndexSize(offset, tracks.length, output.length);
        Objects.checkFromIndexSize(0, domains.length, domainScratch.length);
        domainScratch[0] = positionNanos;
        for (int i = 1; i < domains.length; i++) {
            TimeDomain domain = domains[i];
            domainScratch[i] = domain.toLocal(domainScratch[domain.parent]);
        }
        for (int i = 0; i < tracks.length; i++) {
            output[offset + i] = tracks[i].sample(domainScratch[leafDomains[i]] - localStarts[i]);
        }
    }

    private long domainPosition(int domain, long rootPosition) {
        if (domain == 0) return rootPosition;
        TimeDomain step = domains[domain];
        return step.toLocal(domainPosition(step.parent, rootPosition));
    }

    private void requirePosition(long positionNanos) {
        if (positionNanos < 0L || positionNanos > durationNanos) {
            throw new IllegalArgumentException("Position outside timeline");
        }
    }

    private record MarkerEntry(long time, int id) { }

    private record TimeDomain(int parent, long origin, int numerator, int denominator) {
        long toLocal(long parentPosition) {
            if (parentPosition < origin) return -1L;
            long elapsed = parentPosition - origin;
            long quotient = elapsed / denominator;
            long remainder = elapsed % denominator;
            long tail = remainder * numerator / denominator;
            // Every compiled leaf ends within its local long range; saturation is AFTER.
            if (quotient > (Long.MAX_VALUE - tail) / numerator) return Long.MAX_VALUE;
            return quotient * numerator + tail;
        }

        long toParent(long localPosition) {
            return Math.addExact(origin, inverseRate(localPosition, numerator, denominator));
        }
    }

    // ceil(local * denominator / numerator), with no overflowing intermediate product.
    private static long inverseRate(long local, int numerator, int denominator) {
        long quotient = local / numerator;
        long remainder = local % numerator;
        long product = remainder * denominator;
        long tail = product / numerator + (product % numerator == 0L ? 0L : 1L);
        return Math.addExact(Math.multiplyExact(quotient, (long) denominator), tail);
    }

    private static final class Compiler {
        final ArrayList<MarkerEntry> markers = new ArrayList<>();
        final ArrayList<TimeDomain> domains = new ArrayList<>();
        long[] starts = new long[16];
        long[] localStarts = new long[16];
        int[] leafDomains = new int[16];
        ScalarTimedTrack[] tracks = new ScalarTimedTrack[16];
        int size, nodes;

        Compiler() { domains.add(null); }

        private long toRoot(int domain, long time) {
            while (domain != 0) {
                TimeDomain step = domains.get(domain);
                time = step.toParent(time);
                domain = step.parent;
            }
            return time;
        }

        long emit(TimelineNode node, long start, int domain, int depth) {
            if (depth > MAX_DEPTH || ++nodes > MAX_NODES) {
                throw new IllegalArgumentException("Timeline structural limit exceeded");
            }
            long span = switch (node) {
                case TimelineNode.Track leaf -> {
                    add(start, domain, leaf.definition());
                    yield leaf.definition().timing().endNanos();
                }
                case TimelineNode.Wait wait -> wait.durationNanos();
                case TimelineNode.Marker marker -> {
                    if (markers.size() == MAX_MARKERS) throw new IllegalArgumentException("Timeline marker limit exceeded");
                    markers.add(new MarkerEntry(toRoot(domain, start), marker.id()));
                    yield 0L;
                }
                case TimelineNode.At at -> Math.addExact(at.offsetNanos(),
                        emit(at.child(), Math.addExact(start, at.offsetNanos()), domain, depth + 1));
                case TimelineNode.Group group -> emitGroup(group, start, domain, depth + 1);
                case TimelineNode.Rate rate -> {
                    int childDomain = domains.size();
                    domains.add(new TimeDomain(domain, start, rate.numerator(), rate.denominator()));
                    long childSpan = emit(rate.child(), 0L, childDomain, depth + 1);
                    yield inverseRate(childSpan, rate.numerator(), rate.denominator());
                }
            };
            Math.addExact(start, span);
            return span;
        }

        private long emitGroup(TimelineNode.Group group, long start, int domain, int depth) {
            long span = 0L;
            var children = group.children();
            for (int i = 0; i < children.size(); i++) {
                long offset = switch (group.arrangement()) {
                    case SEQUENCE -> span;
                    case PARALLEL -> 0L;
                    case STAGGER -> Math.multiplyExact(group.intervalNanos(), (long) i);
                };
                long childSpan = emit(children.get(i), Math.addExact(start, offset), domain, depth);
                span = Math.max(span, Math.addExact(offset, childSpan));
            }
            return span;
        }

        private void add(long start, int domain, ScalarTimedTrack track) {
            if (size == MAX_LEAVES) throw new IllegalArgumentException("Timeline leaf limit exceeded");
            if (size == starts.length) {
                int next = Math.min(MAX_LEAVES, size * 2);
                starts = Arrays.copyOf(starts, next);
                localStarts = Arrays.copyOf(localStarts, next);
                leafDomains = Arrays.copyOf(leafDomains, next);
                tracks = Arrays.copyOf(tracks, next);
            }
            starts[size] = toRoot(domain, start);
            localStarts[size] = start;
            leafDomains[size] = domain;
            tracks[size++] = track;
        }
    }
}
