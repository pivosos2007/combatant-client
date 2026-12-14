/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import java.util.List;

/**
 * Named collection of {@link AntiCheatCheck}s representing one anticheat family.
 */
public interface AntiCheatProfile {

    String name();

    List<AntiCheatCheck> checks();

    default void onPacket(HeadlessSession session, RecordedPacket packet, List<Violation> violations) {
        for (AntiCheatCheck check : checks()) {
            check.onPacket(session, packet, violations);
        }
    }

    default void onTickEnd(HeadlessSession session, List<Violation> violations) {
        for (AntiCheatCheck check : checks()) {
            check.onTickEnd(session, violations);
        }
    }

    default void reset() {
        for (AntiCheatCheck check : checks()) {
            check.reset();
        }
    }
}
