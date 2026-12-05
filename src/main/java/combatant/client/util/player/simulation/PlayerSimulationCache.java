/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on LiquidBounce
 * (https://github.com/CCBlueX/LiquidBounce).
 * Copyright (c) 2015-2026 CCBlueX.
 *
 * LiquidBounce portions are licensed under GPLv3-or-later.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.util.player.simulation;

import net.minecraft.client.Minecraft;
import combatant.client.util.world.observation.ClientWorldView;
import combatant.client.util.world.observation.WorldCollisionQueries.UnknownReason;
import combatant.client.util.world.observation.WorldBlockQueries.RegionDependencies;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.WorldChangeEvent;

import java.util.*;

public final class PlayerSimulationCache {

    public static final PlayerSimulationCache INSTANCE = new PlayerSimulationCache();

    private final Map<Player, SimulatedPlayerCache> otherPlayerCache = new WeakHashMap<>();
    private final Map<Player, RemotePlayerObservation> remoteObservations = new WeakHashMap<>();
    private final Map<LocalScenario, SimulatedPlayerCache> localScenarios = new HashMap<>();
    private Player localPlayer;
    private SimulatedInput localInput;
    private PlayerActorState localState;

    /** Scenario identity within one local observation/movement-input phase. */
    private record LocalScenario(SimulatedInput input, double jumpMotion) { }

    private PlayerSimulationCache() {
    }

    /** Returns null when the actor is no longer in the active client world. */
    public static SimulatedPlayerCache getSimulationForOtherPlayers(Player player) {
        ClientWorldView view = activeView(player);
        if (view == null) return null;
        RemotePlayerObservation observation = INSTANCE.remoteObservations.computeIfAbsent(player,
                ignored -> new RemotePlayerObservation());
        boolean changed = observation.update(player);
        var previous = INSTANCE.otherPlayerCache.get(player);
        if (previous != null && !changed && previous.current()) return previous;
        if (previous != null) previous.invalidate();
        var state = PlayerActorState.capture(player, view);
        var world = new PlayerSimulationWorld(player, view);
        var next = new SimulatedPlayerCache(new RemotePlayerSimulation(state, world,
                SimulatedInput.guessInput(player), observation.snapshot()));
        INSTANCE.otherPlayerCache.put(player, next);
        return next;
    }

    private static ClientWorldView activeView(Player player) {
        ClientWorldView view = ClientWorldView.current();
        return view != null && player != null && !player.isRemoved()
                && player.level() == Minecraft.getInstance().level ? view : null;
    }

    public static SimulatedPlayerCache getSimulationForLocalPlayer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return null;
        ClientWorldView view = activeView(mc.player);
        if (view == null) return null;
        INSTANCE.bindLocalPlayer(mc.player);
        return INSTANCE.localScenario(mc.player, view, INSTANCE.currentInput(mc.player), Double.NaN);
    }

    /** Refreshes the simulation input after movement handlers modify the selected movement flags. */
    public static void refreshLocalMovementPrediction(MovementInputEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || event == null) return;
        INSTANCE.captureLocalInput(mc.player, event);
    }

    /** Uses the pending movement input while predicting a forced jump. */
    public static SimulatedPlayerCache getSimulationForLocalPlayerWithForcedJump(double jumpMotion) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) return null;
        ClientWorldView view = activeView(mc.player);
        if (view == null) return null;
        INSTANCE.bindLocalPlayer(mc.player);
        double override = Double.isFinite(jumpMotion) ? jumpMotion : Double.NaN;
        return INSTANCE.localScenario(mc.player, view, INSTANCE.currentInput(mc.player).withJump(true), override);
    }

    private void bindLocalPlayer(Player player) {
        if (localPlayer != player) {
            clearLocal();
            localPlayer = player;
        }
    }

    private SimulatedInput currentInput(Player player) {
        return localInput != null ? localInput : SimulatedInput.fromPlayer(player);
    }

    private SimulatedPlayerCache localScenario(Player player, ClientWorldView view, SimulatedInput input, double jumpMotion) {
        var scenario = new LocalScenario(input, jumpMotion);
        var previous = localScenarios.get(scenario);
        if (previous != null && previous.current()) return previous;
        if (localState == null || !localState.matches(player, view)) {
            invalidateScenarios(localScenarios);
            localState = PlayerActorState.capture(player, view);
        } else if (previous != null) {
            previous.invalidate();
        }
        var next = new SimulatedPlayerCache(new LocalPlayerSimulation(localState,
                new PlayerSimulationWorld(player, view), input, jumpMotion));
        localScenarios.put(scenario, next);
        return next;
    }

    private void captureLocalInput(Player player, MovementInputEvent event) {
        bindLocalPlayer(player);
        // The input hook is an observation boundary, even when the keys are unchanged.
        invalidateLocalState();
        localInput = SimulatedInput.fromMovementEvent(event);
    }

    private static void invalidateScenarios(Map<?, SimulatedPlayerCache> scenarios) {
        for (var prediction : scenarios.values()) prediction.invalidate();
        scenarios.clear();
    }

    private void invalidateLocalState() {
        invalidateScenarios(localScenarios);
        localState = null;
    }

    private void clearLocal() {
        invalidateLocalState();
        localInput = null;
        localPlayer = null;
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        invalidateScenarios(otherPlayerCache);
        clearLocal();
        pruneRemoteObservations();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        invalidateScenarios(otherPlayerCache);
        remoteObservations.clear();
        clearLocal();
    }

    @EventHandler
    private void onMovementInput(MovementInputEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            clearLocal();
            return;
        }
        captureLocalInput(mc.player, event);
    }

    private void pruneRemoteObservations() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            remoteObservations.clear();
            return;
        }

        Iterator<Player> iterator = remoteObservations.keySet().iterator();
        while (iterator.hasNext()) {
            Player player = iterator.next();
            if (player == null || player.isRemoved() || player.level() != mc.level) {
                iterator.remove();
            }
        }
    }

    public enum PredictionStatus { COMPLETE, UNKNOWN_WORLD, STALE }

    /** COMPLETE means the requested simulated tick was produced, not that remote motion is certain. */
    public record PredictionResult(PredictionStatus status, int requestedTicks, int availableTicks,
                                   UnknownReason reason, SimulatedPlayerSnapshot snapshot) {
        public boolean complete() { return status == PredictionStatus.COMPLETE; }
    }

    public static final class SimulatedPlayerCache {
        private PlayerMovementSimulation simulator;
        private final PlayerActorState source;
        private final RemotePlayerObservation.MotionKind motionKind;
        private final List<SimulatedPlayerSnapshot> snapshots = new ArrayList<>();
        private UnknownReason terminalReason = UnknownReason.NONE;

        private SimulatedPlayerCache(PlayerMovementSimulation simulator) {
            this.simulator = simulator;
            this.source = simulator.source();
            this.motionKind = simulator.motionKind();
            this.snapshots.add(new SimulatedPlayerSnapshot(simulator.motion()));
        }

        public PlayerActorState source() {
            return source;
        }

        /** Owner-thread lookup. No sample is published for an unavailable or stale requested tick. */
        public PredictionResult predictionAt(int ticks) {
            var status = ensurePrediction(ticks);
            return new PredictionResult(status, ticks, snapshots.size() - 1,
                    status == PredictionStatus.UNKNOWN_WORLD ? terminalReason : UnknownReason.NONE,
                    status == PredictionStatus.COMPLETE ? snapshots.get(ticks) : null);
        }

        /** Nullable convenience lookup for current consumers. For termination details use predictionAt. */
        public SimulatedPlayerSnapshot getSnapshotAt(int ticks) {
            return ensurePrediction(ticks) == PredictionStatus.COMPLETE ? snapshots.get(ticks) : null;
        }

        private PredictionStatus ensurePrediction(int ticks) {
            if (ticks < 0) throw new IllegalArgumentException("Negative prediction horizon");
            if (!current()) {
                invalidate();
                return PredictionStatus.STALE;
            }
            if (ticks < snapshots.size()) return PredictionStatus.COMPLETE;
            if (terminalReason != UnknownReason.NONE) return PredictionStatus.UNKNOWN_WORLD;

            int committed = snapshots.size();
            var active = simulator;
            while (snapshots.size() <= ticks && terminalReason == UnknownReason.NONE) {
                try {
                    active.tick();
                } catch (PlayerSimulationWorld.Unavailable failure) {
                    terminalReason = failure.reason();
                    break;
                }
                if (simulator != active || !active.scopeCurrent()) return discardUncommitted(committed);
                snapshots.add(new SimulatedPlayerSnapshot(active.motion()));
            }
            if (!current()) return discardUncommitted(committed);
            return ticks < snapshots.size() ? PredictionStatus.COMPLETE : PredictionStatus.UNKNOWN_WORLD;
        }

        private PredictionStatus discardUncommitted(int committed) {
            snapshots.subList(committed, snapshots.size()).clear();
            invalidate();
            return PredictionStatus.STALE;
        }

        /** Read set of the current trajectory, including a failed terminal query. Null for stale predictions.
         * The token covers block contents only; it is not sufficient to validate actor/context state.
         */
        public RegionDependencies blockDependencies() {
            return current() ? simulator.dependencies() : null;
        }

        /** Previously captured samples, including those from an expired observation; owner-thread copy. */
        public List<SimulatedPlayerSnapshot> capturedSamples() {
            return List.copyOf(snapshots);
        }

        public boolean isRemoteFlightLike() {
            return motionKind == RemotePlayerObservation.MotionKind.SERVER_FLIGHT
                    || motionKind == RemotePlayerObservation.MotionKind.SURVIVAL_FLIGHT
                    || motionKind == RemotePlayerObservation.MotionKind.HOVER
                    || motionKind == RemotePlayerObservation.MotionKind.FROZEN_AIR;
        }

        public boolean isFrozenInAir() {
            return motionKind == RemotePlayerObservation.MotionKind.FROZEN_AIR;
        }

        private boolean current() {
            return simulator != null && simulator.current();
        }

        private void invalidate() {
            simulator = null;
        }
    }

    public record SimulatedPlayerSnapshot(PlayerActorState.Motion motion) {
        public Vec3 pos() { return motion.position(); }
        public double fallDistance() { return motion.fallDistance(); }
        public Vec3 velocity() { return motion.velocity(); }
        public boolean onGround() { return motion.onGround(); }
        public boolean clipLedged() { return motion.clipLedged(); }
    }
}
