/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class CombatantShutdownTest {

    @Test
    void continuesSubsequentStepsWhenEarlierStepThrowsRuntimeException() {
        List<String> executed = new ArrayList<>();

        Combatant.runShutdownSteps(List.of(
                new Combatant.ShutdownStep("first", () -> executed.add("first")),
                new Combatant.ShutdownStep("failing", () -> {
                    executed.add("failing");
                    throw new IllegalStateException("simulated failure");
                }),
                new Combatant.ShutdownStep("third", () -> executed.add("third")),
                new Combatant.ShutdownStep("fourth", () -> executed.add("fourth"))
        ));

        assertEquals(List.of("first", "failing", "third", "fourth"), executed);
    }

    @Test
    void propagatesFatalError() {
        List<String> executed = new ArrayList<>();

        AssertionError thrown = assertThrows(AssertionError.class, () -> Combatant.runShutdownSteps(List.of(
                new Combatant.ShutdownStep("first", () -> executed.add("first")),
                new Combatant.ShutdownStep("error", () -> {
                    executed.add("error");
                    throw new AssertionError("fatal");
                }),
                new Combatant.ShutdownStep("after-error", () -> executed.add("after-error"))
        )));

        assertEquals("fatal", thrown.getMessage());
        assertEquals(List.of("first", "error"), executed);
    }
}
