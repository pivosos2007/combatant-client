/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

public final class UiScriptTestModules {
    private UiScriptTestModules() {}

    static String apiSource(String file) throws IOException {
        try (var stream = Objects.requireNonNull(UiScriptTestModules.class.getResourceAsStream(
                "/assets/combatant/ui/api/" + file))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    public static UiScriptModule load(Map<UiScriptModuleId, String> sources, UiScriptModuleId entry)
            throws IOException {
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }
}
