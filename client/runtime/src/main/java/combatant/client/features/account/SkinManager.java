/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.account;

import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;
import combatant.client.runtime.error.FailureBoundary;
import combatant.client.runtime.task.TaskScope;
import combatant.client.runtime.time.MonotonicClock;
import combatant.client.util.player.PlayerSkinResolver;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.services.ProfileResult;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Services;
import net.minecraft.world.entity.player.PlayerSkin;

import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/** Name-to-skin lookup for client UI; cache and pending requests are owned by the client thread. */
@ClientService
public final class SkinManager implements ClientServiceProvider {
    private static final int PARALLEL_LOOKUPS = 3;
    private static final int CACHE_CAPACITY = 512;
    private static final Duration RESOLVED_TTL = Duration.ofMinutes(30);
    private static final Duration ABSENT_TTL = Duration.ofMinutes(5);
    private static final Duration RETRY_BASE = Duration.ofSeconds(15);
    private static final Duration RETRY_MAX = Duration.ofMinutes(5);
    private static final Duration TEXTURE_WAIT = Duration.ofSeconds(15);
    private static final int HTTP_TIMEOUT_MS = 5000;
    private static final Pattern ONLINE_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Identifier DEFAULT_ASSET = Identifier.fromNamespaceAndPath(
            "minecraft", "textures/entity/player/wide/steve.png");

    private static volatile SkinManager active;

    private enum Outcome { READY, ABSENT, RETRY }

    private record Resolution(Outcome outcome, Identifier skin) { }
    private record CacheEntry(Identifier skin, long retryAt, Duration retryDelay) { }

    private static final class Request {
        final String name;
        final Identifier fallback;
        final Duration retryDelay;
        TaskScope.Task task;

        Request(String name, Identifier fallback, Duration retryDelay) {
            this.name = name;
            this.fallback = fallback;
            this.retryDelay = retryDelay;
        }
    }

    private final Map<String, CacheEntry> cache = new LinkedHashMap<>(16, 0.75f, true);
    private final Map<String, Request> pending = new HashMap<>();
    private OwnerScope owner;
    private TaskScope tasks;
    private ThreadPoolExecutor executor;
    private Services services;

    public SkinManager() { }

    @Override
    public void start(OwnerScope owner) {
        if (active != null) throw new IllegalStateException("Skin lookup service already active");
        this.owner = owner;
        tasks = owner.tasks(PARALLEL_LOOKUPS);
        executor = new ThreadPoolExecutor(PARALLEL_LOOKUPS, PARALLEL_LOOKUPS, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(PARALLEL_LOOKUPS), runnable -> {
                    Thread thread = new Thread(runnable, "Combatant-AltSkinLoader");
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
        owner.own(this::stop);
        active = this;
    }

    private void stop() {
        if (active == this) active = null;
        clear();
        executor.shutdownNow();
        services = null;
    }

    public static Identifier getSkin(String playerName) {
        String name = normalizeName(playerName);
        Minecraft client = Minecraft.getInstance();
        SkinManager service = active;
        if (service == null || client == null || !client.isSameThread() || !service.owner.isActive()
                || !ONLINE_NAME.matcher(name).matches()) {
            return defaultSkin(name);
        }
        return service.lookup(client, name);
    }

    public static void removeSkin(String playerName) {
        SkinManager service = active;
        if (service == null) return;
        service.owner.requireOpen();
        String key = normalizeKey(playerName);
        service.cache.remove(key);
        Request request = service.pending.remove(key);
        if (request != null) {
            request.task.cancel(true);
            service.executor.purge();
        }
    }

    public static void reloadSkin(String playerName) {
        removeSkin(playerName);
        getSkin(playerName);
    }

    public static void clearCache() {
        SkinManager service = active;
        if (service == null) return;
        service.owner.requireOpen();
        service.clear();
    }

    private void clear() {
        tasks.invalidate();
        executor.purge();
        pending.clear();
        cache.clear();
    }

    private Identifier lookup(Minecraft client, String name) {
        owner.requireOpen();
        Services currentServices = client.services();
        if (currentServices != services) {
            clear();
            services = currentServices;
        }
        String key = normalizeKey(name);
        CacheEntry cached = cache.get(key);
        if (cached != null && !MonotonicClock.reached(MonotonicClock.nowNanos(), cached.retryAt())) {
            return cached.skin();
        }
        Request current = pending.get(key);
        if (current != null) return current.fallback;
        Identifier fallback = cached == null ? defaultSkin(name) : cached.skin();
        if (currentServices == null || client.getSkinManager() == null || pending.size() >= PARALLEL_LOOKUPS) {
            return fallback;
        }
        Request request = new Request(name, fallback, cached == null ? Duration.ZERO : cached.retryDelay());
        var vanilla = client.getSkinManager();
        pending.put(key, request);
        try {
            request.task = tasks.submit(executor, task -> load(client, currentServices, vanilla, name, key, request, task));
        } catch (RejectedExecutionException rejected) {
            pending.remove(key, request);
        } catch (RuntimeException failure) {
            pending.remove(key, request);
            owner.reportFailure("skin-submit", failure);
        }
        return fallback;
    }

    private void load(Minecraft client, Services source, net.minecraft.client.resources.SkinManager vanilla,
                      String name, String key, Request request, TaskScope.Task task) {
        try {
            task.checkCancelled();
            Resolution resolution = resolve(source, vanilla, name, task);
            task.checkCancelled();
            client.execute(() -> task.tryCommit(() -> commit(client, source, key, request, resolution)));
        } catch (java.util.concurrent.CancellationException cancelled) {
            client.execute(() -> task.tryCommit(() -> commit(client, source, key, request,
                    new Resolution(Outcome.RETRY, null))));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            client.execute(() -> task.tryCommit(() -> commit(client, source, key, request,
                    new Resolution(Outcome.RETRY, null))));
        } catch (RuntimeException failure) {
            FailureBoundary.requireRecoverable(failure);
            client.execute(() -> task.tryCommit(() -> {
                if (pending.remove(key, request) && active == this && source == client.services()) {
                    owner.reportFailure("skin-load", failure);
                }
            }));
        }
    }

    private void commit(Minecraft client, Services source, String key, Request request, Resolution result) {
        if (!pending.remove(key, request) || active != this || !owner.isActive() || source != client.services()) return;
        Duration delay = switch (result.outcome()) {
            case READY -> RESOLVED_TTL;
            case ABSENT -> ABSENT_TTL;
            case RETRY -> nextRetryDelay(request.retryDelay);
        };
        Identifier skin = switch (result.outcome()) {
            case READY -> result.skin();
            case ABSENT -> result.skin() != null ? result.skin() : defaultSkin(request.name);
            case RETRY -> request.fallback;
        };
        cache.put(key, new CacheEntry(skin, MonotonicClock.deadlineAfter(delay),
                result.outcome() == Outcome.RETRY ? delay : Duration.ZERO));
        while (cache.size() > CACHE_CAPACITY) cache.remove(cache.keySet().iterator().next());
    }

    private static Duration nextRetryDelay(Duration previous) {
        if (previous.isZero()) return RETRY_BASE;
        Duration next = previous.multipliedBy(2);
        return next.compareTo(RETRY_MAX) > 0 ? RETRY_MAX : next;
    }

    private static Resolution resolve(Services source, net.minecraft.client.resources.SkinManager vanilla,
                                      String name, TaskScope.Task task) throws InterruptedException {
        UUID uuid;
        try {
            uuid = fetchUuid(name);
        } catch (IOException | JsonParseException | IllegalStateException | IllegalArgumentException failure) {
            return new Resolution(Outcome.RETRY, null);
        }
        if (uuid == null) return new Resolution(Outcome.ABSENT, null);
        task.checkCancelled();
        ProfileResult profile;
        try {
            profile = source.sessionService().fetchProfile(uuid, true);
        } catch (RuntimeException failure) {
            FailureBoundary.requireRecoverable(failure);
            return new Resolution(Outcome.RETRY, null);
        }
        if (profile == null) return new Resolution(Outcome.RETRY, null);
        task.checkCancelled();
        CompletableFuture<Optional<PlayerSkin>> future;
        try {
            // Vanilla's asynchronous loader retains ownership of texture registration and upload.
            future = vanilla.get(profile.profile());
        } catch (RuntimeException failure) {
            FailureBoundary.requireRecoverable(failure);
            return new Resolution(Outcome.RETRY, null);
        }
        Optional<PlayerSkin> skin;
        try {
            skin = future.get(TEXTURE_WAIT.toNanos(), TimeUnit.NANOSECONDS);
        } catch (java.util.concurrent.CancellationException cancelled) {
            task.checkCancelled();
            return new Resolution(Outcome.RETRY, null);
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof Error error) throw error;
            return new Resolution(Outcome.RETRY, null);
        } catch (TimeoutException failure) {
            return new Resolution(Outcome.RETRY, null);
        }
        if (skin.isEmpty()) return new Resolution(Outcome.RETRY, null);
        Identifier asset = PlayerSkinResolver.resolveAssetId(skin.get().body());
        if (asset == null) return new Resolution(Outcome.RETRY, null);
        Identifier defaultAsset = PlayerSkinResolver.resolveAssetId(DefaultPlayerSkin.get(profile.profile()).body());
        return new Resolution(asset.equals(defaultAsset) ? Outcome.ABSENT : Outcome.READY, asset);
    }

    /** Null denotes an explicit missing profile, not a transport failure. */
    private static UUID fetchUuid(String name) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI
                .create("https://api.mojang.com/users/profiles/minecraft/" + name).toURL().openConnection();
        try {
            connection.setRequestMethod("GET");
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(HTTP_TIMEOUT_MS);
            connection.setReadTimeout(HTTP_TIMEOUT_MS);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "Combatant");
            int status = connection.getResponseCode();
            if (status == 204 || status == 404) return null;
            if (status != 200) throw new IOException("Profile lookup HTTP " + status);
            try (InputStreamReader reader = new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8)) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                UUID uuid = json.has("id") ? parseUuid(json.get("id").getAsString()) : null;
                if (uuid == null) throw new IOException("Invalid profile response");
                return uuid;
            }
        } finally {
            connection.disconnect();
        }
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String value = raw.trim();
        if (value.length() == 32) {
            value = value.substring(0, 8) + "-" + value.substring(8, 12) + "-" + value.substring(12, 16)
                    + "-" + value.substring(16, 20) + "-" + value.substring(20);
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static Identifier defaultSkin(String playerName) {
        String cleanName = normalizeName(playerName);
        UUID uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + cleanName).getBytes(StandardCharsets.UTF_8));
        PlayerSkin textures = DefaultPlayerSkin.get(new GameProfile(uuid, cleanName));
        Identifier resolved = PlayerSkinResolver.resolveAssetId(textures == null ? null : textures.body());
        return resolved == null ? DEFAULT_ASSET : resolved;
    }

    private static String normalizeKey(String playerName) {
        return normalizeName(playerName).toLowerCase(Locale.ROOT);
    }

    private static String normalizeName(String playerName) {
        return playerName == null ? "" : playerName.trim();
    }
}
