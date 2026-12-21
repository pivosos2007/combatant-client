/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import net.minecraft.world.food.FoodData;

public final class FoodSyncClient {
    private static boolean naturalRegeneration = true;
    private static boolean naturalRegenerationConfirmed;
    private static boolean saturationConfirmed;
    private static boolean exhaustionConfirmed;
    private static Object trackedPlayer;

    private FoodSyncClient() { }

    public static boolean naturalRegeneration() {
        return naturalRegeneration;
    }

    public static boolean naturalRegenerationConfirmed() {
        return naturalRegenerationConfirmed;
    }

    public static boolean saturationConfirmed() {
        return saturationConfirmed;
    }

    public static boolean exhaustionConfirmed() {
        return exhaustionConfirmed;
    }

    /** Returns true when the tracked local player changed, after clearing connection-scoped state. */
    public static boolean observePlayer(Object player) {
        if (trackedPlayer == player) return false;
        trackedPlayer = player;
        resetState();
        return true;
    }

    public static void reset() {
        trackedPlayer = null;
        resetState();
    }

    private static void resetState() {
        naturalRegeneration = true;
        naturalRegenerationConfirmed = false;
        saturationConfirmed = false;
        exhaustionConfirmed = false;
    }

    public static boolean applySaturation(FoodData data, float raw) {
        float value = FoodSyncLogic.sanitizeSaturation(raw);
        if (!Float.isFinite(value)) return false;
        data.setSaturation(value);
        saturationConfirmed = true;
        return true;
    }

    public static boolean applyExhaustion(FoodExhaustionAccess access, float raw) {
        float value = FoodSyncLogic.sanitizeExhaustion(raw);
        if (!Float.isFinite(value)) return false;
        access.combatant$setExhaustion(value);
        exhaustionConfirmed = true;
        return true;
    }

    public static void applyNaturalRegeneration(boolean value) {
        naturalRegeneration = value;
        naturalRegenerationConfirmed = true;
    }
}
