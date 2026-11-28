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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.player.Player;
import squeek.appleskin.api.event.HUDOverlayEvent;
import squeek.appleskin.client.HUDOverlayHandler;
import squeek.appleskin.ModConfig;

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

    /** The absolute health target and normalized flash opacity supplied by AppleSkin. */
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

    private static boolean capturingHealth;
    private static HealthPreview capturedHealth = HealthPreview.NONE;

    public static boolean capturingHealth() {
        return capturingHealth;
    }

    public static void captureHealth(HUDOverlayEvent.HealthRestored event, float alpha) {
        if (capturingHealth) capturedHealth = new HealthPreview(event.modifiedHealth, alpha);
    }

    /** Runs the bundled health prediction in the current HUD extraction, with native drawing suppressed. */
    public static HealthPreview healthPreview(GuiGraphicsExtractor context, Player player,
                                              int x, int y, int lines, int regeneration, float maxHealth,
                                              int lastHealth, int health, int absorption, boolean blinking) {
        HUDOverlayHandler handler = HUDOverlayHandler.INSTANCE;
        if (!showVanillaHud() || handler == null || capturingHealth) return HealthPreview.NONE;
        capturingHealth = true;
        capturedHealth = HealthPreview.NONE;
        try {
            handler.onRenderHealth(context, player, x, y, lines, regeneration, maxHealth,
                    lastHealth, health, absorption, blinking);
            return capturedHealth.restoredHealth(player.getHealth(), player.getMaxHealth()) > 0f
                    ? capturedHealth : HealthPreview.NONE;
        } finally {
            capturingHealth = false;
            capturedHealth = HealthPreview.NONE;
        }
    }

    public static void syncConfig() {
        if (ModConfig.INSTANCE != null) AppleSkinConfig.get().applyTo(ModConfig.INSTANCE);
    }
}
