/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.maplink.runtime;

import combatant.client.config.subsystem.MapLinkConfig;
import combatant.client.events.EventHandler;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.task.TaskScope;
import combatant.client.runtime.time.MonotonicClock;
import combatant.client.events.impl.GameTickEvent;
import combatant.client.util.logging.DebugLog;
import combatant.client.features.maplink.connection.MapLinkConnection;
import combatant.client.features.maplink.connection.MapLinkConnectionFactory;
import combatant.client.features.maplink.model.MapLinkFetchContext;
import combatant.client.features.maplink.model.MapLinkFetchResult;
import combatant.client.features.maplink.model.MapLinkObservation;
import combatant.client.features.maplink.model.MapLinkProfile;
import combatant.client.features.maplink.model.MapLinkProfileState;
import combatant.client.features.maplink.model.MapLinkProfileStatus;
import combatant.client.features.maplink.model.MapLinkRawPlayer;
import combatant.client.features.maplink.model.MapLinkSnapshot;
import combatant.client.features.maplink.net.MapLinkHttpClient;
import combatant.client.features.maplink.net.MapLinkHttpException;
import combatant.client.features.maplink.net.MapLinkParseException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/** Owns MapLink provider scheduling and immutable snapshot publication. */
public final class MapLinkRuntime {
    private static final MapLinkRuntime INSTANCE = new MapLinkRuntime();

    private final MapLinkConfig config = MapLinkConfig.get();
    private MapLinkHttpClient http;
    private ThreadPoolExecutor worker;
    private TaskScope tasks;
    private OwnerScope owner;
    private final Object lock = new Object();
    private final Map<String, ProfileRuntime> runtimes = new LinkedHashMap<>();
    private final AtomicReference<MapLinkSnapshot> published = new AtomicReference<>(MapLinkSnapshot.empty());
    private final AtomicLong generation = new AtomicLong();
    private volatile String activeServer = "";
    private MapLinkProfile legacyProfileFallback;
    private Object activeConnection;
    private Object activeLevel;
    private Object activePlayer;

    private MapLinkRuntime() {
    }

    public static MapLinkRuntime get() {
        return INSTANCE;
    }

    public MapLinkSnapshot snapshot() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.isSameThread()) {
            synchronized (lock) {
                if (activeConnection != null && (!config.enabled() || !sessionCurrent(mc, serverAddress(mc)))) {
                    resetForNoServer();
                }
            }
        }
        return published.get();
    }

    @EventHandler
    private void onGameTick(GameTickEvent event) {
        touch(Minecraft.getInstance(), null);
    }

    void start(OwnerScope owner) {
        owner.requireOpen();
        if (worker != null) throw new IllegalStateException("MapLink already started");
        this.owner = owner;
        owner.own(this::shutdown);
        http = new MapLinkHttpClient(config);
        tasks = owner.tasks(1);
        worker = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(1), runnable -> {
                    Thread thread = new Thread(runnable, "Combatant-MapLink");
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    public void shutdown() {
        synchronized (lock) {
            resetForNoServer();
            if (tasks != null) tasks.close();
            if (worker != null) worker.shutdownNow();
            if (http != null) http.shutdownNow();
            tasks = null;
            worker = null;
            owner = null;
            http = null;
        }
    }

    /** Uses the fallback profile only when no persisted profile matches the current server. */
    public MapLinkSnapshot touch(Minecraft mc, MapLinkProfile legacyFallback) {
        if (mc == null || !mc.isSameThread()) return published.get();
        synchronized (lock) {
            if (owner == null || !owner.isActive()) return published.get();
            if (!config.enabled() || mc.getConnection() == null || mc.level == null
                    || mc.hasSingleplayerServer() || mc.getCurrentServer() == null || mc.player == null) {
                resetForNoServer();
                return published.get();
            }
            String address = serverAddress(mc);
            if (address.isBlank()) {
                resetForNoServer();
                return published.get();
            }
            boolean changed = false;
            if (!sessionCurrent(mc, address)) {
                resetForNoServer();
                activeServer = address;
                activeConnection = mc.getConnection();
                activeLevel = mc.level;
                activePlayer = mc.player;
                changed = true;
            }
            if (legacyFallback != null) legacyProfileFallback = legacyFallback;
            List<MapLinkProfile> profiles = matchingProfiles(address, legacyProfileFallback);
            changed |= reconcileProfiles(profiles);
            long now = MonotonicClock.nowNanos();
            ProfileRuntime selected = null;
            boolean pending = false;
            for (MapLinkProfile profile : profiles) {
                ProfileRuntime runtime = runtimes.get(profile.id());
                if (runtime == null) {
                    runtime = new ProfileRuntime(profile);
                    runtimes.put(profile.id(), runtime);
                    changed = true;
                }
                if (runtime.pending != null && !runtime.pending.isCurrent()) {
                    runtime.pending = null;
                    runtime.connection = null;
                    runtime.nextAttemptNanos = now + TimeUnit.MILLISECONDS.toNanos(config.maxBackoffMs());
                    runtime.state = new MapLinkProfileState(profile.id(), MapLinkProfileStatus.HTTP_ERROR,
                            runtime.state.lastAttemptMs(), runtime.lastSuccessMs, "Provider task failed or cancelled",
                            runtime.observations.size(), runtime.providerWorlds, config.maxBackoffMs(), runtime.failures);
                    changed = true;
                }
                if (runtime.pending != null) {
                    pending = true;
                    continue;
                }
                if (runtime.attempted && !MonotonicClock.reached(now, runtime.nextAttemptNanos)) continue;
                if (selected == null || (!runtime.attempted && selected.attempted)
                        || (runtime.attempted && selected.attempted
                        && now - runtime.nextAttemptNanos > now - selected.nextAttemptNanos)) {
                    selected = runtime;
                }
            }
            if (!pending && selected != null && tasks.inFlight() == 0) {
                // The online-player table is needed only for a request that actually starts.
                Capture capture = capture(mc);
                if (capture != null) changed |= schedule(selected, capture);
            }
            changed |= markStaleLocked(now);
            if (changed) publishLocked(System.currentTimeMillis());
            return published.get();
        }
    }

    public List<MapLinkObservation> observationsForServer(String serverAddress) {
        synchronized (lock) {
            if (serverAddress == null || !activeServer.equalsIgnoreCase(serverAddress.trim())) return List.of();
            return published.get().observations();
        }
    }

    private boolean sessionCurrent(Minecraft mc, String address) {
        return activeConnection != null && activeConnection == mc.getConnection()
                && activeLevel == mc.level && activePlayer == mc.player && activeServer.equalsIgnoreCase(address);
    }

    private boolean schedule(ProfileRuntime runtime, Capture capture) {
        MapLinkProfile profile = runtime.profile;
        MapLinkConnection requestConnection = runtime.connection;
        MapLinkHttpClient requestHttp = http;
        requestHttp.setRequestTimeoutMs(config.requestTimeoutMs());
        Map<String, String> mappings = new LinkedHashMap<>(runtime.worldMappings);
        long attempt = System.currentTimeMillis();
        try {
            runtime.pending = tasks.submit(worker, task -> refreshProfile(task, runtime, profile,
                    capture, requestConnection, requestHttp, mappings, attempt));
        } catch (RejectedExecutionException busy) {
            return false;
        }
        runtime.attempted = true;
        runtime.state = new MapLinkProfileState(profile.id(), MapLinkProfileStatus.CONNECTING,
                attempt, runtime.lastSuccessMs, "", runtime.observations.size(), runtime.providerWorlds,
                runtime.cadenceMs, runtime.failures);
        return true;
    }

    private void refreshProfile(TaskScope.Task task, ProfileRuntime runtime, MapLinkProfile profile,
                                Capture capture, MapLinkConnection connection, MapLinkHttpClient requestHttp,
                                Map<String, String> mappings, long attempt) {
        RefreshOutcome outcome;
        try {
            task.checkCancelled();
            if (connection == null) connection = MapLinkConnectionFactory.create(profile, requestHttp);
            MapLinkFetchResult result = connection.fetchPlayers(capture.context);
            task.checkCancelled();
            long success = System.currentTimeMillis();
            Map<String, String> learned = learnWorldMappings(mappings, profile, result, capture.context);
            List<MapLinkObservation> observations = mapObservations(profile, result, capture.context, success, mappings);
            outcome = new RefreshOutcome(success, MonotonicClock.nowNanos(), observations,
                    result.providerWorlds(), result.suggestedPollIntervalMs(), Map.copyOf(mappings), learned, connection, null);
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            if (!task.isCurrent()) return;
            outcome = new RefreshOutcome(System.currentTimeMillis(), MonotonicClock.nowNanos(),
                    List.of(), Set.of(), 0, Map.of(), Map.of(), connection, failure);
        }
        RefreshOutcome completed = outcome;
        Minecraft.getInstance().execute(() -> {
            synchronized (lock) {
                if (runtime.pending != task) return;
                try {
                    task.tryCommit(() -> {
                        if (owner != null) owner.run("maplink-refresh", FailureBoundary.ISOLATE,
                                () -> commitRefresh(runtime, profile, capture, attempt, completed));
                    });
                } finally {
                    if (runtime.pending == task) runtime.pending = null;
                }
            }
        });
    }

    private void commitRefresh(ProfileRuntime runtime, MapLinkProfile profile, Capture capture,
                               long attempt, RefreshOutcome outcome) {
        Minecraft mc = Minecraft.getInstance();
        if (owner == null || !owner.isActive() || !config.enabled()
                || !sessionCurrent(mc, serverAddress(mc))
                || !activeServer.equalsIgnoreCase(capture.serverAddress)
                || mc.player == null || mc.player.getGameProfile() == null
                || !capture.context.localPlayerName().equals(mc.player.getGameProfile().name())
                || runtimes.get(profile.id()) != runtime
                || matchingProfiles(activeServer, legacyProfileFallback).stream().noneMatch(profile::equals)) {
            return;
        }
        runtime.connection = outcome.connection;
        if (outcome.failure == null) {
            runtime.observations = outcome.observations;
            runtime.providerWorlds = outcome.worlds;
            runtime.worldMappings.clear();
            runtime.worldMappings.putAll(outcome.mappings);
            runtime.lastSuccessMs = outcome.wallTime;
            runtime.lastSuccessNanos = outcome.monotonicTime;
            runtime.hasSuccess = true;
            runtime.failures = 0;
            runtime.cadenceMs = outcome.cadence;
            runtime.nextAttemptNanos = outcome.monotonicTime + TimeUnit.MILLISECONDS.toNanos(outcome.cadence);
            runtime.state = new MapLinkProfileState(profile.id(), MapLinkProfileStatus.LIVE,
                    attempt, outcome.wallTime, "", runtime.observations.size(), runtime.providerWorlds,
                    runtime.cadenceMs, 0);
            publishLocked(outcome.wallTime);
            if (!outcome.learned.isEmpty() && config.profiles().stream().anyMatch(profile::equals)) {
                config.rememberDimensionMappings(profile.id(), outcome.learned);
                for (MapLinkProfile updated : matchingProfiles(activeServer, legacyProfileFallback)) {
                    if (updated.id().equals(profile.id()) && updated.dimensionMappings().equals(outcome.mappings)
                            && sameProviderConfiguration(profile, updated)) {
                        runtime.profile = updated;
                        break;
                    }
                }
            }
            DebugLog.server("MapLink %s/%s: %d player(s), next %d ms",
                    profile.id(), profile.providerType(), runtime.observations.size(), runtime.cadenceMs);
        } else {
            runtime.failures = Math.min(runtime.failures + 1, Integer.MAX_VALUE - 1);
            long backoff = Math.min(config.maxBackoffMs(), Math.max(1_000L,
                    Math.max(1_000L, runtime.cadenceMs) * (1L << Math.min(runtime.failures, 8))));
            runtime.nextAttemptNanos = outcome.monotonicTime + TimeUnit.MILLISECONDS.toNanos(backoff);
            runtime.state = new MapLinkProfileState(profile.id(), classify(outcome.failure), attempt,
                    runtime.lastSuccessMs, compactError(outcome.failure), runtime.observations.size(),
                    runtime.providerWorlds, backoff, runtime.failures);
            publishLocked(outcome.wallTime);
            DebugLog.server("MapLink %s/%s failed: %s", profile.id(), profile.providerType(), compactError(outcome.failure));
        }
    }

    private record RefreshOutcome(long wallTime, long monotonicTime, List<MapLinkObservation> observations,
                                  Set<String> worlds, long cadence, Map<String, String> mappings,
                                  Map<String, String> learned, MapLinkConnection connection, Exception failure) { }

    private List<MapLinkObservation> mapObservations(MapLinkProfile profile,
                                                     MapLinkFetchResult result,
                                                     MapLinkFetchContext context,
                                                     long fetchTime,
                                                     Map<String, String> worldMappings) {
        List<MapLinkObservation> out = new ArrayList<>(result.players().size());
        for (MapLinkRawPlayer player : result.players()) {
            if (player == null || player.name().isBlank()) continue;
            UUID resolved = player.uuid() != null ? player.uuid() : context.resolveKnownUuid(player.name());
            String mapped = mapProviderWorld(profile, player.providerWorld(), context.currentWorldId(), worldMappings);
            out.add(new MapLinkObservation(profile.id(), profile.providerType(), player.name(), resolved,
                    player.providerWorld(), mapped, player.x(), player.y(), player.z(), fetchTime,
                    player.providerTimestamp(), player.revision()));
        }
        return List.copyOf(out);
    }

    private static Map<String, String> learnWorldMappings(Map<String, String> mappings,
                                                        MapLinkProfile profile,
                                                        MapLinkFetchResult result,
                                                        MapLinkFetchContext context) {
        if (result == null || context == null) return Map.of();
        // Older configs are recovery hints. New aliases are learned from our own web-map position.
        Map<String, String> persistedMappings = profile.dimensionMappings();
        mappings.putAll(persistedMappings);
        String localName = context.localPlayerName();
        String currentWorld = MapLinkProfile.normalizeWorld(context.currentWorldId());
        if (localName == null || localName.isBlank() || currentWorld.isBlank()) return Map.of();
        Map<String, String> learned = new LinkedHashMap<>();
        for (MapLinkRawPlayer player : result.players()) {
            if (player == null || !localName.equalsIgnoreCase(player.name())) continue;
            String providerWorld = MapLinkProfile.normalizeWorld(player.providerWorld());
            if (providerWorld.isBlank()) continue;
            mappings.put(providerWorld, currentWorld);
            if (!currentWorld.equals(persistedMappings.get(providerWorld))) {
                learned.put(providerWorld, currentWorld);
            }
        }
        return learned.isEmpty() ? Map.of() : Map.copyOf(learned);
    }

    private static String mapProviderWorld(MapLinkProfile profile,
                                           String providerWorld,
                                           String currentWorld,
                                           Map<String, String> worldMappings) {
        String normalized = MapLinkProfile.normalizeWorld(providerWorld);
        if (normalized.isBlank()) return MapLinkProfile.normalizeWorld(currentWorld);
        if (worldMappings != null) {
            String learned = worldMappings.get(normalized);
            if (learned != null && !learned.isBlank()) return MapLinkProfile.normalizeWorld(learned);
        }
        String normalizedCurrent = MapLinkProfile.normalizeWorld(currentWorld);
        if (normalized.equals(normalizedCurrent)) return normalized;
        return profile.mapWorld(normalized);
    }

    private static String serverAddress(Minecraft mc) {
        ServerData server = mc.getCurrentServer();
        return server == null || server.ip == null ? "" : server.ip.trim().toLowerCase(Locale.ROOT);
    }

    private Capture capture(Minecraft mc) {
        if (mc == null || mc.hasSingleplayerServer() || mc.getCurrentServer() == null || mc.player == null || mc.level == null) {
            return null;
        }
        String address = serverAddress(mc);
        if (address.isBlank()) return null;

        String localName = mc.player.getGameProfile() == null ? "" : mc.player.getGameProfile().name();
        String world = mc.level.dimension().identifier().toString();
        Map<String, UUID> known = new HashMap<>();
        if (mc.getConnection() != null) {
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                if (info == null || info.getProfile() == null || info.getProfile().name() == null) continue;
                known.put(info.getProfile().name().toLowerCase(Locale.ROOT), info.getProfile().id());
            }
        }
        return new Capture(address, new MapLinkFetchContext(localName, world, known));
    }

    private List<MapLinkProfile> matchingProfiles(String serverAddress, MapLinkProfile legacyFallback) {
        List<MapLinkProfile> matched = config.profiles().stream()
                .filter(profile -> MapLinkServerMatcher.matches(profile.serverMatcher(), serverAddress))
                .toList();
        if (!matched.isEmpty()) return matched;
        if (legacyFallback != null
                && MapLinkServerMatcher.matches(legacyFallback.serverMatcher(), serverAddress)) {
            return List.of(legacyFallback);
        }
        return List.of();
    }

    private boolean reconcileProfiles(List<MapLinkProfile> profiles) {
        boolean changed = false;
        Map<String, MapLinkProfile> desired = new LinkedHashMap<>();
        for (MapLinkProfile profile : profiles) desired.put(profile.id(), profile);
        var iterator = runtimes.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            ProfileRuntime runtime = entry.getValue();
            MapLinkProfile next = desired.get(entry.getKey());
            if (runtime.profile.equals(next)) continue;
            if (runtime.pending != null) runtime.pending.cancel(true);
            iterator.remove();
            changed = true;
        }
        if (changed && worker != null) worker.purge();
        return changed;
    }

    private static boolean sameProviderConfiguration(MapLinkProfile a, MapLinkProfile b) {
        return a.id().equals(b.id()) && a.displayName().equals(b.displayName())
                && a.serverMatcher().equals(b.serverMatcher()) && a.providerType() == b.providerType()
                && a.baseUrl().equals(b.baseUrl()) && a.defaultY() == b.defaultY()
                && a.maxUpdateDelayMs() == b.maxUpdateDelayMs() && a.requestHeaders().equals(b.requestHeaders());
    }

    private boolean markStaleLocked(long now) {
        boolean changed = false;
        for (ProfileRuntime runtime : runtimes.values()) {
            if (!runtime.hasSuccess || runtime.pending != null) continue;
            long staleThreshold = Math.max(config.staleAfterMs(), Math.max(1_000L, runtime.cadenceMs) * 2L);
            if (now - runtime.lastSuccessNanos > TimeUnit.MILLISECONDS.toNanos(staleThreshold)
                    && runtime.state.status() == MapLinkProfileStatus.LIVE) {
                runtime.state = new MapLinkProfileState(runtime.profile.id(), MapLinkProfileStatus.STALE,
                        runtime.state.lastAttemptMs(), runtime.lastSuccessMs,
                        runtime.state.detail(), runtime.observations.size(), runtime.providerWorlds,
                        runtime.cadenceMs, runtime.failures);
                changed = true;
            }
        }
        return changed;
    }

    private void publishLocked(long now) {
        List<MapLinkObservation> observations = new ArrayList<>();
        Map<String, MapLinkProfileState> states = new LinkedHashMap<>();
        for (ProfileRuntime runtime : runtimes.values()) {
            observations.addAll(runtime.observations);
            states.put(runtime.profile.id(), runtime.state);
        }
        published.set(new MapLinkSnapshot(generation.incrementAndGet(), now, observations, states));
    }

    private void resetForNoServer() {
        synchronized (lock) {
            if (runtimes.isEmpty() && activeServer.isEmpty() && legacyProfileFallback == null
                    && published.get().observations().isEmpty() && published.get().profileStates().isEmpty()) {
                return;
            }
            if (tasks != null) tasks.invalidate();
            if (worker != null) worker.purge();
            runtimes.clear();
            activeConnection = null;
            activeLevel = null;
            activePlayer = null;
            activeServer = "";
            legacyProfileFallback = null;
            published.set(new MapLinkSnapshot(generation.incrementAndGet(), System.currentTimeMillis(), List.of(), Map.of()));
        }
    }

    private static MapLinkProfileStatus classify(Exception error) {
        if (error instanceof MapLinkParseException) return MapLinkProfileStatus.PARSE_ERROR;
        if (error instanceof MapLinkHttpException http) {
            if (http.statusCode() == 401 || http.statusCode() == 403) return MapLinkProfileStatus.AUTH_ERROR;
            return MapLinkProfileStatus.HTTP_ERROR;
        }
        return MapLinkProfileStatus.HTTP_ERROR;
    }

    private static String compactError(Exception error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) message = error.getClass().getSimpleName();
        return message.length() <= 240 ? message : message.substring(0, 240);
    }

    private record Capture(String serverAddress, MapLinkFetchContext context) {
    }

    private static final class ProfileRuntime {
        private MapLinkProfile profile;
        private MapLinkConnection connection;
        private TaskScope.Task pending;
        private boolean attempted;
        private boolean hasSuccess;
        private int failures;
        private long nextAttemptNanos;
        private long lastSuccessMs;
        private long lastSuccessNanos;
        private long cadenceMs = 1_000L;
        private List<MapLinkObservation> observations = List.of();
        private Set<String> providerWorlds = Set.of();
        private final Map<String, String> worldMappings = new LinkedHashMap<>();
        private MapLinkProfileState state;

        private ProfileRuntime(MapLinkProfile profile) {
            this.profile = profile;
            this.worldMappings.putAll(profile.dimensionMappings());
            this.state = new MapLinkProfileState(profile.id(), MapLinkProfileStatus.IDLE,
                    0L, 0L, "", 0, Set.of(), 0L, 0);
        }
    }
}
