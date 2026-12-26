/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.player;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class HotbarPresetTest {
    private static final String A = "minecraft:apple";
    private static final String B = "minecraft:bread";
    private static final String C = "minecraft:carrot";

    private static String[] inventory(String... contents) {
        var slots = new String[36];
        Arrays.fill(slots, "");
        System.arraycopy(contents, 0, slots, 0, contents.length);
        return slots;
    }

    @Test void roundTripsEmptySlotsAndPotionTypesAndRejectsBadInput() {
        String healing = "minecraft:splash_potion#minecraft:healing";
        var preset = HotbarPreset.capture(inventory("", healing, A));
        assertEquals(preset, HotbarPreset.decode(preset.encode()));
        assertEquals(1, preset.missing(inventory("", "minecraft:splash_potion#minecraft:poison", A)));
        assertNull(HotbarPreset.decode(",,,,,,,,"));
        assertNull(HotbarPreset.decode("missing:slots"));
        assertNull(HotbarPreset.decode("bad input,,,,,,,,"));
        assertNull(HotbarPreset.decode("minecraft:apple,,,,,,,,,"));
        assertNull(HotbarPreset.capture(inventory()));
    }

    @Test void keepsCorrectDuplicatesAndPrefersAnExchangeThatFixesTwoSlots() {
        var preset = HotbarPreset.capture(inventory(A, A, B, C));
        var items = inventory(A, B, A, B);
        items[12] = A;
        assertEquals(new HotbarPreset.Move(2, 1), preset.next(items));
        var shortfall = inventory(A, "", B, C);
        assertNull(preset.next(shortfall));
        assertEquals(1, preset.missing(shortfall));
    }

    @Test void handlesCyclesAndShortagesWithoutCreatingItemsOrRepeatingMoves() {
        Random random = new Random(17);
        String[] kinds = {"", A, B, C};
        for (int run = 0; run < 500; run++) {
            String[] target = inventory(A);
            String[] actual = inventory();
            for (int i = 1; i < 9; i++) target[i] = kinds[random.nextInt(4)];
            for (int i = 0; i < 12; i++) actual[i] = kinds[random.nextInt(4)];
            var preset = HotbarPreset.capture(target);
            int unavailable = 0;
            for (String kind : new String[]{A, B, C}) {
                unavailable += Math.max(0, count(target, kind) - count(actual, kind));
            }
            for (var move = preset.next(actual); move != null; move = preset.next(actual)) {
                int before = preset.missing(actual);
                String old = actual[move.target()];
                actual[move.target()] = actual[move.source()];
                actual[move.source()] = old;
                assertTrue(preset.missing(actual) < before);
            }
            assertEquals(unavailable, preset.missing(actual));
        }
    }

    private static int count(String[] items, String kind) {
        return (int) Arrays.stream(items).filter(kind::equals).count();
    }
}
