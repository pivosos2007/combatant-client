/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud;

/** Shared geometry and hit testing for the Media Player and Dynamic Island progress sliders. */
public final class MediaProgressSlider {
    public static final float HIT_PAD_X = 2f;
    public static final float HIT_PAD_Y = 5f;
    public static final float HOVER_EXTRA = 1.45f;
    public static final float MIN_THUMB = 5.2f;
    public static final float THUMB_EXTRA = 2.0f;
    public static final float THUMB_VISIBLE_THRESHOLD = 0.015f;

    private MediaProgressSlider() { }

    public record Metrics(float x, float baseY, float width, float baseHeight,
                          float progress, float focus, float drawY, float drawHeight,
                          float radius, float thumbSize, float thumbX, float thumbY) {
        public boolean thumbVisible() {
            return focus > THUMB_VISIBLE_THRESHOLD && width > 0f;
        }
    }

    public static Metrics metrics(float x, float baseY, float width, float baseHeight,
                                  float progress, float hover, float press, float unit) {
        float safeWidth = Math.max(0f, width);
        float safeHeight = Math.max(0.001f, baseHeight);
        float safeUnit = Float.isFinite(unit) && unit > 0f ? unit : 1f;
        float safeProgress = clamp01(progress);
        float focus = Math.max(clamp01(hover), clamp01(press));
        float hoverExtra = HOVER_EXTRA * safeUnit * focus;
        float drawHeight = safeHeight + hoverExtra;
        float drawY = baseY - hoverExtra * 0.5f;
        float radius = Math.max(1f, drawHeight * 0.5f);
        float thumbSize = Math.max(MIN_THUMB * safeUnit, drawHeight + THUMB_EXTRA * safeUnit);
        float thumbX = x + safeWidth * safeProgress;
        float thumbY = drawY + drawHeight * 0.5f;
        return new Metrics(x, baseY, safeWidth, safeHeight, safeProgress, focus,
                drawY, drawHeight, radius, thumbSize, thumbX, thumbY);
    }

    public static boolean hit(float mouseX, float mouseY, float x, float y, float width, float height) {
        return mouseX >= x - HIT_PAD_X && mouseX <= x + width + HIT_PAD_X
                && mouseY >= y - HIT_PAD_Y && mouseY <= y + height + HIT_PAD_Y;
    }

    public static float fraction(float mouseX, float x, float width) {
        if (!(width > 0f) || !Float.isFinite(width)) return 0f;
        return clamp01((mouseX - x) / width);
    }

    public static long seekSeconds(long durationSeconds, float fraction) {
        long duration = Math.max(0L, durationSeconds);
        return Math.round(duration * (double) clamp01(fraction));
    }

    public static float progress(long positionSeconds, long durationSeconds) {
        if (durationSeconds <= 0L) return 0f;
        return clamp01((float) positionSeconds / (float) durationSeconds);
    }

    public static float clamp01(float value) {
        if (!Float.isFinite(value)) return 0f;
        return Math.max(0f, Math.min(1f, value));
    }
}
