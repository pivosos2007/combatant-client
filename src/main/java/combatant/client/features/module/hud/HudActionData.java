/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.hud;

/** Domain readings consumed by the HUD action owner without UI registration types. */
public final class HudActionData {
    private HudActionData() {
    }

    public record ChargeStatus(boolean available, boolean active, boolean aware, float cooldown) {
    }

    public record ElytraSwapStatus(boolean equipped, boolean swappable) {
    }

    public record FireworkStatus(boolean available, boolean active, boolean aware, float cooldown) {
    }

    public record PearlStatus(boolean eligible, float cooldown) {
    }

    public interface ElytraSwapSource {
        ElytraSwapStatus elytraSwapStatus();
    }

    public interface FireworkSource {
        FireworkStatus fireworkStatus();
    }

    public interface WindChargeSource {
        ChargeStatus windJumpStatus();

        ChargeStatus windThrowStatus();
    }

    public interface PearlSource {
        PearlStatus pearlStatus();
    }
}
