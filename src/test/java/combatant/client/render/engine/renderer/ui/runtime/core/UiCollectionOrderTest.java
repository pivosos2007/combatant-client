/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.core;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static combatant.client.render.engine.renderer.ui.runtime.core.UiCollectionOrder.Direction.*;
import static combatant.client.render.engine.renderer.ui.runtime.core.UiCollectionOrder.Placement.*;
import static org.junit.jupiter.api.Assertions.*;

class UiCollectionOrderTest {
    private record Row(Object id, String label) { }

    @Test void relativeMovesUseExactTransportIdentityAndDoNotModifySource() {
        var a = new Row(1, "number");
        var b = new Row(BigInteger.ONE, "bigint");
        var c = new Row("1", "string");
        var d = new Row(9007199254740993L, "wide");
        var source = new ArrayList<>(List.of(a, b, c, d));
        var moved = UiCollectionOrder.move(source, Row::id, BigInteger.valueOf(9007199254740993L), 1L, BEFORE);
        assertTrue(moved.changed());
        assertEquals(List.of(d, a, b, c), moved.items());
        assertSame(d, moved.items().getFirst());
        assertEquals(List.of(a, b, c, d), source);
        assertThrows(UnsupportedOperationException.class, () -> moved.items().clear());
        assertEquals(List.of(b, c, d, a), UiCollectionOrder.move(source, Row::id, 1.0, d.id(), AFTER).items());
        assertFalse(UiCollectionOrder.move(source, Row::id, a.id(), b.id(), BEFORE).changed());
        assertFalse(UiCollectionOrder.move(source, Row::id, a.id(), 1L, AFTER).changed());
        assertFalse(UiCollectionOrder.step(source, Row::id, a.id(), EARLIER).changed());
        assertFalse(UiCollectionOrder.step(source, Row::id, d.id(), LATER).changed());
        assertEquals(List.of(b, a, c, d), UiCollectionOrder.step(source, Row::id, a.id(), LATER).items());
        source.clear();
        assertEquals(4, moved.items().size());
    }

    @Test void rejectsMissingOrDuplicateKeysEvenForNoOp() {
        var identity = Function.<Object>identity();
        assertThrows(IllegalArgumentException.class, () -> UiCollectionOrder.move(List.of(1, 2), identity, 1, 3, AFTER));
        assertThrows(IllegalArgumentException.class, () -> UiCollectionOrder.step(List.of(2, 3), identity, 1, LATER));
        assertThrows(IllegalArgumentException.class, () -> UiCollectionOrder.step(List.of(1, 1L), identity, 1, EARLIER));
        assertThrows(IllegalArgumentException.class, () -> UiCollectionOrder.move(List.of(-0.0, 0), identity, 0, 0, BEFORE));
        assertThrows(IllegalArgumentException.class, () -> UiCollectionOrder.move(List.of(9007199254740993L,
                BigInteger.valueOf(9007199254740993L)), identity, 9007199254740993L, 9007199254740993L, BEFORE));
        assertThrows(IllegalArgumentException.class, () -> UiCollectionOrder.step(List.of(1, Double.NaN), identity, 1, EARLIER));
    }

    @Test void allSmallListPositionsAndDirectionsAgreeWithReference() {
        for (int n = 1; n <= 24; n++) {
            var items = new ArrayList<Integer>();
            for (int i = 0; i < n; i++) items.add(i);
            for (int from = 0; from < n; from++) {
                for (int to = 0; to < n; to++) for (var placement : UiCollectionOrder.Placement.values()) {
                    var expected = new ArrayList<>(items);
                    if (from != to) {
                        expected.remove(Integer.valueOf(from));
                        int position = expected.indexOf(to);
                        expected.add(position + (placement == AFTER ? 1 : 0), from);
                    }
                    var result = UiCollectionOrder.move(items, Function.identity(), from, to, placement);
                    assertEquals(expected, result.items());
                    assertEquals(!items.equals(expected), result.changed());
                }
                for (var direction : UiCollectionOrder.Direction.values()) {
                    var expected = new ArrayList<>(items);
                    int target = from + (direction == EARLIER ? -1 : 1);
                    if (target >= 0 && target < n) java.util.Collections.swap(expected, from, target);
                    var result = UiCollectionOrder.step(items, Function.identity(), from, direction);
                    assertEquals(expected, result.items());
                    assertEquals(!items.equals(expected), result.changed());
                }
            }
        }
    }
}
