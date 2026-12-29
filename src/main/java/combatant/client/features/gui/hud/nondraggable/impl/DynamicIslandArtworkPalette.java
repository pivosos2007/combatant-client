/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.nondraggable.impl;

import com.mojang.blaze3d.platform.NativeImage;

import java.io.IOException;
import java.util.Arrays;

/** Three artwork-derived bar colors sampled from a nine-point grid. */
final class DynamicIslandArtworkPalette {
    static final float[] STOP_POSITIONS = {0f, 0.55f, 1f};
    static final int STOP_COUNT = 3;
    private static final int ALPHA_CUTOFF = 16;

    private DynamicIslandArtworkPalette() { }

    static int[] sample(byte[] png, int fallbackLeft, int fallbackCenter, int fallbackRight) {
        int[] fallback = {opaque(fallbackLeft), opaque(fallbackCenter), opaque(fallbackRight)};
        if (png == null || png.length == 0) return fallback;
        try (NativeImage image = NativeImage.read(png)) {
            int width = image.getWidth();
            int height = image.getHeight();
            if (width <= 0 || height <= 0) return fallback;
            int[] pixels = new int[9];
            for (int row = 0; row < 3; row++) {
                int py = Math.min(height - 1, Math.max(0, Math.round((row + 0.5f) * height / 3f - 0.5f)));
                for (int column = 0; column < 3; column++) {
                    int px = Math.min(width - 1, Math.max(0, Math.round((column + 0.5f) * width / 3f - 0.5f)));
                    pixels[row * 3 + column] = image.getPixel(px, py);
                }
            }
            return averageColumns(pixels, fallback);
        } catch (IOException | RuntimeException ignored) {
            return fallback;
        }
    }

    static int[] averageColumns(int[] pixels, int[] fallback) {
        int[] result = new int[STOP_COUNT];
        for (int column = 0; column < STOP_COUNT; column++) {
            long alpha = 0, red = 0, green = 0, blue = 0;
            int samples = 0;
            for (int row = 0; row < 3; row++) {
                int pixel = pixels[row * 3 + column];
                int a = (pixel >>> 24) & 0xFF;
                if (a < ALPHA_CUTOFF) continue;
                alpha += a;
                red += (long) ((pixel >>> 16) & 0xFF) * a;
                green += (long) ((pixel >>> 8) & 0xFF) * a;
                blue += (long) (pixel & 0xFF) * a;
                samples++;
            }
            if (alpha == 0 || samples == 0) {
                result[column] = opaque(fallback[column]);
            } else {
                result[column] = 0xFF000000
                        | (int) Math.round((double) red / alpha) << 16
                        | (int) Math.round((double) green / alpha) << 8
                        | (int) Math.round((double) blue / alpha);
            }
        }
        return result;
    }

    static int[] fallback(int left, int center, int right) {
        return new int[]{opaque(left), opaque(center), opaque(right)};
    }

    static String[] hex(int[] colors) {
        int[] safe = colors == null ? new int[STOP_COUNT] : Arrays.copyOf(colors, STOP_COUNT);
        String[] out = new String[STOP_COUNT];
        for (int i = 0; i < STOP_COUNT; i++) {
            int color = safe[i] == 0 ? 0xFF000000 : opaque(safe[i]);
            out[i] = String.format("#%08X", color);
        }
        return out;
    }

    private static int opaque(int color) {
        return color | 0xFF000000;
    }
}
