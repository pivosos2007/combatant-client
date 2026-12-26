/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.render.engine.animation.AnimatedRenderColors;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;

final class ModuleListMotion {
    private ModuleListMotion() {}

    static final float ENTER_MS = 220f;
    static final float EXIT_MS = 160f;
    static final float WIDTH_MS = 180f;
    static final float REORDER_MS = 180f;
    static final float THEME_MS = 360f;

    static final class Value {
        private float from;
        private float target;
        private long start;
        private float duration;

        void snap(float value, long now) {
            from = target = value;
            start = now;
            duration = 0f;
        }

        float sample(long now) {
            if (duration <= 0f || now - start >= duration) return target;
            return ScalarInterpolation.lerpClampedNativePrecision(from, target,
                    Easing.SMOOTHSTEP.applyClampedIeee((now - start) / duration));
        }

        void retarget(float value, long now, float durationMs) {
            if (Float.compare(target, value) == 0) return;
            from = sample(now);
            target = value;
            start = now;
            duration = durationMs;
        }
    }

    static void reorder(Value offset, float previousPacked, float nextPacked, long now) {
        if (Math.abs(previousPacked - nextPacked) <= 0.001f) return;
        offset.snap(offset.sample(now) + previousPacked - nextPacked, now);
        offset.retarget(0f, now, REORDER_MS);
    }

    static float fit(float width, float naturalWidth, float height, float naturalHeight) {
        return ScalarInterpolation.clampUnitIeee(Math.min(width / Math.max(0.001f, naturalWidth),
                height / Math.max(0.001f, naturalHeight)));
    }

    static int secondary(int accent, int soft) {
        if ((accent & 0x00FFFFFF) != (soft & 0x00FFFFFF)) return soft;
        int rgb = soft & 0x00FFFFFF;
        int brightness = ((rgb >>> 16) & 255) + ((rgb >>> 8) & 255) + (rgb & 255);
        int contrast = brightness > 660 ? 0 : 0x00FFFFFF;
        return AnimatedRenderColors.mixArgb(soft, (soft & 0xFF000000) | contrast, 0.30f);
    }

    static float wave(float y, float scale, double phase) {
        return 0.5f + 0.5f * (float) Math.sin(y / Math.max(0.001f, scale) * 0.05 - phase);
    }

    static double advanceWave(double phase, long deltaMs, int speed) {
        return (phase + Math.max(0L, deltaMs) * Math.max(1, speed) * 0.0001) % (2.0 * Math.PI);
    }

    record Palette(int background, int header, int accent, int soft) {
        Palette mix(Palette target, float t) {
            if (t <= 0f) return this;
            if (t >= 1f) return target;
            return new Palette(AnimatedRenderColors.mixArgb(background, target.background, t),
                    AnimatedRenderColors.mixArgb(header, target.header, t),
                    AnimatedRenderColors.mixArgb(accent, target.accent, t),
                    AnimatedRenderColors.mixArgb(soft, target.soft, t));
        }
    }

    static final class PaletteTransition {
        private Palette from;
        private Palette target;
        private long start;

        Palette sample(long now) {
            if (from == null || from.equals(target)) return target;
            float t = Easing.SMOOTHSTEP.applyClampedIeee((now - start) / THEME_MS);
            return from.mix(target, t);
        }

        Palette update(Palette next, long now, int rowIndex) {
            if (target == null) {
                from = target = next;
                start = now;
            } else if (!target.equals(next)) {
                from = sample(now);
                target = next;
                start = now + Math.min(180, Math.max(0, rowIndex) * 24);
            }
            return sample(now);
        }
    }
}
