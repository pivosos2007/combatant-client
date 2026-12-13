/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

import combatant.client.config.values.ColorValue;
import combatant.client.render.engine.renderer.ui.runtime.action.UiSettingEditCommand;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;

import java.awt.Color;
import java.util.Objects;
import java.util.function.DoubleSupplier;

/** Pure HSV/fallback mapping. Never samples an animated rainbow or stores model state.
 * Hue is presentation metadata: retain Sample.hueHint across achromatic values in the
 * mounted presenter, not in the ConfigValue or a second color authority. */
public final class UiColorControlMapping {
    private UiColorControlMapping() { }

    public enum Channel { HUE, SATURATION_VALUE, ALPHA }

    /** Hue is in [0,1), S/V in [0,1], alpha is exact straight eight-bit opacity. */
    public record Hsv(double hue, double saturation, double value, int alpha, boolean rainbow) { }

    /** The hint is independent of ARGB quantization; a hue gesture on gray can retain a
     * meaningful selection without changing the model's color. */
    public record Sample(UiSettingEditCommand.Color operand, double hueHint) { }

    public static Hsv decode(ColorValue.Semantic semantic, double hueHint) {
        if (semantic == null) return null;
        int argb = semantic.argb();
        int r = argb >>> 16 & 255, g = argb >>> 8 & 255, b = argb & 255;
        int hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b));
        int delta = hi - lo;
        double hue;
        if (delta == 0) hue = wrapHue(hueHint);
        else if (hi == r) hue = wrapHue((g - b) / (6.0 * delta));
        else if (hi == g) hue = ((b - r) / (double) delta + 2) / 6;
        else hue = ((r - g) / (double) delta + 4) / 6;
        return new Hsv(hue, hi == 0 ? 0 : delta / (double) hi, hi / 255.0,
                argb >>> 24, semantic.rainbow());
    }

    private static double wrapHue(double hue) {
        return Double.isFinite(hue) ? hue - Math.floor(hue) : 0;
    }

    /** Uses current logical geometry. Hue/alpha use the horizontal axis; SV has x=saturation,
     * y=1-value. A non-alpha model cannot admit an alpha gesture. Rainbow mode and unedited
     * channels remain unchanged. The caller retains the returned hint only as presentation state. */
    public static Sample at(String initial, boolean alphaAllowed, double hueHint, Channel channel,
                            UiBounds bounds, float x, float y) {
        if (channel == null || channel == Channel.ALPHA && !alphaAllowed) return null;
        var semantic = ColorValue.Semantic.parse(initial, alphaAllowed);
        if (semantic == null) return null;
        var hsv = decode(semantic, hueHint);
        double u = UiControlCoordinates.fraction(bounds, UiControlCoordinates.Axis.HORIZONTAL, false, x, y);
        if (!Double.isFinite(u)) return null;
        double hue = hsv.hue(), saturation = hsv.saturation(), value = hsv.value();
        int alpha = hsv.alpha();
        int argb;
        switch (channel) {
            case ALPHA -> {
                alpha = (int) Math.round(u * 255);
                // An opacity-only edit must not round-trip the other channels through HSV.
                argb = (alpha << 24) | (semantic.argb() & 0xFFFFFF);
            }
            case HUE -> {
                hue = wrapHue(u);
                argb = (alpha << 24) | (Color.HSBtoRGB((float) hue, (float) saturation, (float) value) & 0xFFFFFF);
            }
            case SATURATION_VALUE -> {
                saturation = u;
                value = UiControlCoordinates.fraction(bounds, UiControlCoordinates.Axis.VERTICAL, true, x, y);
                if (!Double.isFinite(value)) return null;
                argb = (alpha << 24) | (Color.HSBtoRGB((float) hue, (float) saturation, (float) value) & 0xFFFFFF);
            }
            default -> throw new IllegalStateException("Unknown color channel");
        }
        if (!alphaAllowed && (argb >>> 24) != 255) return null;
        return new Sample(new UiSettingEditCommand.Color(argb, hsv.rainbow()), hue);
    }

    /** Proposal adapter for UiControlledDrag. The hint supplier is a native presentation read,
     * not model authority. This adapter does not publish or mutate a hint during admission.
     * Consumers that retain hue-only edits use the explicit Sample contract above. */
    public static UiControlledDrag.Proposal<String> proposal(boolean alphaAllowed, Channel channel,
                                                             DoubleSupplier hueHint) {
        Objects.requireNonNull(channel);
        Objects.requireNonNull(hueHint);
        if (!alphaAllowed && channel == Channel.ALPHA) throw new IllegalArgumentException("Alpha is not editable");
        return (initial, frame) -> {
            Sample sample = at(initial.committed(), alphaAllowed, hueHint.getAsDouble(), channel,
                    frame.bounds(), frame.x(), frame.y());
            return sample == null ? null : sample.operand();
        };
    }
}
