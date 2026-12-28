/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.render;

import java.util.Locale;

/** Palette bands for the native grid-beam shader; mirrors Cult UI GridBeam default palettes. */
final class UiGridBeamPalette {
    private UiGridBeamPalette() {}

    private static final int[][] COLORFUL_DARK_H = {
            {255, 50, 100}, {40, 180, 220}, {50, 200, 80}, {180, 40, 240}, {255, 160, 30}, {100, 70, 255}};
    private static final int[][] COLORFUL_DARK_V = {
            {40, 140, 255}, {240, 50, 180}, {30, 185, 170}, {255, 120, 40}, {100, 70, 255}, {50, 200, 80}};
    private static final int[][] COLORFUL_LIGHT_H = {
            {200, 30, 70}, {20, 140, 180}, {30, 160, 50}, {140, 20, 200}, {210, 120, 10}, {70, 40, 210}};
    private static final int[][] COLORFUL_LIGHT_V = {
            {20, 100, 210}, {200, 30, 140}, {15, 145, 130}, {210, 90, 20}, {70, 40, 210}, {30, 160, 50}};
    private static final int[][] MONO_DARK_H = {
            {200, 200, 200}, {180, 180, 180}, {190, 190, 190}, {175, 175, 175}, {195, 195, 195}, {185, 185, 185}};
    private static final int[][] MONO_DARK_V = {
            {185, 185, 185}, {170, 170, 170}, {195, 195, 195}, {180, 180, 180}, {190, 190, 190}, {175, 175, 175}};
    private static final int[][] MONO_LIGHT_H = {
            {90, 90, 90}, {110, 110, 110}, {80, 80, 80}, {100, 100, 100}, {85, 85, 85}, {95, 95, 95}};
    private static final int[][] MONO_LIGHT_V = {
            {100, 100, 100}, {80, 80, 80}, {90, 90, 90}, {110, 110, 110}, {85, 85, 85}, {95, 95, 95}};
    private static final int[][] OCEAN_DARK_H = {
            {100, 80, 255}, {60, 140, 255}, {80, 100, 220}, {130, 70, 255}, {50, 120, 230}, {110, 90, 240}};
    private static final int[][] OCEAN_DARK_V = {
            {70, 130, 255}, {120, 80, 240}, {90, 110, 230}, {60, 100, 255}, {140, 100, 255}, {80, 120, 220}};
    private static final int[][] OCEAN_LIGHT_H = {
            {60, 50, 180}, {40, 100, 210}, {50, 70, 190}, {90, 50, 200}, {30, 80, 200}, {70, 60, 210}};
    private static final int[][] OCEAN_LIGHT_V = {
            {50, 90, 220}, {80, 60, 200}, {60, 80, 210}, {40, 70, 200}, {100, 80, 230}, {55, 85, 195}};
    private static final int[][] SUNSET_DARK_H = {
            {255, 100, 60}, {255, 180, 50}, {255, 80, 80}, {255, 140, 40}, {255, 200, 60}, {255, 120, 50}};
    private static final int[][] SUNSET_DARK_V = {
            {255, 160, 70}, {255, 90, 60}, {255, 200, 50}, {255, 70, 70}, {255, 150, 40}, {255, 100, 80}};
    private static final int[][] SUNSET_LIGHT_H = {
            {200, 70, 30}, {210, 140, 20}, {190, 50, 50}, {200, 100, 20}, {220, 160, 30}, {195, 80, 25}};
    private static final int[][] SUNSET_LIGHT_V = {
            {210, 120, 40}, {190, 60, 40}, {220, 160, 25}, {185, 45, 45}, {200, 110, 20}, {195, 75, 50}};

    static int variant(String raw) {
        if (raw == null) return 0;
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "mono" -> 1;
            case "ocean" -> 2;
            case "sunset" -> 3;
            default -> 0;
        };
    }

    static boolean light(String raw) {
        return raw != null && "light".equalsIgnoreCase(raw.trim());
    }

    static int packed(int[] rgb) {
        return ((rgb[0] & 0xFF) << 16) | ((rgb[1] & 0xFF) << 8) | (rgb[2] & 0xFF);
    }

    static float[] colors(int variant, boolean light) {
        int[][] h;
        int[][] v;
        switch (variant) {
            case 1 -> {
                h = light ? MONO_LIGHT_H : MONO_DARK_H;
                v = light ? MONO_LIGHT_V : MONO_DARK_V;
            }
            case 2 -> {
                h = light ? OCEAN_LIGHT_H : OCEAN_DARK_H;
                v = light ? OCEAN_LIGHT_V : OCEAN_DARK_V;
            }
            case 3 -> {
                h = light ? SUNSET_LIGHT_H : SUNSET_DARK_H;
                v = light ? SUNSET_LIGHT_V : SUNSET_DARK_V;
            }
            default -> {
                h = light ? COLORFUL_LIGHT_H : COLORFUL_DARK_H;
                v = light ? COLORFUL_LIGHT_V : COLORFUL_DARK_V;
            }
        }
        float[] out = new float[12];
        for (int i = 0; i < 6; i++) {
            out[i] = packed(h[i]);
            out[6 + i] = packed(v[i]);
        }
        return out;
    }
}
