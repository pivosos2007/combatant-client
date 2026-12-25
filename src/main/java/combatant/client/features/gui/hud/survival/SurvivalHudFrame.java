/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.survival;

import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.RenderFrameContext;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

import java.lang.ref.WeakReference;
import java.util.Objects;

/** Render-thread cache shared by the local survival HUD consumers. */
public final class SurvivalHudFrame {
    private static long frameId = Long.MIN_VALUE;
    private static WeakReference<LocalPlayer> owner = new WeakReference<>(null);
    private static WeakReference<Level> world = new WeakReference<>(null);
    private static SurvivalHudSnapshot snapshot;

    private SurvivalHudFrame() { }

    /**
     * Returns one snapshot per Combatant frame and player/world identity.
     * Without an active frame context, returns an uncached snapshot without opening a render frame.
     */
    public static SurvivalHudSnapshot current(LocalPlayer player) {
        Objects.requireNonNull(player);
        RenderFrameContext context = CombatantRenderSystem.currentContext();
        Level level = player.level();
        boolean sameOwner = owner.get() == player && world.get() == level;
        if (context == null) {
            return SurvivalHudSnapshot.capture(player, sameOwner ? snapshot : null);
        }
        if (sameOwner && snapshot != null && frameId == context.frameId()) return snapshot;
        snapshot = SurvivalHudSnapshot.capture(player, sameOwner ? snapshot : null);
        if (!sameOwner) {
            owner = new WeakReference<>(player);
            world = new WeakReference<>(level);
        }
        frameId = context.frameId();
        return snapshot;
    }
}
