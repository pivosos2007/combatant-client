/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import java.nio.file.Path;

/** Test-only scope that redirects configuration paths to an isolated temp root. */
public final class ConfigTestSupport implements AutoCloseable {
    private final AutoCloseable scope;

    private ConfigTestSupport(AutoCloseable scope) {
        this.scope = scope;
    }

    public static ConfigTestSupport useRoot(Path root) {
        return new ConfigTestSupport(ConfigPaths.useRootForTests(root));
    }

    @Override
    public void close() {
        try {
            scope.close();
        } catch (Exception failure) {
            throw new IllegalStateException("Failed to restore isolated config root", failure);
        }
    }
}
