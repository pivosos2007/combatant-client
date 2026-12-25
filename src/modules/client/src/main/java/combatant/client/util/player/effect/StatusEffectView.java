/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.effect;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSets;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * Syncs status effects from client entities (no raw packets) and provides HUD-friendly subsets.
 */
public enum StatusEffectView {
    ;

    /** Minimum interval between full tracker syncs; inference still ticks every 15 ms. */
    static final long SYNC_INTERVAL_NANOS = 75_000_000L;

    private static final List<Holder<MobEffect>> HUD_EFFECTS = List.of(
            MobEffects.STRENGTH,
            MobEffects.FIRE_RESISTANCE,
            MobEffects.SPEED,
            MobEffects.SLOWNESS,
            MobEffects.RESISTANCE,
            MobEffects.ABSORPTION,
            MobEffects.REGENERATION
    );

    // Render-thread scratch state, reused so a frame with unchanged players allocates nothing here.
    private static final IntOpenHashSet SCRATCH_IDS = new IntOpenHashSet();
    private static final IntOpenHashSet SYNCED_IDS = new IntOpenHashSet();
    private static WeakReference<ClientLevel> syncedLevel = new WeakReference<>(null);
    private static long lastSyncNanos;
    private static boolean syncedOnce;

    public static void sync(Minecraft mc) {
        if (mc == null || mc.level == null) return;
        // Keep inference on its own 15 ms cadence even while the tracker sync below is throttled.
        StatusEffectInference.tick(mc);

        ClientLevel level = mc.level;
        var players = level.players();
        SCRATCH_IDS.clear();
        if (players != null) {
            for (int i = 0, size = players.size(); i < size; i++) {
                Player player = players.get(i);
                if (player != null) SCRATCH_IDS.add(player.getId());
            }
        }

        long now = System.nanoTime();
        boolean levelChanged = syncedLevel.get() != level;
        boolean rosterChanged = !SCRATCH_IDS.equals(SYNCED_IDS);
        if (!levelChanged && !rosterChanged && !shouldSync(now, lastSyncNanos, syncedOnce)) {
            return;
        }

        if (levelChanged) {
            syncedLevel = new WeakReference<>(level);
        }
        syncedOnce = true;
        lastSyncNanos = now;
        SYNCED_IDS.clear();
        SYNCED_IDS.addAll(SCRATCH_IDS);

        if (players == null || players.isEmpty()) {
            StatusEffectTracker.pruneMissing(IntSets.EMPTY_SET);
            StatusEffectTracker.tickHeuristics();
            return;
        }
        for (int i = 0, size = players.size(); i < size; i++) {
            Player player = players.get(i);
            if (player == null) continue;
            StatusEffectTracker.syncEntity(player.getId(), player.getActiveEffects());
        }
        StatusEffectTracker.pruneMissing(SCRATCH_IDS);
        StatusEffectTracker.tickHeuristics();
    }

    static boolean shouldSync(long nowNanos, long lastSyncNanos, boolean syncedOnce) {
        return !syncedOnce || nowNanos - lastSyncNanos >= SYNC_INTERVAL_NANOS;
    }

    public static List<MobEffectInstance> collectHudEffects(Player player) {
        if (player == null) return List.of();
        List<MobEffectInstance> active = StatusEffectAccess.all(player);
        if (active.isEmpty()) return List.of();

        List<MobEffectInstance> out = null;
        for (Holder<MobEffect> effect : HUD_EFFECTS) {
            for (MobEffectInstance inst : active) {
                if (inst.getEffect().equals(effect)) {
                    if (out == null) out = new ArrayList<>(HUD_EFFECTS.size());
                    out.add(inst);
                    break;
                }
            }
        }
        return out == null ? List.of() : out;
    }
}
