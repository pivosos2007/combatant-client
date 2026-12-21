/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Resolves a profile's body texture identifier using the player-list entry, skin provider and
 * default skin. Observations and provider lookups share a UUID-scoped cache entry; callers must
 * clear the cache at session boundaries. Resolution may initiate a provider lookup and must run
 * on the client thread. Invalidation detaches entries without cancelling an admitted lookup or
 * preventing that lookup from returning its result to its caller.
 */
public enum PlayerSkinResolver {
    ;

    private static final SkinCache CACHE = new SkinCache();
    private static final long DEFAULT_RECHECK_NANOS = TimeUnit.MILLISECONDS.toNanos(1500L);
    private static final long RESOLVED_RECHECK_NANOS = TimeUnit.SECONDS.toNanos(30L);

    /**
     * Resolves the body texture for a client player using its game profile.
     * @param player the observed player, or null
     * @return the texture identifier, or null if no profile identity is available
     */
    public static Identifier resolvePlayerSkin(AbstractClientPlayer player) {
        if (player == null) return null;

        return resolveProfileSkin(player.getGameProfile());
    }

    /**
     * Returns a cached body texture or rechecks the available sources. Runtime skin paths are
     * rechecked after 30 seconds; other paths after 1.5 seconds, measured on a monotonic clock.
     * A non-default player-list texture takes priority over the provider texture, then the list
     * texture and default skin. If no source resolves, retains the previous identifier or uses Steve.
     * The timestamp and chosen identifier are published together after the attempt.
     * @param profile the lookup profile, or null
     * @return the body texture identifier, or null if no UUID is available
     */
    public static Identifier resolveProfileSkin(GameProfile profile) {
        if (profile == null) return null;

        UUID uuid = profile.id();
        if (uuid == null) return null;

        SkinEntry cacheEntry = CACHE.entry(uuid);
        CachedSkin cached = cacheEntry.observation();
        long now = System.nanoTime();
        if (cached != null && cached.freshAt(now)) return cached.id();

        Identifier resolved = null;
        Identifier defaultId = null;
        Identifier entryId = null;
        Identifier providerId = null;

        try {
            PlayerSkin fallback = DefaultPlayerSkin.get(profile);
            defaultId = resolveAssetId(fallback != null ? fallback.body() : null);
        } catch (Throwable ignored) {
        }

        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getConnection() != null) {
                PlayerInfo entry = mc.getConnection().getPlayerInfo(uuid);
                if (entry != null) {
                    PlayerSkin textures = entry.getSkin();
                    entryId = resolveAssetId(textures != null ? textures.body() : null);
                }
            }
            if (mc != null && mc.getSkinManager() != null) {
                boolean requireSecure = !mc.isLocalPlayer(uuid);
                Supplier<PlayerSkin> supplier = cacheEntry.lookup(() ->
                        mc.getSkinManager().createLookup(profile, requireSecure));
                if (supplier != null) {
                    PlayerSkin textures = supplier.get();
                    providerId = resolveAssetId(textures != null ? textures.body() : null);
                }
            }
        } catch (Throwable ignored) {
        }

        if (entryId != null && (!entryId.equals(defaultId))) {
            resolved = entryId;
        } else if (providerId != null) {
            resolved = providerId;
        } else if (entryId != null) {
            resolved = entryId;
        } else {
            resolved = defaultId;
        }

        if (resolved == null) {
            resolved = cached != null ? cached.id()
                    : Identifier.fromNamespaceAndPath("minecraft", "textures/entity/player/wide/steve.png");
        }
        cacheEntry.publish(new CachedSkin(resolved, now));
        return resolved;
    }

    private static boolean isRuntimeSkin(Identifier id) {
        if (id == null) return false;
        String path = id.getPath();
        return path.startsWith("skins/") || path.startsWith("skin/");
    }

    /**
     * Normalizes an asset ID, using the texture path when the asset has no ID.
     * @param asset the body asset, or null
     * @return the normalized identifier, or null if neither identifier is available
     */
    public static Identifier resolveAssetId(ClientAsset asset) {
        if (asset == null) return null;

        Identifier id = asset.id();
        if (id == null && asset instanceof ClientAsset.Texture tex) {
            id = tex.texturePath();
        }
        return normalizeSkinId(id);
    }

    /**
     * Preserves runtime skin and cape paths; other paths receive a textures prefix and PNG suffix
     * when missing. The namespace is preserved. No resource existence check is performed.
     * @param id the input identifier, or null
     * @return the normalized identifier, or null for null input
     */
    public static Identifier normalizeSkinId(Identifier id) {
        if (id == null) return null;

        String path = id.getPath();

        // runtime skins (minecraft:skins/<hash>)
        if (path.startsWith("skins/") || path.startsWith("skin/")
                || path.startsWith("capes/") || path.startsWith("cape/")) {
            return id;
        }

        if (!path.startsWith("textures/")) {
            path = "textures/" + path;
        }
        if (!path.endsWith(".png")) {
            path = path + ".png";
        }

        return Identifier.fromNamespaceAndPath(id.getNamespace(), path);
    }

    /**
     * Detaches the cached observation and provider lookup for a UUID. A resolution that already
     * acquired the old entry may finish, but cannot publish into its replacement.
     * @param uuid the profile identity, or null to do nothing
     */
    public static void clear(UUID uuid) {
        if (uuid != null) CACHE.remove(uuid);
    }

    /** Detaches the current cache generation, including all provider lookups; does not cancel them. */
    public static void clearAll() {
        CACHE.clear();
    }

    /**
     * Owns entries for one current generation. Each resolution acquires an entry once and only
     * publishes to that entry; removal or generation replacement cannot be undone by late publication.
     */
    static final class SkinCache {
        private volatile Map<UUID, SkinEntry> entries = new ConcurrentHashMap<>();

        SkinEntry entry(UUID uuid) {
            return entries.computeIfAbsent(uuid, ignored -> new SkinEntry());
        }

        void remove(UUID uuid) {
            entries.remove(uuid);
        }

        void clear() {
            entries = new ConcurrentHashMap<>();
        }
    }

    /** Observation and lazily initialized provider owned by a single cache entry. */
    static final class SkinEntry {
        private volatile CachedSkin observation;
        private Supplier<PlayerSkin> supplier;

        CachedSkin observation() {
            return observation;
        }

        void publish(CachedSkin next) {
            observation = next;
        }

        /**
         * Initializes the provider at most once after successful non-null creation. Failed or null
         * creation remains retryable. Only creation is serialized; callers invoke the returned
         * supplier outside this monitor, subject to the client-thread resolution contract.
         * @param factory provider creation for this UUID
         * @return the cached or newly created provider, or null if creation returns null
         */
        synchronized Supplier<PlayerSkin> lookup(Supplier<Supplier<PlayerSkin>> factory) {
            if (supplier == null) supplier = factory.get();
            return supplier;
        }
    }

    /** A single published observation of a body identifier and its lookup start time. */
    record CachedSkin(Identifier id, long resolvedAtNanos) {
        /** Returns whether the observation is inside its recheck interval at the supplied time. */
        boolean freshAt(long nowNanos) {
            long age = nowNanos - resolvedAtNanos;
            long interval = isRuntimeSkin(id) ? RESOLVED_RECHECK_NANOS : DEFAULT_RECHECK_NANOS;
            return age >= 0L && age < interval;
        }
    }
}
