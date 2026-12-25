/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.shader;

import combatant.client.render.engine.rhi.shader.PersistentShaderCache;
import combatant.client.util.logging.DebugLog;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Content stamp of all loaded shader resources, including include files. Used to invalidate
 * persistent SPIR-V/GLSL caches when a resource pack changes shader contents.
 */
public final class ShaderSourceGeneration {
    private static final HexFormat HEX = HexFormat.of();
    private static volatile String currentStamp;
    private static volatile ResourceManager stampedManager;

    private ShaderSourceGeneration() {
    }

    public static synchronized void refresh(@Nullable ResourceManager resources) {
        if (resources == null) {
            currentStamp = null;
            stampedManager = null;
            return;
        }
        try {
            List<Map.Entry<Identifier, Resource>> entries =
                    new ArrayList<>(resources.listResources("shaders", id -> true).entrySet());
            entries.sort(Comparator.comparing(entry -> entry.getKey().toString()));
            MessageDigest digest = PersistentShaderCache.newSha256();
            updateString(digest, "combatant-shader-sources-v1");
            updateInt(digest, entries.size());
            for (Map.Entry<Identifier, Resource> entry : entries) {
                updateString(digest, entry.getKey().toString());
                byte[] bytes;
                try (InputStream stream = entry.getValue().open()) {
                    bytes = stream.readAllBytes();
                }
                updateBytes(digest, bytes);
            }
            currentStamp = HEX.formatHex(digest.digest());
            stampedManager = resources;
        } catch (IOException | RuntimeException failure) {
            currentStamp = null;
            stampedManager = null;
            DebugLog.warnOnce("shader-cache.source-stamp",
                    "[ShaderCache] Could not fingerprint shader resources; persistent cache disabled for this reload: %s",
                    failure.getMessage());
        }
    }

    public static @Nullable String current() {
        String stamp = currentStamp;
        if (stamp != null) return stamp;
        ResourceManager manager = stampedManager;
        if (manager == null) {
            Minecraft minecraft = Minecraft.getInstance();
            manager = minecraft == null ? null : minecraft.getResourceManager();
        }
        if (manager == null) return null;
        refresh(manager);
        return currentStamp;
    }

    public static synchronized void invalidate() {
        currentStamp = null;
        stampedManager = null;
    }

    private static void updateString(MessageDigest digest, String value) {
        updateBytes(digest, value.getBytes(StandardCharsets.UTF_8));
    }

    private static void updateBytes(MessageDigest digest, byte[] bytes) {
        updateInt(digest, bytes.length);
        digest.update(bytes);
    }

    private static void updateInt(MessageDigest digest, int value) {
        digest.update((byte) (value >>> 24));
        digest.update((byte) (value >>> 16));
        digest.update((byte) (value >>> 8));
        digest.update((byte) value);
    }
}
