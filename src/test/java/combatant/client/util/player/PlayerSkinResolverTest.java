/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerSkin;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerSkinResolverTest {
    private static final Identifier DEFAULT = Identifier.fromNamespaceAndPath("minecraft", "textures/entity/player/wide/steve.png");
    private static final Identifier RUNTIME = Identifier.fromNamespaceAndPath("minecraft", "skins/test");

    @Test
    void defaultSkinExpiresAtItsShortInterval() {
        assertInterval(DEFAULT, TimeUnit.MILLISECONDS.toNanos(1500));
    }

    @Test
    void runtimeSkinExpiresAtItsLongInterval() {
        assertInterval(RUNTIME, TimeUnit.SECONDS.toNanos(30));
        assertInterval(Identifier.fromNamespaceAndPath("minecraft", "skin/test"), TimeUnit.SECONDS.toNanos(30));
    }

    @Test
    void elapsedTimeSurvivesNanoTimeWraparound() {
        long start = Long.MAX_VALUE - 10L;
        var entry = new PlayerSkinResolver.CachedSkin(DEFAULT, start);
        assertTrue(entry.freshAt(start + 20L));
        assertFalse(entry.freshAt(start + TimeUnit.MILLISECONDS.toNanos(1500)));
    }

    @Test
    void normalizationPreservesRuntimePathsAndNamespaces() {
        assertEquals(RUNTIME, PlayerSkinResolver.normalizeSkinId(RUNTIME));
        assertEquals(Identifier.fromNamespaceAndPath("example", "textures/player/custom.png"),
                PlayerSkinResolver.normalizeSkinId(Identifier.fromNamespaceAndPath("example", "player/custom")));
        Identifier cape = Identifier.fromNamespaceAndPath("minecraft", "capes/test");
        assertEquals(cape, PlayerSkinResolver.normalizeSkinId(cape));
    }

    @Test
    void removedEntryCannotRepopulateReplacementOrRemoveAnotherProfile() {
        var cache = new PlayerSkinResolver.SkinCache();
        UUID uuid = new UUID(0, 1);
        UUID other = new UUID(0, 2);
        var old = cache.entry(uuid);
        var retained = cache.entry(other);

        cache.remove(uuid);
        var replacement = cache.entry(uuid);
        var replacementObservation = new PlayerSkinResolver.CachedSkin(DEFAULT, 2L);
        replacement.publish(replacementObservation);
        Supplier<PlayerSkin> replacementLookup = () -> null;
        replacement.lookup(() -> replacementLookup);

        // The old lookup may finish after a replacement has already resolved.
        old.publish(new PlayerSkinResolver.CachedSkin(RUNTIME, 1L));
        Supplier<PlayerSkin> oldLookup = () -> null;
        old.lookup(() -> oldLookup);

        assertNotSame(old, replacement);
        assertSame(replacement, cache.entry(uuid));
        assertSame(replacementObservation, replacement.observation());
        assertSame(replacementLookup, replacement.lookup(() -> oldLookup));
        assertSame(retained, cache.entry(other));
    }

    @Test
    void clearingGenerationDetachesAllExistingEntries() {
        var cache = new PlayerSkinResolver.SkinCache();
        UUID first = new UUID(0, 1);
        UUID second = new UUID(0, 2);
        var oldFirst = cache.entry(first);
        var oldSecond = cache.entry(second);
        Supplier<PlayerSkin> oldLookup = () -> null;
        oldFirst.lookup(() -> oldLookup);

        cache.clear();
        oldFirst.publish(new PlayerSkinResolver.CachedSkin(RUNTIME, 1L));
        oldSecond.publish(new PlayerSkinResolver.CachedSkin(DEFAULT, 1L));
        var newFirst = cache.entry(first);
        var newSecond = cache.entry(second);
        Supplier<PlayerSkin> newLookup = () -> null;

        assertNotSame(oldFirst, newFirst);
        assertNotSame(oldSecond, newSecond);
        assertNull(newFirst.observation());
        assertNull(newSecond.observation());
        assertSame(newLookup, newFirst.lookup(() -> newLookup));
    }

    @Test
    void providerCreationCanRetryAfterNullOrException() {
        var entry = new PlayerSkinResolver.SkinCache().entry(new UUID(0, 1));
        assertNull(entry.lookup(() -> null));
        assertThrows(IllegalStateException.class, () -> entry.lookup(() -> {
            throw new IllegalStateException("lookup unavailable");
        }));
        Supplier<PlayerSkin> lookup = () -> null;
        assertSame(lookup, entry.lookup(() -> lookup));
        assertSame(lookup, entry.lookup(() -> {
            throw new AssertionError("existing provider must be reused");
        }));
    }

    private static void assertInterval(Identifier id, long interval) {
        long start = -100L;
        var entry = new PlayerSkinResolver.CachedSkin(id, start);
        assertFalse(entry.freshAt(start - 1L));
        assertTrue(entry.freshAt(start));
        assertTrue(entry.freshAt(start + interval - 1L));
        assertFalse(entry.freshAt(start + interval));
    }
}
