/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import java.util.List;

/**
 * Single deterministic anticheat check executed against packets and tick boundaries.
 */
public interface AntiCheatCheck {

    String name();

    void onPacket(HeadlessSession session, RecordedPacket packet, List<Violation> violations);

    default void onTickEnd(HeadlessSession session, List<Violation> violations) {
    }

    default void reset() {
    }
}
