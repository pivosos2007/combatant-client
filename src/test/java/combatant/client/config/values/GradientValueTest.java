/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.config.values;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static combatant.client.config.values.GradientValue.*;
import static org.junit.jupiter.api.Assertions.*;

class GradientValueTest {
    private static Stop stop(String id, float position, int argb, boolean rainbow) {
        return new Stop(id, position, new ColorValue.Semantic(argb, rainbow));
    }

    private static Spec initial() { return Spec.twoStop(true, 0xff123456, 0xffabcdef, 45f); }

    @Test void immutableOrderedSnapshotAndHardEdges() {
        var rows = new ArrayList<>(List.of(stop("a", 0f, -1, false), stop("b", .5f, -1, true),
                stop("c", .5f, 0x80123456, false), stop("d", 1f, 0, false)));
        var spec = new Spec(false, 360f, rows);
        var value = new GradientValue("g", spec, new Constraints(4, true, true));
        rows.clear();
        assertSame(spec, value.get());
        assertEquals(0f, spec.angleDegrees());
        assertEquals(List.of("a", "b", "c", "d"), spec.stops().stream().map(Stop::id).toList());
        assertThrows(UnsupportedOperationException.class, () -> spec.stops().clear());
        assertFalse(spec.enabled());
        assertTrue(spec.stops().get(1).color().rainbow());
    }

    @Test void rejectsBadShapeWithoutImplicitSortingOrClamping() {
        var a = stop("a", 0f, -1, false);
        var b = stop("b", 1f, -1, false);
        assertThrows(IllegalArgumentException.class, () -> new Stop("", 0f, a.color()));
        assertThrows(IllegalArgumentException.class, () -> new Stop("x", Float.NaN, a.color()));
        assertThrows(IllegalArgumentException.class, () -> new Stop("x", 1.01f, a.color()));
        assertThrows(IllegalArgumentException.class, () -> new Spec(true, Float.POSITIVE_INFINITY, List.of(a, b)));
        assertThrows(IllegalArgumentException.class, () -> new Spec(true, 361f, List.of(a, b)));
        assertThrows(IllegalArgumentException.class, () -> new Spec(true, 0f, List.of(b, a)));
        assertThrows(IllegalArgumentException.class, () -> new Spec(true, 0f, List.of(a, stop("a", 1f, -1, false))));
        assertThrows(IllegalArgumentException.class, () -> new Spec(true, 0f, List.of(a, stop("x", .5f, -1, false))));
    }

    @Test void modelCapabilitiesAreIndependentOfSpecAndRejectWholeProposal() {
        var value = new GradientValue("g", initial(), new Constraints(2, false, false));
        var before = value.get();
        var alpha = Spec.twoStop(true, 0x80123456, -1, 0f);
        var rainbow = new Spec(true, 0f, List.of(stop("a", 0f, -1, true), stop("b", 1f, -1, false)));
        var extra = new Spec(true, 0f, List.of(stop("a", 0f, -1, false), stop("b", .5f, -1, false), stop("c", 1f, -1, false)));
        for (var invalid : List.of(alpha, rainbow, extra)) {
            assertNull(value.prepare(invalid));
            assertThrows(IllegalArgumentException.class, () -> value.set(invalid));
            assertSame(before, value.get());
            assertEquals(0L, value.revision());
        }
    }

    @Test void onePublicationForWholeEditAndTieOrderIsObservable() throws Exception {
        var a = stop("a", 0f, -1, false);
        var b = stop("b", .5f, -1, false);
        var c = stop("c", .5f, 0xff112233, false);
        var d = stop("d", 1f, -1, false);
        var before = new Spec(true, 0f, List.of(a, b, c, d));
        var value = new GradientValue("g", before, new Constraints(4, true, false));
        var seen = new ArrayList<Spec>();
        try (var listener = value.subscribe(ignored -> seen.add(value.get()))) {
            value.set(new Spec(true, 360f, List.of(a, b, c, d)));
            assertSame(before, value.get());
            assertEquals(0L, value.revision());
            var next = new Spec(false, 90f, List.of(a, c, b, d));
            value.set(next);
            assertSame(next, value.get());
            assertEquals(List.of(next), seen);
            assertEquals(1L, value.revision());
        }
    }

    @Test void persistedRoundTripAndInvalidLoadDoesNotPartiallyMutate() throws Exception {
        var spec = new Spec(false, 127.5f, List.of(stop("left", 0f, 0, false),
                stop("middle", .125f, 0x7f112233, true), stop("right", 1f, -1, false)));
        var caps = new Constraints(4, true, true);
        var source = new GradientValue("g", spec, caps);
        var target = new GradientValue("g", initial(), caps);
        var seen = new ArrayList<Spec>();
        try (var listener = target.subscribe(ignored -> seen.add(target.get()))) {
            target.fromJson(source.toJson());
            assertEquals(spec, target.get());
            assertEquals(List.of(spec), seen);
            var saved = target.get();
            target.fromJson(source.toJson());
            target.fromJson(Map.of("enabled", true, "angleDegrees", 0, "stops", List.of(
                    Map.of("id", "a", "position", 0, "color", "#FFFFFFFF"),
                    Map.of("id", "b", "position", 1.00001, "color", "#FF112233"))));
            target.fromJson(Map.of("enabled", true));
            assertSame(saved, target.get());
            assertEquals(1L, target.revision());
        }
    }
}
