/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.automation.navigation;

import combatant.client.runtime.time.MonotonicClock;
import combatant.client.util.schematic.walk.LevelWalkTerrain;
import combatant.client.util.schematic.walk.RouteFollower;
import combatant.client.util.schematic.walk.TerrainCache;
import combatant.client.util.schematic.walk.WalkPathfinder;
import combatant.client.util.schematic.walk.WalkTerrain;
import combatant.client.util.world.observation.ClientWorldView;

/**
 * Walk navigation: detached A* for supported client terrain, sliced live fallback, then {@link RouteFollower}
 * steering. While planning the player stands still. Goals that are not a standable cell (a solid block to reach,
 * a spot within a radius) are planned to the closest reachable cell and judged by the request's own predicate.
 */
final class WalkNavigationHandle extends AbstractNavigationHandle {

    /** Search time per tick; a few hundred expansions. */
    static final long PLAN_BUDGET_NANOS = 1_500_000L;
    static final int MAX_NODES = 60_000;
    /** Detached classification payload budget per navigation; exhaustion selects the live fallback. */
    private static final int PLAN_SNAPSHOT_BYTES = 8 * 1024 * 1024;
    /** Ticks without progress after which the route follower gives up its escapes. */
    static final int STUCK_TIMEOUT = 40;
    static final int MAX_REPLANS = 8;

    private final WalkTerrain live;
    private final TerrainCache cache;
    private final WalkPathfinder.Search search;
    private final RouteFollower follower = new RouteFollower();
    private final long goalCell;
    private boolean planning;
    private WorldWalkPlan detached;
    private long planStart;
    private long worldEpoch = -1;
    private int detachedExpanded;
    private boolean usedDetached;
    private boolean partialRoute;
    private int replans;
    private double remaining = Double.NaN;

    WalkNavigationHandle(NavigationRequest request, WalkTerrain live) {
        super(request);
        this.live = live;
        this.cache = new TerrainCache(live);
        this.search = new WalkPathfinder.Search(cache);
        this.goalCell = WalkTerrain.pack(request.x(), request.y(), request.z());
    }

    @Override
    protected void step(PlayerSample p) {
        if (live instanceof LevelWalkTerrain) {
            var view = ClientWorldView.current();
            if (view == null || worldEpoch != -1 && worldEpoch != view.worldEpoch()) {
                fail(NavigationFailure.UNAVAILABLE, "world changed");
                return;
            }
            worldEpoch = view.worldEpoch();
        }
        if (request.satisfiedBy(p.x, p.y, p.z, p.eyeHeight)) {
            succeed();
            return;
        }
        remaining = follower.active()
                ? follower.remaining(p.x, p.z)
                : Math.hypot(request.x() + 0.5 - p.x, request.z() + 0.5 - p.z);
        long feet = feetCell(p);
        if (!planning && !follower.active()) beginPlan(feet);
        if (planning) {
            advancePlan(feet);
            if (planning || isDone()) return;
        }
        follow(p, feet);
    }

    private void beginPlan(long feet) {
        closeDetached();
        planning = true;
        planStart = feet;
        detachedExpanded = 0;
        detached = live instanceof LevelWalkTerrain level ? WorldWalkPlan.start(level, feet, goalCell,
                request.options().maxDrop(), MAX_NODES, request.kind() != NavigationRequest.GoalKind.BLOCK,
                PLAN_SNAPSHOT_BYTES) : null;
        usedDetached = detached != null;
        if (detached == null) startLivePlan(feet);
    }

    private void startLivePlan(long feet) {
        closeDetached();
        usedDetached = false;
        cache.clear();
        search.startPath(feet, goalCell, request.options().maxDrop(), MAX_NODES, null);
    }

    private void advancePlan(long feet) {
        long[] path;
        WalkTerrain routeTerrain = cache;
        if (detached != null) {
            if (feet != planStart) {
                startLivePlan(feet);
                return;
            }
            var progress = detached.advance(MonotonicClock.nowNanos() + PLAN_BUDGET_NANOS);
            detachedExpanded = progress.expanded();
            if (progress.status() == WorldWalkPlan.Status.PENDING) return;
            if (progress.status() == WorldWalkPlan.Status.FALLBACK) {
                startLivePlan(feet);
                return;
            }
            path = progress.path();
            partialRoute = progress.partial();
            cache.clear();
            routeTerrain = detached.commitTerrain(cache);
        } else {
            if (search.step(MonotonicClock.nowNanos() + PLAN_BUDGET_NANOS) == WalkPathfinder.Search.RUNNING) return;
            if (search.status() == WalkPathfinder.Search.FOUND) {
                path = search.path();
                partialRoute = false;
            } else {
                path = request.kind() == NavigationRequest.GoalKind.BLOCK ? null : search.partialPath();
                partialRoute = true;
            }
        }
        planning = false;
        try {
            if (path == null || path.length < 2) {
                fail(NavigationFailure.NO_PATH, "no route after " + expandedNodes() + " nodes");
                return;
            }
            if (!request.options().allowJump() && requiresJump(path, usedDetached ? routeTerrain : live)) {
                fail(NavigationFailure.NO_PATH, "route needs a jump");
                return;
            }
            if (follower.active()) follower.restart(routeTerrain, path);
            else follower.start(routeTerrain, path, request.options().maxDrop());
        } finally {
            closeDetached();
        }
    }

    private void follow(PlayerSample p, long feet) {
        RouteFollower.Action action = follower.tick(live, p.x, p.y, p.z, p.vx, p.vz, p.onGround,
                p.horizontalCollision, STUCK_TIMEOUT);
        switch (action) {
            case FOLLOW -> {
                NavigationRequest.Options options = request.options();
                intent.steer = !follower.coast();
                intent.aimX = follower.aimX();
                intent.aimZ = follower.aimZ();
                intent.jump = follower.jump() && p.onGround && options.allowJump() || follower.climb();
                intent.sprint = options.allowSprint() && follower.sprint();
            }
            case ARRIVED -> {
                if (request.satisfiedBy(p.x, p.y, p.z, p.eyeHeight)) succeed();
                else if (partialRoute) fail(NavigationFailure.NO_PATH, "closest reachable point is outside the goal");
                else replan(feet);
            }
            case REPLAN -> replan(feet);
            case ABORT -> fail(NavigationFailure.STUCK, "route follower gave up");
        }
    }

    private void replan(long feet) {
        if (++replans > MAX_REPLANS) {
            fail(NavigationFailure.STUCK, "replanned " + MAX_REPLANS + " times");
            return;
        }
        beginPlan(feet);
    }

    /** A step that cannot be walked: a gap to cross, or a rise onto something that is not a half block. */
    private static boolean requiresJump(long[] path, WalkTerrain terrain) {
        for (int i = 1; i < path.length; i++) {
            int ax = WalkTerrain.unpackX(path[i - 1]), ay = WalkTerrain.unpackY(path[i - 1]), az = WalkTerrain.unpackZ(path[i - 1]);
            int bx = WalkTerrain.unpackX(path[i]), by = WalkTerrain.unpackY(path[i]), bz = WalkTerrain.unpackZ(path[i]);
            if (Math.max(Math.abs(bx - ax), Math.abs(bz - az)) > 1) return true;
            if (by <= ay) continue;
            boolean climbing = terrain.cell(ax, ay, az) == WalkTerrain.CLIMB || terrain.cell(bx, by, bz) == WalkTerrain.CLIMB;
            boolean halfBlock = terrain.cell(bx, by - 1, bz) == WalkTerrain.STEP || terrain.cell(bx, by, bz) == WalkTerrain.RAISED;
            if (!climbing && !halfBlock) return true;
        }
        return false;
    }

    private static long feetCell(PlayerSample p) {
        return WalkTerrain.pack((int) Math.floor(p.x), (int) Math.floor(p.y + 0.5), (int) Math.floor(p.z));
    }

    @Override
    public boolean drivesPlayer() {
        return false;
    }

    @Override
    public double remainingDistance() {
        return remaining;
    }

    @Override
    public int expandedNodes() {
        return usedDetached ? detachedExpanded : search.expanded();
    }

    @Override
    protected void onFinished(NavigationResult result) {
        closeDetached();
        follower.stop();
    }

    private void closeDetached() {
        if (detached == null) return;
        detached.close();
        detached = null;
    }

}
