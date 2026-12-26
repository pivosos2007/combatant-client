/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScoreboardSnapshotTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void sortsOncePerTickButImmediatelyPicksUpAReplacementObjective() {
        var board = new net.minecraft.world.scores.Scoreboard();
        var first = board.addObjective("first", ObjectiveCriteria.DUMMY, Component.literal("First"),
                ObjectiveCriteria.RenderType.INTEGER, false, null);
        var next = board.addObjective("next", ObjectiveCriteria.DUMMY, Component.literal("Next"),
                ObjectiveCriteria.RenderType.INTEGER, false, null);
        var score = board.getOrCreatePlayerScore(ScoreHolder.forNameOnly("Alex"), first);
        score.set(7);
        var cache = new Scoreboard.TickSidebar();
        var frame = cache.lines(first);
        assertEquals(1, frame.size());
        score.set(8);
        for (int i = 0; i < 12; i++) assertSame(frame, cache.lines(first));
        cache.invalidate();
        assertEquals("8", cache.lines(first).getFirst().value().getString());
        assertTrue(cache.lines(next).isEmpty());
        assertTrue(cache.lines(null).isEmpty());
    }
}
