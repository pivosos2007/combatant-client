/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on In-Game Account Switcher
 * (https://github.com/The-Fireplace-Minecraft-Mods/In-Game-Account-Switcher).
 * Copyright (c) 2015-2022 The_Fireplace and 2021-2026 VidTu.
 *
 * Original portions remain under LGPLv3-or-later.
 * Combatant modifications are licensed under GPLv3.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.util.session.microsoft;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import combatant.client.runtime.OwnerScope;
import combatant.client.runtime.discovery.ClientService;
import combatant.client.runtime.discovery.ClientServiceProvider;
import combatant.client.runtime.task.TaskScope;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.session.MicrosoftSessionResult;

import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Microsoft/Xbox/Minecraft authentication backend.
 *
 * <p>Flow and endpoint handling are derived from In-Game Account Switcher
 * (LGPL-3.0-or-later), Copyright (C) 2015-2022 The_Fireplace,
 * Copyright (C) 2021-2026 VidTu.</p>
 *
 * <p>The HTTP client, worker executor and in-flight device-code polling tasks
 * belong to the client-service owner scope and are cancelled on shutdown.</p>
 */
@ClientService
public final class MicrosoftAuthService implements ClientServiceProvider {

    private static final String CLIENT_ID = "54fd49e4-2103-4044-9603-2b028c814ec3";
    private static final String USER_AGENT = "Combatant AltManager";
    private static final Duration TIMEOUT = Duration.ofSeconds(Long.getLong("combatant.microsoftAuth.timeout", 15L));
    private static final int MAX_CONCURRENT_REQUESTS = 4;
    private static final int MAX_IN_FLIGHT_TASKS = 8;
    private static final Object REGISTRATION_LOCK = new Object();
    private static volatile MicrosoftAuthService active;

    private volatile OwnerScope owner;
    private volatile TaskScope tasks;
    private volatile ThreadPoolExecutor executor;
    private volatile HttpClient client;
    private final Set<CompletableFuture<?>> pending = Collections.synchronizedSet(new HashSet<>());

    public MicrosoftAuthService() {
    }

    @Override
    public void start(OwnerScope owner) {
        Objects.requireNonNull(owner, "owner");
        synchronized (REGISTRATION_LOCK) {
            if (active != null) throw new IllegalStateException("Microsoft authentication service already active");
            ThreadPoolExecutor nextExecutor = new ThreadPoolExecutor(
                    MAX_CONCURRENT_REQUESTS,
                    MAX_CONCURRENT_REQUESTS,
                    0L,
                    TimeUnit.MILLISECONDS,
                    new LinkedBlockingQueue<>(),
                    new ThreadFactory() {
                        private int index;

                        @Override
                        public synchronized Thread newThread(Runnable runnable) {
                            Thread thread = new Thread(runnable, "CombatantMicrosoftAuth-" + (++index));
                            thread.setDaemon(true);
                            return thread;
                        }
                    },
                    new ThreadPoolExecutor.AbortPolicy());
            HttpClient nextClient;
            try {
                nextClient = HttpClient.newBuilder()
                        .connectTimeout(TIMEOUT)
                        .version(HttpClient.Version.HTTP_2)
                        .followRedirects(HttpClient.Redirect.NEVER)
                        .executor(nextExecutor)
                        .build();
            } catch (RuntimeException | Error failure) {
                nextExecutor.shutdownNow();
                throw failure;
            }
            this.owner = owner;
            this.tasks = owner.tasks(MAX_IN_FLIGHT_TASKS);
            this.executor = nextExecutor;
            this.client = nextClient;
            owner.own(this::stop);
            active = this;
        }
    }

    private void stop() {
        synchronized (REGISTRATION_LOCK) {
            if (active == this) active = null;
        }
        CancellationException cancelled = new CancellationException("Microsoft authentication service stopped");
        List<CompletableFuture<?>> waiters;
        synchronized (pending) {
            waiters = new ArrayList<>(pending);
            pending.clear();
        }
        for (CompletableFuture<?> waiter : waiters) {
            waiter.completeExceptionally(cancelled);
        }
        TaskScope currentTasks = tasks;
        tasks = null;
        if (currentTasks != null) currentTasks.close();
        HttpClient currentClient = client;
        client = null;
        if (currentClient != null) {
            try {
                currentClient.shutdownNow();
            } catch (RuntimeException failure) {
                DebugLog.warn("[AltManager][MicrosoftAuth] Failed to shut down HTTP client: %s", failure.toString());
            }
        }
        ThreadPoolExecutor currentExecutor = executor;
        executor = null;
        if (currentExecutor != null) currentExecutor.shutdownNow();
        owner = null;
    }

    public static MicrosoftAuthService get() {
        MicrosoftAuthService service = active;
        if (service == null || !service.isAvailable()) {
            throw new IllegalStateException("Microsoft authentication service is not active");
        }
        return service;
    }

    private boolean isAvailable() {
        OwnerScope current = owner;
        return current != null && !current.isClosed() && client != null;
    }

    private <T> CompletableFuture<T> track(CompletableFuture<T> future) {
        pending.add(future);
        future.whenComplete((ignored, failure) -> pending.remove(future));
        return future;
    }

    /**
     * Requests a device-login challenge from Microsoft without changing the current
     * Minecraft session. HTTP and decoding failures complete the future exceptionally.
     */
    public CompletableFuture<MicrosoftDeviceCode> requestDeviceCode() {
        String payload = "client_id=" + CLIENT_ID + "&scope=XboxLive.signin%20XboxLive.offline_access";
        HttpRequest request = formPost("https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode", payload);
        return logFailures("request Microsoft device code",
                sendJson(request, "request Microsoft device code")
                        .thenApply(MicrosoftDeviceCode::fromJson));
    }

    /**
     * Polls a device authorization until success, expiry or failure, then performs
     * the Xbox/XSTS and Minecraft token exchanges on the authentication executor.
     * A null challenge returns an exceptionally completed future.
     */
    public CompletableFuture<MicrosoftSessionResult> loginWithDeviceCode(MicrosoftDeviceCode code) {
        if (code == null) {
            return failedLoggedFuture("start Microsoft device-code login", new NullPointerException("code"));
        }

        Instant deadline = Instant.now().plus(code.expiresIn());
        CompletableFuture<MicrosoftTokens> polling = pollDeviceCodeAsync(code, deadline);
        CompletableFuture<MicrosoftSessionResult> result = new CompletableFuture<>();
        result.whenComplete((ignored, failure) -> {
            if (result.isCancelled()) polling.cancel(true);
        });
        logFailures("poll Microsoft device-code login", polling).whenComplete((tokens, failure) -> {
            if (result.isCancelled()) return;
            if (failure != null) {
                result.completeExceptionally(failure);
                return;
            }
            loginWithMicrosoftTokens(tokens).whenComplete((session, loginFailure) -> {
                if (result.isCancelled()) return;
                if (loginFailure != null) result.completeExceptionally(loginFailure);
                else result.complete(session);
            });
        });
        return result;
    }

    private CompletableFuture<MicrosoftTokens> pollDeviceCodeAsync(MicrosoftDeviceCode code, Instant deadline) {
        CompletableFuture<MicrosoftTokens> result = track(new CompletableFuture<>());
        TaskScope scope = tasks;
        ThreadPoolExecutor pool = executor;
        if (scope == null || pool == null || !isAvailable()) {
            result.completeExceptionally(new IllegalStateException("Microsoft authentication service is not active"));
            return result;
        }
        AtomicReference<TaskScope.Task> handleRef = new AtomicReference<>();
        result.whenComplete((ignored, failure) -> {
            if (result.isCancelled()) {
                TaskScope.Task handle = handleRef.get();
                if (handle != null) handle.cancel(true);
            }
        });
        try {
            TaskScope.Task handle = scope.submit(pool, task -> {
                try {
                    task.checkCancelled();
                    result.complete(pollUntilAuthorized(code, deadline));
                } catch (Throwable failure) {
                    result.completeExceptionally(failure);
                }
            });
            handleRef.set(handle);
            if (result.isCancelled()) {
                handle.cancel(true);
            }
        } catch (RejectedExecutionException rejected) {
            result.completeExceptionally(new IllegalStateException("Microsoft authentication service is not active", rejected));
        } catch (RuntimeException failure) {
            result.completeExceptionally(failure);
        }
        return result;
    }

    /**
     * Exchanges an existing refresh token for a new Minecraft session result.
     * Invalid credentials and service failures complete the returned future
     * exceptionally; the active client session is not changed here.
     */
    public CompletableFuture<MicrosoftSessionResult> loginWithRefreshToken(String refreshToken) {
        String clean;
        try {
            clean = cleanToken(refreshToken, "refreshToken");
        } catch (Throwable t) {
            return failedLoggedFuture("start Microsoft refresh-token login", t);
        }
        return refreshToMicrosoftTokens(clean).thenCompose(this::loginWithMicrosoftTokens);
    }

    public CompletableFuture<MicrosoftSessionResult> loginWithAuthorizationCode(String code, String redirectUri) {
        String cleanCode;
        String cleanRedirect;
        try {
            cleanCode = cleanToken(code, "code");
            cleanRedirect = cleanToken(redirectUri, "redirectUri");
        } catch (Throwable t) {
            return failedLoggedFuture("start Microsoft authorization-code login", t);
        }

        String payload = "client_id=" + CLIENT_ID +
                "&code=" + encode(cleanCode) +
                "&grant_type=authorization_code" +
                "&redirect_uri=" + encode(cleanRedirect) +
                "&scope=XboxLive.signin%20XboxLive.offline_access";
        return logFailures("exchange Microsoft authorization code",
                sendJson(formPost("https://login.live.com/oauth20_token.srf", payload), "exchange Microsoft authorization code")
                        .thenApply(MicrosoftTokens::fromJson))
                .thenCompose(this::loginWithMicrosoftTokens);
    }

    private CompletableFuture<MicrosoftTokens> refreshToMicrosoftTokens(String refreshToken) {
        String clean;
        try {
            clean = cleanToken(refreshToken, "refreshToken");
        } catch (Throwable t) {
            return failedLoggedFuture("refresh Microsoft OAuth token", t);
        }

        String payload = "client_id=" + CLIENT_ID +
                "&refresh_token=" + encode(clean) +
                "&grant_type=refresh_token" +
                "&scope=XboxLive.signin%20XboxLive.offline_access";
        return logFailures("refresh Microsoft OAuth token",
                sendJson(formPost("https://login.live.com/oauth20_token.srf", payload), "refresh Microsoft OAuth token")
                        .thenApply(MicrosoftTokens::fromJson));
    }

    CompletableFuture<MicrosoftSessionResult> loginWithMicrosoftTokens(MicrosoftTokens tokens) {
        if (tokens == null) {
            return failedLoggedFuture("build Microsoft session", new NullPointerException("tokens"));
        }

        return microsoftAccessToXbox(tokens.accessToken())
                .thenCompose(xbl -> xboxToXsts(xbl.token(), xbl.userHash()))
                .thenCompose(xsts -> xstsToMinecraftAccess(xsts.token(), xsts.userHash()))
                .thenCompose(minecraftAccess -> minecraftAccessToProfile(minecraftAccess)
                        .thenApply(profile -> new MicrosoftSessionResult(profile.name(), profile.uuid(), minecraftAccess, tokens.refreshToken())));
    }

    private MicrosoftTokens pollUntilAuthorized(MicrosoftDeviceCode code, Instant deadline) {
        DeviceAuthPendingException pending = null;
        while (Instant.now().isBefore(deadline)) {
            try {
                return deviceCodeToMicrosoftTokens(code.deviceCode());
            } catch (DeviceAuthPendingException e) {
                pending = e;
                try {
                    Thread.sleep(Math.max(1000L, code.interval().toMillis()));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new MicrosoftAuthException("Microsoft device-code login interrupted", interrupted);
                }
            }
        }
        throw new MicrosoftAuthException("Microsoft device-code login expired", pending, "combatant.auth.microsoft.expired");
    }

    private MicrosoftTokens deviceCodeToMicrosoftTokens(String deviceCode) {
        String clean = cleanToken(deviceCode, "deviceCode");
        String payload = "grant_type=urn:ietf:params:oauth:grant-type:device_code" +
                "&client_id=" + CLIENT_ID +
                "&device_code=" + encode(clean);
        HttpRequest request = formPost("https://login.microsoftonline.com/consumers/oauth2/v2.0/token", payload);
        HttpResponse<String> response;
        try {
            HttpClient current = client;
            if (current == null) throw new IllegalStateException("Microsoft authentication service is not active");
            response = current.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (Throwable t) {
            throw new MicrosoftAuthException("Unable to poll Microsoft device-code login", t);
        }
        int status = response.statusCode();
        if (status == HttpURLConnection.HTTP_OK) {
            return MicrosoftTokens.fromJson(parseJson(response.body(), "parse Microsoft device-code token response"));
        }
        try {
            JsonObject json = parseJson(response.body(), "parse Microsoft device-code error");
            String error = MicrosoftJson.string(json, "error");
            if ("authorization_pending".equals(error)) {
                throw new DeviceAuthPendingException("Microsoft device-code login is still pending");
            }
            if ("authorization_declined".equals(error)) {
                throw new MicrosoftAuthException("Microsoft device-code login was cancelled by the user", "combatant.auth.microsoft.cancelled");
            }
            if ("expired_token".equals(error)) {
                throw new MicrosoftAuthException("Microsoft device-code login expired", "combatant.auth.microsoft.expired");
            }
        } catch (DeviceAuthPendingException | MicrosoftAuthException e) {
            throw e;
        } catch (Throwable ignored) {
        }
        throw badStatus("poll Microsoft device-code login", response);
    }

    private CompletableFuture<XboxToken> microsoftAccessToXbox(String microsoftAccess) {
        String clean;
        try {
            clean = cleanToken(microsoftAccess, "microsoftAccess");
        } catch (Throwable t) {
            return failedLoggedFuture("exchange Microsoft access token to Xbox Live token", t);
        }

        JsonObject request = new JsonObject();
        JsonObject properties = new JsonObject();
        properties.addProperty("AuthMethod", "RPS");
        properties.addProperty("SiteName", "user.auth.xboxlive.com");
        properties.addProperty("RpsTicket", "d=" + clean);
        request.add("Properties", properties);
        request.addProperty("RelyingParty", "http://auth.xboxlive.com");
        request.addProperty("TokenType", "JWT");
        return logFailures("exchange Microsoft access token to Xbox Live token",
                sendJson(jsonPost("https://user.auth.xboxlive.com/user/authenticate", request), "exchange Microsoft access token to Xbox Live token")
                        .thenApply(XboxToken::fromJson));
    }

    private CompletableFuture<XboxToken> xboxToXsts(String xboxToken, String expectedHash) {
        String cleanToken;
        try {
            cleanToken = cleanToken(xboxToken, "xboxToken");
        } catch (Throwable t) {
            return failedLoggedFuture("exchange Xbox Live token to XSTS", t);
        }

        JsonObject request = new JsonObject();
        JsonObject properties = new JsonObject();
        JsonArray userTokens = new JsonArray();
        userTokens.add(cleanToken);
        properties.add("UserTokens", userTokens);
        properties.addProperty("SandboxId", "RETAIL");
        request.add("Properties", properties);
        request.addProperty("RelyingParty", "rp://api.minecraftservices.com/");
        request.addProperty("TokenType", "JWT");
        return logFailures("exchange Xbox Live token to XSTS",
                sendRaw(jsonPost("https://xsts.auth.xboxlive.com/xsts/authorize", request), "exchange Xbox Live token to XSTS")
                        .thenApply(response -> {
                    int status = response.statusCode();
                    if (status == HttpURLConnection.HTTP_UNAUTHORIZED) {
                        throw xstsUnauthorized(response);
                    }
                    if (status != HttpURLConnection.HTTP_OK) {
                        throw badStatus("exchange Xbox Live token to XSTS", response);
                    }
                    XboxToken token = XboxToken.fromJson(parseJson(response.body(), "parse XSTS response"));
                    if (expectedHash != null && !expectedHash.isBlank() && !expectedHash.equals(token.userHash())) {
                        throw new MicrosoftAuthException("Mismatching Xbox user hash between XBL and XSTS");
                    }
                    return token;
                }));
    }

    private CompletableFuture<String> xstsToMinecraftAccess(String xstsToken, String userHash) {
        String cleanToken;
        String cleanHash;
        try {
            cleanToken = cleanToken(xstsToken, "xstsToken");
            cleanHash = cleanToken(userHash, "userHash");
        } catch (Throwable t) {
            return failedLoggedFuture("exchange XSTS token to Minecraft access token", t);
        }

        JsonObject request = new JsonObject();
        request.addProperty("identityToken", "XBL3.0 x=" + cleanHash + ";" + cleanToken);
        return logFailures("exchange XSTS token to Minecraft access token",
                sendJson(jsonPost("https://api.minecraftservices.com/authentication/login_with_xbox", request), "exchange XSTS token to Minecraft access token")
                        .thenApply(json -> MicrosoftJson.string(json, "access_token")));
    }

    private CompletableFuture<MinecraftProfile> minecraftAccessToProfile(String minecraftAccess) {
        String clean;
        try {
            clean = cleanToken(minecraftAccess, "minecraftAccess");
        } catch (Throwable t) {
            return failedLoggedFuture("fetch Minecraft profile", t);
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.minecraftservices.com/minecraft/profile"))
                .header("User-Agent", USER_AGENT)
                .header("Authorization", "Bearer " + clean)
                .timeout(TIMEOUT)
                .GET()
                .build();
        return logFailures("fetch Minecraft profile",
                sendRaw(request, "fetch Minecraft profile")
                        .thenApply(response -> {
                    int status = response.statusCode();
                    if (status == HttpURLConnection.HTTP_NOT_FOUND) {
                        throw new MicrosoftAuthException("Microsoft account has no Minecraft profile", "combatant.auth.microsoft.no_profile");
                    }
                    if (status != HttpURLConnection.HTTP_OK) {
                        throw badStatus("fetch Minecraft profile", response);
                    }
                    return MinecraftProfile.fromJson(parseJson(response.body(), "parse Minecraft profile"));
                }));
    }

    private static <T> CompletableFuture<T> logFailures(String action, CompletableFuture<T> future) {
        return future.whenComplete((ignored, throwable) -> {
            if (throwable != null) {
                logAuthFailure(action, throwable);
            }
        });
    }

    private static <T> CompletableFuture<T> failedLoggedFuture(String action, Throwable throwable) {
        logAuthFailure(action, throwable);
        CompletableFuture<T> future = new CompletableFuture<>();
        future.completeExceptionally(throwable);
        return future;
    }

    private static void logAuthFailure(String action, Throwable throwable) {
        Throwable cause = unwrap(throwable);
        if (cause instanceof DeviceAuthPendingException) {
            return;
        }
        if (cause instanceof CancellationException) {
            return;
        }

        String message = cause.getMessage();
        DebugLog.error("[AltManager][MicrosoftAuth] Failed to %s%s", cause, action,
                message == null || message.isBlank() ? "" : ": " + message);
    }

    private static Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while (current instanceof CompletionException && current.getCause() != null) {
            current = current.getCause();
        }
        return current == null ? new MicrosoftAuthException("Unknown Microsoft authentication failure") : current;
    }

    private static HttpRequest formPost(String uri, String payload) {
        return HttpRequest.newBuilder()
                .uri(URI.create(uri))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .timeout(TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build();
    }

    private static HttpRequest jsonPost(String uri, JsonObject payload) {
        return HttpRequest.newBuilder()
                .uri(URI.create(uri))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .timeout(TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(MicrosoftJson.GSON.toJson(payload)))
                .build();
    }

    private CompletableFuture<JsonObject> sendJson(HttpRequest request, String action) {
        return sendRaw(request, action).thenApply(response -> {
            if (response.statusCode() != HttpURLConnection.HTTP_OK) {
                throw badStatus(action, response);
            }
            return parseJson(response.body(), action);
        });
    }

    private CompletableFuture<HttpResponse<String>> sendRaw(HttpRequest request, String action) {
        HttpClient current = client;
        if (current == null) {
            return CompletableFuture.failedFuture(
                    new MicrosoftAuthException("Microsoft authentication service is not active"));
        }
        CompletableFuture<HttpResponse<String>> future;
        try {
            future = current.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(new MicrosoftAuthException("Unable to " + action, failure));
        }
        CompletableFuture<HttpResponse<String>> tracked = track(future);
        return tracked.exceptionally(t -> {
            throw new MicrosoftAuthException("Unable to " + action, t);
        });
    }

    private static JsonObject parseJson(String body, String action) {
        try {
            JsonObject json = MicrosoftJson.GSON.fromJson(body, JsonObject.class);
            return Objects.requireNonNull(json, "response body is null");
        } catch (Throwable t) {
            throw new MicrosoftAuthException("Unable to " + action + ": invalid JSON response", t);
        }
    }

    private static MicrosoftAuthException xstsUnauthorized(HttpResponse<String> response) {
        try {
            JsonObject json = parseJson(response.body(), "parse XSTS unauthorized response");
            long error = MicrosoftJson.number(json, "XErr");
            if (error == 2148916233L) {
                return new MicrosoftAuthException("Microsoft account has no linked Xbox account", "combatant.auth.microsoft.no_xbox");
            }
            if (error == 2148916235L) {
                return new MicrosoftAuthException("Xbox Live is not available for this account region", "combatant.auth.microsoft.xbox_unavailable");
            }
            if (error == 2148916236L || error == 2148916237L || error == 2148916238L) {
                return new MicrosoftAuthException("Microsoft account is not allowed to use Xbox Live for Minecraft", "combatant.auth.microsoft.xbox_adult_required");
            }
            return new MicrosoftAuthException("Unknown XSTS authorization error: " + error);
        } catch (MicrosoftAuthException e) {
            return e;
        } catch (Throwable t) {
            return new MicrosoftAuthException("XSTS authorization failed with HTTP 401", t);
        }
    }

    private static MicrosoftAuthException badStatus(String action, HttpResponse<String> response) {
        return new MicrosoftAuthException("Unable to " + action + ": HTTP " + response.statusCode() + " body=" + redact(response.body()));
    }

    private static String encode(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8);
    }

    private static String cleanToken(String token, String name) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException(name + " is blank");
        }
        return token.trim();
    }

    private static String redact(String body) {
        if (body == null) {
            return "<null>";
        }
        if (body.length() > 512) {
            return body.substring(0, 512) + "...";
        }
        return body;
    }
}
