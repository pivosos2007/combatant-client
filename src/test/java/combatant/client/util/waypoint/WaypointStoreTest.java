/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.waypoint;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import combatant.client.config.ConfigPaths;
import combatant.client.config.ConfigSerializer;
import combatant.client.config.ConfigTestSupport;
import combatant.client.config.persist.AtomicFileStore;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class WaypointStoreTest {
    private static final Unsafe UNSAFE;

    static {
        try {
            Field unsafeField = Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            UNSAFE = (Unsafe) unsafeField.get(null);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    @TempDir
    Path directory;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void resetStore() {
        WaypointStore.get().list(null);
        ConfigSerializer.flushScheduledOnly();
    }

    @Test
    void addUsesDebouncedConfigSerializerWriteAndRoundTrips() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            WaypointStore store = WaypointStore.get();
            Minecraft mc = fakeClient("play.example.test");
            WaypointStore.Waypoint waypoint = new WaypointStore.Waypoint(
                    "Home", 12.5, 64.0, -30.25, "minecraft:overworld", WaypointStore.DEFAULT_COLOR, 123456789L);

            assertTrue(store.add(mc, waypoint));
            assertEquals(List.of(waypoint), store.list(mc));

            Path file = ConfigPaths.subsystemFile("waypoints/server/play.example.test", ".json");
            assertFalse(Files.exists(file), "save must go through the debounced ConfigSerializer scheduler");

            ConfigSerializer.flushScheduledOnly();

            assertTrue(Files.isRegularFile(file), "flush must persist the waypoint file");
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            var array = root.getAsJsonArray("waypoints");
            assertNotNull(array);
            assertEquals(1, array.size());
            JsonObject entry = array.get(0).getAsJsonObject();
            assertEquals("Home", entry.get("name").getAsString());
            assertEquals(12.5, entry.get("x").getAsDouble(), 0.0);
            assertEquals(64.0, entry.get("y").getAsDouble(), 0.0);
            assertEquals(-30.25, entry.get("z").getAsDouble(), 0.0);
            assertEquals("minecraft:overworld", entry.get("dimension").getAsString());
            assertEquals(WaypointStore.DEFAULT_COLOR, entry.get("color").getAsInt());
            assertEquals(123456789L, entry.get("createdAt").getAsLong());

            store.list(null);
            assertEquals(List.of(waypoint), store.list(mc), "waypoint must reload from disk");
        }
    }

    @Test
    void corruptPrimaryRecoversFromValidBackup() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            WaypointStore store = WaypointStore.get();
            Minecraft mc = fakeClient("backup.example.test");
            Path file = ConfigPaths.subsystemFile("waypoints/server/backup.example.test", ".json");
            WaypointStore.Waypoint first = new WaypointStore.Waypoint(
                    "First", 1.0, 2.0, 3.0, "minecraft:overworld", WaypointStore.DEFAULT_COLOR, 10L);
            WaypointStore.Waypoint second = new WaypointStore.Waypoint(
                    "First", 4.0, 5.0, 6.0, "minecraft:the_nether", 0xFF0000FF, 20L);

            assertTrue(store.add(mc, first));
            ConfigSerializer.flushScheduledOnly();
            assertTrue(store.add(mc, second));
            ConfigSerializer.flushScheduledOnly();

            Path backup = AtomicFileStore.backupOf(file);
            assertTrue(Files.isRegularFile(backup), "previous good state must become the .bak backup");
            String backupText = Files.readString(backup);
            Files.writeString(file, "{ definitely corrupt");

            store.list(null);
            assertEquals(List.of(first), store.list(mc), "load must recover the valid backup");
            assertEquals(backupText, Files.readString(file), "valid backup must be restored as primary");
            try (var files = Files.list(file.getParent())) {
                assertTrue(files.anyMatch(p -> p.getFileName().toString().contains(AtomicFileStore.CORRUPT_INFIX)),
                        "corrupt primary must be quarantined");
            }
        }
    }

    @Test
    void removeAndClearPersistAndPreserveUnknownTopLevelFields() throws Exception {
        try (ConfigTestSupport ignored = ConfigTestSupport.useRoot(directory.resolve("combatant"))) {
            WaypointStore store = WaypointStore.get();
            Minecraft mc = fakeClient("fields.example.test");
            Path file = ConfigPaths.subsystemFile("waypoints/server/fields.example.test", ".json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, """
                    {
                      "addon": { "keep": true },
                      "waypoints": []
                    }
                    """);
            WaypointStore.Waypoint one = new WaypointStore.Waypoint(
                    "One", 1.0, 2.0, 3.0, "minecraft:overworld", WaypointStore.DEFAULT_COLOR, 1L);
            WaypointStore.Waypoint two = new WaypointStore.Waypoint(
                    "Two", 4.0, 5.0, 6.0, "minecraft:the_nether", 0xFF00FF00, 2L);

            assertTrue(store.add(mc, one));
            ConfigSerializer.flushScheduledOnly();
            assertTrue(store.add(mc, two));
            ConfigSerializer.flushScheduledOnly();
            assertTrue(parse(file).getAsJsonObject("addon").get("keep").getAsBoolean(),
                    "unknown top-level fields must be preserved on save");

            assertTrue(store.remove(mc, "one"));
            ConfigSerializer.flushScheduledOnly();
            store.list(null);
            assertEquals(List.of(two), store.list(mc));
            assertTrue(parse(file).getAsJsonObject("addon").get("keep").getAsBoolean());

            assertEquals(1, store.clear(mc));
            ConfigSerializer.flushScheduledOnly();
            store.list(null);
            assertTrue(store.list(mc).isEmpty());
            JsonObject afterClear = parse(file);
            assertEquals(0, afterClear.getAsJsonArray("waypoints").size());
            assertTrue(afterClear.getAsJsonObject("addon").get("keep").getAsBoolean());
        }
    }

    private static JsonObject parse(Path file) throws Exception {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private static Minecraft fakeClient(String serverIp) throws Exception {
        Minecraft mc = (Minecraft) UNSAFE.allocateInstance(Minecraft.class);
        mc.level = (ClientLevel) UNSAFE.allocateInstance(ClientLevel.class);
        LocalPlayer player = (LocalPlayer) UNSAFE.allocateInstance(LocalPlayer.class);
        ClientPacketListener connection = (ClientPacketListener) UNSAFE.allocateInstance(ClientPacketListener.class);
        ServerData serverData = (ServerData) UNSAFE.allocateInstance(ServerData.class);
        serverData.ip = serverIp;
        setField(LocalPlayer.class, "connection", player, connection);
        setField(ClientCommonPacketListenerImpl.class, "serverData", connection, serverData);
        mc.player = player;
        return mc;
    }

    private static void setField(Class<?> owner, String name, Object target, Object value) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
