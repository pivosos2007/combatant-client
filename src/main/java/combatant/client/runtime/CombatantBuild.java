/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime;

import combatant.client.runtime.distribution.DistributionCapabilities;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Exposes the Combatant version from Fabric metadata and distribution information.
 * Development-build detection is independent of version resolution and uses the
 * presence of the development mixin configuration resource.
 */
public final class CombatantBuild {
    private static final String MOD_ID = "combatant";
    private static final String FALLBACK_VERSION = "dev";
    private static final boolean DEVELOPMENT_BUILD =
            CombatantBuild.class.getResource("/combatant-dev.mixins.json") != null;
    private static volatile String cachedVersion;

    private CombatantBuild() {
    }

    /**
     * Resolves the friendly version string from the Combatant Fabric mod container.
     * Successful resolution, including the fallback, is cached for the class lifetime.
     * Concurrent first callers may perform resolution more than once. Callers must
     * use this method in a runtime where Fabric metadata access is available.
     * @return the nonblank friendly version, or {@code dev} when metadata is absent or blank
     */
    public static String version() {
        String cached = cachedVersion;
        if (cached != null) return cached;

        String resolved = FabricLoader.getInstance()
                .getModContainer(MOD_ID)
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .filter(value -> value != null && !value.isBlank())
                .orElse(FALLBACK_VERSION);
        cachedVersion = resolved;
        return resolved;
    }

    /**
     * Formats the version for display with the distribution suffix when applicable.
     * The suffix is empty for non-release and full-profile distributions.
     * @return the version alone or the version followed by a space and distribution suffix
     */
    public static String displayVersion() {
        String suffix = DistributionCapabilities.displaySuffix();
        return suffix.isBlank() ? version() : version() + " " + suffix;
    }

    /**
     * Tests for the development mixin configuration resource at class initialization.
     * This does not test Fabric's development-environment flag or whether a mixin is active.
     * @return true if the resource was present
     */
    public static boolean isDevelopmentBuild() {
        return DEVELOPMENT_BUILD;
    }
}
