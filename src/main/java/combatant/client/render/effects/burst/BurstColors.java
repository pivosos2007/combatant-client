/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.burst;

import combatant.client.render.engine.animation.AnimatedRenderColors;

public final class BurstColors {
    private BurstColors() {}

    public static AnimatedRenderColors.Mode mode(String name) {
        return switch (name) {
            case "Theme" -> AnimatedRenderColors.Mode.THEME;
            case "Rainbow" -> AnimatedRenderColors.Mode.RAINBOW;
            case "LightRainbow" -> AnimatedRenderColors.Mode.LIGHT_RAINBOW;
            case "Sky" -> AnimatedRenderColors.Mode.SKY;
            case "Fade" -> AnimatedRenderColors.Mode.FADE;
            case "DoubleColor" -> AnimatedRenderColors.Mode.DOUBLE_COLOR;
            case "Analogous" -> AnimatedRenderColors.Mode.ANALOGOUS;
            default -> AnimatedRenderColors.Mode.STATIC;
        };
    }

    public static int resolve(String name, int speed, int phase, int primary, int secondary) {
        return AnimatedRenderColors.resolve(mode(name), speed, phase, primary, secondary, true);
    }
}
