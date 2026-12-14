/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.hud.nondraggable.impl;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class DynamicIslandBoundsPhaseTest {
    @Test
    void activeTabBoundsFollowFrameTargetsAfterRuntimeLayout() {
        var activeStyle = UiStyle.builder().absolute(true).offsetX(4).offsetY(4)
                .width(40).height(20).build();
        var activeSpec = new UiNodeSpec("clickgui:active", UiNodeType.SHAPE,
                UiProps.EMPTY, activeStyle, "", List.of());
        var runtime = new UiRuntime();
        runtime.setTree(UiNodeSpec.panel("root", UiStyle.DEFAULT, activeSpec));
        runtime.layout(null, 10, 20, 200, 28);
        var active = runtime.root().children().getFirst();
        var authored = active.bounds();

        // The retained template is unchanged during retargeting and reversal.
        var frames = List.of(new UiBounds(40, 24, 48, 20),
                new UiBounds(75, 24, 64, 20), new UiBounds(75, 24, 64, 20),
                new UiBounds(28, 24, 44, 20), authored);
        for (int i = 0; i < frames.size(); i++) {
            var target = frames.get(i);
            if (i == 2) runtime.layout(null, 10, 20, 240, 28);
            // Null render context exercises the real frame/layout boundary without a GPU.
            runtime.render(null, () -> runtime.patchBoundsByKey(Map.of("clickgui:active", target)));
            assertSame(active, runtime.root().children().getFirst());
            assertEquals(target, active.bounds(), "animated bounds at frame " + i);
        }
    }
}
