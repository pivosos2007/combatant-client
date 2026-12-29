/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import java.util.Arrays;

/**
 * Immutable palette and scalar parameter block for data-driven UI effects.
 * Slots are packed AARRGGBB colors; params carry effect-specific finite scalars.
 */
public final class UiEffectPalette {
    public static final int SLOTS = 16;
    public static final int PARAMS = 4;

    private static final UiEffectPalette EMPTY = new UiEffectPalette(new int[SLOTS], new float[PARAMS], 1);

    private final int[] colors;
    private final float[] params;
    private final int slotCount;

    private UiEffectPalette(int[] colors, float[] params, int slotCount) {
        this.colors = colors;
        this.params = params;
        this.slotCount = slotCount;
    }

    public static UiEffectPalette empty() {
        return EMPTY;
    }

    public static UiEffectPalette solid(int argb) {
        int[] colors = new int[SLOTS];
        Arrays.fill(colors, argb);
        return new UiEffectPalette(colors, new float[PARAMS], SLOTS);
    }

    public static UiEffectPalette of(int[] colors, float... params) {
        if (colors == null || colors.length == 0) {
            throw new IllegalArgumentException("Effect palette requires at least one color slot");
        }
        if (colors.length > SLOTS) {
            throw new IllegalArgumentException("Effect palette supports at most " + SLOTS + " color slots");
        }
        int[] normalizedColors = new int[SLOTS];
        System.arraycopy(colors, 0, normalizedColors, 0, colors.length);
        Arrays.fill(normalizedColors, colors.length, SLOTS, colors[colors.length - 1]);
        float[] normalizedParams = new float[PARAMS];
        if (params != null) {
            if (params.length > PARAMS) {
                throw new IllegalArgumentException("Effect palette supports at most " + PARAMS + " scalar params");
            }
            for (int i = 0; i < params.length; i++) {
                if (!Float.isFinite(params[i])) {
                    throw new IllegalArgumentException("Effect palette param " + i + " must be finite");
                }
                normalizedParams[i] = params[i];
            }
        }
        return new UiEffectPalette(normalizedColors, normalizedParams, colors.length);
    }

    public int slotCount() {
        return slotCount;
    }

    public int color(int index) {
        if (index < 0 || index >= SLOTS) return 0;
        return colors[index];
    }

    public float param(int index) {
        if (index < 0 || index >= PARAMS) return 0.0f;
        return params[index];
    }
}
