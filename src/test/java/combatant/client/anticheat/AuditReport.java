/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Aggregated result of running one or more {@link AntiCheatProfile}s over a {@link HeadlessSession}.
 */
public record AuditReport(
        long ticks,
        int packets,
        List<Violation> violations
) {
    public AuditReport {
        violations = List.copyOf(violations);
    }

    public boolean passed() {
        return violations.isEmpty();
    }

    public List<Violation> violationsFor(String profile) {
        return violations.stream()
                .filter(v -> v.profile().equals(profile))
                .toList();
    }

    public boolean hasViolation(String profile, String checkPrefix) {
        return violations.stream()
                .anyMatch(v -> v.profile().equals(profile) && v.check().startsWith(checkPrefix));
    }

    public String summary() {
        if (violations.isEmpty()) {
            return "PASS (" + ticks + " ticks, " + packets + " packets, 0 violations)";
        }
        String details = violations.stream()
                .map(Violation::toString)
                .collect(Collectors.joining("\n  "));
        return "FAIL (" + ticks + " ticks, " + packets + " packets, " + violations.size()
                + " violations):\n  " + details;
    }
}
