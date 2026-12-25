/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.text;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;

/**
 * Encodes and decodes Minecraft components using the current connection's registries,
 * falling back to world registries or plain JSON operations when unavailable.
 * Codec failures are deliberately represented by literal text or sentinel values.
 */
public enum TextJsonUtil {
    ;

    /** Publishes the provider and its operations as one immutable observation. */
    private static volatile CachedOps cache;

    private record CachedOps(HolderLookup.Provider lookup, DynamicOps<JsonElement> ops) {}

    /** Returns the current connection lookup first, then the world lookup, or null. */
    private static HolderLookup.Provider lookup() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        ClientPacketListener net = mc.getConnection();
        if (net != null) return net.registryAccess();
        if (mc.level != null) return mc.level.registryAccess();
        return null;
    }

    /**
     * Selects JSON operations for the observed registry provider by reference identity.
     * The cache retains the last non-null provider; it is not cleared on disconnect.
     * Access does not pin the client's connection or world for the duration of a codec call.
     */
    private static DynamicOps<JsonElement> ops() {
        return ops(lookup());
    }

    /** Returns operations for exactly this provider, or plain JSON operations for null. */
    static DynamicOps<JsonElement> ops(HolderLookup.Provider lookup) {
        if (lookup == null) return JsonOps.INSTANCE;
        CachedOps current = cache;
        if (current != null && current.lookup() == lookup) return current.ops();
        synchronized (TextJsonUtil.class) {
            current = cache;
            if (current == null || current.lookup() != lookup) {
                current = new CachedOps(lookup, RegistryOps.create(JsonOps.INSTANCE, lookup));
                cache = current;
            }
            return current.ops();
        }
    }

    /**
     * Decodes the supplied JSON, or returns it verbatim as a literal on parsing or codec failure.
     *
     * @param json serialized component, or null
     * @return decoded or literal component, or null for null input
     */
    public static Component fromJson(String json) {
        if (json == null) return null;
        try {
            JsonElement el = JsonParser.parseString(json);
            return ComponentSerialization.CODEC.parse(ops(), el).result().orElse(Component.literal(json));
        } catch (Throwable ignored) {
        }
        return Component.literal(json);
    }

    /**
     * Encodes a component, falling back to its unformatted string if encoding fails.
     * The fallback is not necessarily valid JSON and does not preserve styles.
     *
     * @param text component to encode, or null
     * @return JSON, plain text on failure, or an empty string for null input
     */
    public static String toJson(Component text) {
        if (text == null) return "";
        String encoded = tryToJson(text);
        return encoded != null ? encoded : text.getString();
    }

    /**
     * Attempts codec serialization without a plain-text fallback.
     *
     * @param text component to encode, or null
     * @return serialized JSON, or null for null input or encoding failure
     */
    public static String tryToJson(Component text) {
        if (text == null) return null;
        try {
            JsonElement el = ComponentSerialization.CODEC.encodeStart(ops(), text).result().orElse(null);
            return el == null ? null : el.toString();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
