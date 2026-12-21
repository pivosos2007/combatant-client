/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.target;

import net.minecraft.world.entity.Entity;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Records client-observed hit timestamps for presentation consumers without depending on a HUD.
 * Entries are keyed by entity ID and removed by the consumer once the flash expires.
 */
public final class TargetHitFlashTracker {
    private static final ConcurrentHashMap<Integer, Long> HIT_FLASH_MS_BY_ID = new ConcurrentHashMap<>();

    private TargetHitFlashTracker() {
    }

    public static void notifyHit(Entity target) {
        if (target != null) notifyHit(target.getId());
    }

    public static void notifyHit(int entityId) {
        HIT_FLASH_MS_BY_ID.put(entityId, System.currentTimeMillis());
    }

    public static Long hitAt(int entityId) {
        return HIT_FLASH_MS_BY_ID.get(entityId);
    }

    public static void clearHit(int entityId) {
        HIT_FLASH_MS_BY_ID.remove(entityId);
    }
}
