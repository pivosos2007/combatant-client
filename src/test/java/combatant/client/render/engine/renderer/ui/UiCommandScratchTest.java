/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.RhiDrawCommand;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiCommandScratchTest {
    @Test
    void nativeClipCommandScratchReusesAndClears() {
        ArrayList<RhiGraphicsCommand> first = UiDrawTransport.acquireCommands();
        assertTrue(first.isEmpty());
        first.add(null);
        UiDrawTransport.releaseCommands(first);
        assertTrue(first.isEmpty());
        ArrayList<RhiGraphicsCommand> second = UiDrawTransport.acquireCommands();
        assertSame(first, second);
        assertTrue(second.isEmpty());
        UiDrawTransport.releaseCommands(second);
    }

    @Test
    void directTexturedCommandScratchReusesAndClears() {
        ArrayList<RhiDrawCommand> first = UiDirectTexturedRenderer.acquireCommands();
        assertTrue(first.isEmpty());
        first.add(null);
        UiDirectTexturedRenderer.releaseCommands(first);
        assertTrue(first.isEmpty());
        ArrayList<RhiDrawCommand> second = UiDirectTexturedRenderer.acquireCommands();
        assertSame(first, second);
        assertTrue(second.isEmpty());
        UiDirectTexturedRenderer.releaseCommands(second);
    }
}
