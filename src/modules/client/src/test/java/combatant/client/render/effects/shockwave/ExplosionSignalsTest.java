/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.shockwave;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static combatant.client.render.effects.shockwave.ExplosionSignals.Source.*;

class ExplosionSignalsTest {
    private static ExplosionSignals.Signal at(double x, long time, ExplosionSignals.Source source, float power) {
        return new ExplosionSignals.Signal(x, 64, 0, power, time, source);
    }

    @Test void packetWinsOverEarlierFallbacks() {
        var signals = new ExplosionSignals();
        signals.accept(at(0.1, 10, SOUND, 4));
        signals.accept(at(0, 20, PARTICLE, 2));
        assertTrue(signals.drain(25).isEmpty());
        signals.accept(at(0, 30, PACKET, 6));
        var result = signals.drain(30);
        assertEquals(1, result.size());
        assertTrue(result.get(0).source() == PACKET);
        assertEquals(6, result.get(0).power());
        assertTrue(signals.drain(500).isEmpty());
    }

    @Test void closeDistinctPacketsAreNotMerged() {
        var signals = new ExplosionSignals();
        signals.accept(at(0, 10, PACKET, 4));
        signals.accept(at(0, 11, PACKET, 4));
        signals.accept(at(0, 12, SOUND, 4));
        signals.accept(at(0, 13, SOUND, 4));
        signals.accept(at(0, 14, PARTICLE, 4));
        signals.accept(at(0, 15, PARTICLE, 4));
        assertEquals(2, signals.drain(16).size());
        assertTrue(signals.drain(500).isEmpty());
    }

    @Test void lateFallbackMatchesEmittedPacket() {
        var signals = new ExplosionSignals();
        signals.accept(at(0, 10, PACKET, 4));
        assertEquals(1, signals.drain(11).size());
        signals.accept(at(0.2, 80, SOUND, 4));
        signals.accept(at(0.3, 90, PARTICLE, 4));
        assertTrue(signals.drain(300).isEmpty());
    }

    @Test void fallbackOnlyAndDistantSignalsRemainSeparate() {
        var signals = new ExplosionSignals();
        signals.accept(at(0, 0, SOUND, 4));
        signals.accept(at(0.5, 15, PARTICLE, 2));
        signals.accept(at(3, 15, PARTICLE, 2));
        assertTrue(signals.drain(149).isEmpty());
        assertEquals(1, signals.drain(150).size());
        assertEquals(1, signals.drain(165).size());
        assertTrue(signals.drain(166).isEmpty());
    }

    @Test void expiredGroupsAndInvalidInput() {
        var signals = new ExplosionSignals();
        signals.accept(at(Double.NaN, 0, PACKET, 4));
        signals.accept(at(0, 0, PACKET, Float.POSITIVE_INFINITY));
        signals.accept(at(0, 0, PACKET, 0));
        assertTrue(signals.drain(10).isEmpty());
        signals.accept(at(0, 10, PACKET, 4));
        assertEquals(1, signals.drain(10).size());
        signals.drain(400);
        signals.accept(at(0, 401, SOUND, 4));
        assertEquals(1, signals.drain(551).size());
        signals.accept(at(0, 552, PACKET, 4));
        signals.clear();
        assertTrue(signals.drain(1000).isEmpty());
    }

    @Test void burstBudgetIsBounded() {
        var signals = new ExplosionSignals();
        for (int i = 0; i < 1000; i++) signals.accept(at(i, 0, PACKET, 4));
        assertEquals(96, signals.drain(1).size());
        assertTrue(signals.drain(2).isEmpty());
    }
}
