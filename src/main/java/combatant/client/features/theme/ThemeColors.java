/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.theme;

/** Pure theme-derived color calculations shared by game features and presentation. */
public final class ThemeColors {
    private ThemeColors() { }

    public record Gradient(int start, int end, float angleDeg) {
    }

    public static Gradient accentGradient(int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        Themes.GradientSpec gradient = Themes.hudAccentGradient();
        return new Gradient(setAlpha(gradient.start(), a), setAlpha(gradient.end(), a),
                gradient.angleDeg());
    }

    public static int setAlpha(int color, int alpha) {
        int a = Math.max(0, Math.min(255, alpha));
        return (color & 0x00FFFFFF) | (a << 24);
    }

    public static int mixColor(int from, int to, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int a = (int) (((from >>> 24) & 0xFF) * (1 - t) + ((to >>> 24) & 0xFF) * t);
        int r = (int) (((from >>> 16) & 0xFF) * (1 - t) + ((to >>> 16) & 0xFF) * t);
        int g = (int) (((from >>> 8) & 0xFF) * (1 - t) + ((to >>> 8) & 0xFF) * t);
        int b = (int) (((from) & 0xFF) * (1 - t) + ((to) & 0xFF) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
