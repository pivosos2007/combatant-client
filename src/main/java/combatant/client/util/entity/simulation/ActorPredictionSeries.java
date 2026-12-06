/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.entity.simulation;

import combatant.client.util.world.observation.WorldBlockQueries.RegionDependencies;
import combatant.client.util.world.observation.WorldCollisionQueries.UnknownReason;

import java.util.ArrayList;
import java.util.List;

/** Client-thread incremental prediction. Stale or incomplete steps cannot be published as samples. */
public final class ActorPredictionSeries<S> {
    public enum Status { COMPLETE, UNKNOWN_WORLD, STALE }

    public record Result<S>(Status status, int requestedTicks, int availableTicks, UnknownReason reason, S snapshot) {
        public boolean complete() { return status == Status.COMPLETE; }
    }

    public interface Stepper<S> {
        boolean current();
        boolean scopeCurrent();
        RegionDependencies dependencies();
        void tick();
        S snapshot();
    }

    private Stepper<S> simulator;
    private final List<S> snapshots = new ArrayList<>();
    private UnknownReason terminalReason = UnknownReason.NONE;

    public ActorPredictionSeries(Stepper<S> simulator) {
        this.simulator = simulator;
        snapshots.add(simulator.snapshot());
    }

    public Result<S> predictionAt(int ticks) {
        Status status = ensurePrediction(ticks);
        return new Result<>(status, ticks, snapshots.size() - 1,
                status == Status.UNKNOWN_WORLD ? terminalReason : UnknownReason.NONE,
                status == Status.COMPLETE ? snapshots.get(ticks) : null);
    }

    public S getSnapshotAt(int ticks) {
        return ensurePrediction(ticks) == Status.COMPLETE ? snapshots.get(ticks) : null;
    }

    private Status ensurePrediction(int ticks) {
        if (ticks < 0) throw new IllegalArgumentException("Negative prediction horizon");
        if (!current()) {
            invalidate();
            return Status.STALE;
        }
        if (ticks < snapshots.size()) return Status.COMPLETE;
        if (terminalReason != UnknownReason.NONE) return Status.UNKNOWN_WORLD;

        int committed = snapshots.size();
        var active = simulator;
        while (snapshots.size() <= ticks && terminalReason == UnknownReason.NONE) {
            try {
                active.tick();
            } catch (ActorSimulationWorld.Unavailable failure) {
                terminalReason = failure.reason();
                break;
            }
            if (simulator != active || !active.scopeCurrent()) return discardUncommitted(committed);
            snapshots.add(active.snapshot());
        }
        if (!current()) return discardUncommitted(committed);
        return ticks < snapshots.size() ? Status.COMPLETE : Status.UNKNOWN_WORLD;
    }

    private Status discardUncommitted(int committed) {
        snapshots.subList(committed, snapshots.size()).clear();
        invalidate();
        return Status.STALE;
    }

    public boolean current() {
        return simulator != null && simulator.current();
    }

    public RegionDependencies blockDependencies() {
        return current() ? simulator.dependencies() : null;
    }

    public List<S> capturedSamples() {
        return List.copyOf(snapshots);
    }

    /** Releases the live query adapter; detached historical samples remain accessible. */
    public void invalidate() {
        simulator = null;
    }
}
