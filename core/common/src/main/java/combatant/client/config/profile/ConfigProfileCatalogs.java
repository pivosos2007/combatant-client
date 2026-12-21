/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.profile;

import combatant.client.config.ConfigObject;

import java.util.ArrayList;
import java.util.List;

/** Registration seam connecting profile persistence to non-module config owner providers. */
public final class ConfigProfileCatalogs {
    private static final List<ConfigProfileSource> SOURCES = new ArrayList<>();

    private ConfigProfileCatalogs() {
    }

    public static synchronized void register(ConfigProfileSource source) {
        if (source == null || SOURCES.contains(source)) return;
        SOURCES.add(source);
    }

    public static synchronized boolean unregister(ConfigProfileSource source) {
        return source != null && SOURCES.remove(source);
    }

    static synchronized List<ConfigProfileSource> sources() {
        return List.copyOf(SOURCES);
    }

    static ConfigObject resolveOwner(String ownerId) {
        for (ConfigProfileSource source : sources()) {
            ConfigObject owner = source.resolveOwner(ownerId);
            if (owner != null) return owner;
        }
        return null;
    }
}
