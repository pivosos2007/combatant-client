/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.pvp;

import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.util.pvp.client.CooldownManager;
import combatant.client.util.pvp.client.CooldownsState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

final class PvpStateResetTest {
    @BeforeEach
    void resetBefore() {
        PvpState.reset();
    }

    @AfterEach
    void resetAfter() {
        PvpState.reset();
    }

    private static PvpChatParser.Result activeChat(PvpTagSource source, String opponent, float seconds, int health) {
        return new PvpChatParser.Result(source, opponent, seconds, health, true, false);
    }

    @Test
    void applyChatPopulatesStateAndResetClearsEverything() {
        PvpState.applyChat(activeChat(PvpTagSource.GIVEN, "Steve", 12.5f, 20), 1234L);
        assertTrue(PvpState.isActive());
        assertEquals("Steve", PvpState.getOpponentName());
        assertEquals(12.5f, PvpState.getSecondsLeft().floatValue(), 0.0001f);
        assertEquals(12.5f, PvpState.getMaxSeconds().floatValue(), 0.0001f);
        assertEquals(Integer.valueOf(20), PvpState.getOpponentHealth());
        assertEquals(PvpTagSource.GIVEN, PvpState.getTagSource());
        assertEquals(1234L, PvpState.getLastUpdateMs());
        assertEquals(12500L, PvpState.getPredictedRemainingMs());
        assertTrue(managerInPvp());
        assertEquals(0L, managerLastPvpExitMs());

        PvpState.applyChat(activeChat(PvpTagSource.RECEIVED, "Alex", 5f, 10), 2000L);
        assertTrue(PvpState.isActive());
        assertEquals("Alex", PvpState.getOpponentName());
        assertEquals(PvpTagSource.RECEIVED, PvpState.getTagSource());
        assertEquals(12.5f, PvpState.getMaxSeconds().floatValue(), 0.0001f);
        assertEquals(5f, PvpState.getSecondsLeft().floatValue(), 0.0001f);
        assertEquals(2000L, PvpState.getLastUpdateMs());

        PvpState.reset();
        assertFalse(PvpState.isActive());
        assertNull(PvpState.getOpponentName());
        assertNull(PvpState.getSecondsLeft());
        assertNull(PvpState.getMaxSeconds());
        assertNull(PvpState.getOpponentHealth());
        assertEquals(PvpTagSource.UNKNOWN, PvpState.getTagSource());
        assertEquals(0L, PvpState.getLastUpdateMs());
        assertEquals(0L, PvpState.getPredictedRemainingMs());
        assertFalse(managerInPvp());
        assertEquals(0L, managerLastPvpExitMs());
    }

    @Test
    void resetWhenInactiveIsHarmlessAndIdempotent() {
        assertFalse(PvpState.isActive());
        assertFalse(managerInPvp());
        assertDoesNotThrow(PvpState::reset);
        assertDoesNotThrow(PvpState::reset);
        assertFalse(PvpState.isActive());
        assertNull(PvpState.getOpponentName());
        assertNull(PvpState.getSecondsLeft());
        assertNull(PvpState.getMaxSeconds());
        assertNull(PvpState.getOpponentHealth());
        assertEquals(PvpTagSource.UNKNOWN, PvpState.getTagSource());
        assertEquals(0L, PvpState.getLastUpdateMs());
        assertFalse(managerInPvp());
        assertEquals(0L, managerLastPvpExitMs());
    }

    @Test
    void overlayStateAndResetClearAllFieldsIncludingGraceTimestamp() {
        PvpState.applyOverlay(new PvpOverlayParser.Result(true, 9f, "Alex", 18, false), 300L);
        assertTrue(PvpState.isActive());
        assertEquals("Alex", PvpState.getOpponentName());
        assertEquals(9f, PvpState.getSecondsLeft().floatValue(), 0.0001f);
        assertEquals(9f, PvpState.getMaxSeconds().floatValue(), 0.0001f);
        assertEquals(Integer.valueOf(18), PvpState.getOpponentHealth());
        assertEquals(PvpTagSource.UNKNOWN, PvpState.getTagSource());
        assertEquals(300L, PvpState.getLastUpdateMs());
        assertTrue(managerInPvp());
        setManagerLastPvpExitMs(5000L);

        PvpState.reset();
        assertFalse(PvpState.isActive());
        assertNull(PvpState.getOpponentName());
        assertNull(PvpState.getSecondsLeft());
        assertNull(PvpState.getMaxSeconds());
        assertNull(PvpState.getOpponentHealth());
        assertEquals(PvpTagSource.UNKNOWN, PvpState.getTagSource());
        assertEquals(0L, PvpState.getLastUpdateMs());
        assertFalse(managerInPvp());
        assertEquals(0L, managerLastPvpExitMs());
    }

    @Test
    void worldChangeResetsActiveStateAndCooldownManager() {
        PvpState.applyChat(activeChat(PvpTagSource.RECEIVED, "Alex", 8f, 16), 555L);
        assertTrue(PvpState.isActive());
        assertTrue(managerInPvp());

        PvpTracker.INSTANCE.onWorldChange(new WorldChangeEvent(WorldChangeEvent.Reason.DISCONNECT, null));
        assertFalse(PvpState.isActive());
        assertNull(PvpState.getOpponentName());
        assertNull(PvpState.getSecondsLeft());
        assertNull(PvpState.getMaxSeconds());
        assertNull(PvpState.getOpponentHealth());
        assertEquals(PvpTagSource.UNKNOWN, PvpState.getTagSource());
        assertEquals(0L, PvpState.getLastUpdateMs());
        assertFalse(managerInPvp());

        PvpState.applyChat(activeChat(PvpTagSource.GIVEN, "Steve", 4f, 12), 777L);
        assertTrue(PvpState.isActive());
        assertTrue(managerInPvp());
        PvpTracker.INSTANCE.onWorldChange(new WorldChangeEvent(WorldChangeEvent.Reason.LEVEL_CHANGE, null));
        assertFalse(PvpState.isActive());
        assertNull(PvpState.getOpponentName());
        assertFalse(managerInPvp());
    }

    private static boolean managerInPvp() {
        return (Boolean) managerField("inPvp");
    }

    private static long managerLastPvpExitMs() {
        return (Long) managerField("lastPvpExitMs");
    }

    private static Object managerField(String name) {
        try {
            return cooldownField(name).get(CooldownsState.MANAGER);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to read CooldownManager." + name, e);
        }
    }

    private static void setManagerLastPvpExitMs(long value) {
        try {
            cooldownField("lastPvpExitMs").setLong(CooldownsState.MANAGER, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to write CooldownManager.lastPvpExitMs", e);
        }
    }

    private static Field cooldownField(String name) {
        try {
            Field field = CooldownManager.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException e) {
            throw new AssertionError("Missing CooldownManager." + name, e);
        }
    }
}
