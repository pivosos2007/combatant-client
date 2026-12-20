/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat;

import combatant.client.util.logging.DebugLog;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Shared identifiers and runtime metadata for optional Fabric mods.
 * Detection uses FabricLoader metadata only and never touches optional mod classes.
 */
public enum OptionalMod {
    SODIUM("sodium", "Sodium"),
    IRIS("iris", "Iris"),
    SODIUM_EXTRA("sodium-extra", "Sodium Extra"),
    IMMEDIATELY_FAST("immediatelyfast", "ImmediatelyFast"),
    LITEMATICA("litematica", "Litematica"),
    MORECULLING("moreculling", "MoreCulling"),
    ENTITY_CULLING("entityculling", "EntityCulling"),
    SEEDCRACKER_X("seedcrackerx", "SeedCrackerX"),
    XAERO_LIB("xaerolib", "Xaero Lib"),
    XAERO_MINIMAP("xaerominimap", "Xaero's Minimap"),
    XAERO_WORLDMAP("xaeroworldmap", "Xaero's World Map"),
    VIAFABRICPLUS("viafabricplus", "ViaFabricPlus");

    private final String modId;
    private final String displayName;

    OptionalMod(String modId, String displayName) {
        this.modId = modId;
        this.displayName = displayName;
    }

    public String id() {
        return modId;
    }

    public String displayName() {
        return displayName;
    }

    public boolean isLoaded() {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    /** Friendly mod version, or an empty string when the mod is absent. */
    public String version() {
        return versionOr("");
    }

    public String versionOr(String fallback) {
        String safeFallback = fallback == null ? "" : fallback;
        return FabricLoader.getInstance().getModContainer(modId)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .filter(version -> version != null && !version.isBlank())
                .orElse(safeFallback);
    }

    /** Checks a classpath resource owned by this optional mod without initializing its classes. */
    public boolean providesResource(String resourcePath) {
        if (resourcePath == null || resourcePath.isBlank()) return false;
        String path = resourcePath.startsWith("/") ? resourcePath.substring(1) : resourcePath;
        return OptionalMod.class.getClassLoader().getResource(path) != null;
    }

    public void reportFailureOnce(String phase, Throwable failure) {
        String safePhase = phase == null || phase.isBlank() ? "initialization" : phase;
        DebugLog.warnOnce("optional-mod:" + modId + ":" + safePhase,
                "[Compat] %s %s failed (version %s): %s",
                displayName, safePhase, versionOr("<unknown>"),
                failure == null ? "unknown failure" : failure.toString());
    }
}
