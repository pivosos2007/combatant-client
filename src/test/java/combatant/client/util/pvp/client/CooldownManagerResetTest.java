/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.pvp.client;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

final class CooldownManagerResetTest {
    @Test
    void enterPvpThenClearResetsPvpState() {
        CooldownManager manager = new CooldownManager();
        assertFalse(inPvp(manager));
        assertEquals(0L, lastPvpExitMs(manager));

        manager.enterPvp();
        assertTrue(inPvp(manager));
        assertEquals(0L, lastPvpExitMs(manager));

        setLastPvpExitMs(manager, 1234L);
        manager.clear();
        assertFalse(inPvp(manager));
        assertEquals(0L, lastPvpExitMs(manager));
    }

    @Test
    void clearWhenNotInPvpIsHarmlessAndIdempotent() {
        CooldownManager manager = new CooldownManager();
        assertDoesNotThrow(manager::clear);
        assertDoesNotThrow(manager::clear);
        assertFalse(inPvp(manager));
        assertEquals(0L, lastPvpExitMs(manager));
    }

    private static boolean inPvp(CooldownManager manager) {
        return (Boolean) read(manager, "inPvp");
    }

    private static long lastPvpExitMs(CooldownManager manager) {
        return (Long) read(manager, "lastPvpExitMs");
    }

    private static Object read(CooldownManager manager, String name) {
        try {
            return field(name).get(manager);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to read CooldownManager." + name, e);
        }
    }

    private static void setLastPvpExitMs(CooldownManager manager, long value) {
        try {
            field("lastPvpExitMs").setLong(manager, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to write CooldownManager.lastPvpExitMs", e);
        }
    }

    private static Field field(String name) {
        try {
            Field field = CooldownManager.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException e) {
            throw new AssertionError("Missing CooldownManager." + name, e);
        }
    }
}
