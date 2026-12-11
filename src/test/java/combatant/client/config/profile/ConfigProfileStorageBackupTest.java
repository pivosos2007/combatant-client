/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import combatant.client.config.persist.AtomicFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConfigProfileStorageBackupTest {
    @TempDir
    Path dir;

    private static byte[] profile(String name) throws IOException {
        ConfigProfileMeta meta = new ConfigProfileMeta("p", name, ConfigProfileType.MODULES, "me", 1L, 2L, 1);
        return new ConfigProfileBinaryCodec().write(new ConfigProfileSnapshot(meta, List.of()));
    }

    private static ConfigProfileSnapshot snapshot(String id, String name, long updatedAt) {
        ConfigProfileMeta meta = new ConfigProfileMeta(id, name, ConfigProfileType.MODULES, "me", 1L, updatedAt, 1);
        return new ConfigProfileSnapshot(meta, List.of());
    }

    @Test
    void writeOverCorruptDestinationKeepsValidBackup() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage();
        Path dest = dir.resolve("p.cbcfg");
        byte[] v1 = profile("one");
        storage.writeValidated(dest, v1);
        storage.writeValidated(dest, profile("two")); // .bak = v1
        Files.write(dest, new byte[]{1, 2, 3, 4}); // corrupt destination
        storage.writeValidated(dest, profile("three"));
        assertArrayEquals(v1, Files.readAllBytes(dest.resolveSibling("p.cbcfg.bak")));
    }

    @Test
    void sanitizeFileNameBlocksTraversalDotsAndWindowsReservedDevices() {
        assertEquals("config", ConfigProfileStorage.sanitizeFileName("."));
        assertEquals("config", ConfigProfileStorage.sanitizeFileName(".."));
        assertEquals("a.b", ConfigProfileStorage.sanitizeFileName("a..b"));
        assertEquals("foo", ConfigProfileStorage.sanitizeFileName("foo."));
        assertEquals("hidden", ConfigProfileStorage.sanitizeFileName(".hidden"));
        assertEquals("_con", ConfigProfileStorage.sanitizeFileName("CON"));
        assertEquals("_nul", ConfigProfileStorage.sanitizeFileName("nul.cbcfg"));
        assertEquals("_com1", ConfigProfileStorage.sanitizeFileName("COM1"));
        assertEquals("my.profile", ConfigProfileStorage.sanitizeFileName("my.profile"));
        assertEquals("test_profile", ConfigProfileStorage.sanitizeFileName("Test Profile"));
        assertEquals("test-profile", ConfigProfileStorage.sanitizeFileName("test-profile"));
    }

    @Test
    void deleteRemovesOrphanedBackupSoReadCannotResurrectProfile() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        storage.save(snapshot("orphan", "Orphan", 10L));
        storage.save(snapshot("orphan", "Orphan", 20L));
        Path primary = storage.file(ConfigProfileType.MODULES, "orphan");
        Path backup = AtomicFileStore.backupOf(primary);
        assertTrue(Files.isRegularFile(backup));

        // Simulate missing primary with only .bak remaining.
        Files.delete(primary);
        assertTrue(storage.delete(ConfigProfileType.MODULES, "orphan"));
        assertFalse(Files.exists(backup));
        assertThrows(IOException.class, () -> storage.read(ConfigProfileType.MODULES, "orphan"));
        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty());
    }

    @Test
    void normalizeLooseProfilesMovesNewProfileAndDoesNotOverwriteExistingLiveProfile() throws IOException {
        ConfigProfileBinaryCodec codec = new ConfigProfileBinaryCodec();

        // Case 1: loose profile at root moved when destination does not exist.
        Path looseNew = dir.resolve("loose-new.cbcfg");
        Files.write(looseNew, codec.write(snapshot("fresh", "Fresh", 100L)));

        // Case 2: loose stale profile collides with existing live profile at destination.
        ConfigProfileStorage prep = new ConfigProfileStorage(dir);
        prep.save(snapshot("existing", "Live Name", 500L));
        Path looseStale = dir.resolve("loose-stale.cbcfg");
        Files.write(looseStale, codec.write(snapshot("existing", "Stale Name", 50L)));

        // Fresh storage triggers loose-scan on first list().
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        List<ConfigProfileMeta> listed = storage.list(ConfigProfileType.MODULES);
        assertEquals(2, listed.size());
        assertFalse(Files.exists(looseNew), "Non-colliding loose profile should be moved");
        assertTrue(Files.exists(storage.file(ConfigProfileType.MODULES, "fresh")));
        assertEquals("Live Name", storage.read(ConfigProfileType.MODULES, "existing").meta().name());
        assertTrue(Files.exists(looseStale), "Colliding loose profile must not overwrite live destination");
    }

    @Test
    void saveRenameDeleteAndRestoreBackupInvalidateCacheImmediately() throws IOException {
        ConfigProfileStorage storage = new ConfigProfileStorage(dir);
        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty());

        storage.save(snapshot("alpha", "Alpha", 10L));
        assertEquals(List.of("Alpha"), storage.list(ConfigProfileType.MODULES).stream().map(ConfigProfileMeta::name).toList());

        storage.save(snapshot("alpha", "Alpha v2", 20L));
        assertEquals(List.of("Alpha v2"), storage.list(ConfigProfileType.MODULES).stream().map(ConfigProfileMeta::name).toList());

        storage.restoreBackup(ConfigProfileType.MODULES, "alpha");
        assertEquals(List.of("Alpha"), storage.list(ConfigProfileType.MODULES).stream().map(ConfigProfileMeta::name).toList());

        ConfigProfileSnapshot renamed = storage.rename(ConfigProfileType.MODULES, "alpha", "Beta");
        assertEquals(List.of("Beta"), storage.list(ConfigProfileType.MODULES).stream().map(ConfigProfileMeta::name).toList());

        assertTrue(storage.delete(ConfigProfileType.MODULES, renamed.meta().getId()));
        assertTrue(storage.list(ConfigProfileType.MODULES).isEmpty());
    }
}
