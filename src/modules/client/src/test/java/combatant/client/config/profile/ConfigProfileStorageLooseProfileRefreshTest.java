/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConfigProfileStorageLooseProfileRefreshTest {
    private static final long REFRESH_INTERVAL_MS = 1600L;

    @TempDir
    Path dir;

    private static byte[] profile(String id, String name, long updatedAt) throws IOException {
        ConfigProfileMeta meta = new ConfigProfileMeta(id, name, ConfigProfileType.MODULES, "me", 1L, updatedAt, 1);
        return new ConfigProfileBinaryCodec().write(new ConfigProfileSnapshot(meta, List.of()));
    }

    private static List<String> names(List<ConfigProfileMeta> profiles) {
        return profiles.stream().map(ConfigProfileMeta::name).toList();
    }

    @Test
    void looseProfilePlacedAfterFirstListingIsPickedUpAfterInvalidate() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty());

        Path loose = dir.resolve("dropped.cbcfg");
        Files.write(loose, profile("dropped", "Dropped", 100L));

        storage.invalidate();

        assertEquals(List.of("Dropped"), names(storage.list(ConfigProfileType.MODULES)));
        assertFalse(Files.exists(loose), "loose profile should be moved into its type folder");
        assertTrue(Files.isRegularFile(storage.file(ConfigProfileType.MODULES, "dropped")));
    }

    @Test
    void looseProfilePlacedWhileScreenIsOpenIsPickedUpAfterRefreshInterval() throws IOException {
        long[] now = {1_000L};
        ConfigProfileStorage storage = new ConfigProfileStorage(dir, () -> now[0]);
        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty());

        Path loose = dir.resolve("manual.cbcfg");
        Files.write(loose, profile("manual", "Manual", 100L));

        now[0] += REFRESH_INTERVAL_MS - 1L;
        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty(), "cached listing should not rescan before the interval");
        assertTrue(Files.exists(loose), "loose profile should stay untouched until the interval elapses");

        now[0] += 1L;
        assertEquals(List.of("Manual"), names(storage.list(ConfigProfileType.MODULES)));
        assertFalse(Files.exists(loose), "loose profile should be moved into its type folder");
        assertTrue(Files.isRegularFile(storage.file(ConfigProfileType.MODULES, "manual")));
    }
}
