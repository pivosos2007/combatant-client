/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.depth;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DepthFeatureCaptureTest {
    @Test
    void restoresConsumedListWithIdentityAndDuplicates() {
        Object first = new Object();
        Object second = new Object();
        Object selected = new Object();
        var target = new ArrayList<>(List.of(first, second, first));
        DepthFeatureCapture.withBorrowedStates(target, List.of(selected), () -> {
            assertEquals(List.of(selected), target);
            target.clear();
        });
        assertEquals(3, target.size());
        assertSame(first, target.get(0));
        assertSame(second, target.get(1));
        assertSame(first, target.get(2));
    }

    @Test
    void restoresAfterFailedSubmission() {
        var target = new ArrayList<>(List.of("first", "second"));
        var failure = new IllegalStateException("submit failure");
        assertSame(failure, assertThrows(IllegalStateException.class, () ->
                DepthFeatureCapture.withBorrowedStates(target, List.of("selected"), () -> {
                    target.clear();
                    throw failure;
                })));
        assertEquals(List.of("first", "second"), target);
    }

    @Test
    void acceptsIdenticalSelectionListWithoutErasingSelection() {
        var target = new ArrayList<>(List.of("a", "b"));
        DepthFeatureCapture.withBorrowedStates(target, target, () -> {
            assertEquals(List.of("a", "b"), target);
            target.add("temporary");
        });
        assertEquals(List.of("a", "b"), target);
    }
}
