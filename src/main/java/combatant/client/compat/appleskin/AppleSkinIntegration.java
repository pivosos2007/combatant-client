/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.compat.appleskin;

import combatant.client.config.subsystem.AppleSkinConfig;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeState;
import net.minecraft.world.entity.player.Player;

public final class AppleSkinIntegration {
    private AppleSkinIntegration() { }

    public static boolean isEnabled() {
        return permitsDisplay(ClientRuntime.state()) && AppleSkinConfig.get().enabled();
    }

    static boolean permitsDisplay(ClientRuntimeState state) {
        return state == ClientRuntimeState.ACTIVE;
    }

    public static boolean showVanillaHud() {
        return isEnabled() && AppleSkinConfig.get().vanillaHud();
    }

    public static boolean showDebugInfo() {
        return isEnabled() && AppleSkinConfig.get().debugInfo();
    }

    /** A forecast of the absolute health target and normalized flash opacity for the held food. */
    public record HealthPreview(float targetHealth, float alpha) {
        public static final HealthPreview NONE = new HealthPreview(0f, 0f);

        public HealthPreview {
            targetHealth = Float.isFinite(targetHealth) ? Math.max(0f, targetHealth) : 0f;
            alpha = Float.isFinite(alpha) ? Math.clamp(alpha, 0f, 1f) : 0f;
        }

        public float restoredHealth(float current, float maximum) {
            return Math.max(0f, Math.min(maximum, targetHealth) - current);
        }
    }

    public static HealthPreview healthPreview(Player player) {
        if (!isEnabled()) return HealthPreview.NONE;
        return FoodHudOverlay.INSTANCE.healthPreview(player);
    }
}
