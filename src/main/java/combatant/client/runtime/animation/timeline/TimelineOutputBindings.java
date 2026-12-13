/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime.animation.timeline;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Objects;

/**
 * Compiled scalar leaf-to-target routing for one timeline program. Targets are local
 * dense indices, not owner handles. Higher priority layers run after lower ones;
 * an absolute contribution replaces the lower result, then additive offsets apply.
 */
public final class TimelineOutputBindings {
    public enum Mode { REPLACE, ADDITIVE, WEIGHTED }

    /** Weight is in (0, 1] for WEIGHTED and must be 1 for other modes. */
    public record Binding(int leaf, int target, int priority, Mode mode, float weight) {
        public Binding {
            Objects.requireNonNull(mode);
            if (!Float.isFinite(weight) || weight <= 0f || weight > 1f
                    || (mode != Mode.WEIGHTED && weight != 1f)) {
                throw new IllegalArgumentException("Invalid blend weight");
            }
        }
    }

    private final TimelineProgram program;
    private final int targetCount;
    private final int[] leaves, targets, priorities;
    private final byte[] modes;
    private final float[] weights;
    private static final byte REPLACE = 0, ADDITIVE = 1, WEIGHTED = 2;

    private TimelineOutputBindings(TimelineProgram program, int targetCount, Binding[] sorted) {
        this.program = program;
        this.targetCount = targetCount;
        leaves = new int[sorted.length];
        targets = new int[sorted.length];
        priorities = new int[sorted.length];
        modes = new byte[sorted.length];
        weights = new float[sorted.length];
        for (int i = 0; i < sorted.length; i++) {
            Binding b = sorted[i];
            leaves[i] = b.leaf();
            targets[i] = b.target();
            priorities[i] = b.priority();
            modes[i] = switch (b.mode()) {
                case REPLACE -> REPLACE;
                case ADDITIVE -> ADDITIVE;
                case WEIGHTED -> WEIGHTED;
            };
            weights[i] = b.weight();
        }
    }

    /**
     * Each leaf may route to at most one target. At one target/priority layer,
     * REPLACE and WEIGHTED are mutually exclusive; either may coexist with ADDITIVE.
     * Equal-priority REPLACE ties are resolved by the last contributing leaf in
     * timeline declaration order, independent of binding input order.
     */
    public static TimelineOutputBindings compile(TimelineProgram program, int targetCount, Binding... bindings) {
        Objects.requireNonNull(program);
        Objects.requireNonNull(bindings);
        if (targetCount < 0 || targetCount > TimelineProgram.MAX_LEAVES || bindings.length > program.leafCount()) {
            throw new IllegalArgumentException("Invalid binding capacity");
        }
        boolean[] used = new boolean[program.leafCount()];
        Binding[] sorted = bindings.clone();
        for (Binding b : sorted) {
            Objects.requireNonNull(b);
            if (b.leaf() < 0 || b.leaf() >= used.length || b.target() < 0 || b.target() >= targetCount
                    || used[b.leaf()]) throw new IllegalArgumentException("Invalid or duplicate leaf binding");
            used[b.leaf()] = true;
        }
        Arrays.sort(sorted, Comparator.comparingInt(Binding::target).thenComparingInt(Binding::priority)
                .thenComparingInt(Binding::leaf));
        Mode absolute = null;
        for (int i = 0; i < sorted.length; i++) {
            Binding b = sorted[i];
            if (i == 0 || b.target() != sorted[i - 1].target() || b.priority() != sorted[i - 1].priority()) absolute = null;
            if (b.mode() == Mode.ADDITIVE) continue;
            if (absolute != null && absolute != b.mode()) throw new IllegalArgumentException("Mixed absolute blend modes in layer");
            absolute = b.mode();
        }
        return new TimelineOutputBindings(program, targetCount, sorted);
    }

    public int targetCount() { return targetCount; }
    public int bindingCount() { return leaves.length; }

    /** Allocates reusable scratch for one caller. Scratch must not be shared concurrently. */
    public Scratch newScratch() { return new Scratch(this); }

    public static final class Scratch {
        private final TimelineOutputBindings owner;
        private final float[] leafValues, result;
        private final long[] domains;

        private Scratch(TimelineOutputBindings owner) {
            this.owner = owner;
            leafValues = new float[owner.program.leafCount()];
            result = new float[owner.targetCount];
            domains = new long[owner.program.domainScratchSize()];
        }
    }

    /**
     * Samples and blends into output, atomically with respect to validation or sampling
     * failure. NaN denotes no contribution, including unbound targets. Base values are
     * read only for additive-only layers without a previous contribution; they must then
     * be finite. Weighted values use a normalized positive-weight average. Additive values
     * are offsets, not absolute positions. Input and output arrays may overlap.
     * Scratch must belong to this binding program and be confined to one caller.
     */
    public void sampleInto(ScalarTimeline timeline, long elapsedNanos, float[] base, int baseOffset,
                           float[] output, int outputOffset, Scratch scratch) {
        Objects.requireNonNull(timeline);
        Objects.requireNonNull(scratch);
        if (timeline.program() != program || scratch.owner != this) throw new IllegalArgumentException("Foreign timeline or scratch");
        Objects.checkFromIndexSize(baseOffset, targetCount, base.length);
        Objects.checkFromIndexSize(outputOffset, targetCount, output.length);
        timeline.sampleInto(elapsedNanos, scratch.leafValues, 0, scratch.domains);
        Arrays.fill(scratch.result, Float.NaN);
        int i = 0;
        while (i < leaves.length) {
            int target = targets[i];
            double value = Double.NaN;
            boolean contributed = false;
            while (i < leaves.length && targets[i] == target) {
                int priority = priorities[i];
                double replacement = Double.NaN, weighted = 0, weightSum = 0, delta = 0;
                boolean additive = false;
                do {
                    float sample = scratch.leafValues[leaves[i]];
                    if (!Float.isNaN(sample)) {
                        if (!Float.isFinite(sample)) throw new IllegalArgumentException("Non-finite leaf contribution");
                        switch (modes[i]) {
                            case REPLACE -> replacement = sample;
                            case ADDITIVE -> { delta += sample; additive = true; }
                            case WEIGHTED -> { weighted += (double) sample * weights[i]; weightSum += weights[i]; }
                            default -> throw new AssertionError("Invalid compiled blend mode");
                        }
                    }
                    i++;
                } while (i < leaves.length && targets[i] == target && priorities[i] == priority);
                if (!Double.isNaN(replacement) || weightSum > 0) {
                    value = weightSum > 0 ? weighted / weightSum : replacement;
                    contributed = true;
                }
                if (additive) {
                    if (!contributed) {
                        value = base[baseOffset + target];
                        if (!Double.isFinite(value)) throw new IllegalArgumentException("Missing finite additive base");
                    }
                    value += delta;
                    contributed = true;
                }
            }
            if (contributed) {
                float result = (float) value;
                if (!Float.isFinite(result)) throw new IllegalArgumentException("Blended scalar overflow");
                scratch.result[target] = result;
            }
        }
        System.arraycopy(scratch.result, 0, output, outputOffset, targetCount);
    }
}
