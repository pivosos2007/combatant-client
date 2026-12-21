/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

/** Mixed into FoodData so the client can apply exhaustion values synchronized by a supporting server. */
public interface FoodExhaustionAccess {
    float combatant$getExhaustion();

    void combatant$setExhaustion(float value);
}
