/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import java.util.SplittableRandom;

/**
 * Deterministic transaction-ping ID generators matching {@code AntiCheatFingerprint} families.
 */
@FunctionalInterface
public interface TransactionIdGenerator {

    int nextId();

    /**
     * Grim-style negative decrementing short counter: {@code -1, -2, ..., -32767, 0, -1, ...}.
     */
    static TransactionIdGenerator grimDecrementing() {
        return new TransactionIdGenerator() {
            private int current = 0;

            @Override
            public int nextId() {
                if (current == -32767) {
                    current = 0;
                    return 0;
                }
                current--;
                return current;
            }
        };
    }

    /**
     * Vulcan-style positive incrementing counter: {@code 0, 1, 2, ...}.
     */
    static TransactionIdGenerator vulcanIncrementing() {
        return new TransactionIdGenerator() {
            private int current = 0;

            @Override
            public int nextId() {
                return current++;
            }
        };
    }

    /**
     * Seeded pseudo-random transaction IDs (non-sequential).
     */
    static TransactionIdGenerator deterministicRandom(long seed) {
        SplittableRandom rng = new SplittableRandom(seed);
        return () -> rng.nextInt(-30000, 30000);
    }
}
