/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.transport;

import combatant.client.runtime.animation.compiler.EasingProgram;
import combatant.client.runtime.animation.driver.ExponentialDriver;
import combatant.client.runtime.animation.driver.SpringDriver;
import combatant.client.runtime.animation.easing.EasingCurve;
import combatant.client.runtime.animation.track.*;
import combatant.client.runtime.animation.timeline.*;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;

/** Detached immutable animation definitions addressed by positive IDs within one session/table revision. */
public final class AnimationDefinitionTable {
    public static final int MAGIC = 0x46454441; // ADEF
    public static final int VERSION = 1, HEADER_BYTES = 32, RECORD_BYTES = 16;
    public static final int MAX_BYTES = 8 * 1024 * 1024, MAX_DEFINITIONS = 4096, MAX_TOTAL_KEYS = 65536;
    public static final int TWEEN = 1, KEYFRAME = 2, SPRING = 3, SMOOTHING = 4, DECAY = 5;
    public static final int RETARGET_SPRING = 6, RETARGET_SMOOTHING = 7, RETARGET_DECAY = 8;

    public static final int TIMELINE = 9;
    public static final int MAX_TOTAL_TIMELINE_NODES = 65_536, MAX_TOTAL_TIMELINE_TARGETS = 65_536;
    public static final int NODE_TRACK = 1, NODE_WAIT = 2, NODE_MARKER = 3, NODE_SEQUENCE = 4,
            NODE_PARALLEL = 5, NODE_STAGGER = 6, NODE_AT = 7, NODE_RATE = 8;
    public static final int TIMELINE_HEADER_BYTES = 48, NODE_BYTES = 16, BINDING_BYTES = 20;

    /** Compiled together so the routing and timeline always share the same program identity. */
    public static final class TimelineDefinition {
        private final ScalarTimeline timeline;
        private final TimelineOutputBindings routing;

        private TimelineDefinition(ScalarTimeline timeline, TimelineOutputBindings routing) {
            this.timeline = timeline;
            this.routing = routing;
        }
        public ScalarTimeline timeline() { return timeline; }
        public TimelineOutputBindings routing() { return routing; }
    }

    private final long session, revision;
    private final long[] ids;
    private final Object[] definitions;

    private AnimationDefinitionTable(long session, long revision, long[] ids, Object[] definitions) {
        this.session = session;
        this.revision = revision;
        this.ids = ids;
        this.definitions = definitions;
    }

    public long session() { return session; }
    public long revision() { return revision; }
    public int size() { return ids.length; }
    public ScalarPlayback playback(long id) {
        int index = Arrays.binarySearch(ids, id);
        return index >= 0 && definitions[index] instanceof ScalarPlayback playback ? playback : null;
    }
    public ScalarRetarget retarget(long id) {
        int index = Arrays.binarySearch(ids, id);
        return index >= 0 && definitions[index] instanceof ScalarRetarget retarget ? retarget : null;
    }

    public TimelineDefinition timeline(long id) {
        int index = Arrays.binarySearch(ids, id);
        return index >= 0 && definitions[index] instanceof TimelineDefinition timeline ? timeline : null;
    }

    /** Exact byte span, little-endian. No partial table is published on malformed input. */
    public static AnimationDefinitionTable decode(ByteBuffer source, long expectedSession) {
        ByteBuffer b = Objects.requireNonNull(source).slice().order(ByteOrder.LITTLE_ENDIAN);
        if (expectedSession <= 0 || b.remaining() < HEADER_BYTES || b.remaining() > MAX_BYTES
                || b.getInt() != MAGIC || b.getShort() != VERSION || b.getShort() != 0)
            throw invalid("header");
        int count = b.getInt(), words = b.getInt();
        long session = b.getLong(), revision = b.getLong();
        if (session != expectedSession || revision <= 0 || count < 0 || count > MAX_DEFINITIONS
                || words < 2 || words > EasingProgram.MAX_WORDS || words * 4 > b.remaining()
                || count * RECORD_BYTES > b.remaining() - words * 4) throw invalid("table bounds");
        int[] easingWords = new int[words];
        for (int i = 0; i < words; i++) easingWords[i] = b.getInt();
        EasingProgram easings = EasingProgram.decode(easingWords);
        long[] ids = new long[count];
        Object[] definitions = new Object[count];
        int keysRemaining = MAX_TOTAL_KEYS;
        int nodesRemaining = MAX_TOTAL_TIMELINE_NODES, targetsRemaining = MAX_TOTAL_TIMELINE_TARGETS;
        long previous = 0;
        for (int i = 0; i < count; i++) {
            if (b.remaining() < RECORD_BYTES) throw invalid("record header");
            long id = b.getLong();
            int opcode = b.getInt(), length = b.getInt();
            if (id <= previous || length < 0 || length > b.remaining()) throw invalid("record bounds/order");
            previous = ids[i] = id;
            ByteBuffer p = b.slice(b.position(), length).order(ByteOrder.LITTLE_ENDIAN);
            b.position(b.position() + length);
            if (opcode == KEYFRAME) {
                if (length < 40) throw invalid("keyframe header");
                int keys = p.getInt(32);
                if (keys < 1 || keys > keysRemaining || length != 40 + keys * 32)
                    throw invalid("keyframe budget");
                keysRemaining -= keys;
                definitions[i] = keyframe(p, easings, keys);
            } else if (opcode == TIMELINE) {
                if (length < TIMELINE_HEADER_BYTES) throw invalid("timeline header");
                int nodes = p.getInt(32), targets = p.getInt(36), bindings = p.getInt(40);
                if (nodes < 1 || nodes > nodesRemaining || targets < 0 || targets > targetsRemaining
                        || bindings < 0 || bindings > nodes || bindings > TimelineProgram.MAX_LEAVES
                        || length != TIMELINE_HEADER_BYTES + nodes * NODE_BYTES + bindings * BINDING_BYTES)
                    throw invalid("timeline budget/length");
                nodesRemaining -= nodes;
                targetsRemaining -= targets;
                definitions[i] = timeline(p, ids, definitions, i, nodes, targets, bindings);
            } else {
                definitions[i] = fixed(p, opcode, easings);
            }
            if (p.hasRemaining()) throw invalid("record trailing bytes");
        }
        if (b.hasRemaining()) throw invalid("table trailing bytes");
        return new AnimationDefinitionTable(session, revision, ids, definitions);
    }

    private static TimelineDefinition timeline(ByteBuffer p, long[] ids, Object[] definitions, int record,
                                               int nodes, int targets, int bindings) {
        PlaybackTiming timing = timing(p);
        if (p.getInt() != nodes || p.getInt() != targets || p.getInt() != bindings || p.getInt() != 0)
            throw invalid("timeline header");
        ByteBuffer tree = p.slice(p.position(), nodes * NODE_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        p.position(p.position() + nodes * NODE_BYTES);
        TimelineProgram program = TimelineProgram.compile(readNode(tree, ids, definitions, record, 1));
        if (tree.hasRemaining()) throw invalid("unattached timeline nodes");
        ScalarTimeline timeline = new ScalarTimeline(program, timing);
        var routes = new TimelineOutputBindings.Binding[bindings];
        for (int i = 0; i < bindings; i++) {
            int leaf = p.getInt(), target = p.getInt(), priority = p.getInt();
            var mode = switch (p.getInt()) {
                case 1 -> TimelineOutputBindings.Mode.REPLACE;
                case 2 -> TimelineOutputBindings.Mode.ADDITIVE;
                case 3 -> TimelineOutputBindings.Mode.WEIGHTED;
                default -> throw invalid("timeline blend mode");
            };
            routes[i] = new TimelineOutputBindings.Binding(leaf, target, priority, mode, p.getFloat());
        }
        return new TimelineDefinition(timeline, TimelineOutputBindings.compile(program, targets, routes));
    }

    /** Preorder tree encoding; references are restricted to earlier finite timed records. */
    private static TimelineNode readNode(ByteBuffer tree, long[] ids, Object[] definitions, int record, int depth) {
        if (depth > TimelineProgram.MAX_DEPTH || tree.remaining() < NODE_BYTES)
            throw invalid("timeline depth or missing child");
        int opcode = tree.getInt(), arg = tree.getInt();
        long value = tree.getLong();
        return switch (opcode) {
            case NODE_TRACK -> {
                if (arg != 0 || value <= 0) throw invalid("timeline track reference");
                int index = Arrays.binarySearch(ids, 0, record, value);
                if (index < 0 || !(definitions[index] instanceof ScalarPlayback.Timed timed)
                        || timed.definition().timing().infinite()) throw invalid("timeline track reference");
                yield TimelineNode.track(timed.definition());
            }
            case NODE_WAIT -> {
                if (arg != 0) throw invalid("timeline wait reserved");
                yield TimelineNode.waitFor(value);
            }
            case NODE_MARKER -> {
                if (value != 0) throw invalid("timeline marker reserved");
                yield TimelineNode.marker(arg);
            }
            case NODE_SEQUENCE, NODE_PARALLEL, NODE_STAGGER -> {
                if (arg < 0 || arg > tree.remaining() / NODE_BYTES
                        || (opcode != NODE_STAGGER && value != 0) || value < 0)
                    throw invalid("timeline group bounds");
                var arrangement = switch (opcode) {
                    case NODE_SEQUENCE -> TimelineNode.Arrangement.SEQUENCE;
                    case NODE_PARALLEL -> TimelineNode.Arrangement.PARALLEL;
                    default -> TimelineNode.Arrangement.STAGGER;
                };
                // Grow only as children are consumed: malformed nested arities must not multiply allocation.
                var children = new ArrayList<TimelineNode>();
                for (int i = 0; i < arg; i++) children.add(readNode(tree, ids, definitions, record, depth + 1));
                yield new TimelineNode.Group(arrangement, value, children);
            }
            case NODE_AT -> {
                if (arg != 0 || value < 0) throw invalid("timeline offset");
                yield TimelineNode.at(value, readNode(tree, ids, definitions, record, depth + 1));
            }
            case NODE_RATE -> {
                if (arg <= 0 || value <= 0 || value > Integer.MAX_VALUE) throw invalid("timeline rate");
                yield TimelineNode.rate(arg, (int) value, readNode(tree, ids, definitions, record, depth + 1));
            }
            default -> throw invalid("timeline node opcode");
        };
    }

    private static Object fixed(ByteBuffer p, int opcode, EasingProgram easings) {
        int expected = switch (opcode) {
            case TWEEN -> 44;
            case SPRING -> 56;
            case SMOOTHING, DECAY, RETARGET_SPRING -> 40;
            case RETARGET_SMOOTHING -> 32;
            case RETARGET_DECAY -> 24;
            default -> throw invalid("definition opcode");
        };
        if (p.remaining() != expected) throw invalid("definition length");
        return switch (opcode) {
            case TWEEN -> {
                PlaybackTiming timing = timing(p);
                yield new ScalarPlayback.Timed(new ScalarTween(p.getFloat(), p.getFloat(), timing,
                        easing(easings, p.getInt())));
            }
            case SPRING -> new ScalarPlayback.Spring(new ScalarSpring(spring(p), p.getDouble(), p.getDouble(),
                    p.getDouble()), p.getDouble(), p.getDouble());
            case SMOOTHING -> new ScalarPlayback.Exponential(ScalarExponential.smoothing(exponential(p),
                    p.getDouble(), p.getDouble()), p.getDouble(), p.getDouble());
            case DECAY -> new ScalarPlayback.Exponential(ScalarExponential.decay(exponential(p),
                    p.getDouble(), p.getDouble()), p.getDouble(), p.getDouble());
            case RETARGET_SPRING -> new ScalarRetarget.Spring(spring(p), p.getDouble(), p.getDouble(), p.getDouble());
            case RETARGET_SMOOTHING -> new ScalarRetarget.Smoothing(exponential(p), p.getDouble(), p.getDouble(), p.getDouble());
            case RETARGET_DECAY -> new ScalarRetarget.Decay(exponential(p), p.getDouble(), p.getDouble());
            default -> throw invalid("definition opcode");
        };
    }

    private static ScalarPlayback keyframe(ByteBuffer p, EasingProgram easings, int keys) {
        PlaybackTiming timing = timing(p);
        if (p.getInt() != keys || p.getInt() != 0) throw invalid("keyframe header");
        long[] times = new long[keys];
        float[] values = new float[keys], incoming = new float[keys], outgoing = new float[keys];
        ScalarKeyframeClip.Mode[] modes = new ScalarKeyframeClip.Mode[keys - 1];
        EasingCurve[] curves = new EasingCurve[keys - 1];
        for (int i = 0; i < keys; i++) {
            times[i] = p.getLong(); values[i] = p.getFloat(); incoming[i] = p.getFloat(); outgoing[i] = p.getFloat();
            int mode = p.getInt(), curve = p.getInt();
            if (p.getInt() != 0) throw invalid("keyframe reserved");
            if (i == keys - 1) {
                if (mode != 0 || curve != -1) throw invalid("last key segment");
            } else {
                modes[i] = switch (mode) {
                    case 1 -> ScalarKeyframeClip.Mode.STEP;
                    case 2 -> ScalarKeyframeClip.Mode.LINEAR;
                    case 3 -> ScalarKeyframeClip.Mode.CUBIC_HERMITE;
                    default -> throw invalid("segment mode");
                };
                curves[i] = easing(easings, curve);
            }
        }
        return new ScalarPlayback.Timed(new ScalarKeyframe(
                new ScalarKeyframeClip(times, values, modes, curves, incoming, outgoing), timing));
    }

    private static PlaybackTiming timing(ByteBuffer p) {
        long delay = p.getLong(), duration = p.getLong(), iterations = p.getLong();
        var direction = switch (p.getInt()) {
            case 1 -> PlaybackTiming.Direction.NORMAL;
            case 2 -> PlaybackTiming.Direction.REVERSE;
            case 3 -> PlaybackTiming.Direction.ALTERNATE;
            case 4 -> PlaybackTiming.Direction.ALTERNATE_REVERSE;
            default -> throw invalid("timing direction");
        };
        var fill = switch (p.getInt()) {
            case 1 -> PlaybackTiming.Fill.NONE;
            case 2 -> PlaybackTiming.Fill.BACKWARDS;
            case 3 -> PlaybackTiming.Fill.FORWARDS;
            case 4 -> PlaybackTiming.Fill.BOTH;
            default -> throw invalid("timing fill");
        };
        return new PlaybackTiming(delay, duration, iterations, direction, fill);
    }

    private static EasingCurve easing(EasingProgram easings, int index) {
        if (index < 0 || index >= easings.size()) throw invalid("easing index");
        return easings.curve(index);
    }
    private static SpringDriver spring(ByteBuffer p) { return new SpringDriver(p.getDouble(), p.getDouble()); }
    private static ExponentialDriver exponential(ByteBuffer p) { return new ExponentialDriver(p.getDouble()); }
    private static IllegalArgumentException invalid(String reason) {
        return new IllegalArgumentException("Invalid animation definition packet: " + reason);
    }
}
