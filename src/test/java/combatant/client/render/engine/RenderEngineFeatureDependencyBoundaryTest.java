/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine;

import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.prewarm.RenderPrewarmContributors;
import combatant.client.render.engine.prewarm.RenderPrewarmManager;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class RenderEngineFeatureDependencyBoundaryTest {
    @Test
    void compiledEngineClassesContainNoFeaturePackageReferences() throws Exception {
        for (Class<?> entry : List.of(RenderPrewarmManager.class, RenderPrewarmContributors.class,
                HudRenderContributions.class)) {
            for (Class<?> type : entry.getNestMembers()) {
                String resource = "/" + type.getName().replace('.', '/') + ".class";
                try (var input = type.getResourceAsStream(resource)) {
                    assertNotNull(input, resource);
                    String constants = new String(input.readAllBytes(), StandardCharsets.ISO_8859_1);
                    assertFalse(constants.contains("combatant/client/features/"), resource);
                    assertFalse(constants.contains("combatant.client.features."), resource);
                }
            }
        }
    }
}
