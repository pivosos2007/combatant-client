/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.settings;

import combatant.client.config.values.PickerMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.ToDoubleFunction;
import combatant.client.render.engine.text.Fonts;
import combatant.client.config.values.BindMode;
import combatant.client.config.values.ColorValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.PrecisionNumberValue;
import combatant.client.config.values.Selection;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.clickgui.sound.GuiSound;
import combatant.client.features.gui.clickgui.util.ClickGuiI18n;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.draw.LayoutRender2D;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.ScissorFunction;
import combatant.client.render.helpers.SystemCursor;
import combatant.client.util.text.ClipboardUtil;
import combatant.client.util.text.GuiTextCaret;
import java.awt.*;
import java.util.HashSet;
import java.util.Set;
//todo delete this awful shit ; make ui  components instead
@Deprecated(forRemoval = true)
enum UnifiedSettingRenderer {
    ;
    private static final float BIND_MARQUEE_SPEED = 22f;
    private static final float BIND_MARQUEE_GAP = 14f;
    private static final float BIND_MARQUEE_PAUSE_SEC = 0.8f;
    private static final char[] HEX_DIGITS = "0123456789ABCDEF".toCharArray();
    private static final int HEX_CACHE_MASK = 63;
    private static final int[] HEX_CACHE_KEYS = new int[HEX_CACHE_MASK + 1];
    private static final boolean[] HEX_CACHE_ALPHA = new boolean[HEX_CACHE_MASK + 1];
    private static final String[] HEX_CACHE_VALUES = new String[HEX_CACHE_MASK + 1];

    /** Direct hex formatter matching String.format("#%08X"/"#%06X" or unprefixed) without Formatter overhead. */
    static String formatHex(int argb, boolean includeAlpha, boolean withHash) {
        int digits = includeAlpha ? 8 : 6;
        int offset = withHash ? 1 : 0;
        char[] out = new char[digits + offset];
        if (withHash) out[0] = '#';
        for (int i = 0; i < digits; i++) {
            out[offset + digits - 1 - i] = HEX_DIGITS[(argb >>> (i * 4)) & 0xF];
        }
        return new String(out);
    }

    private static String cachedRowHex(int argb, boolean includeAlpha) {
        int key = includeAlpha ? argb : (argb & 0x00FFFFFF);
        int slot = ((key ^ (key >>> 16)) + (includeAlpha ? 17 : 0)) & HEX_CACHE_MASK;
        String cached = HEX_CACHE_VALUES[slot];
        if (cached != null && HEX_CACHE_KEYS[slot] == key && HEX_CACHE_ALPHA[slot] == includeAlpha) {
            return cached;
        }
        String formatted = formatHex(key, includeAlpha, true);
        HEX_CACHE_KEYS[slot] = key;
        HEX_CACHE_ALPHA[slot] = includeAlpha;
        HEX_CACHE_VALUES[slot] = formatted;
        return formatted;
    }

    private static float m(float settings, float modules) {
        return UnifiedSettingsSkin.metric(settings, modules);
    }

    private static float s() {
        return UnifiedSettingsSkin.scale();
    }

    private static boolean modules() {
        return UnifiedSettingsSkin.modules();
    }

    private static boolean modern() {
        return UnifiedSettingsSkin.modernSettings();
    }

    private static SettingOverlayHost overlayHost() {
        return SettingRenderContext.overlayHost();
    }

    /** Reads without boxing a 0f default and only writes when the animation value actually changes. */
    private static float lerpAnim(Map<String, Float> anims, String key, float target, float amount) {
        Float previous = anims.get(key);
        float current = previous == null ? 0f : previous;
        float next = ScalarInterpolation.lerpClampedNativePrecision(current, target, amount);
        if (previous == null || Float.floatToRawIntBits(previous) != Float.floatToRawIntBits(next)) {
            anims.put(key, next);
        }
        return next;
    }

    /** Reads without boxing a 0f default and only writes when the animation value actually changes. */
    private static float stepAnim(Map<String, Float> anims, String key, float target, float dt, float rate) {
        Float previous = anims.get(key);
        float current = previous == null ? 0f : previous;
        float next = ScalarInterpolation.stepByRateIeee(current, target, dt, rate);
        if (previous == null || Float.floatToRawIntBits(previous) != Float.floatToRawIntBits(next)) {
            anims.put(key, next);
        }
        return next;
    }

    private static final java.util.Map<Setting, LabelMarquee> LABEL_MARQUEES =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private static final class LabelMarquee {
        String label;
        float width;
        long entered;
        boolean hovered;
    }

    private static void drawSettingLabel(Setting setting, String label, TextRenderer font,
                                         float x, float y, float size, float maxWidth, int color,
                                         float mx, float my, float rowX, float rowY, float rowWidth) {
        if (label == null || label.isEmpty() || maxWidth <= 0f) return;
        float available = Math.max(1f, maxWidth);
        float fullWidth = UnifiedSettingsSkin.textWidth(font, label, size);
        boolean overflow = fullWidth > available + 0.5f;
        if (!overflow) {
            LabelMarquee previous = LABEL_MARQUEES.get(setting);
            if (previous != null) previous.hovered = false;
            LayoutRender2D.drawText(font, label, x, y, size, color, false);
            return;
        }
        boolean hover = UnifiedSettingsSkin.inside(mx, my, rowX, rowY,
                rowWidth, Math.max(UnifiedSettingsSkin.textHeight(font, size), setting.getHeight()));
        LabelMarquee state = LABEL_MARQUEES.computeIfAbsent(setting, ignored -> new LabelMarquee());
        if (!hover) {
            state.hovered = false;
            LayoutRender2D.drawText(font, UnifiedSettingsSkin.fit(font, label, size, available),
                    x, y, size, color, false);
            return;
        }
        long now = System.nanoTime();
        if (!state.hovered || !label.equals(state.label) || Math.abs(state.width - available) > 0.5f) {
            state.entered = now;
            state.label = label;
            state.width = available;
            state.hovered = true;
        }
        LayoutRender2D.drawMarqueeText(font, label, x, y, size, available, color,
                Math.max(0f, (now - state.entered) * 1e-9f),
                29f * UnifiedSettingsSkin.scale(),
                18f * UnifiedSettingsSkin.scale(),
                12f * UnifiedSettingsSkin.scale());
    }

    private static void renderModernLabel(Setting setting, float x, float y, float maxW, float mx, float my, float rowW) {
        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float size = UnifiedSettingsSkin.labelSize();
        float ty = y + (UnifiedSettingsSkin.rowHeight() - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f;
        drawSettingLabel(setting, setting.getDisplayName(), font,
                x + UnifiedSettingsSkin.rowPadX(), ty, size, maxW, UnifiedSettingsSkin.TEXT_PRIMARY,
                mx, my, x, y, rowW);
    }

    private static void renderModernControlSurface(float x, float y, float w, float h, float radius,
                                                   float hoverAnim, float focusAnim) {
        UnifiedSettingsSkin.drawModernControlSurface(x, y, w, h, radius, hoverAnim, focusAnim);
    }

    private static void renderModernTopLabel(Setting setting, float x, float y, float maxW, float mx, float my, float rowW) {
        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float size = UnifiedSettingsSkin.labelSize();
        drawSettingLabel(setting, setting.getDisplayName(), font, x, y,
                size, maxW, UnifiedSettingsSkin.TEXT_PRIMARY, mx, my, x, y, rowW);
    }

    private static void modernSvg(String icon, float x, float y, float size, int color) {
        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(icon, x, y, size, size, SvgRenderOptions.overrideColor(color)));
    }

    // Boolean

    static void render(BooleanSetting setting, float x, float y, float w, float mx, float my) {
        UnifiedSettingsSkin.syncTheme();
        if (modern()) {
            renderModernBoolean(setting, x, y, w, mx, my);
            return;
        }
        BooleanSetting.UiState ui = setting.ui();
        LayoutBoolean layout = booleanLayout(setting, w);
        ui.lastX = x;
        ui.lastY = y;
        ui.lastW = w;
        ui.lastH = layout.rowH;

        boolean enabled = setting.get();
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        ui.anim = ScalarInterpolation.stepByRateIeee(ui.anim, enabled ? 1f : 0f, dt, 13f);
        boolean hover = UnifiedSettingsSkin.inside(mx, my, x, y, w, layout.rowH);
        ui.hoverAnim = ScalarInterpolation.stepByRateIeee(ui.hoverAnim, hover ? 1f : 0f, dt, 12f);

        TextRenderer font = modules() ? UnifiedSettingsSkin.fontRegular() : BuiltinFontCatalog.ONEST_MEDIUM.renderer();
        float labelSize = m(18f, 6.8f);

        float cardX = x + m(2f, 2f);
        float cardY = y + m(3f, 2f);
        float cardW = Math.max(1f, w - m(4f, 4f));
        float cardH = Math.max(m(28f, 17f), layout.rowH - m(6f, 4f));
        float radius = m(8f, 5f);
        UnifiedSettingsSkin.drawCard(cardX, cardY, cardW, cardH, radius, 0.42f + ui.hoverAnim * 0.24f);
        float cardStrokeAnim = Math.max(ui.hoverAnim, ui.anim);
        if (cardStrokeAnim > 0.001f) {
            int strokeA = UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, Math.round(ui.hoverAnim * 82f));
            int strokeB = UnifiedSettingsSkin.accentGradientStart(ui.anim * 0.50f);
            LayoutRender2D.drawRoundedRectStroke(cardX, cardY, cardW, cardH, radius, m(0.65f, 0.42f), UnifiedSettingsSkin.mix(strokeA, strokeB, Math.max(ui.anim, ui.hoverAnim * 0.28f)));
        }

        float sw = m(39f, 16f);
        float sh = m(18f, 8f);
        float sx = cardX + m(8f, 5f);
        float sy = cardY + (cardH - sh) * 0.5f;
        ui.lastControlX = sx;
        ui.lastControlY = sy;
        ui.lastControlW = sw;
        ui.lastControlH = sh;

        int bgOffA = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.SURFACE, UnifiedSettingsSkin.SURFACE_HOVER, 0.45f + ui.hoverAnim * 0.20f);
        int bgOffB = UnifiedSettingsSkin.mix(bgOffA, 0xFF000000, 0.30f);
        int bgOnA = UnifiedSettingsSkin.accentGradientStart(1f);
        int bgOnB = UnifiedSettingsSkin.accentGradientEnd(1f);
        int bgA = UnifiedSettingsSkin.mix(bgOffA, bgOnA, ui.anim);
        int bgB = UnifiedSettingsSkin.mix(bgOffB, bgOnB, ui.anim);
        LayoutRender2D.drawRoundedRectGradient(sx, sy, sw, sh, sh * 0.5f, bgA, bgB, UnifiedSettingsSkin.ACCENT_GRADIENT_ANGLE);
        LayoutRender2D.drawRoundedRectStroke(sx, sy, sw, sh, sh * 0.5f, m(0.65f, 0.42f), UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, 50 + Math.round(ui.hoverAnim * 44f)));

        float knob = sh - m(4f, 2.4f);
        float kx = sx + m(2f, 1.2f) + (sw - knob - m(4f, 2.4f)) * Easing.IN_OUT_CUBIC.applyClampedIeee(ui.anim);
        float ky = sy + (sh - knob) * 0.5f;
        int knobCol = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_PRIMARY, UnifiedSettingsSkin.TEXT_MUTED, 0.18f) | 0xFF000000,
                UnifiedSettingsSkin.CHECK_COLOR | 0xFF000000, ui.anim * 0.55f + ui.hoverAnim * 0.18f);
        LayoutRender2D.drawRoundedRect(kx, ky, knob, knob, knob * 0.5f, knobCol);

        float labelX = sx + sw + m(9f, 6f);
        int labelColor = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.TEXT_PRIMARY, 0.72f + ui.hoverAnim * 0.16f + ui.anim * 0.12f);

        float labelW = Math.max(m(72f, 36f), w - sw - m(31f, 18f));
        if (layout.lines.length > 0 && layout.lines[layout.lines.length - 1].endsWith("...")
                && UnifiedSettingsSkin.inside(mx, my, x, y, w, layout.rowH)) {
            drawSettingLabel(setting, setting.getDisplayName(), font, labelX,
                    y + (layout.rowH - layout.lineH) * 0.5f,
                    labelSize, labelW, labelColor, mx, my, x, y, w);
        } else {
            LABEL_MARQUEES.remove(setting);
            LayoutRender2D.beginTextBatch();
            for (int i = 0; i < layout.lines.length; i++) {
                LayoutRender2D.drawText(font, layout.lines[i], labelX,
                        y + layout.labelY + i * (layout.lineH + m(2f, 0.7f)),
                        labelSize, labelColor, false);
            }
            LayoutRender2D.endTextBatch();
        }
    }

    static void mouseClicked(BooleanSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        BooleanSetting.UiState ui = setting.ui();
        if (modern()) {
            if (!UnifiedSettingsSkin.inside(mx, my, ui.lastX, ui.lastY, ui.lastW, ui.lastH)) return;
        } else if (!UnifiedSettingsSkin.inside(mx, my, ui.lastX, ui.lastY, ui.lastW, ui.lastH)) return;
        if (!setting.set(!setting.get()).isApplied()) return;
        GuiSound.booleanFeedback(setting.get());
        if (setting.getParent() != null) setting.getParent().saveConfig();
    }

    static float getHeight(BooleanSetting setting) {
        if (modern()) return UnifiedSettingsSkin.modernMetric(22f, 20f);
        return booleanLayout(setting, setting.ui().lastW > 0f ? setting.ui().lastW : m(170f, 115f)).rowH;
    }

    private static void renderModernBoolean(BooleanSetting setting, float x, float y, float w, float mx, float my) {
        BooleanSetting.UiState ui = setting.ui();
        float rowH = UnifiedSettingsSkin.modernMetric(22f, 20f);
        float box = UnifiedSettingsSkin.checkboxSize();
        float bx = x + w - box;
        float by = y + (rowH - box) * 0.5f;
        boolean hover = UnifiedSettingsSkin.inside(mx, my, x, y, w, rowH);
        if (hover) SystemCursor.set(SystemCursor.CursorType.HAND);
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        ui.anim = ScalarInterpolation.stepByRateIeee(ui.anim, setting.get() ? 1f : 0f, dt, 15f);
        ui.hoverAnim = ScalarInterpolation.stepByRateIeee(ui.hoverAnim, hover ? 1f : 0f, dt, 13f);
        ui.lastX = x; ui.lastY = y; ui.lastW = w; ui.lastH = rowH;
        ui.lastControlX = bx; ui.lastControlY = by; ui.lastControlW = box; ui.lastControlH = box;

        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float labelSize = UnifiedSettingsSkin.labelSize();
        float ty = y + (rowH - UnifiedSettingsSkin.textHeight(font, labelSize)) * 0.5f;
        drawSettingLabel(setting, setting.getDisplayName(), font, x, ty, labelSize,
                Math.max(1f, bx - x - UnifiedSettingsSkin.modernMetric(11f, 10f)),
                UnifiedSettingsSkin.TEXT_PRIMARY, mx, my, x, y, w);

        float radius = UnifiedSettingsSkin.modernMetric(5.5f, 5f);
        UnifiedSettingsSkin.drawModernControlSurface(bx, by, box, box, radius, ui.hoverAnim, ui.anim * 0.35f);
        if (ui.anim > 0.01f) {
            float inset = Math.max(0.8f, UnifiedSettingsSkin.modernMetric(1.1f, 1f));
            float innerW = Math.max(1f, box - inset * 2f);
            float innerH = Math.max(1f, box - inset * 2f);
            int selectedBg = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernInsetHoverBg(),
                    UnifiedSettingsSkin.modernTextSecondary(), 0.09f * ui.anim);
            LayoutRender2D.drawRoundedRect(bx + inset, by + inset, innerW, innerH,
                    Math.max(1f, radius - inset * 0.45f),
                    UnifiedSettingsSkin.withAlpha(selectedBg, 0.92f * ui.anim));
            float icon = UnifiedSettingsSkin.modernMetric(15.4f, 14f) * ui.anim;
            float ix = bx + (box - icon) * 0.5f;
            float iy = by + (box - icon) * 0.5f;
            int checkColor = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernTextBright(),
                    UnifiedSettingsSkin.ACCENT, 0.34f);
            modernSvg("check", ix, iy, icon, UnifiedSettingsSkin.withAlpha(checkColor, ui.anim));
        }
    }

    private static LayoutBoolean booleanLayout(BooleanSetting setting, float width) {
        BooleanSetting.UiState ui = setting.ui();
        TextRenderer font = modules() ? UnifiedSettingsSkin.fontRegular() : BuiltinFontCatalog.ONEST_MEDIUM.renderer();
        float labelSize = m(18f, 6.8f);
        float switchW = m(39f, 16f);
        String labelText = setting.getDisplayName();
        boolean needsLayout = !Float.isFinite(ui.layoutW)
                || Math.abs(ui.layoutW - width) > 0.5f
                || !labelText.equals(ui.layoutLabel);
        if (needsLayout) {
            float lineH = UnifiedSettingsSkin.textHeight(font, labelSize);
            float labelMaxW = Math.max(m(72f, 36f), width - switchW - m(31f, 18f));
            var linesList = LayoutRender2D.wrapText(font, labelText, labelSize, labelMaxW, 2);
            String[] lines = linesList.toArray(new String[0]);
            float gap = m(2f, 0.7f);
            float textBlockH = lines.length * lineH + Math.max(0, lines.length - 1) * gap;
            float contentH = Math.max(textBlockH, m(18f, 8f));
            float minRow = m(44f, 24f);
            ui.layoutW = width;
            ui.layoutLabel = labelText;
            ui.layoutLines = lines;
            ui.layoutLineH = lineH;
            ui.layoutRowH = Math.max(minRow, contentH + m(14f, 8f));
            ui.layoutLabelY = (ui.layoutRowH - textBlockH) * 0.5f;
            ui.layoutControlY = (ui.layoutRowH - m(18f, 8f)) * 0.5f;
        }
        return new LayoutBoolean(ui.layoutLines, ui.layoutLineH, ui.layoutLabelY, ui.layoutControlY, ui.layoutRowH);
    }

    static <N extends Number> void render(SliderSetting<N> setting, float x, float y, float w, float mx, float my) {
        UnifiedSettingsSkin.syncTheme();
        if (modern()) {
            renderModernSlider(setting, x, y, w, mx, my);
            return;
        }
        SliderSetting.UiState ui = setting.ui();
        NumberValue<N> value = setting.value();
        double min = setting.sliderMin();
        double max = setting.sliderMax();
        double val = value.get().doubleValue();

        ui.lastX = x;
        ui.lastY = y;
        ui.lastW = w;

        float dt = FastFps.frameTiming().frameDeltaSeconds();
        if (ui.dragging && !ui.editing) {
            setSliderValueFromMouse(setting, mx, x + m(6f, 5f), Math.max(1f, w - m(6f, 5f) * 2f), min, max);
            val = value.get().doubleValue();
        }

        float trackPad = m(6f, 5f);
        float trackX = x + trackPad;
        float trackW = Math.max(1f, w - trackPad * 2f);
        float trackY = y + m(38f, 15f);
        float trackH = m(2.4f, 1.2f);

        float target = max == min ? 0f : (float) ((val - min) / (max - min));
        target = UnifiedSettingsSkin.clamp01(target);
        ui.anim = ScalarInterpolation.stepByRateIeee(ui.anim, target, ScalarInterpolation.clampIeee(dt, 0f, 0.1f), 30.6f);
        boolean trackHover = UnifiedSettingsSkin.inside(mx, my, trackX, trackY - m(6f, 2f), trackW, trackH + m(12f, 4f));
        if ((trackHover && !ui.editing) || ui.dragging) {
            SystemCursor.set(SystemCursor.CursorType.RESIZE_HORIZONTAL);
        }
        ui.hoverAnim = ScalarInterpolation.stepByRateIeee(ui.hoverAnim, trackHover ? 1f : 0f, dt, 12f);
        ui.editAnim = ScalarInterpolation.stepByRateIeee(ui.editAnim, ui.editing ? 1f : 0f, dt, ui.editing ? 22f : 30f);
        if (!ui.editing && ui.editAnim < 0.015f) {
            ui.exitText = "";
            ui.exitWidth = 0f;
        }
        ui.errorAnim = ScalarInterpolation.stepByRateIeee(ui.errorAnim, 0f, dt, 7.5f);
        if (ui.editing) ui.cursorBlink += dt * 2.3f;
        else ui.cursorBlink = 0f;

        TextRenderer font = modules() ? UnifiedSettingsSkin.fontRegular() : BuiltinFontCatalog.ONEST_MEDIUM.renderer();
        float labelSize = m(17f, 6.8f);
        float valueSize = m(17f, 6.8f);
        float textY = y + m(6f, 1.9f);
        String display = ui.editing ? ui.editBuffer : value.toDisplay();
        if (display == null) display = "";
        float valuePad = m(6f, 4f);
        String restingValue = value.toDisplay();
        if (restingValue == null) restingValue = "";
        String animatedText = ui.editing ? ui.editBuffer : ui.exitText;
        float rawValueW = UnifiedSettingsSkin.textWidth(font,
                display.isEmpty() ? "0" : display, valueSize) + valuePad * 2f;
        if (ui.editAnim > 0.015f) {
            rawValueW = Math.max(rawValueW, UnifiedSettingsSkin.textWidth(font, animatedText, valueSize) + valuePad * 2f);
            if (!ui.editing) rawValueW = Math.max(rawValueW, ui.exitWidth);
        }
        float valueW = Math.max(m(34f, 20f), rawValueW);
        valueW = Math.min(valueW, Math.max(m(46f, 28f), w * 0.48f));
        ui.valueX = x + w - valueW - trackPad;
        ui.valueY = textY - m(4f, 1.5f);
        ui.valueW = valueW;
        ui.valueH = UnifiedSettingsSkin.textHeight(font, valueSize) + m(8f, 4f);
        boolean valueHover = UnifiedSettingsSkin.inside(mx, my, ui.valueX, ui.valueY, ui.valueW, ui.valueH);
        ui.valueHoverAnim = ScalarInterpolation.stepByRateIeee(ui.valueHoverAnim, valueHover ? 1f : 0f, dt, 12f);
        ui.inputHoverAnim = ScalarInterpolation.stepByRateIeee(ui.inputHoverAnim, valueHover ? 1f : 0f, dt, 15f);
        ui.inputFocusGlowAnim = ScalarInterpolation.stepByRateIeee(ui.inputFocusGlowAnim, ui.editing ? 1f : 0f, dt, 12f);
        ui.inputPressAnim = ScalarInterpolation.stepByRateIeee(ui.inputPressAnim, ui.editing ? 1f : 0f, dt, 10f);

        int textCol = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_PRIMARY, 0xFFFF7777, ui.errorAnim * 0.85f);
        float fieldAnim = Math.max(ui.inputHoverAnim * 0.62f, ui.inputFocusGlowAnim);
        int fieldBg = UnifiedSettingsSkin.withAlpha(
                UnifiedSettingsSkin.mix(UnifiedSettingsSkin.SURFACE_SOFT, UnifiedSettingsSkin.SURFACE_HOVER, fieldAnim * 0.72f),
                Math.round(fieldAnim * 104f)
        );
        int fieldStrokeBase = UnifiedSettingsSkin.mix(
                UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, Math.round(fieldAnim * 70f)),
                UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.ACCENT, Math.round(ui.inputFocusGlowAnim * 160f)),
                ui.inputFocusGlowAnim
        );
        int fieldStroke = UnifiedSettingsSkin.mix(fieldStrokeBase, 0xFFFF5F66, ui.errorAnim);

        String label = setting.getDisplayName();
        float labelMax = Math.max(1f, ui.valueX - trackX - m(7f, 5f));
        drawSettingLabel(setting, label, font, trackX, textY, labelSize, labelMax,
                UnifiedSettingsSkin.TEXT_PRIMARY, mx, my, x, y, w);

        if (fieldAnim > 0.001f || ui.errorAnim > 0.001f) {
            float lift = ui.inputFocusGlowAnim * m(1.0f, 0.45f);
            if (UnifiedSettingsSkin.SURFACE_GRADIENT_ENABLED) {
                UnifiedSettingsSkin.drawSurface(ui.valueX, ui.valueY - lift, ui.valueW, ui.valueH + lift * 2f, m(6f, 3.5f), fieldAnim);
            } else {
                LayoutRender2D.drawRoundedRect(ui.valueX, ui.valueY - lift, ui.valueW, ui.valueH + lift * 2f, m(6f, 3.5f), fieldBg);
            }
            if (ui.inputFocusGlowAnim > 0.02f) {
                LayoutRender2D.drawRoundedRectStrokeGradient(ui.valueX, ui.valueY - lift, ui.valueW, ui.valueH + lift * 2f, m(6f, 3.5f), m(0.8f, 0.45f), UnifiedSettingsSkin.accentGradientStart(0.72f), UnifiedSettingsSkin.accentGradientEnd(0.72f), UnifiedSettingsSkin.ACCENT_GRADIENT_ANGLE);
            } else {
                LayoutRender2D.drawRoundedRectStroke(ui.valueX, ui.valueY - lift, ui.valueW, ui.valueH + lift * 2f, m(6f, 3.5f), m(0.7f, 0.45f), fieldStroke);
            }
            if (ui.errorAnim > 0.01f) {
                LayoutRender2D.drawRoundedRectStroke(ui.valueX, ui.valueY - lift, ui.valueW, ui.valueH + lift * 2f, m(6f, 3.5f), m(1.0f, 0.55f), UnifiedSettingsSkin.withAlpha(0xFFFF5F66, Math.round(170f * ui.errorAnim)));
            }
        }

        float textBaseY = y + m(6f, 1.9f);
        ui.valueTextSize = valueSize;
        ui.valueTextPad = valuePad;
        ui.valueTextY = textBaseY;
        float inputAlpha = UnifiedSettingsSkin.clamp01(ui.editAnim);
        String normalText = UnifiedSettingsSkin.fit(font, restingValue, valueSize, ui.valueW - valuePad * 2f);
        float normalW = UnifiedSettingsSkin.textWidth(font, normalText, valueSize);
        float normalX = ui.valueX + ui.valueW - normalW - valuePad;
        float editX = ui.valueX + valuePad;
        ui.valueTextX = ui.editing ? editX : normalX;
        boolean textClip = ScissorFunction.pushRaw(ui.valueX + valuePad * 0.65f, ui.valueY, Math.max(1f, ui.valueW - valuePad * 1.3f), ui.valueH);
        if (inputAlpha < 0.999f) {
            LayoutRender2D.drawText(font, normalText, normalX, textBaseY, valueSize,
                    UnifiedSettingsSkin.withAlpha(textCol, 1f - inputAlpha), false);
        }
        if (inputAlpha > 0.001f && !animatedText.isEmpty()) {
            if (ui.editing && inputAlpha > 0.35f) {
                renderInlineSelection(font, ui.editBuffer, sliderSelStart(ui), sliderSelEnd(ui), editX, textBaseY, valueSize, ui.valueH, 0f);
            }
            LayoutRender2D.drawText(font, animatedText, editX, textBaseY, valueSize,
                    UnifiedSettingsSkin.withAlpha(textCol, inputAlpha), false);
        }
        if (ui.editing && inputAlpha > 0.65f && ((int) (ui.cursorBlink * 2f) & 1) == 0) {
            int cursor = Math.max(0, Math.min(ui.editCursor, ui.editBuffer.length()));
            float cx = editX + UnifiedSettingsSkin.textWidth(font, ui.editBuffer.substring(0, cursor), valueSize) + m(0.5f, 0.3f);
            GuiTextCaret.draw(cx, textBaseY, font, valueSize, UnifiedSettingsSkin.withAlpha(textCol, inputAlpha));
        }
        if (textClip) ScissorFunction.pop();

        int baseTrack = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.SURFACE, UnifiedSettingsSkin.SURFACE_HOVER, 0.55f + ui.hoverAnim * 0.15f);
        LayoutRender2D.drawRoundedRect(trackX, trackY, trackW, trackH, 0.6f * s(), baseTrack);
        float fillW = trackW * ui.anim;
        if (fillW > 0.5f) {
            LayoutRender2D.drawGradientRect(trackX, trackY, fillW, trackH, UnifiedSettingsSkin.accentGradientStart(1f), UnifiedSettingsSkin.accentGradientEnd(1f), UnifiedSettingsSkin.accentGradientEnd(1f), UnifiedSettingsSkin.accentGradientStart(1f));
        }

        float knobW = m(2.4f, 1.2f);
        float knobH = m(7.2f, 4.2f);
        float knobX = trackX + fillW - knobW * 0.5f;
        float knobY = trackY - (knobH - trackH) * 0.5f;
        int knobCol = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_PRIMARY, UnifiedSettingsSkin.TEXT_MUTED, 0.20f) | 0xFF000000,
                UnifiedSettingsSkin.accentGradientStart(1f), 0.25f + ui.hoverAnim * 0.20f);
        LayoutRender2D.drawRoundedRect(knobX, knobY, knobW, knobH, knobW * 0.5f, knobCol);
    }

    // Slider

    static <N extends Number> void mouseClicked(SliderSetting<N> setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        SliderSetting.UiState ui = setting.ui();
        if (ui.editing) {
            if (UnifiedSettingsSkin.inside(mx, my, ui.valueX, ui.valueY, ui.valueW, ui.valueH)) {
                setSliderEditCursorFromMouse(setting, (float) mx, false);
            } else {
                commitSliderEdit(setting, true);
            }
            return;
        }
        if (UnifiedSettingsSkin.inside(mx, my, ui.valueX, ui.valueY, ui.valueW, ui.valueH)) {
            beginSliderEdit(setting);
            setSliderEditCursorFromMouse(setting, (float) mx, false);
            return;
        }
        if (modern()) {
            if (!UnifiedSettingsSkin.inside(mx, my, ui.trackX,
                    ui.trackY - UnifiedSettingsSkin.modernMetric(7.7f, 7f), ui.trackW,
                    ui.trackH + UnifiedSettingsSkin.modernMetric(15.4f, 14f))) return;
            ui.dragging = true;
            setSliderValueFromMouse(setting, (float) mx, ui.trackX, ui.trackW, setting.sliderMin(), setting.sliderMax());
            return;
        }
        float trackPad = m(6f, 5f);
        float trackX = ui.lastX + trackPad;
        float trackW = Math.max(1f, ui.lastW - trackPad * 2f);
        float trackY = ui.lastY + m(38f, 15f);
        float trackH = m(2.4f, 1.2f);
        if (!UnifiedSettingsSkin.inside(mx, my, trackX, trackY - m(6f, 2f), trackW, trackH + m(12f, 4f))) return;
        ui.dragging = true;
        setSliderValueFromMouse(setting, (float) mx, trackX, trackW, setting.sliderMin(), setting.sliderMax());
    }

    static <N extends Number> void mouseReleased(SliderSetting<N> setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT || !setting.ui().dragging) return;
        setting.ui().dragging = false;
        if (setting.getParent() != null) setting.getParent().saveConfig();
    }

    static <N extends Number> void mouseClickedOutside(SliderSetting<N> setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        SliderSetting.UiState ui = setting.ui();
        if (!ui.editing) return;
        commitSliderEdit(setting, true);
    }

    static <N extends Number> boolean keyPressed(SliderSetting<N> setting, int keyCode, int scanCode, int modifiers) {
        SliderSetting.UiState ui = setting.ui();
        if (!ui.editing) return false;
        boolean shortcut = (modifiers & combatant.client.input.InputModifierMask.SHORTCUT) != 0;
        boolean shift = (modifiers & combatant.client.input.InputModifierMask.SHIFT) != 0;
        if (shortcut && scanCode == 'a') {
            selectAllSliderText(ui);
            return true;
        }
        if (shortcut && scanCode == 'c') {
            ClipboardUtil.copy(selectedOrAllSliderText(ui));
            return true;
        }
        if (shortcut && scanCode == 'v') {
            insertSliderText(setting, ClipboardUtil.get());
            return true;
        }
        if (shortcut && scanCode == 'x') {
            ClipboardUtil.copy(selectedOrAllSliderText(ui));
            deleteSliderSelection(ui);
            return true;
        }
        switch (keyCode) {
            case combatant.client.input.InputKeys.ENTER, combatant.client.input.InputKeys.KP_ENTER -> {
                commitSliderEdit(setting, true);
                return true;
            }
            case combatant.client.input.InputKeys.ESCAPE -> {
                cancelSliderEdit(setting);
                return true;
            }
            case combatant.client.input.InputKeys.BACKSPACE -> {
                if (!deleteSliderSelection(ui) && ui.editCursor > 0) {
                    ui.editBuffer = ui.editBuffer.substring(0, ui.editCursor - 1) + ui.editBuffer.substring(ui.editCursor);
                    ui.editCursor--;
                }
                validateSliderLive(setting, ui);
                return true;
            }
            case combatant.client.input.InputKeys.DELETE -> {
                if (!deleteSliderSelection(ui) && ui.editCursor < ui.editBuffer.length()) {
                    ui.editBuffer = ui.editBuffer.substring(0, ui.editCursor) + ui.editBuffer.substring(ui.editCursor + 1);
                }
                validateSliderLive(setting, ui);
                return true;
            }
            case combatant.client.input.InputKeys.LEFT -> {
                moveSliderCursor(ui, -1, shift);
                return true;
            }
            case combatant.client.input.InputKeys.RIGHT -> {
                moveSliderCursor(ui, 1, shift);
                return true;
            }
            case combatant.client.input.InputKeys.HOME -> {
                setSliderCursor(ui, 0, shift);
                return true;
            }
            case combatant.client.input.InputKeys.END -> {
                setSliderCursor(ui, ui.editBuffer.length(), shift);
                return true;
            }
        }
        return true;
    }

    static <N extends Number> boolean charTyped(SliderSetting<N> setting, char chr, int modifiers) {
        SliderSetting.UiState ui = setting.ui();
        if (!ui.editing) return false;
        if (chr == ',' || chr == '.') {
            if (sliderInteger(setting) || sliderTextHasDecimal(ui.editBuffer)) {
                pulseSliderError(ui);
                return true;
            }
            insertSliderTextRaw(ui, ".");
            validateSliderLive(setting, ui);
            return true;
        }
        if (chr == '-') {
            if (setting.value().getMin().doubleValue() >= 0.0) {
                pulseSliderError(ui);
                return true;
            }
            if (hasSliderSelection(ui)) deleteSliderSelection(ui);
            if (ui.editCursor != 0 || ui.editBuffer.indexOf('-') >= 0) {
                pulseSliderError(ui);
                return true;
            }
            insertSliderTextRaw(ui, "-");
            validateSliderLive(setting, ui);
            return true;
        }
        if (chr >= '0' && chr <= '9') {
            insertSliderTextRaw(ui, String.valueOf(chr));
            validateSliderLive(setting, ui);
            return true;
        }
        pulseSliderError(ui);
        return true;
    }

    static float getHeight(SliderSetting<?> setting) {
        if (modern()) return largeModelSlider(setting)
                ? UnifiedSettingsSkin.modernMetric(61.6f, 56f)
                : UnifiedSettingsSkin.modernMetric(35.2f, 33f);
        return m(58f, 24f);
    }

    private static boolean largeModelSlider(SliderSetting<?> setting) {
        return setting.getParent() instanceof combatant.client.features.module.modules.visuals.PlayerModel;
    }

    private static <N extends Number> void renderModernSlider(SliderSetting<N> setting, float x, float y, float w, float mx, float my) {
        SliderSetting.UiState ui = setting.ui();
        NumberValue<N> value = setting.value();
        double min = setting.sliderMin();
        double max = setting.sliderMax();
        double val = value.get().doubleValue();
        boolean large = largeModelSlider(setting);
        float rowH = large ? UnifiedSettingsSkin.modernMetric(61.6f, 56f)
                : UnifiedSettingsSkin.modernMetric(35.2f, 33f);
        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float labelSize = UnifiedSettingsSkin.labelSize();
        float valueSize = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        String display = ui.editing ? ui.editBuffer : value.toDisplay();
        if (display == null) display = "";
        float valueTextW = UnifiedSettingsSkin.textWidth(font, display, valueSize);
        float valueW = Math.max(UnifiedSettingsSkin.modernMetric(46.2f, 42f), valueTextW + UnifiedSettingsSkin.modernMetric(11f, 10f));
        float valueH = UnifiedSettingsSkin.modernMetric(19.8f, 18f);
        float valueX = x + w - valueW;
        float valueY = y - UnifiedSettingsSkin.modernMetric(1.1f, 1f);
        float trackH = large ? UnifiedSettingsSkin.modernMetric(6.05f, 5.5f)
                : UnifiedSettingsSkin.sliderTrackHeight();
        float knobRadius = large ? UnifiedSettingsSkin.modernMetric(8.25f, 7.5f)
                : UnifiedSettingsSkin.sliderThumbOuterRadius();
        float trackInset = knobRadius + UnifiedSettingsSkin.modernMetric(1.1f, 1.0f);
        float trackX = x + trackInset;
        float trackW = Math.max(1f, w - trackInset * 2f);
        float knobCenterY = y + rowH - knobRadius - UnifiedSettingsSkin.modernMetric(large ? 5.5f : 0.55f, large ? 5f : .5f);
        float trackY = knobCenterY - trackH * 0.5f;

        ui.lastX = x; ui.lastY = y; ui.lastW = w;
        ui.trackX = trackX; ui.trackY = trackY; ui.trackW = trackW; ui.trackH = trackH;
        ui.valueX = valueX; ui.valueY = valueY; ui.valueW = valueW; ui.valueH = valueH;

        if (ui.dragging && !ui.editing) {
            setSliderValueFromMouse(setting, mx, trackX, trackW, min, max);
            val = value.get().doubleValue();
        }

        boolean trackHover = UnifiedSettingsSkin.inside(mx, my, trackX,
                trackY - UnifiedSettingsSkin.modernMetric(7.7f, 7f), trackW,
                trackH + UnifiedSettingsSkin.modernMetric(15.4f, 14f));
        boolean valueHover = UnifiedSettingsSkin.inside(mx, my, valueX, valueY, valueW, valueH);
        if (valueHover) SystemCursor.set(SystemCursor.CursorType.TEXT);
        else if (trackHover || ui.dragging) SystemCursor.set(SystemCursor.CursorType.RESIZE_HORIZONTAL);
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        ui.hoverAnim = ScalarInterpolation.stepByRateIeee(ui.hoverAnim, trackHover ? 1f : 0f, dt, 13f);
        ui.valueHoverAnim = ScalarInterpolation.stepByRateIeee(ui.valueHoverAnim, valueHover ? 1f : 0f, dt, 13f);
        ui.editAnim = ScalarInterpolation.stepByRateIeee(ui.editAnim, ui.editing ? 1f : 0f, dt, ui.editing ? 22f : 30f);
        if (!ui.editing && ui.editAnim < 0.015f) {
            ui.exitText = "";
            ui.exitWidth = 0f;
        }
        ui.errorAnim = ScalarInterpolation.stepByRateIeee(ui.errorAnim, 0f, dt, 7.5f);
        if (ui.editing) ui.cursorBlink += dt * 2.3f; else ui.cursorBlink = 0f;

        float labelY = y;
        drawSettingLabel(setting, setting.getDisplayName(), font, x, labelY, labelSize,
                Math.max(1f, valueX - x - UnifiedSettingsSkin.modernMetric(11f, 10f)),
                UnifiedSettingsSkin.TEXT_PRIMARY, mx, my, x, y, w);

        if (ui.editAnim > 0.015f) {
            LayoutRender2D.drawRoundedRect(valueX, valueY, valueW, valueH,
                    UnifiedSettingsSkin.modernMetric(5.5f, 5f),
                    UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernControlBg(), ui.editAnim));
            LayoutRender2D.drawRoundedRectStroke(valueX, valueY, valueW, valueH,
                    UnifiedSettingsSkin.modernMetric(5.5f, 5f),
                    UnifiedSettingsSkin.controlStroke(),
                    UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernControlBorderHover(), ui.editAnim));
        }
        String drawValue = ui.editing ? display : UnifiedSettingsSkin.fit(font, display, valueSize, valueW);
        float drawW = UnifiedSettingsSkin.textWidth(font, drawValue, valueSize);
        float valueTextY = y + UnifiedSettingsSkin.modernMetric(1.1f, 1f);
        float textPad = UnifiedSettingsSkin.modernMetric(5.5f, 5f);
        float drawX = valueX + valueW - textPad - drawW;
        float caretOffset = 0f;
        if (ui.editing) {
            int editCursor = ui.editBuffer == null ? 0 : Math.max(0, Math.min(ui.editCursor, ui.editBuffer.length()));
            float innerW = Math.max(1f, valueW - textPad * 2f);
            caretOffset = ui.editBuffer == null ? 0f : UnifiedSettingsSkin.textWidth(font, ui.editBuffer.substring(0, editCursor), valueSize);
            float fullTextW = UnifiedSettingsSkin.textWidth(font, ui.editBuffer, valueSize);
            float caretReserve = UnifiedSettingsSkin.modernMetric(2.75f, 2.5f);
            float maxScroll = Math.max(0f, fullTextW - innerW + caretReserve);
            float visibleCaret = caretOffset - ui.editScrollX;
            float rightLimit = Math.max(0f, innerW - caretReserve);
            if (visibleCaret > rightLimit) ui.editScrollX += visibleCaret - rightLimit;
            else if (visibleCaret < 0f) ui.editScrollX += visibleCaret;
            ui.editScrollX = Math.max(0f, Math.min(maxScroll, ui.editScrollX));
            drawX = valueX + textPad - ui.editScrollX;
        } else {
            ui.editScrollX = 0f;
        }
        ui.valueTextSize = valueSize;
        ui.valueTextPad = textPad;
        ui.valueTextY = valueTextY;
        ui.valueTextX = drawX;
        int normalValueColor = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernTextSecondary(),
                UnifiedSettingsSkin.modernTextBright(), ui.editAnim * 0.32f + ui.valueHoverAnim * 0.10f);
        int valueColor = UnifiedSettingsSkin.mix(normalValueColor, 0xFFFF7777, ui.errorAnim * 0.85f);
        boolean valueClip = ScissorFunction.pushRaw(valueX + UnifiedSettingsSkin.modernMetric(1.1f, 1f), valueY,
                Math.max(1f, valueW - UnifiedSettingsSkin.modernMetric(2.2f, 2f)), valueH);
        if (ui.editing) {
            renderInlineSelection(font, ui.editBuffer, sliderSelStart(ui), sliderSelEnd(ui), drawX, valueTextY, valueSize, valueH, valueY);
        }
        LayoutRender2D.drawText(font, drawValue, drawX, valueTextY, valueSize,
                UnifiedSettingsSkin.withAlpha(valueColor, ui.editing ? Math.max(0.02f, ui.editAnim) : 1f), false);
        if (ui.editing && ui.editAnim > 0.65f && ((int) (ui.cursorBlink * 2f) & 1) == 0) {
            float cx = drawX + caretOffset;
            GuiTextCaret.draw(cx, valueTextY, font, valueSize, UnifiedSettingsSkin.modernTextBright());
        }
        if (valueClip) ScissorFunction.pop();

        float target = max == min ? 0f : (float) ((val - min) / (max - min));
        target = UnifiedSettingsSkin.clamp01(target);
        ui.anim = ScalarInterpolation.stepByRateIeee(ui.anim, target, dt, 16f);
        UnifiedSettingsSkin.drawModernTrack(trackX, trackY, trackW, trackH, ui.hoverAnim);
        if (large) {
            // The full-length track must remain visible on dark PlayerModel panels even when
            // the value is zero; previously only the filled fraction was legible.
            LayoutRender2D.drawRoundedRect(trackX, trackY, trackW, trackH, trackH * .5f,
                    UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernTextSecondary(), 0.17f));
        }
        float fillW = Math.max(0f, trackW * ui.anim);
        if (fillW > 0.1f) {
            UnifiedSettingsSkin.drawModernAccent(trackX, trackY, Math.max(trackH, fillW), trackH,
                    trackH * 0.5f, 1f);
        }
        float cx = trackX + Math.max(0f, Math.min(trackW, fillW));
        float cy = knobCenterY;
        float outerR = knobRadius;
        // One clean circle. No dark inner cutout/ring: the knob is a semantic value marker, not
        // another nested control. Hover only brightens it slightly.
        int knob = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.ACCENT,
                UnifiedSettingsSkin.modernTextBright(), ui.hoverAnim * 0.12f);
        LayoutRender2D.drawCircle(cx, cy, outerR, knob);
    }

    private static boolean sliderInteger(SliderSetting<?> setting) {
        Object current = setting.value().get();
        return current instanceof Integer || current instanceof Long;
    }

    private static void beginSliderEdit(SliderSetting<?> setting) {
        SliderSetting.UiState ui = setting.ui();
        ui.editing = true;
        ClickGuiRenderer.focusSettingTextInput();
        ui.dragging = false;
        ui.editAnim = 0f;
        ui.exitText = "";
        ui.exitWidth = 0f;
        ui.editBuffer = String.valueOf(setting.value().get()).replace(',', '.');
        ui.editCursor = ui.editBuffer.length();
        ui.editSelection.clear();
        ui.errorAnim = 0f;
        ui.cursorBlink = 0f;
        ui.editScrollX = 0f;
    }

    private static void cancelSliderEdit(SliderSetting<?> setting) {
        SliderSetting.UiState ui = setting.ui();
        ui.exitText = ui.editBuffer;
        ui.exitWidth = ui.valueW;
        ui.editing = false;
        ui.editBuffer = "";
        ui.editCursor = 0;
        ui.editSelection.clear();
        ui.errorAnim = 0f;
        ui.editScrollX = 0f;
    }

    private static <N extends Number> void commitSliderEdit(SliderSetting<N> setting, boolean save) {
        SliderSetting.UiState ui = setting.ui();
        String raw = ui.editBuffer == null ? "" : ui.editBuffer.trim().replace(',', '.');
        if (!sliderTextCanCommit(setting, raw)) {
            pulseSliderError(ui);
            return;
        }
        try {
            double parsed = Double.parseDouble(raw);
            double min = setting.value().getMin().doubleValue();
            double max = setting.value().getMax().doubleValue();
            parsed = Math.max(min, Math.min(max, parsed));
            if (sliderInteger(setting)) parsed = Math.round(parsed);
            else parsed = roundSliderNumber(setting.value(), parsed, 3);
            N next = setting.value().castToType(parsed);
            var result = setting.value().set(next);
            if (result.isRejected()) {
                pulseSliderError(ui);
                return;
            }
            ui.exitText = ui.editBuffer;
            ui.exitWidth = ui.valueW;
            ui.editing = false;
            ui.editBuffer = "";
            ui.editCursor = 0;
            ui.editSelection.clear();
            ui.editScrollX = 0f;
            if (save && result.isApplied() && setting.getParent() != null) setting.getParent().saveConfig();
        } catch (Throwable ignored) {
            pulseSliderError(ui);
        }
    }

    private static boolean sliderTextCanCommit(SliderSetting<?> setting, String raw) {
        if (raw == null) return false;
        String text = raw.trim().replace(',', '.');
        if (text.isEmpty() || text.equals("-") || text.equals(".") || text.equals("-.")) return false;
        if (sliderInteger(setting) && text.indexOf('.') >= 0) return false;
        try {
            double parsed = Double.parseDouble(text);
            return Double.isFinite(parsed);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String sanitizeSliderText(String text, boolean integer) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder();
        boolean dot = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') {
                out.append(c);
            } else if (c == '-' && out.isEmpty()) {
                out.append('-');
            } else if (!integer && (c == '.' || c == ',') && !dot) {
                out.append('.');
                dot = true;
            }
        }
        return out.toString();
    }

    private static boolean sliderTextHasDecimal(String text) {
        return text != null && (text.indexOf('.') >= 0 || text.indexOf(',') >= 0);
    }

    private static void validateSliderLive(SliderSetting<?> setting, SliderSetting.UiState ui) {
        if (ui.editBuffer == null || ui.editBuffer.isEmpty() || ui.editBuffer.equals("-") || ui.editBuffer.equals("."))
            return;
        if (!sliderTextCanCommit(setting, ui.editBuffer)) pulseSliderError(ui);
    }

    private static void setSliderEditCursorFromMouse(SliderSetting<?> setting, float mx, boolean shift) {
        SliderSetting.UiState ui = setting.ui();
        TextRenderer font = modules() ? UnifiedSettingsSkin.fontRegular() : BuiltinFontCatalog.ONEST_MEDIUM.renderer();
        int cursor = caretFromText(font, ui.editBuffer == null ? "" : ui.editBuffer, ui.valueTextSize <= 0f ? m(17f, 6.8f) : ui.valueTextSize, ui.valueTextX, mx);
        setSliderCursor(ui, cursor, shift);
    }

    private static void selectAllSliderText(SliderSetting.UiState ui) {
        ui.editSelection.begin(0, 0);
        ui.editSelection.updateCaret(0, ui.editBuffer == null ? 0 : ui.editBuffer.length());
        ui.editCursor = ui.editBuffer == null ? 0 : ui.editBuffer.length();
    }

    private static boolean hasSliderSelection(SliderSetting.UiState ui) {
        return ui.editSelection.hasRange();
    }

    private static int sliderSelStart(SliderSetting.UiState ui) {
        return hasSliderSelection(ui) ? Math.max(0, Math.min(ui.editSelection.start(), ui.editBuffer.length())) : -1;
    }

    private static int sliderSelEnd(SliderSetting.UiState ui) {
        return hasSliderSelection(ui) ? Math.max(0, Math.min(ui.editSelection.end(), ui.editBuffer.length())) : -1;
    }

    private static String selectedOrAllSliderText(SliderSetting.UiState ui) {
        if (hasSliderSelection(ui)) return ui.editBuffer.substring(sliderSelStart(ui), sliderSelEnd(ui));
        return ui.editBuffer == null ? "" : ui.editBuffer;
    }

    private static boolean deleteSliderSelection(SliderSetting.UiState ui) {
        if (!hasSliderSelection(ui)) return false;
        int start = sliderSelStart(ui);
        int end = sliderSelEnd(ui);
        ui.editBuffer = ui.editBuffer.substring(0, start) + ui.editBuffer.substring(end);
        ui.editCursor = start;
        ui.editSelection.clear();
        return true;
    }

    private static <N extends Number> void insertSliderText(SliderSetting<N> setting, String text) {
        String sanitized = sanitizeSliderText(text, sliderInteger(setting));
        if (sanitized.isEmpty()) {
            pulseSliderError(setting.ui());
            return;
        }
        SliderSetting.UiState ui = setting.ui();
        if (hasSliderSelection(ui)) deleteSliderSelection(ui);
        for (int i = 0; i < sanitized.length(); i++) {
            char c = sanitized.charAt(i);
            if (c == '.' && (sliderInteger(setting) || sliderTextHasDecimal(ui.editBuffer))) {
                pulseSliderError(ui);
                continue;
            }
            if (c == '-' && (setting.value().getMin().doubleValue() >= 0.0 || ui.editCursor != 0 || ui.editBuffer.indexOf('-') >= 0)) {
                pulseSliderError(ui);
                continue;
            }
            insertSliderTextRaw(ui, String.valueOf(c));
        }
        validateSliderLive(setting, ui);
    }

    private static void insertSliderTextRaw(SliderSetting.UiState ui, String text) {
        if (text == null || text.isEmpty()) return;
        deleteSliderSelection(ui);
        int cursor = Math.max(0, Math.min(ui.editCursor, ui.editBuffer.length()));
        ui.editBuffer = ui.editBuffer.substring(0, cursor) + text + ui.editBuffer.substring(cursor);
        ui.editCursor = cursor + text.length();
        ui.editSelection.clear();
    }

    private static void moveSliderCursor(SliderSetting.UiState ui, int dir, boolean shift) {
        setSliderCursor(ui, Math.max(0, Math.min(ui.editBuffer.length(), ui.editCursor + dir)), shift);
    }

    private static void setSliderCursor(SliderSetting.UiState ui, int pos, boolean shift) {
        int next = Math.max(0, Math.min(ui.editBuffer == null ? 0 : ui.editBuffer.length(), pos));
        if (shift) {
            if (!ui.editSelection.hasRange()) ui.editSelection.begin(0, ui.editCursor);
            ui.editSelection.updateCaret(0, next);
        } else {
            ui.editSelection.clear();
        }
        ui.editCursor = next;
        ui.cursorBlink = 0f;
    }

    private static void pulseSliderError(SliderSetting.UiState ui) {
        ui.errorAnim = 1f;
    }

    private static double roundSliderNumber(NumberValue<?> value, double number, int defaultDigits) {
        int digits = value instanceof PrecisionNumberValue precise
                ? Math.max(0, Math.min(6, precise.decimalPlaces())) : defaultDigits;
        double factor = switch (digits) {
            case 4 -> 10000d;
            case 3 -> 1000d;
            case 2 -> 100d;
            case 1 -> 10d;
            case 0 -> 1d;
            default -> 1000000d;
        };
        return Math.round(number * factor) / factor;
    }

    private static <N extends Number> void setSliderValueFromMouse(SliderSetting<N> setting, float mx, float trackX, float trackW, double min, double max) {
        float percent = UnifiedSettingsSkin.clamp01((mx - trackX) / Math.max(1f, trackW));
        double nextRaw = min + (max - min) * percent;
        if (setting.value().get() instanceof Integer || setting.value().get() instanceof Long)
            nextRaw = Math.round(nextRaw);
        else nextRaw = roundSliderNumber(setting.value(), nextRaw, 2);
        N current = setting.value().get();
        N next = setting.value().castToType(nextRaw);
        if (Double.compare(current.doubleValue(), next.doubleValue()) != 0) {
            if (setting.value().set(next).isApplied()) {
                GuiSound.SLIDER_MOVE.feedback();
            }
        }
    }

    static void render(ModeSetting setting, float x, float y, float w, float mx, float my) {
        UnifiedSettingsSkin.syncTheme();
        if (modern()) {
            renderModernMode(setting, x, y, w, mx, my);
            return;
        }
        ModeSetting.UiState ui = setting.ui();
        ui.baseX = x;
        ui.baseY = y;
        ui.baseW = w;
        layoutMode(setting);

        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = m(17f, 6.5f);
        drawSettingLabel(setting, setting.getDisplayName(), font,
                x + m(5f, 5f), y + m(4f, 1.3f), size, Math.max(1f, w - m(10f, 10f)),
                UnifiedSettingsSkin.TEXT_PRIMARY, mx, my, x, y, w);
        renderOptionContainer(x + m(5f, 5f), y + m(24f, 9.7f), ui.selectW, optionContainerHeightMode(ui), false);

        String selectedId = setting.selectedId();
        for (ModeSetting.OptionLayout opt : ui.optionLayouts) {
            float ox = x + opt.x();
            float oy = y + opt.y();
            boolean active = opt.getId().equals(selectedId);
            boolean hover = UnifiedSettingsSkin.inside(mx, my, ox - m(2f, 2f), oy - m(1f, 1f), opt.w() + m(4f, 4f), m(16f, 8f));
            float hoverAnim = lerpAnim(ui.hoverAnims, opt.getId(), hover ? 1f : 0f, 0.20f);
            int color = active ? UnifiedSettingsSkin.ACCENT : UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.TEXT_PRIMARY, hoverAnim * 0.50f);
            LayoutRender2D.drawText(font, opt.label(), ox, oy, size, color, false);
        }
    }

    // Mode / Group chips

    static void mouseClicked(ModeSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        ModeSetting.UiState ui = setting.ui();
        if (modern()) {
            if (!UnifiedSettingsSkin.inside(mx, my, ui.selectX, ui.selectY, ui.selectW, ui.selectH)) return;
            SettingOverlayHost host = overlayHost();
            if (host != null) host.toggle(setting, ui.selectX, ui.selectY, ui.selectW, ui.selectH);
            return;
        }
        for (ModeSetting.OptionLayout opt : ui.optionLayouts) {
            float ox = ui.baseX + opt.x();
            float oy = ui.baseY + opt.y();
            if (!UnifiedSettingsSkin.inside(mx, my, ox - m(2f, 2f), oy - m(1f, 1f), opt.w() + m(4f, 4f), m(16f, 8f)))
                continue;
            if (setting.selectId(opt.getId()).isApplied()) {
                GuiSound.CHANGE_MODE.feedback();
                if (setting.getParent() != null) setting.getParent().saveConfig();
            }
            return;
        }
    }

    static float getHeight(ModeSetting setting) {
        if (modern()) return UnifiedSettingsSkin.modernMetric(28.6f, 26f) + UnifiedSettingsSkin.controlHeight();
        layoutMode(setting);
        return setting.ui().cachedHeight;
    }

    private static void renderModernMode(ModeSetting setting, float x, float y, float w, float mx, float my) {
        ModeSetting.UiState ui = setting.ui();
        float controlH = UnifiedSettingsSkin.controlHeight();
        float cy = y + UnifiedSettingsSkin.modernMetric(28.6f, 26f);
        float cx = x;
        float controlW = Math.min(w, UnifiedSettingsSkin.modernMetric(396f, 500f));
        boolean hover = UnifiedSettingsSkin.inside(mx, my, cx, cy, controlW, controlH);
        if (hover) SystemCursor.set(SystemCursor.CursorType.HAND);
        SettingOverlayHost host = overlayHost();
        boolean open = host != null && host.isActive(setting);
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        float hoverAnim = stepAnim(ui.hoverAnims, "__control", hover ? 1f : 0f, dt, 13f);
        ui.openAnim = ScalarInterpolation.stepByRateIeee(ui.openAnim, open ? 1f : 0f, dt, 15f);
        ui.baseX = x; ui.baseY = y; ui.baseW = w;
        ui.selectX = cx; ui.selectY = cy; ui.selectW = controlW; ui.selectH = controlH;

        renderModernTopLabel(setting, x, y, w, mx, my, w);
        renderModernControlSurface(cx, cy, controlW, controlH, UnifiedSettingsSkin.controlRadius(), hoverAnim, ui.openAnim);

        // Rich-style structural hierarchy: a neutral icon well and a separate disclosure well.
        // These add depth and affordance without turning the entire select into an accent block.
        float edge = UnifiedSettingsSkin.modernMetric(4.4f, 4f);
        float well = Math.max(UnifiedSettingsSkin.modernMetric(19.8f, 18f), controlH - edge * 2f);
        float wellRadius = Math.max(2f, UnifiedSettingsSkin.controlRadius() - UnifiedSettingsSkin.modernMetric(2.2f, 2f));
        float iconWellX = cx + edge;
        float iconWellY = cy + edge;
        int wellBg = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernInsetBg(),
                UnifiedSettingsSkin.modernInsetHoverBg(), hoverAnim * 0.55f);
        LayoutRender2D.drawRoundedRect(iconWellX, iconWellY, well, well, wellRadius, wellBg);
        LayoutRender2D.drawRoundedRectStroke(iconWellX, iconWellY, well, well, wellRadius,
                Math.max(0.55f, 0.55f * s()), UnifiedSettingsSkin.modernDivider());

        float icon = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float ix = iconWellX + (well - icon) * 0.5f;
        float iy = iconWellY + (well - icon) * 0.5f;
        modernSvg("list-filter", ix, iy, icon,
                UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernIconMuted(), UnifiedSettingsSkin.modernTextSecondary(), hoverAnim));

        float actionW = UnifiedSettingsSkin.modernMetric(30.8f, 29f);
        float actionX = cx + controlW - actionW;
        float actionInset = UnifiedSettingsSkin.modernMetric(3.3f, 3f);
        boolean actionHover = UnifiedSettingsSkin.inside(mx, my, actionX, cy, actionW, controlH);
        float actionHoverAnim = stepAnim(ui.hoverAnims, "__action", actionHover ? 1f : 0f, dt, actionHover ? 18f : 15f);
        float actionResponse = Math.max(actionHoverAnim, ui.openAnim);
        float actionFade = Easing.SMOOTHSTEP.applyClampedIeee(UnifiedSettingsSkin.clamp01(actionResponse));
        if (actionFade > 0.001f) {
            int actionSurface = UnifiedSettingsSkin.mix(
                    UnifiedSettingsSkin.modernInsetBg(),
                    UnifiedSettingsSkin.modernInsetHoverBg(),
                    UnifiedSettingsSkin.clamp01(actionResponse));
            LayoutRender2D.drawRoundedRect(actionX + actionInset, cy + actionInset,
                    actionW - actionInset * 2f, controlH - actionInset * 2f, wellRadius,
                    UnifiedSettingsSkin.withAlpha(actionSurface, actionFade));
        }
        LayoutRender2D.drawRect(actionX, cy + UnifiedSettingsSkin.modernMetric(5.5f, 5f),
                Math.max(0.65f, 0.65f * s()), controlH - UnifiedSettingsSkin.modernMetric(11f, 10f),
                UnifiedSettingsSkin.modernDivider());

        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float size = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float textX = iconWellX + well + UnifiedSettingsSkin.modernMetric(8.8f, 8f);
        float textMax = Math.max(1f, actionX - UnifiedSettingsSkin.modernMetric(8.8f, 8f) - textX);
        String selected = setting.getOptionDisplayName(setting.selectedId());
        String draw = UnifiedSettingsSkin.fit(font, selected, size, textMax);
        float ty = cy + (controlH - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f;
        LayoutRender2D.drawText(font, draw, textX, ty, size, UnifiedSettingsSkin.modernTextSecondary(), false);

        float arrow = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float ax = actionX + (actionW - arrow) * 0.5f;
        float ay = cy + (controlH - arrow) * 0.5f;
        float arrowT = Easing.IN_OUT_CUBIC.applyClampedIeee(UnifiedSettingsSkin.clamp01(
                open && host != null ? Math.max(ui.openAnim, host.reveal()) : ui.openAnim));
        float arrowTravel = UnifiedSettingsSkin.modernMetric(1.98f, 1.8f);
        int arrowColor = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED,
                UnifiedSettingsSkin.modernTextBright(), Math.max(actionHoverAnim * 0.62f, arrowT * 0.72f));
        modernSvg("chevron-right", ax - arrowTravel * arrowT * 0.45f,
                ay + arrowTravel * arrowT * 0.45f, arrow,
                UnifiedSettingsSkin.withAlpha(arrowColor, 1f - arrowT));
        modernSvg("chevron-down", ax + arrowTravel * (1f - arrowT) * 0.35f,
                ay - arrowTravel * (1f - arrowT) * 0.35f, arrow,
                UnifiedSettingsSkin.withAlpha(arrowColor, arrowT));
    }

    private static void layoutMode(ModeSetting setting) {
        ModeSetting.UiState ui = setting.ui();
        float width = ui.baseW > 0f ? ui.baseW : m(160f, 115f);
        long fontGeneration = Fonts.generation();
        long languageGeneration = SettingI18n.languageGeneration();
        List<? extends Selection.Option<?>> options = setting.selection().options();
        if (modeLayoutCacheValid(ui, width, fontGeneration, languageGeneration, options)) return;
        ui.optionLayouts.clear();
        List<String> ids = new ArrayList<>();
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = m(17f, 6.5f);
        float maxW = Math.max(1f, width - m(10f, 10f));
        float offsetX = 0f, offsetY = 0f, maxRowW = 0f;
        for (int i = 0; i < options.size(); i++) {
            Selection.Option<?> option = options.get(i);
            if (!option.visible()) continue;
            String id = option.id();
            ids.add(id);
            String label = setting.getOptionDisplayName(id);
            float tw = UnifiedSettingsSkin.textWidth(font, label, size) + m(2f, 2f);
            if (offsetX + tw >= maxW && offsetX > 0f) {
                maxRowW = Math.max(maxRowW, offsetX);
                offsetX = 0f;
                offsetY += m(16f, 8f);
            }
            ui.optionLayouts.add(new ModeSetting.OptionLayout(id, label, m(7f, 6f) + offsetX, m(27f, 10.7f) + offsetY, tw));
            offsetX += tw;
        }
        maxRowW = Math.max(maxRowW, offsetX);
        ui.selectW = Math.max(0f, maxRowW + m(2f, 2f));
        ui.cachedHeight = m(45f, 22f) + offsetY;
        ui.lastLayoutW = width;
        ui.layoutOptionCount = ids.size();
        ui.layoutOptionIds = List.copyOf(ids);
        ui.layoutFontGeneration = fontGeneration;
        ui.layoutLanguageGeneration = languageGeneration;
    }

    /** Compares cached visible option ids in place so cache hits do not allocate a visible list or id copy. */
    static boolean modeLayoutCacheValid(ModeSetting.UiState ui, float width, long fontGeneration,
                                        long languageGeneration, List<? extends Selection.Option<?>> options) {
        if (!Float.isFinite(ui.lastLayoutW) || Math.abs(ui.lastLayoutW - width) > 0.5f
                || ui.layoutFontGeneration != fontGeneration
                || ui.layoutLanguageGeneration != languageGeneration) return false;
        List<String> cached = ui.layoutOptionIds;
        int index = 0;
        for (int i = 0; i < options.size(); i++) {
            Selection.Option<?> option = options.get(i);
            if (!option.visible()) continue;
            if (index >= cached.size() || !cached.get(index).equals(option.id())) return false;
            index++;
        }
        return index == cached.size();
    }

    static void render(GroupSetting setting, float x, float y, float w, float mx, float my) {
        UnifiedSettingsSkin.syncTheme();
        if (modern()) {
            renderModernGroup(setting, x, y, w, mx, my);
            return;
        }
        GroupSetting.UiState ui = setting.ui();
        ui.baseX = x;
        ui.baseY = y;
        ui.baseW = w;
        layoutGroup(setting);

        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = m(17f, 6.5f);
        drawSettingLabel(setting, setting.getDisplayName(), font,
                x + m(5f, 5f), y + m(4f, 1.7f), size,
                Math.max(1f, w - m(10f, 10f)), UnifiedSettingsSkin.TEXT_PRIMARY,
                mx, my, x, y, w);
        renderOptionContainer(x + m(6f, 6f), y + m(24f, 9.7f), Math.max(1f, containerWidth(ui.optionLayouts)), optionContainerHeightGroup(ui), false);

        for (GroupSetting.OptionLayout opt : ui.optionLayouts) {
            float ox = x + opt.x();
            float oy = y + opt.y();
            boolean active = opt.option().selected();
            boolean hover = UnifiedSettingsSkin.inside(mx, my, ox - m(2f, 2f), oy - m(1f, 1f), opt.w() + m(4f, 4f), m(16f, 8f));
            float hoverAnim = lerpAnim(ui.hoverAnims, opt.getId(), hover ? 1f : 0f, 0.20f);
            float activeAnim = lerpAnim(ui.selectAnims, opt.getId(), active ? 1f : 0f, 0.22f);
            float indicator = m(6f, 4.5f);
            float indicatorX = ox;
            float indicatorY = oy + (m(16f, 8f) - indicator) * 0.5f - m(1f, 0.4f);
            LayoutRender2D.drawRoundedRect(indicatorX, indicatorY, indicator, indicator, m(1.5f, 1f),
                    active ? UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.ACCENT, 210) : UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, 52));
            if (active) UnifiedSettingsSkin.checkIcon(indicatorX + m(0.5f, 0.3f), indicatorY + m(0.5f, 0.3f), Math.max(1f, indicator - m(1f, 0.6f)), activeAnim, hoverAnim);
            int color = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.TEXT_PRIMARY, 0.72f + hoverAnim * 0.28f);
            color = UnifiedSettingsSkin.mix(color, UnifiedSettingsSkin.ACCENT, activeAnim);
            LayoutRender2D.drawText(font, opt.label(), ox + indicator + m(3f, 2f), oy, size, color, false);
        }
    }

    static void mouseClicked(GroupSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        GroupSetting.UiState ui = setting.ui();
        if (modern()) {
            if (!UnifiedSettingsSkin.inside(mx, my, ui.selectX, ui.selectY, ui.selectW, ui.selectH)) return;
            SettingOverlayHost host = overlayHost();
            if (host != null) host.toggle(setting, ui.selectX, ui.selectY, ui.selectW, ui.selectH);
            return;
        }
        for (GroupSetting.OptionLayout opt : ui.optionLayouts) {
            if (!setting.isOptionVisible(opt.option())) continue;
            float ox = ui.baseX + opt.x();
            float oy = ui.baseY + opt.y();
            if (!UnifiedSettingsSkin.inside(mx, my, ox - m(2f, 2f), oy - m(1f, 1f), opt.w() + m(4f, 4f), m(16f, 8f)))
                continue;
            if (!setting.toggleOption(opt.option())) return;
            GuiSound.booleanFeedback(opt.option().selected());
            if (setting.getParent() != null) setting.getParent().saveConfig();
            return;
        }
    }

    static float getHeight(GroupSetting setting) {
        if (modern()) return UnifiedSettingsSkin.rowHeight();
        layoutGroup(setting);
        return setting.ui().cachedHeight;
    }

    private static void renderModernGroup(GroupSetting setting, float x, float y, float w, float mx, float my) {
        GroupSetting.UiState ui = setting.ui();
        float rowH = UnifiedSettingsSkin.rowHeight();
        float controlW = Math.min(UnifiedSettingsSkin.selectWidth(), Math.max(UnifiedSettingsSkin.modernMetric(136.4f, 138f), w * 0.50f));
        float controlH = UnifiedSettingsSkin.controlHeight();
        float cx = x + w - UnifiedSettingsSkin.rowPadX() - controlW;
        float cy = y + (rowH - controlH) * 0.5f;
        boolean hover = UnifiedSettingsSkin.inside(mx, my, cx, cy, controlW, controlH);
        if (hover) SystemCursor.set(SystemCursor.CursorType.HAND);
        SettingOverlayHost host = overlayHost();
        boolean open = host != null && host.isActive(setting);
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        float hoverAnim = stepAnim(ui.hoverAnims, "__control", hover ? 1f : 0f, dt, 13f);
        ui.openAnim = ScalarInterpolation.stepByRateIeee(ui.openAnim, open ? 1f : 0f, dt, 15f);
        ui.baseX = x;
        ui.baseY = y;
        ui.baseW = w;
        ui.selectX = cx;
        ui.selectY = cy;
        ui.selectW = controlW;
        ui.selectH = controlH;

        renderModernLabel(setting, x, y,
                Math.max(1f, cx - x - UnifiedSettingsSkin.modernMetric(13.2f, 12f)), mx, my, w);
        renderModernControlSurface(cx, cy, controlW, controlH, UnifiedSettingsSkin.controlRadius(), hoverAnim, ui.openAnim);

        float edge = UnifiedSettingsSkin.modernMetric(4.4f, 4f);
        float well = Math.max(UnifiedSettingsSkin.modernMetric(19.8f, 18f), controlH - edge * 2f);
        float wellRadius = Math.max(2f, UnifiedSettingsSkin.controlRadius() - UnifiedSettingsSkin.modernMetric(2.2f, 2f));
        float iconWellX = cx + edge;
        float iconWellY = cy + edge;
        LayoutRender2D.drawRoundedRect(iconWellX, iconWellY, well, well, wellRadius,
                UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernInsetBg(),
                        UnifiedSettingsSkin.modernInsetHoverBg(), hoverAnim * 0.55f));
        LayoutRender2D.drawRoundedRectStroke(iconWellX, iconWellY, well, well, wellRadius,
                Math.max(0.55f, 0.55f * s()), UnifiedSettingsSkin.modernDivider());

        float icon = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        modernSvg("list-checks", iconWellX + (well - icon) * 0.5f, iconWellY + (well - icon) * 0.5f, icon,
                UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernIconMuted(), UnifiedSettingsSkin.modernTextSecondary(), hoverAnim));

        int selectedCount = 0;
        int visibleCount = 0;
        for (var option : setting.visibleOptions()) {
            visibleCount++;
            if (option.selected()) selectedCount++;
        }

        float actionW = UnifiedSettingsSkin.modernMetric(30.8f, 29f);
        float actionX = cx + controlW - actionW;
        float actionInset = UnifiedSettingsSkin.modernMetric(3.3f, 3f);
        boolean actionHover = UnifiedSettingsSkin.inside(mx, my, actionX, cy, actionW, controlH);
        float actionHoverAnim = stepAnim(ui.hoverAnims, "__action", actionHover ? 1f : 0f, dt, actionHover ? 18f : 15f);
        float actionResponse = Math.max(actionHoverAnim, ui.openAnim);
        float actionFade = Easing.SMOOTHSTEP.applyClampedIeee(UnifiedSettingsSkin.clamp01(actionResponse));
        if (actionFade > 0.001f) {
            int actionSurface = UnifiedSettingsSkin.mix(
                    UnifiedSettingsSkin.modernInsetBg(),
                    UnifiedSettingsSkin.modernInsetHoverBg(),
                    UnifiedSettingsSkin.clamp01(actionResponse));
            LayoutRender2D.drawRoundedRect(actionX + actionInset, cy + actionInset,
                    actionW - actionInset * 2f, controlH - actionInset * 2f, wellRadius,
                    UnifiedSettingsSkin.withAlpha(actionSurface, actionFade));
        }
        LayoutRender2D.drawRect(actionX, cy + UnifiedSettingsSkin.modernMetric(5.5f, 5f),
                Math.max(0.65f, 0.65f * s()), controlH - UnifiedSettingsSkin.modernMetric(11f, 10f),
                UnifiedSettingsSkin.modernDivider());

        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float countSize = UnifiedSettingsSkin.modernMetric(11.55f, 10.5f);
        String countText = selectedCount + "/" + Math.max(visibleCount, 0);
        float countW = UnifiedSettingsSkin.textWidth(font, countText, countSize) + UnifiedSettingsSkin.modernMetric(11f, 10f);
        float countH = UnifiedSettingsSkin.modernMetric(18.7f, 17f);
        float countX = actionX - UnifiedSettingsSkin.modernMetric(6.6f, 6f) - countW;
        float countY = cy + (controlH - countH) * 0.5f;
        LayoutRender2D.drawRoundedRect(countX, countY, countW, countH, countH * 0.5f,
                UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernInsetBg(),
                        UnifiedSettingsSkin.modernInsetHoverBg(), selectedCount > 0 ? 0.38f : 0.14f));
        LayoutRender2D.drawRoundedRectStroke(countX, countY, countW, countH, countH * 0.5f,
                Math.max(0.5f, 0.5f * s()), UnifiedSettingsSkin.modernDivider());
        float countTextW = UnifiedSettingsSkin.textWidth(font, countText, countSize);
        LayoutRender2D.drawText(font, countText, countX + (countW - countTextW) * 0.5f,
                countY + (countH - UnifiedSettingsSkin.textHeight(font, countSize)) * 0.5f,
                countSize, selectedCount > 0 ? UnifiedSettingsSkin.modernTextSecondary() : UnifiedSettingsSkin.TEXT_MUTED, false);

        float textX = iconWellX + well + UnifiedSettingsSkin.modernMetric(8.8f, 8f);
        float textMax = Math.max(1f, countX - UnifiedSettingsSkin.modernMetric(7.7f, 7f) - textX);
        String summary = groupSummary(setting, font, size, textMax);
        float ty = cy + (controlH - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f;
        LayoutRender2D.drawText(font, summary, textX, ty, size,
                selectedCount > 0 ? UnifiedSettingsSkin.TEXT_PRIMARY : UnifiedSettingsSkin.TEXT_MUTED, false);

        float arrow = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float arrowX = actionX + (actionW - arrow) * 0.5f;
        float arrowY = cy + (controlH - arrow) * 0.5f;
        float arrowT = Easing.IN_OUT_CUBIC.applyClampedIeee(UnifiedSettingsSkin.clamp01(
                open && host != null ? Math.max(ui.openAnim, host.reveal()) : ui.openAnim));
        float arrowTravel = UnifiedSettingsSkin.modernMetric(1.98f, 1.8f);
        int arrowColor = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED,
                UnifiedSettingsSkin.modernTextBright(), Math.max(actionHoverAnim * 0.62f, arrowT * 0.72f));
        modernSvg("chevron-right", arrowX - arrowTravel * arrowT * 0.45f,
                arrowY + arrowTravel * arrowT * 0.45f, arrow,
                UnifiedSettingsSkin.withAlpha(arrowColor, 1f - arrowT));
        modernSvg("chevron-down", arrowX + arrowTravel * (1f - arrowT) * 0.35f,
                arrowY - arrowTravel * (1f - arrowT) * 0.35f, arrow,
                UnifiedSettingsSkin.withAlpha(arrowColor, arrowT));
    }

    private static final Map<GroupSetting, GroupSummaryCache> GROUP_SUMMARIES =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final class GroupSummaryCache {
        private boolean valid;
        private long selectedBits;
        private int visibleCount;
        private long languageGeneration;
        private long fontGeneration;
        private TextRenderer font;
        private int sizeBits;
        private int maxWBits;
        private String summary;

        private boolean matches(long selectedBits, int visibleCount, long languageGeneration,
                                long fontGeneration, TextRenderer font, int sizeBits, int maxWBits) {
            return valid
                    && this.selectedBits == selectedBits
                    && this.visibleCount == visibleCount
                    && this.languageGeneration == languageGeneration
                    && this.fontGeneration == fontGeneration
                    && this.font == font
                    && this.sizeBits == sizeBits
                    && this.maxWBits == maxWBits;
        }

        private void store(long selectedBits, int visibleCount, long languageGeneration,
                           long fontGeneration, TextRenderer font, int sizeBits, int maxWBits,
                           String summary) {
            this.selectedBits = selectedBits;
            this.visibleCount = visibleCount;
            this.languageGeneration = languageGeneration;
            this.fontGeneration = fontGeneration;
            this.font = font;
            this.sizeBits = sizeBits;
            this.maxWBits = maxWBits;
            this.summary = summary;
            this.valid = true;
        }
    }

    static String groupSummary(GroupSetting setting, TextRenderer font, float size, float maxW) {
        List<combatant.client.config.values.OptionGroupValue.OptionHandle> visible = setting.visibleOptions();
        int visibleCount = visible.size();
        long languageGeneration = SettingI18n.languageGeneration();
        long fontGeneration = Fonts.generation();
        int sizeBits = Float.floatToIntBits(size);
        int maxWBits = Float.floatToIntBits(maxW);
        boolean cacheable = visibleCount <= Long.SIZE;
        int selectedCount = 0;
        long selectedBits = 0L;
        if (cacheable) {
            for (int i = 0; i < visibleCount; i++) {
                if (visible.get(i).selected()) {
                    selectedBits |= 1L << i;
                    selectedCount++;
                }
            }
            synchronized (GROUP_SUMMARIES) {
                GroupSummaryCache cached = GROUP_SUMMARIES.get(setting);
                if (cached != null && cached.matches(selectedBits, visibleCount, languageGeneration,
                        fontGeneration, font, sizeBits, maxWBits)) {
                    return cached.summary;
                }
            }
        }
        List<String> selected = new ArrayList<>(Math.max(1, selectedCount));
        for (int i = 0; i < visibleCount; i++) {
            var option = visible.get(i);
            if (option.selected()) selected.add(setting.getOptionDisplayName(option.id()));
        }
        String computed = formatGroupSummary(selected,
                () -> ClickGuiI18n.tr("clickgui.settings.group.none", "None"),
                maxW, candidate -> UnifiedSettingsSkin.textWidth(font, candidate, size));
        if (cacheable) {
            synchronized (GROUP_SUMMARIES) {
                GroupSummaryCache cached = GROUP_SUMMARIES.get(setting);
                if (cached == null) {
                    cached = new GroupSummaryCache();
                    GROUP_SUMMARIES.put(setting, cached);
                }
                cached.store(selectedBits, visibleCount, languageGeneration, fontGeneration,
                        font, sizeBits, maxWBits, computed);
            }
        }
        return computed;
    }

    /** Preserves the exact localized-none/comma-join/"+N" ladder; extracted for headless parity tests. */
    static String formatGroupSummary(List<String> selected, java.util.function.Supplier<String> noneLabel,
                                     float maxW, ToDoubleFunction<String> width) {
        if (selected.isEmpty()) return noneLabel.get();
        for (int count = selected.size(); count >= 1; count--) {
            String base = String.join(", ", selected.subList(0, count));
            String candidate = count < selected.size() ? base + " +" + (selected.size() - count) : base;
            if ((float) width.applyAsDouble(candidate) <= maxW) return candidate;
        }
        return "+" + selected.size();
    }

    private static void layoutGroup(GroupSetting setting) {
        GroupSetting.UiState ui = setting.ui();
        float width = ui.baseW > 0f ? ui.baseW : m(160f, 115f);
        java.util.List<combatant.client.config.values.OptionGroupValue.OptionHandle> visible = setting.visibleOptions();
        int count = visible.size();
        int optionsHash = visible.hashCode();
        if (Float.isFinite(ui.lastLayoutW) && Math.abs(ui.lastLayoutW - width) <= 0.5f
                && ui.layoutOptionCount == count && ui.layoutOptionsHash == optionsHash
                && ui.layoutLanguageGeneration == SettingI18n.languageGeneration())
            return;
        ui.optionLayouts.clear();
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = m(17f, 6.5f);
        float maxW = Math.max(1f, width - m(10f, 10f));
        float offsetX = 0f, offsetY = 0f;
        Set<String> alive = new HashSet<>();
        for (var option : visible) {
            String id = option.id();
            String label = setting.getOptionDisplayName(id);
            float tw = UnifiedSettingsSkin.textWidth(font, label, size) + m(13f, 9f);
            if (offsetX + tw >= maxW && offsetX > 0f) {
                offsetX = 0f;
                offsetY += m(16f, 8f);
            }
            ui.optionLayouts.add(new GroupSetting.OptionLayout(option, label, m(8f, 8f) + offsetX, m(27f, 10.7f) + offsetY, tw));
            offsetX += tw;
            alive.add(id);
        }
        ui.cachedHeight = m(45f, 22f) + offsetY;
        ui.lastLayoutW = width;
        ui.layoutOptionCount = count;
        ui.layoutOptionsHash = optionsHash;
        ui.layoutLanguageGeneration = SettingI18n.languageGeneration();
        ui.hoverAnims.keySet().removeIf(key -> !alive.contains(key));
        ui.selectAnims.keySet().removeIf(key -> !alive.contains(key));
    }

    private static float containerWidth(java.util.List<GroupSetting.OptionLayout> layouts) {
        float max = 0f;
        for (GroupSetting.OptionLayout opt : layouts) max = Math.max(max, opt.x() - m(6f, 6f) + opt.w());
        return max + m(0.5f, 0.5f);
    }

    private static float optionContainerHeightMode(ModeSetting.UiState ui) {
        float max = m(10f, 10f);
        for (ModeSetting.OptionLayout opt : ui.optionLayouts) max = Math.max(max, opt.y() - m(19f, 9.7f) + m(16f, 8f));
        return max;
    }

    private static float optionContainerHeightGroup(GroupSetting.UiState ui) {
        float max = m(10f, 10f);
        for (GroupSetting.OptionLayout opt : ui.optionLayouts) max = Math.max(max, opt.y() - m(19f, 9.7f) + m(16f, 8f));
        return max;
    }

    private static void renderOptionContainer(float x, float y, float w, float h, boolean active) {
        float alpha = active ? 0.22f : 0.12f;
        if (active) {
            UnifiedSettingsSkin.drawAccent(x, y, Math.max(1f, w), Math.max(m(14f, 10f), h), m(3f, 3f), alpha);
        } else {
            UnifiedSettingsSkin.drawSurface(x, y, Math.max(1f, w), Math.max(m(14f, 10f), h), m(3f, 3f), 0.34f);
        }
    }

    static void render(TextSetting setting, float x, float y, float w, float mx, float my) {
        UnifiedSettingsSkin.syncTheme();
        if (modern()) {
            renderModernText(setting, x, y, w, mx, my);
            return;
        }
        TextSetting.UiState ui = setting.ui();
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float labelSize = m(15.5f, 6.3f);
        float fieldSize = m(14f, 6.1f);
        float fx = x + m(5f, 5f);
        float fy = y + m(23f, 11.5f);
        float fw = Math.max(1f, w - m(10f, 10f));
        float fh = m(20f, 13f);
        String value = setting.getEditorText();
        ui.fieldX = fx;
        ui.fieldY = fy;
        ui.fieldW = fw;
        ui.fieldH = fh;

        boolean hover = UnifiedSettingsSkin.inside(mx, my, fx, fy, fw, fh);
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        ui.hoverAnim = ScalarInterpolation.stepByRateIeee(ui.hoverAnim, hover ? 1f : 0f, dt, 13f);
        ui.focusAnim = ScalarInterpolation.stepByRateIeee(ui.focusAnim, ui.editing ? 1f : 0f, dt, 12f);
        ui.errorAnim = ScalarInterpolation.stepByRateIeee(ui.errorAnim, 0f, dt, 7f);
        if (ui.editing) ui.cursorBlink += dt * 2.2f;
        else ui.cursorBlink = 0f;

        drawSettingLabel(setting, setting.getDisplayName(), font, fx, y + m(5f, 2.5f), labelSize,
                fw, UnifiedSettingsSkin.TEXT_PRIMARY, mx, my, x, y, w);
        float fieldAnim = Math.max(ui.hoverAnim * 0.65f, ui.focusAnim);
        int bg = UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.mix(UnifiedSettingsSkin.SURFACE_SOFT, UnifiedSettingsSkin.SURFACE_HOVER, fieldAnim), 56 + Math.round(fieldAnim * 42f));
        int stroke = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, 58), UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.ACCENT, 155), ui.focusAnim);
        stroke = UnifiedSettingsSkin.mix(stroke, 0xFFFF5F66, ui.errorAnim);
        if (UnifiedSettingsSkin.SURFACE_GRADIENT_ENABLED) {
            UnifiedSettingsSkin.drawSurface(fx, fy, fw, fh, m(5f, 3.5f), 0.55f + fieldAnim * 0.32f);
        } else {
            LayoutRender2D.drawRoundedRect(fx, fy, fw, fh, m(5f, 3.5f), bg);
        }
        LayoutRender2D.drawRoundedRectStroke(fx, fy, fw, fh, m(5f, 3.5f), m(0.7f, 0.45f), stroke);

        String text = ui.editing ? ui.editBuffer : (value == null ? "" : value);
        String placeholder = setting.isFilePath() ? net.minecraft.client.resources.language.I18n.get("setting.filePath.placeholder") : "text...";
        float pad = m(6f, 4f);
        float iconSize = m(11f, 6.8f);
        float iconX = fx + pad;
        float iconY = fy + (fh - iconSize) * 0.5f;
        modernSvg(setting.isFilePath() ? "folder-open" : "pencil", iconX, iconY, iconSize,
                UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.TEXT_PRIMARY, ui.hoverAnim * 0.28f));
        float dividerX = iconX + iconSize + m(5f, 3f);
        ui.browseEndX = dividerX;
        if (setting.isFilePath() && hover && mx <= dividerX) SystemCursor.set(SystemCursor.CursorType.HAND);
        LayoutRender2D.drawRect(dividerX, fy + m(4f, 2.5f), Math.max(0.6f, m(0.7f, 0.35f)),
                fh - m(8f, 5f), UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, 92));
        float textX = dividerX + m(6f, 3.5f);
        float textY = fy + (fh - UnifiedSettingsSkin.textHeight(font, fieldSize)) * 0.5f - m(0.2f, 0.15f);
        float clipW = Math.max(1f, fx + fw - pad - textX);
        ui.textVisibleW = clipW;
        if (ui.editing) ensureTextCursorVisible(ui, font, ui.editBuffer, fieldSize, clipW);
        else ui.textScroll = 0f;
        float drawX = textX - ui.textScroll;
        ui.textX = drawX;
        ui.textY = textY;
        ui.textSize = fieldSize;
        boolean clip = ScissorFunction.pushRaw(textX, fy, clipW, fh);
        if (ui.editing) {
            renderInlineSelection(font, ui.editBuffer, textSelStart(ui), textSelEnd(ui), drawX, textY, fieldSize, fh, fy);
            LayoutRender2D.drawText(font, ui.editBuffer, drawX, textY, fieldSize, UnifiedSettingsSkin.TEXT_PRIMARY, false);
            if (((int) (ui.cursorBlink * 2f) & 1) == 0) {
                int cursor = Math.max(0, Math.min(ui.editCursor, ui.editBuffer.length()));
                float cx = drawX + UnifiedSettingsSkin.textWidth(font, ui.editBuffer.substring(0, cursor), fieldSize) + m(0.5f, 0.3f);
                GuiTextCaret.draw(cx, textY, font, fieldSize, UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_PRIMARY, 205));
            }
        } else {
            boolean empty = text.isBlank();
            String draw = empty ? placeholder : UnifiedSettingsSkin.fit(font, text, fieldSize, fw - pad * 2f);
            LayoutRender2D.drawText(font, draw, textX, textY, fieldSize, empty ? UnifiedSettingsSkin.TEXT_FAINT : UnifiedSettingsSkin.TEXT_PRIMARY, false);
        }
        if (clip) ScissorFunction.pop();
    }

    // Text / TextList

    static void mouseClicked(TextSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        TextSetting.UiState ui = setting.ui();
        if (UnifiedSettingsSkin.inside(mx, my, ui.fieldX, ui.fieldY, ui.fieldW, ui.fieldH)) {
            if (setting.isFilePath() && mx <= ui.browseEndX) {
                if (ui.editing) commitTextEdit(setting, true);
                setting.chooseFile();
                return;
            }
            beginTextEdit(setting);
            setTextCursorFromMouse(setting, (float) mx, false);
            TextSetting.beginMouseSelection(setting);
        } else if (ui.editing) {
            commitTextEdit(setting, true);
        }
    }

    static void mouseClickedOutside(TextSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        if (setting.ui().editing) commitTextEdit(setting, true);
    }

    static boolean keyPressed(TextSetting setting, int keyCode, int scanCode, int modifiers) {
        TextSetting.UiState ui = setting.ui();
        if (!ui.editing) return false;
        boolean shortcut = (modifiers & combatant.client.input.InputModifierMask.SHORTCUT) != 0;
        boolean shift = (modifiers & combatant.client.input.InputModifierMask.SHIFT) != 0;
        if (shortcut && scanCode == 'a') {
            selectAllText(ui);
            return true;
        }
        if (shortcut && scanCode == 'c') {
            ClipboardUtil.copy(selectedOrAllText(ui));
            return true;
        }
        if (shortcut && scanCode == 'v') {
            insertTextText(setting, ClipboardUtil.get());
            return true;
        }
        if (shortcut && scanCode == 'x') {
            ClipboardUtil.copy(selectedOrAllText(ui));
            deleteTextSelection(ui);
            return true;
        }
        switch (keyCode) {
            case combatant.client.input.InputKeys.ENTER, combatant.client.input.InputKeys.KP_ENTER -> {
                commitTextEdit(setting, true);
                return true;
            }
            case combatant.client.input.InputKeys.ESCAPE -> {
                cancelTextEdit(setting);
                return true;
            }
            case combatant.client.input.InputKeys.BACKSPACE -> {
                if (!deleteTextSelection(ui) && ui.editCursor > 0) {
                    ui.editBuffer = ui.editBuffer.substring(0, ui.editCursor - 1) + ui.editBuffer.substring(ui.editCursor);
                    ui.editCursor--;
                }
                return true;
            }
            case combatant.client.input.InputKeys.DELETE -> {
                if (!deleteTextSelection(ui) && ui.editCursor < ui.editBuffer.length())
                    ui.editBuffer = ui.editBuffer.substring(0, ui.editCursor) + ui.editBuffer.substring(ui.editCursor + 1);
                return true;
            }
            case combatant.client.input.InputKeys.LEFT -> {
                setTextCursor(ui, ui.editCursor - 1, shift);
                return true;
            }
            case combatant.client.input.InputKeys.RIGHT -> {
                setTextCursor(ui, ui.editCursor + 1, shift);
                return true;
            }
            case combatant.client.input.InputKeys.HOME -> {
                setTextCursor(ui, 0, shift);
                return true;
            }
            case combatant.client.input.InputKeys.END -> {
                setTextCursor(ui, ui.editBuffer.length(), shift);
                return true;
            }
        }
        return true;
    }

    static boolean charTyped(TextSetting setting, char chr, int modifiers) {
        TextSetting.UiState ui = setting.ui();
        if (!ui.editing) return false;
        if (chr == '\n' || chr == '\r') return true;
        insertTextText(setting, String.valueOf(chr));
        return true;
    }

    static float getHeight(TextSetting setting) {
        if (modern()) {
            TextSetting.UiState ui = setting.ui();
            float width = ui.lastW > 1f ? ui.lastW : UnifiedSettingsSkin.modernMetric(308f, 280f);
            return modernTextStacked(setting, width)
                    ? UnifiedSettingsSkin.modernMetric(58.3f, 55f)
                    : UnifiedSettingsSkin.controlHeight();
        }
        return m(50f, 28f);
    }

    private static float modernTextFieldWidth(TextSetting setting, float w) {
        TextSetting.UiState ui = setting.ui();
        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float size = UnifiedSettingsSkin.modernMetric(14.3f, 13.2f);
        String current = ui.editing ? ui.editBuffer : setting.getEditorText();
        if (current == null) current = "";
        float chrome = UnifiedSettingsSkin.modernMetric(51.7f, 49f);
        float desired = UnifiedSettingsSkin.textWidth(font, current, size) + chrome;
        float min = UnifiedSettingsSkin.modernMetric(138.6f, 158f);
        float max = UnifiedSettingsSkin.modernMetric(217.8f, 252f);
        return Math.min(Math.max(min, desired), Math.min(max, Math.max(min, w * 0.62f)));
    }

    private static boolean modernTextStacked(TextSetting setting, float w) {
        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float labelW = UnifiedSettingsSkin.textWidth(font, setting.getDisplayName(), UnifiedSettingsSkin.labelSize());
        float fieldW = modernTextFieldWidth(setting, w);
        float gap = UnifiedSettingsSkin.modernMetric(13.2f, 14f);
        return labelW >= Math.max(1f, w - fieldW - gap);
    }

    private static void renderModernText(TextSetting setting, float x, float y, float w, float mx, float my) {
        TextSetting.UiState ui = setting.ui();
        ui.lastW = w;
        boolean stacked = modernTextStacked(setting, w);
        float rowH = stacked ? UnifiedSettingsSkin.modernMetric(58.3f, 55f) : UnifiedSettingsSkin.controlHeight();
        float fieldW = stacked ? Math.min(w, UnifiedSettingsSkin.modernMetric(253f, 285f)) : modernTextFieldWidth(setting, w);
        float fieldH = UnifiedSettingsSkin.controlHeight();
        float fx = stacked ? x : x + w - fieldW;
        float fy = stacked ? y + UnifiedSettingsSkin.modernMetric(28.6f, 27f) : y;
        ui.fieldX = fx; ui.fieldY = fy; ui.fieldW = fieldW; ui.fieldH = fieldH;

        boolean hover = UnifiedSettingsSkin.inside(mx, my, fx, fy, fieldW, fieldH);
        if (hover) SystemCursor.set(SystemCursor.CursorType.TEXT);
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        ui.hoverAnim = ScalarInterpolation.stepByRateIeee(ui.hoverAnim, hover ? 1f : 0f, dt, 13f);
        ui.focusAnim = ScalarInterpolation.stepByRateIeee(ui.focusAnim, ui.editing ? 1f : 0f, dt, 13f);
        ui.errorAnim = ScalarInterpolation.stepByRateIeee(ui.errorAnim, 0f, dt, 7f);
        if (ui.editing) ui.cursorBlink += dt * 2.2f; else ui.cursorBlink = 0f;

        if (stacked) {
            renderModernTopLabel(setting, x, y, w, mx, my, w);
        } else {
            renderModernLabel(setting, x, y,
                    Math.max(1f, fx - x - UnifiedSettingsSkin.modernMetric(11f, 10f)), mx, my, w);
        }
        renderModernControlSurface(fx, fy, fieldW, fieldH, UnifiedSettingsSkin.controlRadius(), ui.hoverAnim, ui.focusAnim);

        float icon = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float leftPad = UnifiedSettingsSkin.modernMetric(8.8f, 8f);
        float iconX = fx + leftPad;
        float iconY = fy + (fieldH - icon) * 0.5f;
        modernSvg(setting.isFilePath() ? "folder-open" : "pencil", iconX, iconY, icon,
                UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.modernTextSecondary(), ui.hoverAnim));
        float dividerX = iconX + icon + UnifiedSettingsSkin.modernMetric(6.6f, 6f);
        ui.browseEndX = dividerX;
        if (setting.isFilePath() && hover && mx <= dividerX) SystemCursor.set(SystemCursor.CursorType.HAND);
        LayoutRender2D.drawRect(dividerX, fy + UnifiedSettingsSkin.modernMetric(5.5f, 5f),
                Math.max(0.8f, 0.8f * s()), fieldH - UnifiedSettingsSkin.modernMetric(11f, 10f),
                UnifiedSettingsSkin.modernControlBorderHover());

        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float size = UnifiedSettingsSkin.modernMetric(14.3f, 13f);
        float textX = dividerX + UnifiedSettingsSkin.modernMetric(7.7f, 7f);
        float rightPad = UnifiedSettingsSkin.modernMetric(6.6f, 6f);
        float clipW = Math.max(1f, fx + fieldW - rightPad - textX);
        ui.textVisibleW = clipW;
        String current = setting.getEditorText();
        String text = ui.editing ? ui.editBuffer : (current == null ? "" : current);
        if (ui.editing) ensureTextCursorVisible(ui, font, ui.editBuffer, size, clipW); else ui.textScroll = 0f;
        float textY = fy + (fieldH - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f;
        float drawX = textX - ui.textScroll;
        ui.textX = drawX; ui.textY = textY; ui.textSize = size;
        boolean clip = ScissorFunction.pushRaw(textX, fy, clipW, fieldH);
        if (ui.editing) {
            renderInlineSelection(font, ui.editBuffer, textSelStart(ui), textSelEnd(ui), drawX, textY, size, fieldH, fy);
            LayoutRender2D.drawText(font, ui.editBuffer, drawX, textY, size, UnifiedSettingsSkin.modernTextSecondary(), false);
            if (((int) (ui.cursorBlink * 2f) & 1) == 0) {
                int cursor = Math.max(0, Math.min(ui.editCursor, ui.editBuffer.length()));
                float cx = drawX + UnifiedSettingsSkin.textWidth(font, ui.editBuffer.substring(0, cursor), size);
                GuiTextCaret.draw(cx, textY, font, size, UnifiedSettingsSkin.modernTextBright());
            }
        } else {
            boolean empty = text.isBlank();
            String draw = empty ? (setting.isFilePath()
                    ? net.minecraft.client.resources.language.I18n.get("setting.filePath.placeholder") : "...")
                    : UnifiedSettingsSkin.fit(font, text, size, clipW);
            LayoutRender2D.drawText(font, draw, textX, textY, size,
                    empty ? UnifiedSettingsSkin.TEXT_MUTED : UnifiedSettingsSkin.modernTextSecondary(), false);
        }
        if (clip) ScissorFunction.pop();
    }

    private static void beginTextEdit(TextSetting setting) {
        TextSetting.UiState ui = setting.ui();
        if (!ui.editing) {
            ui.editBuffer = setting.getEditorText();
            ui.editCursor = ui.editBuffer.length();
            ui.editSelection.clear();
            ui.errorAnim = 0f;
        }
        ui.editing = true;
        ui.cursorBlink = 0f;
    }

    private static void cancelTextEdit(TextSetting setting) {
        TextSetting.UiState ui = setting.ui();
        ui.editing = false;
        ui.editBuffer = setting.getEditorText();
        ui.editCursor = ui.editBuffer.length();
        ui.textScroll = 0f;
        ui.editSelection.clear();
        ui.errorAnim = 0f;
    }

    private static void commitTextEdit(TextSetting setting, boolean save) {
        TextSetting.UiState ui = setting.ui();
        setting.applyEditorText(ui.editBuffer == null ? "" : ui.editBuffer);
        ui.editing = false;
        ui.textScroll = 0f;
        ui.editSelection.clear();
        if (save && setting.getParent() != null) setting.getParent().saveConfig();
    }

    static void dragTextSelection(TextSetting setting, float mx) {
        if (!setting.ui().editing) return;
        setTextCursorFromMouse(setting, mx, true);
    }

    private static void setTextCursorFromMouse(TextSetting setting, float mx, boolean shift) {
        TextSetting.UiState ui = setting.ui();
        TextRenderer font = modern() ? UnifiedSettingsSkin.fontSemibold() : UnifiedSettingsSkin.fontMedium();
        int cursor = caretFromText(font, ui.editBuffer == null ? "" : ui.editBuffer, ui.textSize <= 0f ? m(14f, 6.1f) : ui.textSize, ui.textX, mx);
        setTextCursor(ui, cursor, shift);
    }

    private static void setTextCursor(TextSetting.UiState ui, int pos, boolean shift) {
        int next = Math.max(0, Math.min(ui.editBuffer == null ? 0 : ui.editBuffer.length(), pos));
        if (shift) {
            if (!ui.editSelection.hasRange()) ui.editSelection.begin(0, ui.editCursor);
            ui.editSelection.updateCaret(0, next);
        } else {
            ui.editSelection.clear();
        }
        ui.editCursor = next;
        ui.cursorBlink = 0f;
        if (ui.textSize > 0f && ui.textVisibleW > 1f) {
            TextRenderer font = modern() ? UnifiedSettingsSkin.fontSemibold() : UnifiedSettingsSkin.fontMedium();
            ensureTextCursorVisible(ui, font, ui.editBuffer, ui.textSize, ui.textVisibleW);
        }
    }

    private static void insertTextText(TextSetting setting, String text) {
        TextSetting.UiState ui = setting.ui();
        if (text == null || text.isEmpty()) return;
        deleteTextSelection(ui);
        String clean = text.replace("\r", "").replace("\n", " ");
        int cursor = Math.max(0, Math.min(ui.editCursor, ui.editBuffer.length()));
        ui.editBuffer = ui.editBuffer.substring(0, cursor) + clean + ui.editBuffer.substring(cursor);
        ui.editCursor = cursor + clean.length();
        ui.editSelection.clear();
    }

    private static void ensureTextCursorVisible(TextSetting.UiState ui, TextRenderer font, String text, float size, float visibleW) {
        String safe = text == null ? "" : text;
        int cursor = Math.max(0, Math.min(ui.editCursor, safe.length()));
        float textW = UnifiedSettingsSkin.textWidth(font, safe, size);
        float caretW = GuiTextCaret.width(size);
        float margin = Math.min(modern() ? UnifiedSettingsSkin.modernMetric(6.6f, 6f) : m(8f, 4f),
                visibleW * 0.28f);
        // Reserve actual space for the caret at the end of a long value.  textW-visibleW was
        // mathematically enough for glyphs but placed the caret exactly on the scissor edge, so
        // it disappeared whenever cursor == text.length().
        float maxScroll = Math.max(0f, textW + margin + caretW - visibleW);
        float caretX = UnifiedSettingsSkin.textWidth(font, safe.substring(0, cursor), size);

        if (caretX - ui.textScroll > visibleW - margin - caretW) {
            ui.textScroll = caretX - visibleW + margin + caretW;
        } else if (caretX - ui.textScroll < margin) {
            ui.textScroll = caretX - margin;
        }
        ui.textScroll = Math.max(0f, Math.min(maxScroll, ui.textScroll));
    }

    private static void selectAllText(TextSetting.UiState ui) {
        ui.editSelection.begin(0, 0);
        ui.editSelection.updateCaret(0, ui.editBuffer == null ? 0 : ui.editBuffer.length());
        ui.editCursor = ui.editBuffer == null ? 0 : ui.editBuffer.length();
    }

    private static String selectedOrAllText(TextSetting.UiState ui) {
        if (hasTextSelection(ui)) return ui.editBuffer.substring(textSelStart(ui), textSelEnd(ui));
        return ui.editBuffer == null ? "" : ui.editBuffer;
    }

    private static boolean hasTextSelection(TextSetting.UiState ui) {
        return ui.editSelection.hasRange();
    }

    private static int textSelStart(TextSetting.UiState ui) {
        return hasTextSelection(ui) ? Math.max(0, Math.min(ui.editSelection.start(), ui.editBuffer.length())) : -1;
    }

    private static int textSelEnd(TextSetting.UiState ui) {
        return hasTextSelection(ui) ? Math.max(0, Math.min(ui.editSelection.end(), ui.editBuffer.length())) : -1;
    }

    private static boolean deleteTextSelection(TextSetting.UiState ui) {
        if (!hasTextSelection(ui)) return false;
        int start = textSelStart(ui);
        int end = textSelEnd(ui);
        ui.editBuffer = ui.editBuffer.substring(0, start) + ui.editBuffer.substring(end);
        ui.editCursor = start;
        ui.editSelection.clear();
        return true;
    }

    static void render(TextListSetting setting, float x, float y, float w, float mx, float my) {
        UnifiedSettingsSkin.syncTheme();
        if (modern()) {
            renderModernTextList(setting, x, y, w, mx, my);
            return;
        }
        TextListSetting.UiState ui = setting.ui();
        ui.lastX = x;
        ui.lastY = y;
        ui.lastW = w;

        if (isInlineTextList(setting)) {
            renderInlineTextList(setting, x, y, w, mx, my);
            return;
        }

        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float labelSize = m(15.5f, 6.4f);
        float small = m(11.5f, 5.7f);
        float bh = m(18f, 13f);
        float editW = Math.max(m(36f, 28f), UnifiedSettingsSkin.textWidth(font, "Edit", small) + m(12f, 12f));
        float labelX = x + m(5f, 5f);
        float labelMax = Math.max(m(50f, 34f), w - editW - m(22f, 16f));
        java.util.List<String> labelLines = LayoutRender2D.wrapText(font, setting.getDisplayName(), labelSize, labelMax, 2);
        if (labelLines.isEmpty()) labelLines = java.util.List.of(setting.getDisplayName());
        float lineH = UnifiedSettingsSkin.textHeight(font, labelSize);
        float lineGap = m(2f, 0.7f);
        float textBlockH = labelLines.size() * lineH + Math.max(0, labelLines.size() - 1) * lineGap;
        float rowH = Math.max(m(44f, 24f), textBlockH + m(14f, 8f));
        float bx = x + w - m(9f, 9f) - editW;
        float by = y + (rowH - bh) * 0.5f;
        ui.lastButtonX = bx;
        ui.lastButtonY = by;
        ui.lastButtonW = editW;
        ui.lastButtonH = bh;
        boolean hover = UnifiedSettingsSkin.inside(mx, my, bx, by, editW, bh);
        ui.moduleHoverAnim = ScalarInterpolation.stepByRateIeee(ui.moduleHoverAnim, hover ? 1f : 0f, FastFps.frameTiming().frameDeltaSeconds(), 13f);
        float labelY = y + (rowH - textBlockH) * 0.5f;
        boolean truncatedLabel = labelLines.get(labelLines.size() - 1).endsWith("...");
        if (truncatedLabel && UnifiedSettingsSkin.inside(mx, my, x, y, w, rowH)) {
            drawSettingLabel(setting, setting.getDisplayName(), font, labelX,
                    y + (rowH - lineH) * 0.5f, labelSize, labelMax,
                    UnifiedSettingsSkin.TEXT_PRIMARY, mx, my, x, y, w);
        } else {
            LABEL_MARQUEES.remove(setting);
            for (int i = 0; i < labelLines.size(); i++) {
                LayoutRender2D.drawText(font, labelLines.get(i), labelX,
                        labelY + i * (lineH + lineGap), labelSize, UnifiedSettingsSkin.TEXT_PRIMARY, false);
            }
        }
        renderChipButton(bx, by, editW, bh, "Edit", ui.moduleHoverAnim, false);
    }

    private static void renderInlineTextList(TextListSetting setting, float x, float y, float w, float mx, float my) {
        TextListSetting.UiState ui = setting.ui();
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float labelSize = m(15.5f, 6.3f);
        float fieldSize = m(14f, 6.1f);
        float rowH = inlineTextListHeight();
        String label = setting.getDisplayName();
        float labelY = y + m(5f, 2.5f);
        float fieldY = y + m(23f, 11.5f);
        float fieldH = m(20f, 13f);
        float fieldX = x + m(5f, 5f);
        float fieldW = Math.max(1f, w - m(10f, 10f));
        ui.fieldX = fieldX;
        ui.fieldY = fieldY;
        ui.fieldW = fieldW;
        ui.fieldH = fieldH;
        boolean hover = UnifiedSettingsSkin.inside(mx, my, fieldX, fieldY, fieldW, fieldH);
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        ui.fieldHoverAnim = ScalarInterpolation.stepByRateIeee(ui.fieldHoverAnim, hover ? 1f : 0f, dt, 13f);
        ui.fieldFocusAnim = ScalarInterpolation.stepByRateIeee(ui.fieldFocusAnim, ui.editing ? 1f : 0f, dt, 12f);
        ui.fieldErrorAnim = ScalarInterpolation.stepByRateIeee(ui.fieldErrorAnim, 0f, dt, 7f);
        if (ui.editing) ui.cursorBlink += dt * 2.2f;
        else ui.cursorBlink = 0f;

        drawSettingLabel(setting, label, font, fieldX, labelY, labelSize,
                fieldW, UnifiedSettingsSkin.TEXT_PRIMARY, mx, my, x, y, w);
        float fieldAnim = Math.max(ui.fieldHoverAnim * 0.65f, ui.fieldFocusAnim);
        int bg = UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.mix(UnifiedSettingsSkin.SURFACE_SOFT, UnifiedSettingsSkin.SURFACE_HOVER, fieldAnim), 56 + Math.round(fieldAnim * 42f));
        int stroke = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, 58), UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.ACCENT, 155), ui.fieldFocusAnim);
        stroke = UnifiedSettingsSkin.mix(stroke, 0xFFFF5F66, ui.fieldErrorAnim);
        if (UnifiedSettingsSkin.SURFACE_GRADIENT_ENABLED) {
            UnifiedSettingsSkin.drawSurface(fieldX, fieldY, fieldW, fieldH, m(5f, 3.5f), 0.55f + fieldAnim * 0.32f);
        } else {
            LayoutRender2D.drawRoundedRect(fieldX, fieldY, fieldW, fieldH, m(5f, 3.5f), bg);
        }
        LayoutRender2D.drawRoundedRectStroke(fieldX, fieldY, fieldW, fieldH, m(5f, 3.5f), m(0.7f, 0.45f), stroke);

        String current = firstTextListEntry(setting);
        String text = ui.editing ? ui.editBuffer : current;
        if (text == null) text = "";
        String placeholder = "value...";
        float pad = m(6f, 4f);
        float textX = fieldX + pad;
        float textY = fieldY + (fieldH - UnifiedSettingsSkin.textHeight(font, fieldSize)) * 0.5f - m(0.2f, 0.15f);
        boolean clip = ScissorFunction.pushRaw(textX, fieldY, Math.max(1f, fieldW - pad * 2f), fieldH);
        if (ui.editing) {
            renderInlineSelection(font, ui.editBuffer, textListSelStart(ui), textListSelEnd(ui), textX, textY, fieldSize, fieldH, fieldY);
            LayoutRender2D.drawText(font, ui.editBuffer, textX, textY, fieldSize, UnifiedSettingsSkin.TEXT_PRIMARY, false);
            if (((int) (ui.cursorBlink * 2f) & 1) == 0) {
                int cursor = Math.max(0, Math.min(ui.editCursor, ui.editBuffer.length()));
                float cx = textX + UnifiedSettingsSkin.textWidth(font, ui.editBuffer.substring(0, cursor), fieldSize) + m(0.5f, 0.3f);
                GuiTextCaret.draw(cx, textY, font, fieldSize, UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_PRIMARY, 205));
            }
        } else {
            boolean empty = text.isBlank();
            String draw = empty ? placeholder : UnifiedSettingsSkin.fit(font, text, fieldSize, fieldW - pad * 2f);
            LayoutRender2D.drawText(font, draw, textX, textY, fieldSize, empty ? UnifiedSettingsSkin.TEXT_FAINT : UnifiedSettingsSkin.TEXT_PRIMARY, false);
        }
        if (clip) ScissorFunction.pop();
    }

    static void mouseClicked(TextListSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        TextListSetting.UiState ui = setting.ui();
        if (isInlineTextList(setting)) {
            if (UnifiedSettingsSkin.inside(mx, my, ui.fieldX, ui.fieldY, ui.fieldW, ui.fieldH)) {
                beginTextListEdit(setting);
                setTextListCursorFromMouse(setting, (float) mx, false);
            } else if (ui.editing) {
                commitTextListEdit(setting, true);
            }
            return;
        }
        if (!UnifiedSettingsSkin.inside(mx, my, ui.lastButtonX, ui.lastButtonY, ui.lastButtonW, ui.lastButtonH)) return;
        if (setting.getPickerMode() == PickerMode.TEXT) {
            ClickGuiRenderer.openTextEditor(setting, setting.getDisplayName(), setting.getEditorText(), ui.lastButtonX, ui.lastButtonY, ui.lastButtonW);
        } else {
            ClickGuiRenderer.openPicker(setting, setting.getDisplayName(), setting.getPickerMode());
        }
    }

    static void mouseClickedOutside(TextListSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT || !isInlineTextList(setting)) return;
        if (setting.ui().editing) commitTextListEdit(setting, true);
    }

    static boolean keyPressed(TextListSetting setting, int keyCode, int scanCode, int modifiers) {
        if (!isInlineTextList(setting)) return false;
        TextListSetting.UiState ui = setting.ui();
        if (!ui.editing) return false;
        boolean shortcut = (modifiers & combatant.client.input.InputModifierMask.SHORTCUT) != 0;
        boolean shift = (modifiers & combatant.client.input.InputModifierMask.SHIFT) != 0;
        if (shortcut && scanCode == 'a') {
            selectAllTextList(ui);
            return true;
        }
        if (shortcut && scanCode == 'c') {
            ClipboardUtil.copy(selectedOrAllTextList(ui));
            return true;
        }
        if (shortcut && scanCode == 'v') {
            insertTextListText(setting, ClipboardUtil.get());
            return true;
        }
        if (shortcut && scanCode == 'x') {
            ClipboardUtil.copy(selectedOrAllTextList(ui));
            deleteTextListSelection(ui);
            return true;
        }
        switch (keyCode) {
            case combatant.client.input.InputKeys.ENTER, combatant.client.input.InputKeys.KP_ENTER -> {
                commitTextListEdit(setting, true);
                return true;
            }
            case combatant.client.input.InputKeys.ESCAPE -> {
                cancelTextListEdit(setting);
                return true;
            }
            case combatant.client.input.InputKeys.BACKSPACE -> {
                if (!deleteTextListSelection(ui) && ui.editCursor > 0) {
                    ui.editBuffer = ui.editBuffer.substring(0, ui.editCursor - 1) + ui.editBuffer.substring(ui.editCursor);
                    ui.editCursor--;
                }
                return true;
            }
            case combatant.client.input.InputKeys.DELETE -> {
                if (!deleteTextListSelection(ui) && ui.editCursor < ui.editBuffer.length())
                    ui.editBuffer = ui.editBuffer.substring(0, ui.editCursor) + ui.editBuffer.substring(ui.editCursor + 1);
                return true;
            }
            case combatant.client.input.InputKeys.LEFT -> {
                setTextListCursor(ui, ui.editCursor - 1, shift);
                return true;
            }
            case combatant.client.input.InputKeys.RIGHT -> {
                setTextListCursor(ui, ui.editCursor + 1, shift);
                return true;
            }
            case combatant.client.input.InputKeys.HOME -> {
                setTextListCursor(ui, 0, shift);
                return true;
            }
            case combatant.client.input.InputKeys.END -> {
                setTextListCursor(ui, ui.editBuffer.length(), shift);
                return true;
            }
        }
        return true;
    }

    static boolean charTyped(TextListSetting setting, char chr, int modifiers) {
        if (!isInlineTextList(setting)) return false;
        TextListSetting.UiState ui = setting.ui();
        if (!ui.editing) return false;
        if (chr == '\n' || chr == '\r') return true;
        insertTextListText(setting, String.valueOf(chr));
        return true;
    }

    static float getHeight(TextListSetting setting) {
        if (modern()) {
            float width = setting.ui().lastW > 1f ? setting.ui().lastW : UnifiedSettingsSkin.modernMetric(308f, 280f);
            return modernTextListStacked(setting, width)
                    ? UnifiedSettingsSkin.modernMetric(58.3f, 55f)
                    : UnifiedSettingsSkin.rowHeight();
        }
        return isInlineTextList(setting) ? inlineTextListHeight() : textListButtonHeight(setting);
    }

    private static float modernTextListWidth(TextListSetting setting, float w) {
        boolean textPicker = setting.getPickerMode() == PickerMode.TEXT;
        int count = setting.getValueSet().size();
        String summary = textPicker ? (count == 1 ? "1 entry" : count + " entries") : "Select";
        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float size = UnifiedSettingsSkin.modernMetric(13.2f, 12.2f);
        float chrome = UnifiedSettingsSkin.modernMetric(textPicker ? 47.3f : 63.8f, textPicker ? 46f : 62f);
        float desired = UnifiedSettingsSkin.textWidth(font, summary, size) + chrome;
        float min = UnifiedSettingsSkin.modernMetric(127.6f, 148f);
        float max = UnifiedSettingsSkin.modernMetric(195.8f, 232f);
        return Math.min(Math.max(min, desired), Math.min(max, Math.max(min, w * 0.58f)));
    }

    private static boolean modernTextListStacked(TextListSetting setting, float w) {
        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float labelW = UnifiedSettingsSkin.textWidth(font, setting.getDisplayName(), UnifiedSettingsSkin.labelSize());
        float buttonW = modernTextListWidth(setting, w);
        return labelW >= Math.max(1f, w - buttonW - UnifiedSettingsSkin.modernMetric(13.2f, 14f));
    }

    private static void renderModernTextList(TextListSetting setting, float x, float y, float w, float mx, float my) {
        TextListSetting.UiState ui = setting.ui();
        ui.lastW = w;
        boolean stacked = modernTextListStacked(setting, w);
        float rowH = stacked ? UnifiedSettingsSkin.modernMetric(58.3f, 55f) : UnifiedSettingsSkin.rowHeight();
        boolean textPicker = setting.getPickerMode() == PickerMode.TEXT;
        int count = setting.getValueSet().size();
        String action = textPicker ? (count == 1 ? "1 entry" : count + " entries") : "Select";
        String iconName = textPicker ? "clipboard" : "ellipsis";
        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float size = UnifiedSettingsSkin.modernMetric(13.2f, 12.2f);
        float icon = UnifiedSettingsSkin.modernMetric(13.2f, 12.5f);
        float pad = UnifiedSettingsSkin.modernMetric(8.8f, 9f);
        float iconGap = UnifiedSettingsSkin.modernMetric(6.6f, 6f);
        float arrow = textPicker ? UnifiedSettingsSkin.modernMetric(11f, 10f) : UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float arrowGap = UnifiedSettingsSkin.modernMetric(5.5f, 5f);
        float buttonW = stacked
                ? Math.min(w, UnifiedSettingsSkin.modernMetric(242f, 280f))
                : modernTextListWidth(setting, w);
        float buttonH = UnifiedSettingsSkin.controlHeight();
        float bx = stacked ? x : x + w - UnifiedSettingsSkin.rowPadX() - buttonW;
        float by = stacked ? y + UnifiedSettingsSkin.modernMetric(28.6f, 27f) : y + (rowH - buttonH) * 0.5f;
        boolean hover = UnifiedSettingsSkin.inside(mx, my, bx, by, buttonW, buttonH);
        if (hover) SystemCursor.set(SystemCursor.CursorType.HAND);
        ui.moduleHoverAnim = ScalarInterpolation.stepByRateIeee(ui.moduleHoverAnim, hover ? 1f : 0f, FastFps.frameTiming().frameDeltaSeconds(), 13f);
        ui.lastX = x;
        ui.lastY = y;
        ui.lastW = w;
        ui.lastButtonX = bx;
        ui.lastButtonY = by;
        ui.lastButtonW = buttonW;
        ui.lastButtonH = buttonH;

        if (stacked) {
            renderModernTopLabel(setting, x, y, w, mx, my, w);
        } else {
            renderModernLabel(setting, x, y, Math.max(1f, bx - x - UnifiedSettingsSkin.modernMetric(13.2f, 12f)), mx, my, w);
        }
        renderModernControlSurface(bx, by, buttonW, buttonH, UnifiedSettingsSkin.controlRadius(), ui.moduleHoverAnim, 0f);

        int iconColor = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernIconMuted(),
                UnifiedSettingsSkin.modernTextSecondary(), ui.moduleHoverAnim);
        float ix = bx + pad;
        float iy = by + (buttonH - icon) * 0.5f;
        modernSvg(iconName, ix, iy, icon, iconColor);
        float textX = ix + icon + iconGap;
        float textY = by + (buttonH - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f;
        LayoutRender2D.drawText(font, action, textX, textY, size,
                UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernTextSecondary(), UnifiedSettingsSkin.modernTextBright(), ui.moduleHoverAnim), false);
        float ax = bx + buttonW - pad - arrow;
        float ay = by + (buttonH - arrow) * 0.5f;
        modernSvg(textPicker ? "pencil" : "chevron-right", ax, ay, arrow, iconColor);
    }

    private static boolean isInlineTextList(TextListSetting setting) {
        return setting.getPickerMode() == PickerMode.TEXT && setting.isSingleLine();
    }

    private static float inlineTextListHeight() {
        return m(50f, 28f);
    }

    private static String firstTextListEntry(TextListSetting setting) {
        Set<String> set = setting.getValueSet();
        if (set == null || set.isEmpty()) return "";
        return set.iterator().next();
    }

    private static float textListButtonHeight(TextListSetting setting) {
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float width = setting.ui().lastW > 0f ? setting.ui().lastW : m(170f, 115f);
        float labelSize = m(15.5f, 6.4f);
        float small = m(11.5f, 5.7f);
        float editW = Math.max(m(36f, 28f), UnifiedSettingsSkin.textWidth(font, "Edit", small) + m(12f, 12f));
        float labelMax = Math.max(m(50f, 34f), width - editW - m(22f, 16f));
        java.util.List<String> labelLines = LayoutRender2D.wrapText(font, setting.getDisplayName(), labelSize, labelMax, 2);
        int lines = Math.max(1, labelLines.size());
        float lineH = UnifiedSettingsSkin.textHeight(font, labelSize);
        float textBlockH = lines * lineH + Math.max(0, lines - 1) * m(2f, 0.7f);
        return Math.max(m(44f, 24f), textBlockH + m(14f, 8f));
    }

    private static void beginTextListEdit(TextListSetting setting) {
        TextListSetting.UiState ui = setting.ui();
        if (!ui.editing) {
            ui.editBuffer = firstTextListEntry(setting);
            ui.editCursor = ui.editBuffer.length();
            ui.editSelection.clear();
            ui.fieldErrorAnim = 0f;
        }
        ui.editing = true;
        ui.cursorBlink = 0f;
    }

    private static void cancelTextListEdit(TextListSetting setting) {
        TextListSetting.UiState ui = setting.ui();
        ui.editing = false;
        ui.editBuffer = firstTextListEntry(setting);
        ui.editCursor = ui.editBuffer.length();
        ui.editSelection.clear();
        ui.fieldErrorAnim = 0f;
    }

    private static void commitTextListEdit(TextListSetting setting, boolean save) {
        TextListSetting.UiState ui = setting.ui();
        String raw = ui.editBuffer == null ? "" : ui.editBuffer.trim();
        java.util.LinkedHashSet<String> next = new java.util.LinkedHashSet<>();
        if (!raw.isEmpty()) next.add(setting.normalizeEntry(raw));
        var result = setting.value().set(next);
        ui.editing = false;
        ui.editSelection.clear();
        if (save && result.isApplied() && setting.getParent() != null) setting.getParent().saveConfig();
    }

    private static void setTextListCursorFromMouse(TextListSetting setting, float mx, boolean shift) {
        TextListSetting.UiState ui = setting.ui();
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = m(14f, 6.1f);
        int cursor = caretFromText(font, ui.editBuffer == null ? "" : ui.editBuffer, size, ui.fieldX + m(6f, 4f), mx);
        setTextListCursor(ui, cursor, shift);
    }

    private static void setTextListCursor(TextListSetting.UiState ui, int pos, boolean shift) {
        int next = Math.max(0, Math.min(ui.editBuffer == null ? 0 : ui.editBuffer.length(), pos));
        if (shift) {
            if (!ui.editSelection.hasRange()) ui.editSelection.begin(0, ui.editCursor);
            ui.editSelection.updateCaret(0, next);
        } else {
            ui.editSelection.clear();
        }
        ui.editCursor = next;
        ui.cursorBlink = 0f;
    }

    private static void insertTextListText(TextListSetting setting, String text) {
        TextListSetting.UiState ui = setting.ui();
        if (text == null || text.isEmpty()) return;
        deleteTextListSelection(ui);
        String clean = text.replace("\r", "").replace("\n", " ");
        int cursor = Math.max(0, Math.min(ui.editCursor, ui.editBuffer.length()));
        ui.editBuffer = ui.editBuffer.substring(0, cursor) + clean + ui.editBuffer.substring(cursor);
        ui.editCursor = cursor + clean.length();
        ui.editSelection.clear();
    }

    private static void selectAllTextList(TextListSetting.UiState ui) {
        ui.editSelection.begin(0, 0);
        ui.editSelection.updateCaret(0, ui.editBuffer == null ? 0 : ui.editBuffer.length());
        ui.editCursor = ui.editBuffer == null ? 0 : ui.editBuffer.length();
    }

    private static String selectedOrAllTextList(TextListSetting.UiState ui) {
        if (hasTextListSelection(ui)) return ui.editBuffer.substring(textListSelStart(ui), textListSelEnd(ui));
        return ui.editBuffer == null ? "" : ui.editBuffer;
    }

    private static boolean hasTextListSelection(TextListSetting.UiState ui) {
        return ui.editSelection.hasRange();
    }

    private static int textListSelStart(TextListSetting.UiState ui) {
        return hasTextListSelection(ui) ? Math.max(0, Math.min(ui.editSelection.start(), ui.editBuffer.length())) : -1;
    }

    private static int textListSelEnd(TextListSetting.UiState ui) {
        return hasTextListSelection(ui) ? Math.max(0, Math.min(ui.editSelection.end(), ui.editBuffer.length())) : -1;
    }

    private static boolean deleteTextListSelection(TextListSetting.UiState ui) {
        if (!hasTextListSelection(ui)) return false;
        int start = textListSelStart(ui);
        int end = textListSelEnd(ui);
        ui.editBuffer = ui.editBuffer.substring(0, start) + ui.editBuffer.substring(end);
        ui.editCursor = start;
        ui.editSelection.clear();
        return true;
    }

    static void render(KeyBindSetting setting, float x, float y, float w, float mx, float my) {
        UnifiedSettingsSkin.syncTheme();
        KeyBindSetting.UiState ui = setting.ui();
        String pending = ClickGuiRenderer.getPendingBindDisplay();
        String display = ui.waiting ? (pending == null ? "..." : pending) : setting.getValue().serialized();
        String modeText = setting.mode() == null ? null : (setting.mode() == BindMode.HOLD ? "Hold" : "Press");
        if (modern()) {
            renderModernBindBase(setting, display, modeText, ui.waiting, x, y, w, mx, my, ui);
            return;
        }
        renderBindBase(setting, display, modeText, ui.waiting, x, y, w, mx, my, ui);
    }

    // Key binds

    static void mouseClicked(KeyBindSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        KeyBindSetting.UiState ui = setting.ui();
        if (!UnifiedSettingsSkin.inside(mx, my, ui.lastBx, ui.lastBy, ui.lastBw, ui.lastBh)) return;
        ui.waiting = true;
        ClickGuiRenderer.beginKeyBind(setting);
    }

    static float getHeight(KeyBindSetting setting) {
        if (modern()) return UnifiedSettingsSkin.rowHeight();
        String modeText = setting.mode() == null ? null : (setting.mode() == BindMode.HOLD ? "Hold" : "Press");
        return bindHeight(setting.ui().lastW, setting.getDisplayName(), setting.getValue().serialized(), modeText);
    }

    private static void renderModernBindBase(Setting setting, String display, String modeText, boolean waiting,
                                             float x, float y, float w, float mx, float my, Object uiObj) {
        float rowH = UnifiedSettingsSkin.rowHeight();
        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float valueSize = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        String value = display == null || display.isBlank() ? "NONE" : display;
        float pad = UnifiedSettingsSkin.modernMetric(8.8f, 8f);
        float iconSize = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float iconGap = UnifiedSettingsSkin.modernMetric(6.6f, 6f);
        float raw = iconSize + iconGap + UnifiedSettingsSkin.textWidth(font, value, valueSize) + pad * 2f;
        float boxW = Math.max(UnifiedSettingsSkin.modernMetric(79.2f, 72f), Math.min(UnifiedSettingsSkin.modernMetric(187f, 170f), raw));
        float boxH = UnifiedSettingsSkin.controlHeight();
        float bx = x + w - UnifiedSettingsSkin.rowPadX() - boxW;
        float by = y + (rowH - boxH) * 0.5f;
        boolean hover = UnifiedSettingsSkin.inside(mx, my, bx, by, boxW, boxH);
        if (hover) SystemCursor.set(SystemCursor.CursorType.HAND);
        float hoverAnim = bindHoverAnim(uiObj, hover);
        float waitAnim = bindWaitAnim(uiObj, waiting);

        renderModernLabel(setting, x, y, Math.max(1f, bx - x - UnifiedSettingsSkin.modernMetric(13.2f, 12f)), mx, my, w);
        renderModernControlSurface(bx, by, boxW, boxH, UnifiedSettingsSkin.controlRadius(), hoverAnim, waitAnim);
        if (waiting) {
            LayoutRender2D.drawRoundedRectStroke(bx, by, boxW, boxH, UnifiedSettingsSkin.controlRadius(),
                    Math.max(0.8f, 0.8f * s()), UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.ACCENT, 220));
        }

        float iconX = bx + pad;
        float iconY = by + (boxH - iconSize) * 0.5f;
        int iconColor = waiting ? UnifiedSettingsSkin.ACCENT
                : UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernIconMuted(), UnifiedSettingsSkin.modernTextSecondary(), hoverAnim);
        modernSvg("keyboard", iconX, iconY, iconSize, iconColor);
        float textX = iconX + iconSize + iconGap;
        float textMax = Math.max(1f, bx + boxW - pad - textX);
        String fitted = UnifiedSettingsSkin.fit(font, value, valueSize, textMax);
        float ty = by + (boxH - UnifiedSettingsSkin.textHeight(font, valueSize)) * 0.5f;
        int valueColor = waiting ? UnifiedSettingsSkin.ACCENT
                : value.equalsIgnoreCase("NONE") ? UnifiedSettingsSkin.TEXT_MUTED : UnifiedSettingsSkin.TEXT_PRIMARY;
        LayoutRender2D.drawText(font, fitted, textX, ty, valueSize, valueColor, false);

        if (modeText != null && !modeText.isBlank()) {
            float modeSize = UnifiedSettingsSkin.modernMetric(12.1f, 11f);
            float mw = UnifiedSettingsSkin.textWidth(font, modeText, modeSize);
            float mxLabel = bx - UnifiedSettingsSkin.modernMetric(8.8f, 8f) - mw;
            float myLabel = y + (rowH - UnifiedSettingsSkin.textHeight(font, modeSize)) * 0.5f;
            LayoutRender2D.drawText(font, modeText, mxLabel, myLabel, modeSize, UnifiedSettingsSkin.TEXT_FAINT, false);
        }

        if (uiObj instanceof KeyBindSetting.UiState ui) {
            ui.lastX = x; ui.lastY = y; ui.lastW = w; ui.lastH = rowH;
            ui.lastBx = bx; ui.lastBy = by; ui.lastBw = boxW; ui.lastBh = boxH;
        }
    }

    private static void renderBindBase(Setting setting, String display, String modeText, boolean waiting, float x, float y, float w, float mx, float my, Object uiObj) {
        String label = setting.getDisplayName();
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = m(17f, 7.0f);
        float small = m(11.5f, 5.7f);
        String displayText = display == null || display.isBlank() ? "NONE" : display;
        boolean none = displayText.equalsIgnoreCase("NONE");
        float pad = m(6f, 5f);
        float gap = m(4f, 4f);
        float chipPad = m(7f, 5f);
        float chipH = m(22f, 13.5f);
        float minLabelW = m(72f, 38f);
        float modeW = modeText == null ? 0f : Math.max(m(36f, 25f), UnifiedSettingsSkin.textWidth(font, modeText, small) + m(10f, 8f));
        float modeBlockW = modeW > 0f ? modeW + gap : 0f;
        float rawTextW = UnifiedSettingsSkin.textWidth(font, displayText, size);
        float wantedChipW = rawTextW + chipPad * 2f;

        float cardInsetX = m(2f, 2f);
        float cardInsetY = m(3f, 2f);
        float cardBottomInset = m(3f, 2f);
        float cardX = x + cardInsetX;
        float cardW = Math.max(1f, w - cardInsetX * 2f);
        float innerW = Math.max(1f, cardW - pad * 2f);
        float minChipW = m(48f, 30f);
        float sameLineRoom = innerW - minLabelW - pad - modeBlockW;
        boolean nextLine = sameLineRoom < minChipW;
        float maxChipW = nextLine
                ? Math.max(1f, innerW - modeBlockW)
                : sameLineRoom;
        float effectiveMinChipW = Math.min(minChipW, maxChipW);
        float chipW = Math.max(effectiveMinChipW, Math.min(wantedChipW, maxChipW));
        float labelMax = nextLine ? innerW : Math.max(1f, innerW - pad - modeBlockW - chipW);

        float nextLineLabelY = m(7f, 4f);
        float nextLineGap = m(4f, 2f);
        float nextLineChipY = nextLineLabelY + UnifiedSettingsSkin.textHeight(font, size) + nextLineGap;
        float rowH = nextLine
                ? Math.max(m(48f, 31f), nextLineChipY + chipH + cardBottomInset)
                : m(38f, 22f);
        float cardY = y + cardInsetY;
        float cardH = Math.max(m(30f, 18f), rowH - cardInsetY - cardBottomInset);
        float cardRadius = m(8f, 5f);
        boolean hover = UnifiedSettingsSkin.inside(mx, my, cardX, cardY, cardW, cardH);
        float hoverAnim = bindHoverAnim(uiObj, hover);
        float waitAnim = bindWaitAnim(uiObj, waiting);

        UnifiedSettingsSkin.drawCard(cardX, cardY, cardW, cardH, cardRadius, 0.38f + hoverAnim * 0.24f + waitAnim * 0.10f);
        if (hoverAnim > 0.001f || waitAnim > 0.001f) {
            int strokeA = UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, Math.round(hoverAnim * 72f));
            int strokeB = UnifiedSettingsSkin.accentGradientStart(waitAnim * 0.70f);
            LayoutRender2D.drawRoundedRectStroke(cardX, cardY, cardW, cardH, cardRadius, m(0.65f, 0.42f), UnifiedSettingsSkin.mix(strokeA, strokeB, Math.max(waitAnim, hoverAnim * 0.28f)));
        }

        float labelY = y + (nextLine ? nextLineLabelY : (rowH - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f);
        float chipY = nextLine ? y + nextLineChipY : y + (rowH - chipH) * 0.5f;
        float chipX;
        float modeX = 0f;
        float modeY = chipY;
        float innerLeft = cardX + pad;
        float innerRight = cardX + cardW - pad;
        if (nextLine) {
            chipX = innerLeft;
            if (modeW > 0f) modeX = innerRight - modeW;
        } else {
            chipX = innerRight - chipW;
            if (modeW > 0f) modeX = chipX - gap - modeW;
        }

        int labelColor = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.TEXT_PRIMARY, 0.72f + hoverAnim * 0.18f + waitAnim * 0.10f);
        drawSettingLabel(setting, label, font, cardX + pad, labelY, size,
                Math.max(1f, labelMax), labelColor, mx, my, x, y, w);
        if (modeW > 0f) renderSmallModeChip(modeX, modeY, modeW, chipH, modeText, small, hoverAnim, waitAnim);

        float chipInset = m(0.8f, 0.45f);
        float chipDrawX = chipX + chipInset;
        float chipDrawY = chipY + chipInset;
        float chipDrawW = Math.max(1f, chipW - chipInset * 2f);
        float chipDrawH = Math.max(1f, chipH - chipInset * 2f);
        float chipRadius = Math.max(0f, m(6f, 4f) - chipInset);
        if (waiting) {
            UnifiedSettingsSkin.drawAccent(chipDrawX, chipDrawY, chipDrawW, chipDrawH, chipRadius, 0.62f + hoverAnim * 0.18f);
            LayoutRender2D.drawRoundedRectStrokeGradient(chipDrawX, chipDrawY, chipDrawW, chipDrawH, chipRadius, m(0.75f, 0.45f), UnifiedSettingsSkin.accentGradientStart(0.92f), UnifiedSettingsSkin.accentGradientEnd(0.92f), UnifiedSettingsSkin.ACCENT_GRADIENT_ANGLE);
        } else {
            UnifiedSettingsSkin.drawSurface(chipDrawX, chipDrawY, chipDrawW, chipDrawH, chipRadius, none ? 0.30f + hoverAnim * 0.12f : 0.46f + hoverAnim * 0.16f);
            int chipStroke = none
                    ? UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, Math.round(34f + hoverAnim * 36f))
                    : UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.ACCENT, Math.round(48f + hoverAnim * 54f));
            LayoutRender2D.drawRoundedRectStroke(chipDrawX, chipDrawY, chipDrawW, chipDrawH, chipRadius, m(0.65f, 0.42f), chipStroke);
        }

        float contentX = chipX + chipPad;
        float contentW = Math.max(1f, chipW - chipPad * 2f);
        float textX = contentX;
        if (rawTextW <= contentW) {
            textX = chipX + (chipW - rawTextW) * 0.5f;
        }
        float textY = chipY + (chipH - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f;
        boolean textClip = ScissorFunction.pushRaw(contentX, chipY, contentW, chipH);
        int valueColor = waiting
                ? 0xFFFFFFFF
                : UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.TEXT_PRIMARY, none ? 0.20f + hoverAnim * 0.12f : 0.82f + hoverAnim * 0.12f);
        if (rawTextW > contentW + 0.5f) {
            drawBindMarquee(font, displayText, contentX, textY, rawTextW, contentW, size, valueColor);
        } else {
            LayoutRender2D.drawText(font, displayText, textX, textY, size, valueColor, false);
        }
        if (textClip) ScissorFunction.pop();

        if (uiObj instanceof KeyBindSetting.UiState ui) {
            ui.lastX = x;
            ui.lastY = y;
            ui.lastW = w;
            ui.lastH = rowH;
            ui.lastBx = chipX;
            ui.lastBy = chipY;
            ui.lastBw = chipW;
            ui.lastBh = chipH;
        }
    }

    private static float bindHoverAnim(Object uiObj, boolean hover) {
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        if (uiObj instanceof KeyBindSetting.UiState ui) {
            ui.hoverAnim = ScalarInterpolation.stepByRateIeee(ui.hoverAnim, hover ? 1f : 0f, dt, 12f);
            return ui.hoverAnim;
        }
        return hover ? 1f : 0f;
    }

    private static float bindWaitAnim(Object uiObj, boolean waiting) {
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        if (uiObj instanceof KeyBindSetting.UiState ui) {
            ui.waitAnim = ScalarInterpolation.stepByRateIeee(ui.waitAnim, waiting ? 1f : 0f, dt, 14f);
            return ui.waitAnim;
        }
        return waiting ? 1f : 0f;
    }

    private static void renderSmallModeChip(float x, float y, float w, float h, String text, float size, float hoverAnim, float waitAnim) {
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float inset = m(0.8f, 0.45f);
        float dx = x + inset;
        float dy = y + inset;
        float dw = Math.max(1f, w - inset * 2f);
        float dh = Math.max(1f, h - inset * 2f);
        float radius = Math.max(0f, m(6f, 4f) - inset);
        int bg = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.SURFACE_SOFT, UnifiedSettingsSkin.SURFACE_HOVER, 0.45f + hoverAnim * 0.25f + waitAnim * 0.20f);
        LayoutRender2D.drawRoundedRect(dx, dy, dw, dh, radius, bg);
        LayoutRender2D.drawRoundedRectStroke(dx, dy, dw, dh, radius, m(0.55f, 0.35f), UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, Math.round(34f + hoverAnim * 24f + waitAnim * 30f)));
        String fitted = UnifiedSettingsSkin.fit(font, text, size, Math.max(1f, w - m(6f, 6f)));
        float tw = UnifiedSettingsSkin.textWidth(font, fitted, size);
        int color = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.TEXT_PRIMARY, waitAnim * 0.35f + hoverAnim * 0.15f);
        LayoutRender2D.drawText(font, fitted, x + (w - tw) * 0.5f, y + (h - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f, size, color, false);
    }

    private static float bindHeight(float lastW, String label, String display, String modeText) {
        float w = lastW > 0f ? lastW : m(160f, 115f);
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = m(17f, 7.0f);
        float small = m(11.5f, 5.7f);
        float pad = m(6f, 5f);
        float gap = m(4f, 4f);
        float chipPad = m(7f, 5f);
        float minLabelW = m(72f, 38f);
        float modeW = modeText == null ? 0f : Math.max(m(36f, 25f), UnifiedSettingsSkin.textWidth(font, modeText, small) + m(10f, 8f));
        float modeBlockW = modeW > 0f ? modeW + gap : 0f;
        String displayText = display == null || display.isBlank() ? "NONE" : display;
        float wantedChipW = UnifiedSettingsSkin.textWidth(font, displayText, size) + chipPad * 2f;
        float cardInsetX = m(2f, 2f);
        float cardW = Math.max(1f, w - cardInsetX * 2f);
        float innerW = Math.max(1f, cardW - pad * 2f);
        float minChipW = m(48f, 30f);
        float sameLineRoom = innerW - minLabelW - pad - modeBlockW;
        boolean nextLine = sameLineRoom < minChipW;
        if (!nextLine) {
            float chipW = Math.max(minChipW, Math.min(wantedChipW, sameLineRoom));
            float labelMax = innerW - pad - modeBlockW - chipW;
            nextLine = labelMax < minLabelW;
        }
        if (!nextLine) return m(38f, 22f);

        float chipH = m(22f, 13.5f);
        float cardBottomInset = m(3f, 2f);
        float nextLineLabelY = m(7f, 4f);
        float nextLineGap = m(4f, 2f);
        float nextLineChipY = nextLineLabelY + UnifiedSettingsSkin.textHeight(font, size) + nextLineGap;
        return Math.max(m(48f, 31f), nextLineChipY + chipH + cardBottomInset);
    }

    static void render(ColorSetting setting, float x, float y, float w, float mx, float my) {
        UnifiedSettingsSkin.syncTheme();
        if (modern()) {
            renderModernColorRow(setting, x, y, w, mx, my);
            return;
        }
        ColorSetting.UiState ui = setting.ui();
        ColorValue value = setting.value();
        boolean hasAlpha = value.supportsAlpha();
        ui.lastX = x;
        ui.lastY = y;
        ui.lastW = w;
        if (!ui.hexFocused && !colorDragActive(ui)) syncColorFromValue(ui, value);
        ui.rainbow = value.isRainbow();
        if (ui.rainbow) clearColorFocus(ui);

        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float labelSize = m(18f, 7f);
        float previewW = m(34f, 20f);
        float previewH = m(16f, 10f);
        float previewX = x + w - previewW - m(5f, 5f);
        float previewY = y + (colorHeaderH() - previewH) * 0.5f;
        drawSettingLabel(setting, setting.getDisplayName(), font, x + m(7f, 7f),
                y + (colorHeaderH() - UnifiedSettingsSkin.textHeight(font, labelSize)) * 0.5f,
                labelSize, Math.max(1f, previewX - x - m(12f, 12f)),
                UnifiedSettingsSkin.TEXT_PRIMARY, mx, my, x, y, w);
        renderColorPreview(previewX, previewY, previewW, previewH, value.getArgb(), m(3f, 3f));
        ui.previewGlowAnim = ScalarInterpolation.lerpClampedNativePrecision(ui.previewGlowAnim, ui.editing ? 1f : UnifiedSettingsSkin.inside(mx, my, previewX, previewY, previewW, previewH) ? 0.55f : 0f, 0.20f);

        if (ui.expandAnim <= 0.001f) return;
        layoutColor(ui, x, y, w, hasAlpha);
        updateColorDrag(ui, value, mx, my, hasAlpha);
        float reveal = colorReveal(ui);
        float slide = ui.editing ? (1f - reveal) * m(8f, 8f) : (1f - reveal) * m(6f, 6f);
        float clipY = y + colorHeaderH();
        float clipH = (colorExpandedHeight(ui, hasAlpha) + m(5f, 5f)) * reveal;
        boolean clipped = clipH > 0.5f && ScissorFunction.pushRaw(x, clipY, w, clipH);

        float cx = ui.squareX;
        float cy = ui.squareY + slide;
        float containerX = cx - m(5f, 5f);
        float containerY = cy - m(5f, 5f);
        float pickerRight = (hasAlpha ? ui.alphaX + ui.alphaW : ui.hueX + ui.hueW);
        float containerW = Math.max(m(96f, 72f), pickerRight + m(5f, 5f) - containerX);
        float containerH = colorExpandedHeight(ui, hasAlpha);
        UnifiedSettingsSkin.drawSurface(containerX, containerY, containerW, containerH, m(6f, 6f), 0.90f);

        renderColorSquare(ui, cy);
        renderHueBar(ui, slide);
        if (hasAlpha) {
            renderAlphaBar(ui, slide);
        }
        if (ui.rgbExpandAnim > 0.001f) renderRgbBars(ui, hasAlpha, slide);
        renderColorMarkers(ui, hasAlpha, slide);
        renderColorPresets(ui, value, mx, my, slide);
        renderHexInput(ui, value, mx, my, slide);
        renderColorActions(ui, value, mx, my, slide);
        if (clipped) ScissorFunction.pop();
    }

    // Color

    static void mouseClicked(ColorSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT && button != combatant.client.input.InputKeys.MOUSE_RIGHT && button != combatant.client.input.InputKeys.MOUSE_MIDDLE) return;
        ColorSetting.UiState ui = setting.ui();
        ColorValue value = setting.value();
        if (modern()) {
            if (button != combatant.client.input.InputKeys.MOUSE_LEFT || !UnifiedSettingsSkin.inside(mx, my, ui.swatchX, ui.swatchY, ui.swatchW, ui.swatchH)) return;
            SettingOverlayHost host = overlayHost();
            if (host != null) host.toggle(setting, ui.swatchX, ui.swatchY, ui.swatchW, ui.swatchH);
            return;
        }
        boolean hasAlpha = value.supportsAlpha();
        float pw = m(34f, 20f);
        float ph = m(16f, 10f);
        float px = ui.lastX + ui.lastW - pw - m(5f, 5f);
        float py = ui.lastY + (colorHeaderH() - ph) * 0.5f;
        boolean previewHit = UnifiedSettingsSkin.inside(mx, my, px, py, pw, ph);
        boolean headerHit = UnifiedSettingsSkin.inside(mx, my, ui.lastX, ui.lastY, ui.lastW, colorHeaderH());
        if (button == combatant.client.input.InputKeys.MOUSE_LEFT && headerHit) {
            ui.editing = !ui.editing;
            clearColorFocus(ui);
            if (ui.editing) GuiSound.COLOR_OPEN.feedback();
            return;
        }
        if (!ui.editing) return;
        layoutColor(ui, ui.lastX, ui.lastY, ui.lastW, hasAlpha);
        if (handleColorPresetClick(setting, value, ui, mx, my, button)) return;
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        if (UnifiedSettingsSkin.inside(mx, my, ui.hexX, ui.hexY, ui.hexW, ui.hexH)) {
            beginHexEdit(ui, value);
            setHexCursorFromMouse(ui, (float) mx, false);
            return;
        }
        if (ui.hexFocused) {
            if (!commitHexEdit(setting, value, ui, true)) return;
        }
        if (UnifiedSettingsSkin.inside(mx, my, ui.sliderX, ui.sliderY, ui.sliderW, ui.sliderH)) {
            ui.showRgbBars = !ui.showRgbBars;
            clearColorFocus(ui);
            GuiSound.BUTTON.feedback(0.50);
            return;
        }
        if (UnifiedSettingsSkin.inside(mx, my, ui.rnbX, ui.rnbY, ui.rnbW, ui.rnbH)) {
            var result = value.set(value.isRainbow() ? value.rainbowFallbackHex() : value.toRainbowValue());
            syncColorFromValue(ui, value);
            clearColorFocus(ui);
            if (result.isApplied()) {
                GuiSound.COLOR_SELECT.feedback();
                if (setting.getParent() != null) setting.getParent().saveConfig();
            }
            return;
        }
        if (value.isRainbow()) return;
        clearColorFocus(ui);
        if (UnifiedSettingsSkin.inside(mx, my, ui.squareX, ui.squareY, ui.squareW, ui.squareH)) {
            ui.sbFocused = true;
            return;
        }
        if (UnifiedSettingsSkin.inside(mx, my, ui.hueX - m(2f, 2f), ui.hueY, ui.hueW + m(4f, 4f), ui.hueH)) {
            ui.hFocused = true;
            return;
        }
        if (hasAlpha && UnifiedSettingsSkin.inside(mx, my, ui.alphaX - m(2f, 2f), ui.alphaY, ui.alphaW + m(4f, 4f), ui.alphaH)) {
            ui.aFocused = true;
            return;
        }
        if (ui.showRgbBars && ui.rgbExpandAnim > 0.20f) {
            if (UnifiedSettingsSkin.inside(mx, my, ui.rX, ui.rY, ui.rW, ui.rH)) {
                ui.rFocused = true;
                return;
            }
            if (UnifiedSettingsSkin.inside(mx, my, ui.gX, ui.gY, ui.gW, ui.gH)) {
                ui.gFocused = true;
                return;
            }
            if (UnifiedSettingsSkin.inside(mx, my, ui.bX, ui.bY, ui.bW, ui.bH)) {
                ui.bFocused = true;
                return;
            }
            if (hasAlpha && UnifiedSettingsSkin.inside(mx, my, ui.aX, ui.aY, ui.aW, ui.aH)) ui.aRgbFocused = true;
        }
    }

    static void mouseReleased(ColorSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        ColorSetting.UiState ui = setting.ui();
        boolean changed = ui.sbFocused || ui.hFocused || ui.aFocused || ui.rFocused || ui.gFocused || ui.bFocused || ui.aRgbFocused;
        ui.presetsScrollbarDragging = false;
        clearColorFocus(ui);
        if (changed) {
            GuiSound.COLOR_SELECT.feedback();
            if (setting.getParent() != null) setting.getParent().saveConfig();
        }
    }

    static void mouseClickedOutside(ColorSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return;
        ColorSetting.UiState ui = setting.ui();
        if (ui.hexFocused) {
            commitHexEdit(setting, setting.value(), ui, true);
        }
        ui.presetsScrollbarDragging = false;
        clearColorFocus(ui);
    }

    static boolean keyPressed(ColorSetting setting, int keyCode, int scanCode, int modifiers) {
        ColorSetting.UiState ui = setting.ui();
        if (!ui.hexFocused) return false;
        ColorValue value = setting.value();
        boolean shortcut = (modifiers & combatant.client.input.InputModifierMask.SHORTCUT) != 0;
        if (shortcut && scanCode == 'a') {
            selectAllHex(ui);
            return true;
        }
        if (shortcut && scanCode == 'c') {
            ClipboardUtil.copy("#" + selectedOrAllHex(ui));
            return true;
        }
        if (shortcut && scanCode == 'v') {
            insertHexText(ui, ClipboardUtil.get());
            return true;
        }
        if (shortcut && scanCode == 'x') {
            ClipboardUtil.copy("#" + selectedOrAllHex(ui));
            deleteHexSelection(ui);
            return true;
        }
        switch (keyCode) {
            case combatant.client.input.InputKeys.ENTER, combatant.client.input.InputKeys.KP_ENTER -> {
                commitHexEdit(setting, value, ui, true);
                return true;
            }
            case combatant.client.input.InputKeys.ESCAPE -> {
                cancelHexEdit(ui, value);
                return true;
            }
            case combatant.client.input.InputKeys.BACKSPACE -> {
                if (!deleteHexSelection(ui) && ui.hexCursor > 0) {
                    ui.hexBuffer = ui.hexBuffer.substring(0, ui.hexCursor - 1) + ui.hexBuffer.substring(ui.hexCursor);
                    ui.hexCursor--;
                }
                return true;
            }
            case combatant.client.input.InputKeys.DELETE -> {
                if (!deleteHexSelection(ui) && ui.hexCursor < ui.hexBuffer.length())
                    ui.hexBuffer = ui.hexBuffer.substring(0, ui.hexCursor) + ui.hexBuffer.substring(ui.hexCursor + 1);
                return true;
            }
            case combatant.client.input.InputKeys.LEFT -> {
                moveHexCursor(ui, -1, (modifiers & combatant.client.input.InputModifierMask.SHIFT) != 0);
                return true;
            }
            case combatant.client.input.InputKeys.RIGHT -> {
                moveHexCursor(ui, 1, (modifiers & combatant.client.input.InputModifierMask.SHIFT) != 0);
                return true;
            }
            case combatant.client.input.InputKeys.HOME -> {
                setHexCursor(ui, 0, (modifiers & combatant.client.input.InputModifierMask.SHIFT) != 0);
                return true;
            }
            case combatant.client.input.InputKeys.END -> {
                setHexCursor(ui, ui.hexBuffer.length(), (modifiers & combatant.client.input.InputModifierMask.SHIFT) != 0);
                return true;
            }
        }
        return true;
    }

    static boolean charTyped(ColorSetting setting, char chr, int modifiers) {
        ColorSetting.UiState ui = setting.ui();
        if (!ui.hexFocused) return false;
        if (isHexChar(chr)) {
            insertHexText(ui, String.valueOf(chr));
        } else if (chr == '#') {
            // accepted as no-op so pasted/manual values with # don't flash error
        } else {
            ui.hexErrorAnim = 1f;
        }
        return true;
    }

    static boolean mouseScrolled(ColorSetting setting, double mx, double my, double amount) {
        ColorSetting.UiState ui = setting.ui();
        if (!ui.editing || !ui.presetsExpanded || ui.presetsMaxScroll <= 0.5f) return false;
        float slide = (1f - colorReveal(ui)) * m(8f, 8f);
        float listY = ui.presetListY + slide;
        if (!UnifiedSettingsSkin.inside(mx, my, ui.presetListX, listY, ui.presetListW, Math.max(1f, ui.presetListH)))
            return false;
        ui.presetsScroll = ScalarInterpolation.clampIeee(ui.presetsScroll - (float) amount * m(16f, 12f), 0f, ui.presetsMaxScroll);
        return true;
    }

    static float getHeight(ColorSetting setting) {
        if (modern()) return UnifiedSettingsSkin.modernMetric(28.6f, 26f) + UnifiedSettingsSkin.controlHeight();
        ColorSetting.UiState ui = setting.ui();
        boolean hasAlpha = setting.value().supportsAlpha();
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        ui.expandAnim = ScalarInterpolation.stepByRateIeee(ui.expandAnim, ui.editing ? 1f : 0f, dt, ui.editing ? 5.2f : 4.0f);
        ui.expandAnim = ScalarInterpolation.snapWithinIeee(ui.expandAnim, ui.editing ? 1f : 0f, 0.001f);
        ui.rgbExpandAnim = ScalarInterpolation.stepByRateIeee(ui.rgbExpandAnim, ui.showRgbBars ? 1f : 0f, dt, ui.showRgbBars ? 10f : 9f);
        ui.rgbExpandAnim = ScalarInterpolation.snapWithinIeee(ui.rgbExpandAnim, ui.showRgbBars ? 1f : 0f, 0.002f);
        ui.presetsExpandAnim = ScalarInterpolation.stepByRateIeee(ui.presetsExpandAnim, ui.presetsExpanded ? 1f : 0f, dt, ui.presetsExpanded ? 9.5f : 8.5f);
        ui.presetsExpandAnim = ScalarInterpolation.snapWithinIeee(ui.presetsExpandAnim, ui.presetsExpanded ? 1f : 0f, 0.002f);
        return colorHeaderH() + colorExpandedHeight(ui, hasAlpha) * colorLayoutAnim(ui);
    }

    private static void renderModernColorRow(ColorSetting setting, float x, float y, float w, float mx, float my) {
        ColorSetting.UiState ui = setting.ui();
        ColorValue value = setting.value();
        if (!ui.hexFocused && !colorDragActive(ui)) syncColorFromValue(ui, value);

        float barH = UnifiedSettingsSkin.controlHeight();
        float barY = y + UnifiedSettingsSkin.modernMetric(28.6f, 26f);
        float barX = x;
        float barW = w;
        ui.lastX = x;
        ui.lastY = y;
        ui.lastW = w;
        ui.swatchX = barX;
        ui.swatchY = barY;
        ui.swatchW = barW;
        ui.swatchH = barH;

        SettingOverlayHost host = overlayHost();
        boolean open = host != null && host.isActive(setting);
        boolean hover = UnifiedSettingsSkin.inside(mx, my, barX, barY, barW, barH);
        if (hover) SystemCursor.set(SystemCursor.CursorType.HAND);
        ui.previewGlowAnim = ScalarInterpolation.stepByRateIeee(
                ui.previewGlowAnim,
                open ? 1f : hover ? 0.55f : 0f,
                FastFps.frameTiming().frameDeltaSeconds(),
                13f);

        renderModernTopLabel(setting, x, y, w, mx, my, w);
        renderModernControlSurface(barX, barY, barW, barH, UnifiedSettingsSkin.controlRadius(),
                hover ? 1f : 0f, open ? 1f : 0f);

        float pad = UnifiedSettingsSkin.modernMetric(4.4f, 4f);
        float preview = Math.max(1f, barH - pad * 2f);
        float previewX = barX + pad;
        float previewY = barY + pad;
        float previewRadius = Math.min(UnifiedSettingsSkin.controlRadius() - UnifiedSettingsSkin.controlStroke(), preview * 0.28f);
        LayoutRender2D.drawRoundedRect(previewX, previewY, preview, preview, previewRadius, value.getArgb());
        LayoutRender2D.drawRoundedRectStroke(previewX, previewY, preview, preview, previewRadius,
                UnifiedSettingsSkin.controlStroke(),
                UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernControlBorderHover(), 150));

        TextRenderer font = UnifiedSettingsSkin.fontSemibold();
        float textSize = UnifiedSettingsSkin.modernMetric(11.55f, 10.5f);
        int argb = value.getArgb();
        String hex = cachedRowHex(argb, value.supportsAlpha());
        float textX = previewX + preview + UnifiedSettingsSkin.modernMetric(8.8f, 8f);
        float rightReserve = UnifiedSettingsSkin.modernMetric(30.8f, 28f);
        float textMaxW = Math.max(1f, barX + barW - rightReserve - textX);
        float textY = barY + (barH - UnifiedSettingsSkin.textHeight(font, textSize)) * 0.5f;
        LayoutRender2D.drawText(font,
                UnifiedSettingsSkin.fit(font, hex, textSize, textMaxW),
                textX, textY, textSize,
                UnifiedSettingsSkin.modernTextSecondary(), false);

        float icon = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float iconX = barX + barW - UnifiedSettingsSkin.modernMetric(9.9f, 9f) - icon;
        float iconY = barY + (barH - icon) * 0.5f;
        modernSvg(open ? "palette" : "paintbrush", iconX, iconY, icon,
                UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernIconMuted(), UnifiedSettingsSkin.modernTextBright(),
                        Math.max(ui.previewGlowAnim * 0.55f, open ? 0.75f : 0f)));
    }

    private static void layoutColor(ColorSetting.UiState ui, float x, float y, float w, boolean hasAlpha) {
        int verticalBars = hasAlpha ? 2 : 1;
        float sidePad = m(5f, 5f);
        float rightInset = m(5f, 4f);
        float barW = m(6f, 4f);
        float barGap = m(7f, 5f);
        ui.squareX = x + sidePad;
        ui.squareY = y + colorHeaderH() + m(6f, 5f);
        ui.squareH = m(82f, 60f);
        float availableSquareW = Math.max(m(74f, 44f), w - sidePad * 2f - rightInset - verticalBars * barW - verticalBars * barGap);
        // SV is a visual picker, not a horizontal slider. Very wide settings columns used to turn
        // this into a 4:1 strip, which is hard to read and inconsistent with the rest of the UI.
        ui.squareW = Math.min(availableSquareW, Math.max(m(96f, 72f), ui.squareH * 1.18f));
        ui.hueX = ui.squareX + ui.squareW + barGap;
        ui.hueY = ui.squareY;
        ui.hueW = barW;
        ui.hueH = ui.squareH;
        if (hasAlpha) {
            ui.alphaX = ui.hueX + barW + barGap;
            ui.alphaY = ui.squareY;
            ui.alphaW = barW;
            ui.alphaH = ui.squareH;
        } else {
            ui.alphaX = ui.hueX;
            ui.alphaY = ui.hueY;
            ui.alphaW = 0f;
            ui.alphaH = 0f;
        }
        float rgbReveal = colorRgbReveal(ui);
        int rgbBars = hasAlpha ? 4 : 3;
        float rgbGapY = m(5f, 5f);
        float rgbH = m(9f, 7f);
        float valueColumn = m(25f, 18f);
        float rgbBlockFull = m(8f, 7f) + rgbBars * rgbH + Math.max(0, rgbBars - 1) * rgbGapY;
        float rgbBlockH = rgbBlockFull * rgbReveal;
        ui.rX = ui.squareX;
        ui.rY = ui.squareY + ui.squareH + m(8f, 7f);
        ui.rW = Math.max(1f, ui.squareW - valueColumn);
        ui.rH = rgbH;
        ui.gX = ui.rX;
        ui.gY = ui.rY + rgbH + rgbGapY;
        ui.gW = ui.rW;
        ui.gH = ui.rH;
        ui.bX = ui.rX;
        ui.bY = ui.gY + rgbH + rgbGapY;
        ui.bW = ui.rW;
        ui.bH = ui.rH;
        if (hasAlpha) {
            ui.aX = ui.rX;
            ui.aY = ui.bY + rgbH + rgbGapY;
            ui.aW = ui.rW;
            ui.aH = ui.rH;
        } else {
            ui.aX = ui.rX;
            ui.aY = ui.bY;
            ui.aW = 0f;
            ui.aH = 0f;
        }
        ui.rgbBottom = ui.squareY + ui.squareH + rgbBlockH;

        float actionX = ui.squareX;
        float pickerRight = hasAlpha ? ui.alphaX + ui.alphaW : ui.hueX + ui.hueW;
        float actionW = Math.max(1f, pickerRight - actionX);
        float gap = m(4f, 4f);
        ui.presetX = actionX;
        ui.presetY = ui.rgbBottom + m(6f, 4f);
        ui.presetW = actionW;
        ui.presetH = m(20f, 12f);

        float presetButtonW = m(20f, 14f);
        ui.presetToggleW = presetButtonW;
        ui.savePresetW = presetButtonW;
        ui.deletePresetW = presetButtonW;
        ui.presetToggleX = actionX + actionW - presetButtonW * 3f;
        ui.savePresetX = ui.presetToggleX + presetButtonW;
        ui.deletePresetX = ui.savePresetX + presetButtonW;
        ui.savePresetY = ui.presetY;
        ui.deletePresetY = ui.presetY;
        ui.presetToggleY = ui.presetY;
        ui.savePresetH = ui.presetH;
        ui.deletePresetH = ui.presetH;
        ui.presetToggleH = ui.presetH;

        float listReveal = colorPresetReveal(ui);
        float listGap = m(5f, 3f);
        float listFullH = m(44f, 31f);
        ui.presetListX = actionX;
        ui.presetListY = ui.presetY + ui.presetH + listGap;
        ui.presetListW = actionW;
        ui.presetListH = listFullH * listReveal;

        ui.hexX = actionX;
        ui.hexY = ui.presetY + ui.presetH + (listGap + listFullH) * listReveal + m(5f, 3f);
        ui.hexW = actionW;
        ui.hexH = m(18f, 12f);
        float actionY = ui.hexY + ui.hexH + m(5f, 3f);
        float bw = Math.max(1f, (actionW - gap) / 2f);
        float bh = m(17f, 10.5f);
        ui.sliderX = actionX;
        ui.sliderY = actionY;
        ui.sliderW = bw;
        ui.sliderH = bh;
        ui.rnbX = ui.sliderX + bw + gap;
        ui.rnbY = actionY;
        ui.rnbW = bw;
        ui.rnbH = bh;
    }

    private static void renderColorPreview(float x, float y, float w, float h, int color, float radius) {
        LayoutRender2D.drawRoundedRect(x, y, w, h, radius, color);
    }

    private static void renderColorSquare(ColorSetting.UiState ui, float y) {
        int left = hsbToArgb(ui.hue, 0f, 1f, 255);
        int right = hsbToArgb(ui.hue, 1f, 1f, 255);
        float radius = m(6f, 6f);
        boolean clip = ClipFunction.pushRoundedRect(ui.squareX, y, ui.squareW, ui.squareH, radius);
        if (clip) {
            try {
                LayoutRender2D.drawGradientRect(ui.squareX, y, ui.squareW, ui.squareH, left, right, right, left);
                LayoutRender2D.drawGradientRect(ui.squareX, y, ui.squareW, ui.squareH, 0x00FFFFFF, 0x00FFFFFF, 0xFF000000, 0xFF000000);
            } finally {
                ClipFunction.pop();
            }
        } else {
            LayoutRender2D.drawRoundedRectGradient(ui.squareX, y, ui.squareW, ui.squareH, radius, left, right, 0f);
            LayoutRender2D.drawRoundedRectGradient(ui.squareX, y, ui.squareW, ui.squareH, radius, 0x00FFFFFF, 0xFF000000, 90f);
        }
        LayoutRender2D.drawRoundedRectStroke(ui.squareX, y, ui.squareW, ui.squareH, radius, m(0.65f, 0.45f), 0x3AFFFFFF);
    }

    private static void renderHueBar(ColorSetting.UiState ui, float slide) {
        float y = ui.hueY + slide;
        float radius = Math.min(ui.hueW, ui.hueH) * 0.5f;
        boolean clip = ClipFunction.pushRoundedRect(ui.hueX, y, ui.hueW, ui.hueH, radius);
        int steps = Math.max(1, Math.round(ui.hueH));
        if (clip) {
            try {
                for (int i = 0; i < steps; i++) {
                    float h = i / Math.max(1f, ui.hueH - 1f);
                    LayoutRender2D.drawRect(ui.hueX, y + i, ui.hueW, 1.05f, hsbToArgb(h, 1f, 1f, 255));
                }
            } finally {
                ClipFunction.pop();
            }
        } else {
            float cap = Math.min(radius, ui.hueH * 0.5f);
            float innerY = y + cap;
            float innerH = Math.max(0f, ui.hueH - cap * 2f);
            LayoutRender2D.drawCircle(ui.hueX + ui.hueW * 0.5f, y + cap, cap, hsbToArgb(0f, 1f, 1f, 255));
            LayoutRender2D.drawCircle(ui.hueX + ui.hueW * 0.5f, y + ui.hueH - cap, cap, hsbToArgb(1f, 1f, 1f, 255));
            int innerSteps = Math.max(1, Math.round(innerH));
            for (int i = 0; i < innerSteps; i++) {
                float yy = innerY + i;
                float h = (yy - y) / Math.max(1f, ui.hueH);
                LayoutRender2D.drawRect(ui.hueX, yy, ui.hueW, 1.05f, hsbToArgb(h, 1f, 1f, 255));
            }
        }
        LayoutRender2D.drawRoundedRectStroke(ui.hueX, y, ui.hueW, ui.hueH, radius, m(0.65f, 0.45f), 0x3AFFFFFF);
    }

    private static void renderAlphaBar(ColorSetting.UiState ui, float slide) {
        float y = ui.alphaY + slide;
        float radius = Math.min(ui.alphaW, ui.alphaH) * 0.5f;
        int rgb = hsbToArgb(ui.hue, ui.saturation, ui.brightness, 255);
        boolean clip = ClipFunction.pushRoundedRect(ui.alphaX, y, ui.alphaW, ui.alphaH, radius);
        if (clip) {
            try {
                renderCheckerCells(ui.alphaX, y, ui.alphaW, ui.alphaH, m(3f, 3f));
                LayoutRender2D.drawGradientRect(ui.alphaX, y, ui.alphaW, ui.alphaH,
                        withAlpha(rgb, 255), withAlpha(rgb, 255), withAlpha(rgb, 0), withAlpha(rgb, 0));
            } finally {
                ClipFunction.pop();
            }
        } else {
            // Safe fallback: checker never reaches the rounded corners, while the color layer still
            // owns the final capsule silhouette. No rectangular scissor masquerading as a mask.
            renderChecker(ui.alphaX, y, ui.alphaW, ui.alphaH, m(3f, 3f), radius);
            LayoutRender2D.drawRoundedRectGradient(ui.alphaX, y, ui.alphaW, ui.alphaH, radius,
                    withAlpha(rgb, 255), withAlpha(rgb, 0), 90f);
        }
        LayoutRender2D.drawRoundedRectStroke(ui.alphaX, y, ui.alphaW, ui.alphaH, radius, m(0.65f, 0.45f), 0x3AFFFFFF);
    }

    private static void renderRgbBars(ColorSetting.UiState ui, boolean hasAlpha, float slide) {
        float reveal = colorRgbReveal(ui);
        if (reveal <= 0.001f) return;
        int alpha = hasAlpha ? ui.alpha : 255;
        float top = ui.rY + slide - m(2f, 2f);
        float bottom = (hasAlpha ? ui.aY + ui.aH : ui.bY + ui.bH) + slide + m(2f, 2f);
        boolean clip = ScissorFunction.pushRaw(ui.rX - m(10f, 8f), top, ui.rW + m(40f, 28f), Math.max(1f, (bottom - top) * reveal));
        renderRgbBar("R", ui.rX, ui.rY + slide, ui.rW, ui.rH, (alpha << 24) | (ui.green << 8) | ui.blue, (alpha << 24) | (255 << 16) | (ui.green << 8) | ui.blue, ui.red / 255f, ui.red);
        renderRgbBar("G", ui.gX, ui.gY + slide, ui.gW, ui.gH, (alpha << 24) | (ui.red << 16) | ui.blue, (alpha << 24) | (ui.red << 16) | (255 << 8) | ui.blue, ui.green / 255f, ui.green);
        renderRgbBar("B", ui.bX, ui.bY + slide, ui.bW, ui.bH, (alpha << 24) | (ui.red << 16) | (ui.green << 8), (alpha << 24) | (ui.red << 16) | (ui.green << 8) | 255, ui.blue / 255f, ui.blue);
        if (hasAlpha) {
            renderChecker(ui.aX + m(8f, 8f), ui.aY + slide, Math.max(1f, ui.aW - m(16f, 8f)), ui.aH, m(3f, 3f), m(2.5f, 2.5f));
            renderRgbBar("A", ui.aX, ui.aY + slide, ui.aW, ui.aH, (ui.red << 16) | (ui.green << 8) | ui.blue, (255 << 24) | (ui.red << 16) | (ui.green << 8) | ui.blue, ui.alpha / 255f, ui.alpha);
        }
        if (clip) ScissorFunction.pop();
    }

    private static void renderRgbBar(String label, float x, float y, float w, float h, int c0, int c1, float progress, int value) {
        TextRenderer font = UnifiedSettingsSkin.fontLight();
        float size = m(11f, 5.5f);
        LayoutRender2D.drawText(font, label, x, y - m(0.3f, 0.3f), size, UnifiedSettingsSkin.TEXT_MUTED, false);
        float bx = x + m(8f, 8f);
        float bw = Math.max(1f, w - m(16f, 8f));
        LayoutRender2D.drawGradientRect(bx, y, bw, h, c0, c1, c1, c0);
        float px = bx + UnifiedSettingsSkin.clamp01(progress) * bw;
        LayoutRender2D.drawRoundedRect(px - m(1f, 1f), y - m(1f, 1f), m(2f, 2f), h + m(2f, 2f), m(1f, 1f), UnifiedSettingsSkin.TEXT_PRIMARY);
        String valueText = Integer.toString(Math.max(0, Math.min(255, value)));
        float valueSize = m(10.5f, 5.2f);
        float valueX = x + w + m(3f, 3f);
        float valueY = y + (h - UnifiedSettingsSkin.textHeight(font, valueSize)) * 0.5f - m(0.2f, 0.15f);
        LayoutRender2D.drawText(font, valueText, valueX, valueY, valueSize, UnifiedSettingsSkin.TEXT_MUTED, false);
    }

    private static void renderColorPresets(ColorSetting.UiState ui, ColorValue value, float mx, float my, float slide) {
        float y = ui.presetY + slide;
        float swatch = m(12f, 8f);
        float gap = m(4f, 3f);
        int labelColor = UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_MUTED, 190);
        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("palette", ui.presetX, y + (ui.presetH - swatch) * 0.5f, swatch, swatch,
                SvgRenderOptions.overrideColor(labelColor)));
        float sx = ui.presetX + swatch + gap;
        float available = Math.max(1f, ui.presetToggleX - gap - sx);
        java.util.List<Integer> presets = ColorPresetStore.presets();
        int max = Math.max(1, (int) Math.floor(available / (swatch + gap)));
        for (int i = 0; i < Math.min(max, presets.size()); i++) {
            float px = sx + i * (swatch + gap);
            int color = presets.get(i);
            boolean hover = UnifiedSettingsSkin.inside(mx, my, px, y + (ui.presetH - swatch) * 0.5f, swatch, swatch);
            renderPresetSwatch(px, y + (ui.presetH - swatch) * 0.5f, swatch, presetDisplayColor(value, color), hover, value.supportsAlpha());
        }

        float dt = FastFps.frameTiming().frameDeltaSeconds();
        ui.presetsToggleHoverAnim = ScalarInterpolation.stepByRateIeee(ui.presetsToggleHoverAnim, UnifiedSettingsSkin.inside(mx, my, ui.presetToggleX, y, ui.presetToggleW, ui.presetToggleH) ? 1f : 0f, dt, 14f);
        ui.savePresetHoverAnim = ScalarInterpolation.stepByRateIeee(ui.savePresetHoverAnim, UnifiedSettingsSkin.inside(mx, my, ui.savePresetX, y, ui.savePresetW, ui.savePresetH) ? 1f : 0f, dt, 14f);
        ui.deletePresetHoverAnim = ScalarInterpolation.stepByRateIeee(ui.deletePresetHoverAnim, UnifiedSettingsSkin.inside(mx, my, ui.deletePresetX, y, ui.deletePresetW, ui.deletePresetH) ? 1f : 0f, dt, 14f);
        renderColorPresetActionGroup(ui, y);

        float reveal = colorPresetReveal(ui);
        if (reveal <= 0.035f) {
            ui.presetsMaxScroll = 0f;
            ui.presetsContentH = 0f;
            ui.presetsViewportH = 0f;
            ui.presetListH = 0f;
            ui.presetScrollbarX = ui.presetScrollbarY = ui.presetScrollbarW = ui.presetScrollbarH = 0f;
            return;
        }

        float listY = ui.presetListY + slide;
        float listH = ui.presetListH;
        if (listH <= m(2f, 1.2f)) {
            ui.presetsMaxScroll = 0f;
            return;
        }
        float pad = m(5f, 4f);
        UnifiedSettingsSkin.drawSurface(ui.presetListX, listY, ui.presetListW, listH, m(6f, 4f), 0.68f * reveal);
        if (UnifiedSettingsSkin.STROKE_GRADIENT_ENABLED) {
            UnifiedSettingsSkin.drawStroke(ui.presetListX, listY, ui.presetListW, listH, m(6f, 4f), m(0.65f, 0.42f), 0.32f * reveal);
        } else {
            LayoutRender2D.drawRoundedRectStroke(ui.presetListX, listY, ui.presetListW, listH, m(6f, 4f), m(0.65f, 0.42f), UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, Math.round(58f * reveal)));
        }

        int cols = Math.max(1, (int) Math.floor((ui.presetListW - pad * 2f - m(7f, 5f)) / (swatch + gap)));
        int rows = (int) Math.ceil(presets.size() / (double) cols);
        float rowH = swatch + gap;
        ui.presetsContentH = Math.max(0f, rows * rowH - gap);
        ui.presetsViewportH = Math.max(1f, listH - pad * 2f);
        ui.presetsMaxScroll = Math.max(0f, ui.presetsContentH - ui.presetsViewportH);
        ui.presetsScroll = ScalarInterpolation.clampIeee(ui.presetsScroll, 0f, ui.presetsMaxScroll);

        boolean clip = ScissorFunction.pushRaw(ui.presetListX + pad, listY + pad, Math.max(1f, ui.presetListW - pad * 2f - (ui.presetsMaxScroll > 0.5f ? m(5f, 4f) : 0f)), ui.presetsViewportH);
        for (int i = 0; i < presets.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            float px = ui.presetListX + pad + col * (swatch + gap);
            float py = listY + pad + row * rowH - ui.presetsScroll;
            if (py + swatch < listY + pad - 1f || py > listY + pad + ui.presetsViewportH + 1f) continue;
            boolean hover = UnifiedSettingsSkin.inside(mx, my, px, py, swatch, swatch);
            renderPresetSwatch(px, py, swatch, presetDisplayColor(value, presets.get(i)), hover, value.supportsAlpha());
        }
        if (clip) ScissorFunction.pop();

        if (ui.presetsMaxScroll > 0.5f) {
            ui.presetScrollbarW = m(2.5f, 1.7f);
            ui.presetScrollbarX = ui.presetListX + ui.presetListW - pad - ui.presetScrollbarW;
            ui.presetScrollbarY = listY + pad;
            ui.presetScrollbarH = ui.presetsViewportH;
            ui.presetScrollbarHandleH = Math.max(m(12f, 8f), ui.presetScrollbarH * (ui.presetScrollbarH / (ui.presetScrollbarH + ui.presetsMaxScroll)));
            ui.presetScrollbarHandleY = ui.presetScrollbarY + (ui.presetScrollbarH - ui.presetScrollbarHandleH) * (ui.presetsScroll / Math.max(1f, ui.presetsMaxScroll));
            boolean barHover = UnifiedSettingsSkin.inside(mx, my, ui.presetScrollbarX - m(3f, 2f), ui.presetScrollbarY, ui.presetScrollbarW + m(6f, 4f), ui.presetScrollbarH) || ui.presetsScrollbarDragging;
            ui.presetsScrollbarHoverAnim = ScalarInterpolation.stepByRateIeee(ui.presetsScrollbarHoverAnim, barHover ? 1f : 0f, dt, 14f);
            LayoutRender2D.drawRoundedRect(ui.presetScrollbarX, ui.presetScrollbarY, ui.presetScrollbarW, ui.presetScrollbarH, ui.presetScrollbarW * 0.5f, UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, 42));
            LayoutRender2D.drawRoundedRect(ui.presetScrollbarX, ui.presetScrollbarHandleY, ui.presetScrollbarW, ui.presetScrollbarHandleH, ui.presetScrollbarW * 0.5f, UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_MUTED, 95 + Math.round(65f * ui.presetsScrollbarHoverAnim)));
            if (ui.presetsScrollbarDragging) {
                updatePresetScrollbarDrag(ui, my);
            }
        } else {
            ui.presetScrollbarX = ui.presetScrollbarY = ui.presetScrollbarW = ui.presetScrollbarH = 0f;
        }
    }

    private static void renderPresetSwatch(float x, float y, float size, int color, boolean hover, boolean alphaContext) {
        int stroke = UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, hover ? 130 : 78);
        if (alphaContext || ((color >>> 24) & 0xFF) < 255) {
            renderChecker(x, y, size, size, m(3f, 2f), m(3f, 2f));
        }
        LayoutRender2D.drawRoundedRect(x, y, size, size, m(3f, 2f), color);
        LayoutRender2D.drawRoundedRectStroke(x, y, size, size, m(3f, 2f), m(0.7f, 0.45f), stroke);
    }

    private static int presetDisplayColor(ColorValue value, int argb) {
        return value.supportsAlpha() ? argb : (0xFF000000 | (argb & 0x00FFFFFF));
    }

    private static void renderColorPresetActionGroup(ColorSetting.UiState ui, float y) {
        float x = ui.presetToggleX;
        float w = ui.presetToggleW + ui.savePresetW + ui.deletePresetW;
        float h = ui.presetToggleH;
        float hover = Math.max(ui.presetsToggleHoverAnim, Math.max(ui.savePresetHoverAnim, ui.deletePresetHoverAnim));
        float active = ui.presetsExpanded ? 1f : 0f;
        if (ui.presetsExpanded) {
            UnifiedSettingsSkin.drawAccent(x, y, w, h, m(5f, 4f), 0.32f + hover * 0.16f);
        } else {
            UnifiedSettingsSkin.drawSurface(x, y, w, h, m(5f, 4f), 0.58f + hover * 0.24f);
        }
        int stroke = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, 62), UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.ACCENT, 150), active);
        stroke = UnifiedSettingsSkin.mix(stroke, UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_MUTED, 120), hover * 0.35f);
        if (UnifiedSettingsSkin.STROKE_GRADIENT_ENABLED || ui.presetsExpanded) {
            LayoutRender2D.drawRoundedRectStrokeGradient(x, y, w, h, m(5f, 4f), m(0.7f, 0.45f), UnifiedSettingsSkin.accentGradientStart(0.58f + active * 0.20f), UnifiedSettingsSkin.accentGradientEnd(0.58f + active * 0.20f), UnifiedSettingsSkin.ACCENT_GRADIENT_ANGLE);
        } else {
            LayoutRender2D.drawRoundedRectStroke(x, y, w, h, m(5f, 4f), m(0.7f, 0.45f), stroke);
        }

        float sepW = m(0.7f, 0.45f);
        int sep = UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, 55 + Math.round(35f * hover));
        LayoutRender2D.drawRect(ui.savePresetX, y + m(3f, 2f), sepW, h - m(6f, 4f), sep);
        LayoutRender2D.drawRect(ui.deletePresetX, y + m(3f, 2f), sepW, h - m(6f, 4f), sep);

        renderPresetActionIcon("folder-closed", ui.presetToggleX, y, ui.presetToggleW, h, ui.presetsToggleHoverAnim, ui.presetsExpanded);
        renderPresetActionIcon("heart-plus", ui.savePresetX, y, ui.savePresetW, h, ui.savePresetHoverAnim, false);
        renderPresetActionIcon("minus", ui.deletePresetX, y, ui.deletePresetW, h, ui.deletePresetHoverAnim, false);
    }

    private static void renderPresetActionIcon(String icon, float x, float y, float w, float h, float hoverAnim, boolean active) {
        float size = Math.min(m(11f, 7f), Math.max(m(8f, 5f), Math.min(w, h) - m(5f, 3f)));
        int color = active
                ? UnifiedSettingsSkin.ACCENT
                : UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.TEXT_PRIMARY, 0.55f + hoverAnim * 0.35f);
        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(icon, x + (w - size) * 0.5f, y + (h - size) * 0.5f, size, size,
                SvgRenderOptions.overrideColor(color)));
    }

    private static void renderHexInput(ColorSetting.UiState ui, ColorValue value, float mx, float my, float slide) {
        float y = ui.hexY + slide;
        boolean hover = UnifiedSettingsSkin.inside(mx, my, ui.hexX, y, ui.hexW, ui.hexH);
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        ui.hexAnim = ScalarInterpolation.stepByRateIeee(ui.hexAnim, ui.hexFocused ? 1f : hover ? 0.55f : 0f, dt, 13f);
        ui.hexErrorAnim = ScalarInterpolation.stepByRateIeee(ui.hexErrorAnim, 0f, dt, 7.5f);
        if (ui.hexFocused) ui.hexCursorBlink += dt * 2.2f;
        else ui.hexCursorBlink = 0f;
        int bg = UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.mix(UnifiedSettingsSkin.SURFACE_SOFT, UnifiedSettingsSkin.SURFACE_HOVER, ui.hexAnim), 58 + Math.round(35f * ui.hexAnim));
        int stroke = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, 70), 0xFFFF5F66, ui.hexErrorAnim);
        LayoutRender2D.drawRoundedRect(ui.hexX, y, ui.hexW, ui.hexH, m(5f, 3f), bg);
        LayoutRender2D.drawRoundedRectStroke(ui.hexX, y, ui.hexW, ui.hexH, m(5f, 3f), m(0.7f, 0.45f), stroke);
        int icon = UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_MUTED, 185);
        CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of("brush", ui.hexX + m(5f, 3f), y + (ui.hexH - m(9f, 6f)) * 0.5f, m(9f, 6f), m(9f, 6f),
                SvgRenderOptions.overrideColor(icon)));
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = m(11.5f, 5.4f);
        String text = ui.hexFocused ? ui.hexBuffer : displayHex(value, value.supportsAlpha());
        String label = "HEX";
        float tx = ui.hexX + m(18f, 12f);
        LayoutRender2D.drawText(font, label, tx, y + (ui.hexH - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f, size, UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_MUTED, 175), false);
        float labelW = UnifiedSettingsSkin.textWidth(font, label, size) + m(5f, 4f);
        int textColor = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_PRIMARY, 0xFFFF7777, ui.hexErrorAnim);
        float textX = tx + labelW;
        float textY = y + (ui.hexH - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f;
        float textClipW = Math.max(1f, ui.hexW - (textX - ui.hexX) - m(25f, 17f));
        boolean hexClip = ScissorFunction.pushRaw(textX, y, textClipW, ui.hexH);
        String prefix = "#";
        String draw = prefix + text;
        if (ui.hexFocused) {
            renderInlineSelection(font, text, hexSelStart(ui), hexSelEnd(ui), textX + UnifiedSettingsSkin.textWidth(font, prefix, size), textY, size, ui.hexH, y);
            LayoutRender2D.drawText(font, draw, textX, textY, size, textColor, false);
            if (((int) (ui.hexCursorBlink * 2f) & 1) == 0) {
                int cursor = Math.max(0, Math.min(ui.hexCursor, ui.hexBuffer.length()));
                float cx = textX + UnifiedSettingsSkin.textWidth(font, prefix + ui.hexBuffer.substring(0, cursor), size) + m(0.5f, 0.3f);
                GuiTextCaret.draw(cx, textY, font, size, UnifiedSettingsSkin.withAlpha(textColor, 190));
            }
        } else {
            String display = "#" + UnifiedSettingsSkin.fit(font, text, size, textClipW);
            LayoutRender2D.drawText(font, display, textX, textY, size, textColor, false);
        }
        if (hexClip) ScissorFunction.pop();
        float preview = ui.hexH - m(5f, 3f);
        float px = ui.hexX + ui.hexW - preview - m(3f, 2f);
        renderChecker(px, y + (ui.hexH - preview) * 0.5f, preview, preview, m(3f, 2f), m(3f, 2f));
        LayoutRender2D.drawRoundedRect(px, y + (ui.hexH - preview) * 0.5f, preview, preview, m(3f, 2f), value.getArgb());
    }

    private static void renderColorMarkers(ColorSetting.UiState ui, boolean hasAlpha, float slide) {
        float sbX = ui.squareX + ui.saturation * ui.squareW;
        float sbY = ui.squareY + slide + (1f - ui.brightness) * ui.squareH;
        LayoutRender2D.drawCircle(sbX, sbY, m(4f, 4f), 0xFF000000);
        LayoutRender2D.drawCircle(sbX, sbY, m(3f, 3f), 0xFFFFFFFF);
        float hueY = ui.hueY + slide + ui.hue * Math.max(1f, ui.hueH - 1f);
        LayoutRender2D.drawCircle(ui.hueX + ui.hueW * 0.5f, hueY, m(4f, 4f), 0xFF000000);
        LayoutRender2D.drawCircle(ui.hueX + ui.hueW * 0.5f, hueY, m(3f, 3f), 0xFFFFFFFF);
        if (hasAlpha) {
            float alphaY = ui.alphaY + slide + (1f - ui.alpha / 255f) * Math.max(1f, ui.alphaH - 1f);
            LayoutRender2D.drawCircle(ui.alphaX + ui.alphaW * 0.5f, alphaY, m(4f, 4f), 0xFF000000);
            LayoutRender2D.drawCircle(ui.alphaX + ui.alphaW * 0.5f, alphaY, m(3f, 3f), 0xFFFFFFFF);
        }
    }

    private static void renderColorActions(ColorSetting.UiState ui, ColorValue value, float mx, float my, float slide) {
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        boolean rgbHover = UnifiedSettingsSkin.inside(mx, my, ui.sliderX, ui.sliderY + slide, ui.sliderW, ui.sliderH);
        boolean rnbHover = UnifiedSettingsSkin.inside(mx, my, ui.rnbX, ui.rnbY + slide, ui.rnbW, ui.rnbH);
        ui.sliderHoverAnim = ScalarInterpolation.stepByRateIeee(ui.sliderHoverAnim, rgbHover ? 1f : 0f, dt, 14f);
        ui.rnbHoverAnim = ScalarInterpolation.stepByRateIeee(ui.rnbHoverAnim, rnbHover ? 1f : 0f, dt, 14f);
        ui.rnbOffAnim = ScalarInterpolation.stepByRateIeee(ui.rnbOffAnim, value.isRainbow() ? 0f : 1f, dt, 8f);
        renderChipButton(ui.sliderX, ui.sliderY + slide, ui.sliderW, ui.sliderH, "RGB", ui.sliderHoverAnim, ui.showRgbBars);
        renderRainbowChipButton(ui.rnbX, ui.rnbY + slide, ui.rnbW, ui.rnbH, ui.rnbHoverAnim, value.isRainbow());
    }

    private static boolean handleColorPresetClick(ColorSetting setting, ColorValue value, ColorSetting.UiState ui, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT && button != combatant.client.input.InputKeys.MOUSE_RIGHT) return false;
        float slide = (1f - colorReveal(ui)) * m(8f, 8f);
        float rowY = ui.presetY + slide;
        float swatch = m(12f, 8f);
        float gap = m(4f, 3f);
        float sx = ui.presetX + swatch + gap;
        float available = Math.max(1f, ui.presetToggleX - gap - sx);
        java.util.List<Integer> presets = ColorPresetStore.presets();
        int max = Math.max(1, (int) Math.floor(available / (swatch + gap)));
        for (int i = 0; i < Math.min(max, presets.size()); i++) {
            float px = sx + i * (swatch + gap);
            if (!UnifiedSettingsSkin.inside(mx, my, px, rowY + (ui.presetH - swatch) * 0.5f, swatch, swatch)) continue;
            int color = presets.get(i);
            if (button == combatant.client.input.InputKeys.MOUSE_RIGHT) {
                ColorPresetStore.removeExact(color);
                GuiSound.BUTTON.feedback(0.65);
            } else {
                applyColor(value, color);
                GuiSound.COLOR_SELECT.feedback();
            }
            syncColorFromValue(ui, value);
            if (setting.getParent() != null) setting.getParent().saveConfig();
            return true;
        }
        if (button == combatant.client.input.InputKeys.MOUSE_LEFT && UnifiedSettingsSkin.inside(mx, my, ui.presetToggleX, rowY, ui.presetToggleW, ui.presetToggleH)) {
            ui.presetsExpanded = !ui.presetsExpanded;
            GuiSound.BUTTON.feedback(0.50);
            return true;
        }
        if (button == combatant.client.input.InputKeys.MOUSE_LEFT && UnifiedSettingsSkin.inside(mx, my, ui.savePresetX, rowY, ui.savePresetW, ui.savePresetH)) {
            ColorPresetStore.add(value.getArgb());
            GuiSound.BUTTON_YES.feedback(0.85);
            return true;
        }
        if (button == combatant.client.input.InputKeys.MOUSE_LEFT && UnifiedSettingsSkin.inside(mx, my, ui.deletePresetX, rowY, ui.deletePresetW, ui.deletePresetH)) {
            ColorPresetStore.removeClosest(value.getArgb());
            GuiSound.BUTTON.feedback(0.65);
            return true;
        }

        if (ui.presetsExpanded && ui.presetsExpandAnim > 0.05f) {
            float listY = ui.presetListY + slide;
            if (button == combatant.client.input.InputKeys.MOUSE_LEFT && ui.presetsMaxScroll > 0.5f && UnifiedSettingsSkin.inside(mx, my, ui.presetScrollbarX - m(3f, 2f), ui.presetScrollbarY, ui.presetScrollbarW + m(6f, 4f), ui.presetScrollbarH)) {
                ui.presetsScrollbarDragging = true;
                ui.presetsScrollbarDragOffset = (float) my - ui.presetScrollbarHandleY;
                updatePresetScrollbarDrag(ui, (float) my);
                return true;
            }
            if (UnifiedSettingsSkin.inside(mx, my, ui.presetListX, listY, ui.presetListW, Math.max(1f, ui.presetListH))) {
                float pad = m(5f, 4f);
                float innerX = ui.presetListX + pad;
                float innerY = listY + pad;
                int cols = Math.max(1, (int) Math.floor((ui.presetListW - pad * 2f - m(7f, 5f)) / (swatch + gap)));
                float rowH = swatch + gap;
                float localX = (float) mx - innerX;
                float localY = (float) my - innerY + ui.presetsScroll;
                int col = (int) Math.floor(localX / (swatch + gap));
                int row = (int) Math.floor(localY / rowH);
                if (col >= 0 && col < cols && row >= 0) {
                    float cellX = col * (swatch + gap);
                    float cellY = row * rowH;
                    if (localX >= cellX && localX <= cellX + swatch && localY >= cellY && localY <= cellY + swatch) {
                        int index = row * cols + col;
                        if (index >= 0 && index < presets.size()) {
                            int color = presets.get(index);
                            if (button == combatant.client.input.InputKeys.MOUSE_RIGHT) {
                                ColorPresetStore.removeExact(color);
                                GuiSound.BUTTON.feedback(0.65);
                            } else {
                                applyColor(value, color);
                                GuiSound.COLOR_SELECT.feedback();
                            }
                            syncColorFromValue(ui, value);
                            if (setting.getParent() != null) setting.getParent().saveConfig();
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static void beginHexEdit(ColorSetting.UiState ui, ColorValue value) {
        ui.hexFocused = true;
        ui.hexBuffer = displayHex(value, value.supportsAlpha());
        ui.hexCursor = ui.hexBuffer.length();
        ui.hexSelection.clear();
        ui.hexErrorAnim = 0f;
    }

    private static void cancelHexEdit(ColorSetting.UiState ui, ColorValue value) {
        ui.hexFocused = false;
        ui.hexBuffer = displayHex(value, value.supportsAlpha());
        ui.hexCursor = ui.hexBuffer.length();
        ui.hexSelection.clear();
        ui.hexErrorAnim = 0f;
    }

    private static boolean commitHexEdit(ColorSetting setting, ColorValue value, ColorSetting.UiState ui, boolean save) {
        Integer parsed = parseHexInput(ui.hexBuffer, value.supportsAlpha());
        if (parsed == null) {
            ui.hexErrorAnim = 1f;
            return false;
        }
        int beforeArgb = value.getArgb();
        boolean beforeRainbow = value.isRainbow();
        applyColor(value, parsed);
        syncColorFromValue(ui, value);
        ui.hexFocused = false;
        ui.hexSelection.clear();
        if (beforeRainbow || value.getArgb() != beforeArgb) GuiSound.COLOR_SELECT.feedback();
        if (save && setting.getParent() != null) setting.getParent().saveConfig();
        return true;
    }

    private static String displayHex(ColorValue value, boolean hasAlpha) {
        int argb = value.isRainbow() ? parseFallbackHex(value.rainbowFallbackHex(), value.getArgb()) : value.getArgb();
        return formatHex(argb, hasAlpha, false);
    }

    private static int parseFallbackHex(String hex, int fallback) {
        Integer parsed = parseHexInput(hex, true);
        return parsed == null ? fallback : parsed;
    }

    private static Integer parseHexInput(String raw, boolean hasAlpha) {
        if (raw == null) return null;
        StringBuilder clean = new StringBuilder();
        String t = raw.trim();
        if (t.startsWith("#")) t = t.substring(1);
        if (t.startsWith("0x") || t.startsWith("0X")) t = t.substring(2);
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (isHexChar(c)) clean.append(Character.toUpperCase(c));
        }
        String s = clean.toString();
        try {
            if (s.length() == 3) {
                int r = Character.digit(s.charAt(0), 16) * 17;
                int g = Character.digit(s.charAt(1), 16) * 17;
                int b = Character.digit(s.charAt(2), 16) * 17;
                return 0xFF000000 | (r << 16) | (g << 8) | b;
            }
            if (s.length() == 6) {
                return (int) (0xFF000000L | Long.parseUnsignedLong(s, 16));
            }
            if (hasAlpha && s.length() == 8) {
                return (int) Long.parseUnsignedLong(s, 16);
            }
            if (!hasAlpha && s.length() == 8) {
                return (int) (0xFF000000L | (Long.parseUnsignedLong(s.substring(2), 16) & 0xFFFFFFL));
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean isHexChar(char c) {
        return (c >= '0' && c <= '9') || (c >= 'A' && c <= 'F') || (c >= 'a' && c <= 'f');
    }

    private static void insertHexText(ColorSetting.UiState ui, String text) {
        if (text == null || text.isEmpty()) return;
        deleteHexSelection(ui);
        StringBuilder insert = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isHexChar(c)) insert.append(Character.toUpperCase(c));
        }
        if (insert.isEmpty()) {
            ui.hexErrorAnim = 1f;
            return;
        }
        int maxLen = 8;
        int allowed = Math.max(0, maxLen - ui.hexBuffer.length());
        if (insert.length() > allowed) {
            insert.setLength(allowed);
            ui.hexErrorAnim = 1f;
        }
        if (insert.length() == 0) return;
        ui.hexBuffer = ui.hexBuffer.substring(0, ui.hexCursor) + insert + ui.hexBuffer.substring(ui.hexCursor);
        ui.hexCursor += insert.length();
    }

    private static void selectAllHex(ColorSetting.UiState ui) {
        ui.hexSelection.begin(0, 0);
        ui.hexSelection.updateCaret(0, ui.hexBuffer == null ? 0 : ui.hexBuffer.length());
        ui.hexCursor = ui.hexBuffer == null ? 0 : ui.hexBuffer.length();
    }

    private static String selectedOrAllHex(ColorSetting.UiState ui) {
        if (hasHexSelection(ui)) return ui.hexBuffer.substring(hexSelStart(ui), hexSelEnd(ui));
        return ui.hexBuffer == null ? "" : ui.hexBuffer;
    }

    private static boolean hasHexSelection(ColorSetting.UiState ui) {
        return ui.hexSelection.hasRange();
    }

    private static int hexSelStart(ColorSetting.UiState ui) {
        return hasHexSelection(ui) ? Math.max(0, Math.min(ui.hexSelection.start(), ui.hexBuffer.length())) : -1;
    }

    private static int hexSelEnd(ColorSetting.UiState ui) {
        return hasHexSelection(ui) ? Math.max(0, Math.min(ui.hexSelection.end(), ui.hexBuffer.length())) : -1;
    }

    private static boolean deleteHexSelection(ColorSetting.UiState ui) {
        if (!hasHexSelection(ui)) return false;
        int start = hexSelStart(ui);
        int end = hexSelEnd(ui);
        ui.hexBuffer = ui.hexBuffer.substring(0, start) + ui.hexBuffer.substring(end);
        ui.hexCursor = start;
        ui.hexSelection.clear();
        return true;
    }

    private static void moveHexCursor(ColorSetting.UiState ui, int dir, boolean shift) {
        setHexCursor(ui, Math.max(0, Math.min(ui.hexBuffer.length(), ui.hexCursor + dir)), shift);
    }

    private static void setHexCursor(ColorSetting.UiState ui, int pos, boolean shift) {
        int next = Math.max(0, Math.min(ui.hexBuffer == null ? 0 : ui.hexBuffer.length(), pos));
        if (shift) {
            if (!ui.hexSelection.hasRange()) ui.hexSelection.begin(0, ui.hexCursor);
            ui.hexSelection.updateCaret(0, next);
        } else {
            ui.hexSelection.clear();
        }
        ui.hexCursor = next;
        ui.hexCursorBlink = 0f;
    }

    private static void setHexCursorFromMouse(ColorSetting.UiState ui, float mx, boolean shift) {
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = m(11.5f, 5.4f);
        String label = "HEX";
        float tx = ui.hexX + m(18f, 12f);
        float labelW = UnifiedSettingsSkin.textWidth(font, label, size) + m(5f, 4f);
        float textX = tx + labelW + UnifiedSettingsSkin.textWidth(font, "#", size);
        int cursor = caretFromText(font, ui.hexBuffer == null ? "" : ui.hexBuffer, size, textX, mx);
        setHexCursor(ui, cursor, shift);
    }

    private static void updateColorDrag(ColorSetting.UiState ui, ColorValue value, float mx, float my, boolean hasAlpha) {
        if (value.isRainbow()) return;
        if (ui.sbFocused) {
            ui.saturation = UnifiedSettingsSkin.clamp01((mx - ui.squareX) / Math.max(1f, ui.squareW));
            ui.brightness = UnifiedSettingsSkin.clamp01(1f - ((my - ui.squareY) / Math.max(1f, ui.squareH)));
            setColorFromHsb(ui, value);
        }
        if (ui.hFocused) {
            ui.hue = UnifiedSettingsSkin.clamp01((my - ui.hueY) / Math.max(1f, ui.hueH));
            setColorFromHsb(ui, value);
        }
        if (hasAlpha && ui.aFocused) {
            ui.alpha = Math.round(UnifiedSettingsSkin.clamp01(1f - ((my - ui.alphaY) / Math.max(1f, ui.alphaH))) * 255f);
            setColorFromHsb(ui, value);
        }
        if (ui.rFocused) {
            ui.red = Math.round(UnifiedSettingsSkin.clamp01((mx - ui.rX) / Math.max(1f, ui.rW)) * 255f);
            setColorFromRgb(ui, value);
        }
        if (ui.gFocused) {
            ui.green = Math.round(UnifiedSettingsSkin.clamp01((mx - ui.gX) / Math.max(1f, ui.gW)) * 255f);
            setColorFromRgb(ui, value);
        }
        if (ui.bFocused) {
            ui.blue = Math.round(UnifiedSettingsSkin.clamp01((mx - ui.bX) / Math.max(1f, ui.bW)) * 255f);
            setColorFromRgb(ui, value);
        }
        if (hasAlpha && ui.aRgbFocused) {
            ui.alpha = Math.round(UnifiedSettingsSkin.clamp01((mx - ui.aX) / Math.max(1f, ui.aW)) * 255f);
            setColorFromRgb(ui, value);
        }
    }

    private static float colorHeaderH() {
        return m(48f, 18f);
    }

    private static float colorExpandedHeight(ColorSetting.UiState ui, boolean hasAlpha) {
        int bars = hasAlpha ? 4 : 3;
        float rgbBlock = (m(8f, 7f) + bars * m(9f, 7f) + (bars - 1) * m(5f, 5f)) * colorRgbReveal(ui);
        float presets = m(20f, 12f);
        float presetsExpanded = (m(5f, 3f) + m(44f, 31f)) * colorPresetReveal(ui);
        float hex = m(18f, 12f);
        float actions = m(17f, 10.5f);
        return Math.max(0f, colorHeaderH() + m(6f, 5f) + m(82f, 60f) + rgbBlock + m(6f, 4f) + presets + presetsExpanded + m(5f, 3f) + hex + m(5f, 3f) + actions + m(14f, 8f) - colorHeaderH());
    }

    private static float colorRgbReveal(ColorSetting.UiState ui) {
        return Easing.IN_OUT_CUBIC.applyClampedIeee(UnifiedSettingsSkin.clamp01(ui.rgbExpandAnim));
    }

    private static float colorPresetReveal(ColorSetting.UiState ui) {
        return Easing.IN_OUT_CUBIC.applyClampedIeee(UnifiedSettingsSkin.clamp01(ui.presetsExpandAnim));
    }

    private static void updatePresetScrollbarDrag(ColorSetting.UiState ui, float my) {
        if (ui.presetsMaxScroll <= 0.5f) return;
        float track = Math.max(1f, ui.presetScrollbarH - ui.presetScrollbarHandleH);
        float handleY = ScalarInterpolation.clampIeee(my - ui.presetsScrollbarDragOffset, ui.presetScrollbarY, ui.presetScrollbarY + track);
        float t = (handleY - ui.presetScrollbarY) / track;
        ui.presetsScroll = ScalarInterpolation.clampIeee(t * ui.presetsMaxScroll, 0f, ui.presetsMaxScroll);
    }

    private static float colorLayoutAnim(ColorSetting.UiState ui) {
        float t = UnifiedSettingsSkin.clamp01(ui.expandAnim);
        return ui.editing ? ScalarInterpolation.clampIeee(Easing.OUT_BACK.applyBackClampedIeee(t, 0.42f), 0f, 1.02f) : 1f - Easing.IN_CUBIC.applyClampedIeee(1f - t);
    }

    private static float colorReveal(ColorSetting.UiState ui) {
        float t = UnifiedSettingsSkin.clamp01(ui.expandAnim);
        if (ui.editing) return Easing.IN_OUT_CUBIC.applyClampedIeee(UnifiedSettingsSkin.clamp01((t - 0.08f) / 0.92f));
        return 1f - Easing.IN_CUBIC.applyClampedIeee(1f - t);
    }

    private static void syncColorFromValue(ColorSetting.UiState ui, ColorValue value) {
        int argb = value.getArgb();
        ui.lastArgb = argb;
        ui.red = (argb >>> 16) & 0xFF;
        ui.green = (argb >>> 8) & 0xFF;
        ui.blue = argb & 0xFF;
        ui.alpha = (argb >>> 24) & 0xFF;
        float[] hsb = Color.RGBtoHSB(ui.red, ui.green, ui.blue, null);
        if (hsb[1] > 0.0001f && hsb[2] > 0.0001f) ui.hue = hsb[0];
        ui.saturation = hsb[1];
        ui.brightness = hsb[2];
    }

    private static void setColorFromHsb(ColorSetting.UiState ui, ColorValue value) {
        int rgb = Color.HSBtoRGB(ui.hue, ui.saturation, ui.brightness) & 0x00FFFFFF;
        ui.red = (rgb >>> 16) & 0xFF;
        ui.green = (rgb >>> 8) & 0xFF;
        ui.blue = rgb & 0xFF;
        applyColor(value, ((value.supportsAlpha() ? ui.alpha : 255) << 24) | rgb);
    }

    private static void setColorFromRgb(ColorSetting.UiState ui, ColorValue value) {
        float[] hsb = Color.RGBtoHSB(ui.red, ui.green, ui.blue, null);
        if (hsb[1] > 0.0001f && hsb[2] > 0.0001f) ui.hue = hsb[0];
        ui.saturation = hsb[1];
        ui.brightness = hsb[2];
        applyColor(value, ((value.supportsAlpha() ? ui.alpha : 255) << 24) | (ui.red << 16) | (ui.green << 8) | ui.blue);
    }

    private static combatant.client.config.model.MutationResult applyColor(ColorValue value, int argb) {
        return value.set(formatHex(argb, value.supportsAlpha(), true));
    }

    private static void pasteColor(ColorSetting setting, ColorValue value) {
        var result = applyColor(value, ClickGuiRenderer.getColorClipboard());
        syncColorFromValue(setting.ui(), value);
        if (result.isApplied() && setting.getParent() != null) setting.getParent().saveConfig();
    }

    private static boolean colorDragActive(ColorSetting.UiState ui) {
        return ui.sbFocused || ui.hFocused || ui.aFocused || ui.rFocused || ui.gFocused || ui.bFocused || ui.aRgbFocused;
    }

    private static void clearColorFocus(ColorSetting.UiState ui) {
        ui.sbFocused = false;
        ui.hFocused = false;
        ui.aFocused = false;
        ui.rFocused = false;
        ui.gFocused = false;
        ui.bFocused = false;
        ui.aRgbFocused = false;
    }

    private static int hsbToArgb(float h, float s, float b, int a) {
        return (Math.max(0, Math.min(255, a)) << 24) | (Color.HSBtoRGB(h, s, b) & 0x00FFFFFF);
    }

    private static int withAlpha(int argb, int a) {
        return (argb & 0x00FFFFFF) | ((Math.max(0, Math.min(255, a)) & 0xFF) << 24);
    }

    private static int caretFromText(TextRenderer font, String text, float size, float textX, float mx) {
        if (text == null || text.isEmpty()) return 0;
        float rel = mx - textX;
        if (rel <= 0f) return 0;
        for (int i = 1; i <= text.length(); i++) {
            float prev = UnifiedSettingsSkin.textWidth(font, text.substring(0, i - 1), size);
            float cur = UnifiedSettingsSkin.textWidth(font, text.substring(0, i), size);
            if (rel < (prev + cur) * 0.5f) return i - 1;
        }
        return text.length();
    }

    // Shared Main/Map overlay pass

    static void overlayOpened(Setting setting) {
        if (setting instanceof ColorSetting color) {
            ColorSetting.UiState ui = color.ui();
            ui.editing = true;
            ui.expandAnim = 1f;
            ui.presetsScrollbarDragging = false;
            clearColorFocus(ui);
            syncColorFromValue(ui, color.value());
            GuiSound.COLOR_OPEN.feedback();
        }
    }

    static void overlayClosing(Setting setting) {
        if (setting instanceof ColorSetting color) {
            ColorSetting.UiState ui = color.ui();
            if (ui.hexFocused) commitHexEdit(color, color.value(), ui, true);
            ui.presetsScrollbarDragging = false;
            clearColorFocus(ui);
        }
    }

    static void overlayClosed(Setting setting) {
        if (setting instanceof ColorSetting color) {
            ColorSetting.UiState ui = color.ui();
            ui.editing = false;
            ui.expandAnim = 0f;
            ui.presetsScrollbarDragging = false;
            ui.presetsScrollbarDragOffset = 0f;
            ui.hexFocused = false;
            ui.hexSelection.clear();
            ui.hexErrorAnim = 0f;
            ui.popupX = ui.popupY = ui.popupW = ui.popupH = 0f;
            ui.presetScrollbarX = ui.presetScrollbarY = ui.presetScrollbarW = ui.presetScrollbarH = 0f;
            ui.presetScrollbarHandleY = ui.presetScrollbarHandleH = 0f;
            clearColorFocus(ui);
            syncColorFromValue(ui, color.value());
        } else if (setting instanceof ModeSetting mode) {
            mode.ui().popupScroll = 0f;
            mode.ui().popupMaxScroll = 0f;
        } else if (setting instanceof GroupSetting group) {
            group.ui().popupScroll = 0f;
            group.ui().popupMaxScroll = 0f;
        }
    }

    static void renderOverlay(Setting setting, SettingOverlayHost host, float mx, float my, float reveal) {
        UnifiedSettingsSkin.syncTheme();
        if (setting instanceof ModeSetting mode) {
            renderModeOverlay(mode, host, mx, my, reveal);
        } else if (setting instanceof GroupSetting group) {
            renderGroupOverlay(group, host, mx, my, reveal);
        } else if (setting instanceof ColorSetting color) {
            renderColorOverlay(color, host, mx, my, reveal);
        }
    }

    static boolean overlayMouseClicked(Setting setting, SettingOverlayHost host, double mx, double my, int button) {
        if (setting instanceof ModeSetting mode) return modeOverlayClicked(mode, host, mx, my, button);
        if (setting instanceof GroupSetting group) return groupOverlayClicked(group, mx, my, button);
        if (setting instanceof ColorSetting color) return colorOverlayClicked(color, mx, my, button);
        return true;
    }

    static void overlayMouseReleased(Setting setting, double mx, double my, int button) {
        if (setting instanceof ColorSetting color) mouseReleased(color, mx, my, button);
    }

    static boolean overlayMouseScrolled(Setting setting, double mx, double my, double amount) {
        if (setting instanceof ModeSetting mode) {
            ModeSetting.UiState ui = mode.ui();
            if (ui.popupMaxScroll <= 0f) return true;
            ui.popupScroll = ScalarInterpolation.clampIeee(ui.popupScroll - (float) amount * UnifiedSettingsSkin.popupItemHeight() * 1.5f,
                    0f, ui.popupMaxScroll);
            return true;
        }
        if (setting instanceof GroupSetting group) {
            GroupSetting.UiState ui = group.ui();
            if (ui.popupMaxScroll <= 0f) return true;
            ui.popupScroll = ScalarInterpolation.clampIeee(ui.popupScroll - (float) amount * UnifiedSettingsSkin.popupItemHeight() * 1.5f,
                    0f, ui.popupMaxScroll);
            return true;
        }
        return setting instanceof ColorSetting color && mouseScrolled(color, mx, my, amount);
    }

    static boolean overlayKeyPressed(Setting setting, int keyCode, int scanCode, int modifiers) {
        return setting instanceof ColorSetting color && keyPressed(color, keyCode, scanCode, modifiers);
    }

    static boolean overlayCharTyped(Setting setting, char chr, int modifiers) {
        return setting instanceof ColorSetting color && charTyped(color, chr, modifiers);
    }

    private static void renderModeOverlay(ModeSetting setting, SettingOverlayHost host, float mx, float my, float reveal) {
        ModeSetting.UiState ui = setting.ui();
        float itemH = UnifiedSettingsSkin.popupItemHeight();
        float pad = UnifiedSettingsSkin.modernMetric(4.4f, 4f);
        List<Selection.Option<?>> options = setting.visibleOptions();
        int count = options.size();
        float desiredH = Math.max(itemH + pad * 2f, count * itemH + pad * 2f);
        float[] r = host.place(ui.selectW, desiredH, UnifiedSettingsSkin.modernMetric(4.4f, 4f));
        float px = r[0], py = r[1], pw = r[2], ph = r[3];
        float contentY = py + pad;
        float contentH = Math.max(1f, ph - pad * 2f);
        ui.popupContentY = contentY;
        ui.popupContentH = contentH;
        ui.popupMaxScroll = Math.max(0f, count * itemH - contentH);
        ui.popupScroll = ScalarInterpolation.clampIeee(ui.popupScroll, 0f, ui.popupMaxScroll);

        float eased = Easing.IN_OUT_CUBIC.applyClampedIeee(UnifiedSettingsSkin.clamp01(reveal));
        boolean above = py < host.anchorY();
        float clipH = Math.max(0.5f, ph * eased);
        float clipY = above ? py + ph - clipH : py;
        boolean revealClip = false;
        if (eased < 0.985f) {
            float revealBleed = UnifiedSettingsSkin.modernMetric(3.3f, 3f);
            revealClip = ScissorFunction.pushRaw(px - revealBleed, clipY - revealBleed,
                    pw + revealBleed * 2f, clipH + revealBleed * 2f);
        }
        drawModernSelectPopupChrome(px, py, pw, ph, eased);
        boolean contentClip = ScissorFunction.pushRaw(px, contentY, pw, contentH);
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float textPad = UnifiedSettingsSkin.modernMetric(11f, 10f);
        float radio = UnifiedSettingsSkin.modernMetric(12.1f, 11f);
        int index = 0;
        for (Selection.Option<?> option : options) {
            String id = option.id();
            float iy = contentY + index * itemH - ui.popupScroll;
            index++;
            if (iy + itemH < contentY || iy > contentY + contentH) continue;
            boolean selected = id.equals(setting.selectedId());
            boolean hover = UnifiedSettingsSkin.inside(mx, my, px + pad, iy, pw - pad * 2f, itemH);
            if (hover) SystemCursor.set(SystemCursor.CursorType.HAND);
            float ha = ScalarInterpolation.stepByRateIeee(ui.hoverAnims.getOrDefault(id, 0f), hover ? 1f : 0f,
                    FastFps.frameTiming().frameDeltaSeconds(), 14f);
            ui.hoverAnims.put(id, ha);
            if (ha > 0.01f || selected) {
                int bg = selected
                        ? UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernInsetBg(), UnifiedSettingsSkin.modernInsetHoverBg(), 0.55f + ha * 0.20f)
                        : UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernControlHoverBg(), Math.round(155f * ha));
                LayoutRender2D.drawRoundedRect(px + pad, iy + UnifiedSettingsSkin.modernMetric(2.2f, 2f),
                        pw - pad * 2f, itemH - UnifiedSettingsSkin.modernMetric(4.4f, 4f),
                        UnifiedSettingsSkin.modernMetric(6.6f, 6f), bg);
            }

            float rcx = px + textPad + radio * 0.5f;
            float rcy = iy + itemH * 0.5f;
            LayoutRender2D.drawCircle(rcx, rcy, radio * 0.5f,
                    UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernControlBorder(), UnifiedSettingsSkin.modernTextSecondary(), selected ? 0.46f : ha * 0.22f));
            LayoutRender2D.drawCircle(rcx, rcy, Math.max(1f, radio * 0.5f - UnifiedSettingsSkin.modernMetric(1.76f, 1.6f)),
                    UnifiedSettingsSkin.modernInsetBg());
            if (selected) {
                LayoutRender2D.drawCircle(rcx, rcy, radio * 0.22f, UnifiedSettingsSkin.accentGradientStart(0.88f));
            }

            String label = setting.getOptionDisplayName(id);
            float ty = iy + (itemH - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f;
            int color = selected ? UnifiedSettingsSkin.modernTextBright()
                    : UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.modernTextSecondary(), ha);
            float textX = px + textPad + radio + UnifiedSettingsSkin.modernMetric(8.8f, 8f);
            float textMax = Math.max(1f, pw - (textX - px) - textPad);
            LayoutRender2D.drawText(font, UnifiedSettingsSkin.fit(font, label, size, textMax),
                    textX, ty, size, color, false);
        }
        if (contentClip) ScissorFunction.pop();
        if (revealClip) ScissorFunction.pop();
    }

    private static void renderGroupOverlay(GroupSetting setting, SettingOverlayHost host, float mx, float my, float reveal) {
        GroupSetting.UiState ui = setting.ui();
        java.util.List<combatant.client.config.values.OptionGroupValue.OptionHandle> visible = setting.visibleOptions();
        float itemH = UnifiedSettingsSkin.popupItemHeight();
        float pad = UnifiedSettingsSkin.modernMetric(4.4f, 4f);
        float desiredH = Math.max(itemH + pad * 2f, visible.size() * itemH + pad * 2f);
        float[] r = host.place(ui.selectW, desiredH, UnifiedSettingsSkin.modernMetric(4.4f, 4f));
        float px = r[0], py = r[1], pw = r[2], ph = r[3];
        float contentY = py + pad;
        float contentH = Math.max(1f, ph - pad * 2f);
        ui.popupContentY = contentY;
        ui.popupContentH = contentH;
        ui.popupMaxScroll = Math.max(0f, visible.size() * itemH - contentH);
        ui.popupScroll = ScalarInterpolation.clampIeee(ui.popupScroll, 0f, ui.popupMaxScroll);

        float eased = Easing.IN_OUT_CUBIC.applyClampedIeee(UnifiedSettingsSkin.clamp01(reveal));
        boolean above = py < host.anchorY();
        float clipH = Math.max(0.5f, ph * eased);
        float clipY = above ? py + ph - clipH : py;
        boolean revealClip = false;
        if (eased < 0.985f) {
            float revealBleed = UnifiedSettingsSkin.modernMetric(3.3f, 3f);
            revealClip = ScissorFunction.pushRaw(px - revealBleed, clipY - revealBleed,
                    pw + revealBleed * 2f, clipH + revealBleed * 2f);
        }
        drawModernSelectPopupChrome(px, py, pw, ph, eased);
        boolean contentClip = ScissorFunction.pushRaw(px, contentY, pw, contentH);
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float size = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float textPad = UnifiedSettingsSkin.modernMetric(11f, 10f);
        float check = UnifiedSettingsSkin.modernMetric(15.4f, 14f);
        int index = 0;
        for (var option : visible) {
            String id = option.id();
            float iy = contentY + index * itemH - ui.popupScroll;
            index++;
            if (iy + itemH < contentY || iy > contentY + contentH) continue;
            boolean selected = option.selected();
            boolean hover = UnifiedSettingsSkin.inside(mx, my, px + pad, iy, pw - pad * 2f, itemH);
            if (hover) SystemCursor.set(SystemCursor.CursorType.HAND);
            float dt = FastFps.frameTiming().frameDeltaSeconds();
            float ha = ScalarInterpolation.stepByRateIeee(ui.hoverAnims.getOrDefault(id, 0f), hover ? 1f : 0f, dt, 14f);
            float sa = ScalarInterpolation.stepByRateIeee(ui.selectAnims.getOrDefault(id, selected ? 1f : 0f), selected ? 1f : 0f, dt, 15f);
            ui.hoverAnims.put(id, ha);
            ui.selectAnims.put(id, sa);
            if (ha > 0.01f || sa > 0.01f) {
                int rowBg = selected
                        ? UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernInsetBg(), UnifiedSettingsSkin.modernInsetHoverBg(), 0.42f + ha * 0.22f)
                        : UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernControlHoverBg(), Math.round(145f * ha));
                LayoutRender2D.drawRoundedRect(px + pad, iy + UnifiedSettingsSkin.modernMetric(2.2f, 2f),
                        pw - pad * 2f, itemH - UnifiedSettingsSkin.modernMetric(4.4f, 4f),
                        UnifiedSettingsSkin.modernMetric(6.6f, 6f), rowBg);
            }
            float checkX = px + textPad;
            float checkY = iy + (itemH - check) * 0.5f;
            LayoutRender2D.drawRoundedRect(checkX, checkY, check, check, UnifiedSettingsSkin.modernMetric(4.4f, 4f),
                    UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernInsetBg(), UnifiedSettingsSkin.modernInsetHoverBg(), ha * 0.28f + sa * 0.16f));
            LayoutRender2D.drawRoundedRectStroke(checkX, checkY, check, check, UnifiedSettingsSkin.modernMetric(4.4f, 4f),
                    Math.max(0.65f, 0.65f * s()),
                    UnifiedSettingsSkin.mix(UnifiedSettingsSkin.modernControlBorder(), UnifiedSettingsSkin.modernTextSecondary(), sa * 0.34f + ha * 0.12f));
            if (sa > 0.02f) {
                float inset = UnifiedSettingsSkin.modernMetric(2.2f, 2f);
                UnifiedSettingsSkin.drawModernAccent(checkX + inset, checkY + inset, check - inset * 2f, check - inset * 2f,
                        Math.max(1f, UnifiedSettingsSkin.modernMetric(2.64f, 2.4f)), sa * 0.72f);
                modernSvg("check", checkX + check * 0.19f, checkY + check * 0.19f, check * 0.62f,
                        UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernTextBright(), sa));
            }
            float ty = iy + (itemH - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f;
            int color = selected ? UnifiedSettingsSkin.modernTextBright()
                    : UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.modernTextSecondary(), ha);
            LayoutRender2D.drawText(font,
                    UnifiedSettingsSkin.fit(font, setting.getOptionDisplayName(id), size, pw - textPad * 3f - check),
                    checkX + check + UnifiedSettingsSkin.modernMetric(8.8f, 8f), ty, size, color, false);
        }
        if (contentClip) ScissorFunction.pop();
        if (revealClip) ScissorFunction.pop();
    }

    private static float modernColorOverlayHeight(boolean hasAlpha) {
        float pad = UnifiedSettingsSkin.modernMetric(11f, 10f);
        float squareH = UnifiedSettingsSkin.modernMetric(127.6f, 126f);
        float barH = UnifiedSettingsSkin.modernMetric(8.8f, 9f);
        float gap = UnifiedSettingsSkin.modernMetric(8.8f, 8f);
        float presetH = UnifiedSettingsSkin.modernMetric(19.8f, 19f);
        float hexH = UnifiedSettingsSkin.modernMetric(26.4f, 25f);
        float h = pad + squareH + gap + barH;
        if (hasAlpha) h += gap + barH;
        h += UnifiedSettingsSkin.modernMetric(12.1f, 11f) + presetH + gap + hexH + pad;
        return h;
    }

    private static void layoutModernColorOverlay(ColorSetting.UiState ui, float x, float y, float w, boolean hasAlpha) {
        float pad = UnifiedSettingsSkin.modernMetric(11f, 10f);
        float gap = UnifiedSettingsSkin.modernMetric(8.8f, 8f);
        float barH = UnifiedSettingsSkin.modernMetric(8.8f, 9f);
        ui.squareX = x + pad;
        ui.squareY = y + pad;
        ui.squareW = Math.max(1f, w - pad * 2f);
        ui.squareH = UnifiedSettingsSkin.modernMetric(127.6f, 126f);

        ui.hueX = ui.squareX;
        ui.hueY = ui.squareY + ui.squareH + gap;
        ui.hueW = ui.squareW;
        ui.hueH = barH;

        float cursorY = ui.hueY + ui.hueH;
        if (hasAlpha) {
            ui.alphaX = ui.squareX;
            ui.alphaY = cursorY + gap;
            ui.alphaW = ui.squareW;
            ui.alphaH = barH;
            cursorY = ui.alphaY + ui.alphaH;
        } else {
            ui.alphaX = ui.alphaY = ui.alphaW = ui.alphaH = 0f;
        }

        ui.presetX = ui.squareX;
        ui.presetY = cursorY + UnifiedSettingsSkin.modernMetric(12.1f, 11f);
        ui.presetW = ui.squareW;
        ui.presetH = UnifiedSettingsSkin.modernMetric(19.8f, 19f);

        ui.hexX = ui.squareX;
        ui.hexY = ui.presetY + ui.presetH + gap;
        ui.hexW = ui.squareW;
        ui.hexH = UnifiedSettingsSkin.modernMetric(26.4f, 25f);

        ui.rX = ui.rY = ui.rW = ui.rH = 0f;
        ui.gX = ui.gY = ui.gW = ui.gH = 0f;
        ui.bX = ui.bY = ui.bW = ui.bH = 0f;
        ui.aX = hasAlpha ? ui.alphaX : 0f;
        ui.aY = hasAlpha ? ui.alphaY : 0f;
        ui.aW = hasAlpha ? ui.alphaW : 0f;
        ui.aH = hasAlpha ? ui.alphaH : 0f;
        ui.sliderX = ui.sliderY = ui.sliderW = ui.sliderH = 0f;
        ui.rnbX = ui.rnbY = ui.rnbW = ui.rnbH = 0f;
        ui.presetToggleX = ui.savePresetX = ui.deletePresetX = 0f;
        ui.presetToggleY = ui.savePresetY = ui.deletePresetY = 0f;
        ui.presetToggleW = ui.savePresetW = ui.deletePresetW = 0f;
        ui.presetToggleH = ui.savePresetH = ui.deletePresetH = 0f;
        ui.presetListX = ui.presetListY = ui.presetListW = ui.presetListH = 0f;
        ui.presetsMaxScroll = 0f;
    }

    private static void renderModernHueBar(ColorSetting.UiState ui) {
        float radius = ui.hueH * 0.5f;
        boolean clip = ClipFunction.pushRoundedRect(ui.hueX, ui.hueY, ui.hueW, ui.hueH, radius);
        int segments = 6;
        float segW = ui.hueW / segments;
        for (int i = 0; i < segments; i++) {
            float x0 = ui.hueX + i * segW;
            float x1 = i == segments - 1 ? ui.hueX + ui.hueW : x0 + segW + 0.5f;
            int c0 = hsbToArgb(i / 6f, 1f, 1f, 255);
            int c1 = hsbToArgb((i + 1) / 6f, 1f, 1f, 255);
            LayoutRender2D.drawGradientRect(x0, ui.hueY, Math.max(1f, x1 - x0), ui.hueH, c0, c1, c1, c0);
        }
        if (clip) ClipFunction.pop();
        LayoutRender2D.drawRoundedRectStroke(ui.hueX, ui.hueY, ui.hueW, ui.hueH, radius,
                UnifiedSettingsSkin.controlStroke(),
                UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernControlBorderHover(), 130));
    }

    private static void renderModernAlphaBar(ColorSetting.UiState ui) {
        float radius = ui.alphaH * 0.5f;
        int rgb = hsbToArgb(ui.hue, ui.saturation, ui.brightness, 255);
        boolean clip = ClipFunction.pushRoundedRect(ui.alphaX, ui.alphaY, ui.alphaW, ui.alphaH, radius);
        if (clip) {
            renderCheckerCells(ui.alphaX, ui.alphaY, ui.alphaW, ui.alphaH, UnifiedSettingsSkin.modernMetric(4.4f, 4f));
            LayoutRender2D.drawGradientRect(ui.alphaX, ui.alphaY, ui.alphaW, ui.alphaH,
                    withAlpha(rgb, 0), withAlpha(rgb, 255), withAlpha(rgb, 255), withAlpha(rgb, 0));
            ClipFunction.pop();
        } else {
            renderChecker(ui.alphaX, ui.alphaY, ui.alphaW, ui.alphaH,
                    UnifiedSettingsSkin.modernMetric(4.4f, 4f), radius);
            LayoutRender2D.drawRoundedRectGradient(ui.alphaX, ui.alphaY, ui.alphaW, ui.alphaH, radius,
                    withAlpha(rgb, 0), withAlpha(rgb, 255), 0f);
        }
        LayoutRender2D.drawRoundedRectStroke(ui.alphaX, ui.alphaY, ui.alphaW, ui.alphaH, radius,
                UnifiedSettingsSkin.controlStroke(),
                UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernControlBorderHover(), 130));
    }

    private static void renderModernColorMarkers(ColorSetting.UiState ui, boolean hasAlpha) {
        float outer = UnifiedSettingsSkin.modernMetric(4.95f, 4.5f);
        float inner = UnifiedSettingsSkin.modernMetric(3.3f, 3f);
        float sbX = ui.squareX + ui.saturation * ui.squareW;
        float sbY = ui.squareY + (1f - ui.brightness) * ui.squareH;
        LayoutRender2D.drawCircle(sbX, sbY, outer, 0xD9000000);
        LayoutRender2D.drawCircle(sbX, sbY, inner, 0xFFFFFFFF);

        float hueX = ui.hueX + ui.hue * ui.hueW;
        float hueY = ui.hueY + ui.hueH * 0.5f;
        LayoutRender2D.drawCircle(hueX, hueY, outer, 0xD9000000);
        LayoutRender2D.drawCircle(hueX, hueY, inner, 0xFFFFFFFF);

        if (hasAlpha) {
            float alphaX = ui.alphaX + (ui.alpha / 255f) * ui.alphaW;
            float alphaY = ui.alphaY + ui.alphaH * 0.5f;
            LayoutRender2D.drawCircle(alphaX, alphaY, outer, 0xD9000000);
            LayoutRender2D.drawCircle(alphaX, alphaY, inner, 0xFFFFFFFF);
        }
    }

    private static void renderModernPresetStrip(ColorSetting.UiState ui, ColorValue value, float mx, float my) {
        java.util.List<Integer> presets = ColorPresetStore.presets();
        if (presets.isEmpty()) return;
        float icon = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        int iconColor = UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernIconMuted(), 205);
        modernSvg("palette", ui.presetX, ui.presetY + (ui.presetH - icon) * 0.5f, icon, iconColor);

        float swatch = UnifiedSettingsSkin.modernMetric(14.3f, 14f);
        float gap = UnifiedSettingsSkin.modernMetric(6.6f, 6f);
        float sx = ui.presetX + icon + gap;
        int max = Math.max(0, (int) Math.floor((ui.presetX + ui.presetW - sx + gap) / (swatch + gap)));
        max = Math.min(max, presets.size());
        int current = value.getArgb();
        for (int i = 0; i < max; i++) {
            float px = sx + i * (swatch + gap);
            float py = ui.presetY + (ui.presetH - swatch) * 0.5f;
            int color = presetDisplayColor(value, presets.get(i));
            boolean hover = UnifiedSettingsSkin.inside(mx, my, px, py, swatch, swatch);
            LayoutRender2D.drawCircle(px + swatch * 0.5f, py + swatch * 0.5f,
                    swatch * 0.5f + (hover ? UnifiedSettingsSkin.modernMetric(0.825f, 0.75f) : 0f), color);
            if ((current & (value.supportsAlpha() ? 0xFFFFFFFF : 0x00FFFFFF))
                    == (color & (value.supportsAlpha() ? 0xFFFFFFFF : 0x00FFFFFF))) {
                LayoutRender2D.drawCircle(px + swatch * 0.5f, py + swatch * 0.5f,
                        Math.max(1f, swatch * 0.18f), 0xFFFFFFFF);
            }
        }
    }

    private static boolean modernPresetStripClicked(ColorSetting setting, ColorValue value, ColorSetting.UiState ui,
                                                     double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return false;
        java.util.List<Integer> presets = ColorPresetStore.presets();
        if (presets.isEmpty()) return false;
        float icon = UnifiedSettingsSkin.modernMetric(13.2f, 12f);
        float swatch = UnifiedSettingsSkin.modernMetric(14.3f, 14f);
        float gap = UnifiedSettingsSkin.modernMetric(6.6f, 6f);
        float sx = ui.presetX + icon + gap;
        int max = Math.max(0, (int) Math.floor((ui.presetX + ui.presetW - sx + gap) / (swatch + gap)));
        max = Math.min(max, presets.size());
        for (int i = 0; i < max; i++) {
            float px = sx + i * (swatch + gap);
            float py = ui.presetY + (ui.presetH - swatch) * 0.5f;
            if (!UnifiedSettingsSkin.inside(mx, my, px, py, swatch, swatch)) continue;
            applyColor(value, presetDisplayColor(value, presets.get(i)));
            syncColorFromValue(ui, value);
            GuiSound.COLOR_SELECT.feedback();
            if (setting.getParent() != null) setting.getParent().saveConfig();
            return true;
        }
        return false;
    }

    private static void updateModernColorDrag(ColorSetting.UiState ui, ColorValue value, float mx, float my, boolean hasAlpha) {
        if (value.isRainbow()) return;
        if (ui.sbFocused) {
            ui.saturation = UnifiedSettingsSkin.clamp01((mx - ui.squareX) / Math.max(1f, ui.squareW));
            ui.brightness = UnifiedSettingsSkin.clamp01(1f - (my - ui.squareY) / Math.max(1f, ui.squareH));
            setColorFromHsb(ui, value);
        }
        if (ui.hFocused) {
            ui.hue = UnifiedSettingsSkin.clamp01((mx - ui.hueX) / Math.max(1f, ui.hueW));
            setColorFromHsb(ui, value);
        }
        if (hasAlpha && ui.aFocused) {
            ui.alpha = Math.round(UnifiedSettingsSkin.clamp01((mx - ui.alphaX) / Math.max(1f, ui.alphaW)) * 255f);
            setColorFromHsb(ui, value);
        }
    }

    private static void renderColorOverlay(ColorSetting setting, SettingOverlayHost host, float mx, float my, float reveal) {
        ColorSetting.UiState ui = setting.ui();
        ColorValue value = setting.value();
        boolean hasAlpha = value.supportsAlpha();
        ui.editing = true;
        ui.expandAnim = 1f;
        if (!ui.hexFocused && !colorDragActive(ui)) syncColorFromValue(ui, value);
        ui.rainbow = value.isRainbow();
        if (ui.rainbow) clearColorFocus(ui);

        float desiredW = UnifiedSettingsSkin.modernMetric(277.2f, 274f);
        float desiredH = modernColorOverlayHeight(hasAlpha);
        float[] r = host.place(desiredW, desiredH, UnifiedSettingsSkin.modernMetric(5.5f, 5f));
        float px = r[0], py = r[1], pw = r[2], ph = r[3];
        ui.popupX = px;
        ui.popupY = py;
        ui.popupW = pw;
        ui.popupH = ph;

        layoutModernColorOverlay(ui, px, py, pw, hasAlpha);
        updateModernColorDrag(ui, value, mx, my, hasAlpha);

        float eased = Easing.IN_OUT_CUBIC.applyClampedIeee(UnifiedSettingsSkin.clamp01(reveal));
        boolean above = py < host.anchorY();
        float clipH = Math.max(0.5f, ph * eased);
        float clipY = above ? py + ph - clipH : py;
        boolean revealClip = false;
        if (eased < 0.985f) {
            float bleed = UnifiedSettingsSkin.modernMetric(3.3f, 3f);
            revealClip = ScissorFunction.pushRaw(px - bleed, clipY - bleed,
                    pw + bleed * 2f, clipH + bleed * 2f);
        }

        drawModernPopupShadow(px, py, pw, ph, eased);
        boolean rounded = ClipFunction.pushRoundedRect(px, py, pw, ph, UnifiedSettingsSkin.popupRadius());
        drawModernPopupBody(px, py, pw, ph, eased);

        renderColorSquare(ui, ui.squareY);
        renderModernHueBar(ui);
        if (hasAlpha) renderModernAlphaBar(ui);
        renderModernColorMarkers(ui, hasAlpha);
        renderModernPresetStrip(ui, value, mx, my);
        renderHexInput(ui, value, mx, my, 0f);

        if (rounded) ClipFunction.pop();
        if (revealClip) ScissorFunction.pop();
    }

    private static void drawModernSelectPopupChrome(float x, float y, float w, float h, float reveal) {
        drawModernPopupShadow(x, y, w, h, reveal * 0.84f);
        float radius = UnifiedSettingsSkin.popupRadius();
        LayoutRender2D.drawRoundedRect(x, y, w, h, radius,
                UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernPopupBg(), Math.round(255f * reveal)));
        LayoutRender2D.drawRoundedRectStroke(x, y, w, h, radius,
                UnifiedSettingsSkin.controlStroke(),
                UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernControlBorder(), Math.round(255f * reveal)));
    }

    private static void drawModernPopupChrome(float x, float y, float w, float h, float reveal) {
        drawModernPopupShadow(x, y, w, h, reveal);
        drawModernPopupBody(x, y, w, h, reveal);
    }

    private static void drawModernPopupShadow(float x, float y, float w, float h, float reveal) {
        int shadow = UnifiedSettingsSkin.withAlpha(0xFF000000, Math.round(92f * reveal));
        LayoutRender2D.drawRoundedRect(x - m(2f, 1.5f), y - m(2f, 1.5f), w + m(4f, 3f), h + m(4f, 3f),
                UnifiedSettingsSkin.popupRadius() + m(2f, 1.5f), shadow);
    }

    private static void drawModernPopupBody(float x, float y, float w, float h, float reveal) {
        LayoutRender2D.drawRoundedRect(x, y, w, h, UnifiedSettingsSkin.popupRadius(),
                UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernPopupBg(), Math.round(252f * reveal)));
        LayoutRender2D.drawRoundedRectStroke(x, y, w, h, UnifiedSettingsSkin.popupRadius(),
                UnifiedSettingsSkin.controlStroke(),
                UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.modernControlBorder(), Math.round(255f * reveal)));
    }

    private static boolean modeOverlayClicked(ModeSetting setting, SettingOverlayHost host, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return true;
        ModeSetting.UiState ui = setting.ui();
        float itemH = UnifiedSettingsSkin.popupItemHeight();
        if (!UnifiedSettingsSkin.inside(mx, my, host.popupX(), ui.popupContentY, host.popupW(), ui.popupContentH)) return true;
        int index = (int) Math.floor((my - ui.popupContentY + ui.popupScroll) / Math.max(1f, itemH));
        List<Selection.Option<?>> options = setting.visibleOptions();
        if (index < 0 || index >= options.size()) return true;
        String id = options.get(index).id();
        if (setting.selectId(id).isApplied()) {
            GuiSound.CHANGE_MODE.feedback();
            if (setting.getParent() != null) setting.getParent().saveConfig();
        }
        host.requestClose();
        return true;
    }

    private static boolean groupOverlayClicked(GroupSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return true;
        GroupSetting.UiState ui = setting.ui();
        float itemH = UnifiedSettingsSkin.popupItemHeight();
        java.util.List<combatant.client.config.values.OptionGroupValue.OptionHandle> visible = setting.visibleOptions();
        int index = (int) Math.floor((my - ui.popupContentY + ui.popupScroll) / Math.max(1f, itemH));
        if (index < 0 || index >= visible.size()) return true;
        var option = visible.get(index);
        if (!setting.toggleOption(option)) return true;
        GuiSound.booleanFeedback(option.selected());
        if (setting.getParent() != null) setting.getParent().saveConfig();
        return true; // multi-select stays open
    }

    private static boolean colorOverlayClicked(ColorSetting setting, double mx, double my, int button) {
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT && button != combatant.client.input.InputKeys.MOUSE_RIGHT && button != combatant.client.input.InputKeys.MOUSE_MIDDLE) return true;
        ColorSetting.UiState ui = setting.ui();
        ColorValue value = setting.value();
        boolean hasAlpha = value.supportsAlpha();

        if (modernPresetStripClicked(setting, value, ui, mx, my, button)) return true;
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT) return true;

        if (UnifiedSettingsSkin.inside(mx, my, ui.hexX, ui.hexY, ui.hexW, ui.hexH)) {
            beginHexEdit(ui, value);
            setHexCursorFromMouse(ui, (float) mx, false);
            return true;
        }
        if (ui.hexFocused && !commitHexEdit(setting, value, ui, true)) return true;
        if (value.isRainbow()) return true;

        clearColorFocus(ui);
        if (UnifiedSettingsSkin.inside(mx, my, ui.squareX, ui.squareY, ui.squareW, ui.squareH)) {
            ui.sbFocused = true;
        } else if (UnifiedSettingsSkin.inside(mx, my, ui.hueX, ui.hueY, ui.hueW, ui.hueH)) {
            ui.hFocused = true;
        } else if (hasAlpha && UnifiedSettingsSkin.inside(mx, my, ui.alphaX, ui.alphaY, ui.alphaW, ui.alphaH)) {
            ui.aFocused = true;
        }
        return true;
    }

    // Common helpers

    private static void renderInlineSelection(TextRenderer font, String text, int start, int end, float textX, float textY, float size, float fieldH, float fieldY) {
        if (text == null || start < 0 || end < 0 || start == end) return;
        int a = Math.max(0, Math.min(start, text.length()));
        int b = Math.max(0, Math.min(end, text.length()));
        if (a == b) return;
        if (a > b) {
            int t = a;
            a = b;
            b = t;
        }
        float x0 = textX + UnifiedSettingsSkin.textWidth(font, text.substring(0, a), size);
        float x1 = textX + UnifiedSettingsSkin.textWidth(font, text.substring(0, b), size);
        float h = Math.max(m(8f, 5f), UnifiedSettingsSkin.textHeight(font, size) + m(3f, 2f));
        float y = fieldY > 0f ? fieldY + (fieldH - h) * 0.5f : textY - m(1.5f, 0.7f);
        LayoutRender2D.drawRoundedRect(x0, y, Math.max(m(1f, 0.7f), x1 - x0), h, m(2f, 1.5f), UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.ACCENT, 92));
    }

    private static void renderRainbowChipButton(float x, float y, float w, float h, float hoverAnim, boolean active) {
        float t = (System.nanoTime() % 3_000_000_000L) / 3_000_000_000f;
        int c0 = hsbToArgb((t + 0.00f) % 1f, 0.80f, 1.0f, active ? 205 : 92 + Math.round(hoverAnim * 34f));
        int c1 = hsbToArgb((t + 0.18f) % 1f, 0.80f, 1.0f, active ? 215 : 96 + Math.round(hoverAnim * 38f));
        int c2 = hsbToArgb((t + 0.36f) % 1f, 0.80f, 1.0f, active ? 215 : 96 + Math.round(hoverAnim * 38f));
        int c3 = hsbToArgb((t + 0.54f) % 1f, 0.80f, 1.0f, active ? 205 : 92 + Math.round(hoverAnim * 34f));
        if (active) {
            LayoutRender2D.drawRoundedRectGradient(x, y, w, h, m(4f, 4f), c0, c2, 25f + t * 360f);
            LayoutRender2D.drawRoundedRect(x, y, w, h, m(4f, 4f), UnifiedSettingsSkin.withAlpha(0xFF000000, 18 - Math.round(hoverAnim * 6f)));
            LayoutRender2D.drawRoundedRectStrokeGradient(x, y, w, h, m(4f, 4f), m(0.8f, 0.45f), c0, c2, 25f + t * 360f);
        } else {
            int bg = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.SURFACE_SOFT, UnifiedSettingsSkin.SURFACE_HOVER, hoverAnim * 0.75f);
            LayoutRender2D.drawRoundedRect(x, y, w, h, m(4f, 4f), UnifiedSettingsSkin.withAlpha(bg, 70 + Math.round(hoverAnim * 42f)));
            if (hoverAnim > 0.02f) {
                LayoutRender2D.drawRoundedRectGradient(x, y, w, h, m(4f, 4f), UnifiedSettingsSkin.withAlpha(c0, Math.round(52f * hoverAnim)), UnifiedSettingsSkin.withAlpha(c2, Math.round(52f * hoverAnim)), 25f + t * 360f);
                LayoutRender2D.drawRoundedRectStrokeGradient(x, y, w, h, m(4f, 4f), m(0.7f, 0.45f), UnifiedSettingsSkin.withAlpha(c0, 80 + Math.round(96f * hoverAnim)), UnifiedSettingsSkin.withAlpha(c2, 80 + Math.round(96f * hoverAnim)), 25f + t * 360f);
            } else {
                LayoutRender2D.drawRoundedRectStroke(x, y, w, h, m(4f, 4f), m(0.7f, 0.45f), UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, 72));
            }
        }
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        String label = "RNB";
        float size = Math.min(m(13f, 6f), Math.max(m(10f, 4.8f), (w - m(4f, 4f)) / Math.max(1f, label.length()) * 1.45f));
        float tw = UnifiedSettingsSkin.textWidth(font, label, size);
        float ty = y + (h - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f - m(0.2f, 0.2f);
        int labelColor = active ? UnifiedSettingsSkin.TEXT_PRIMARY : UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.TEXT_PRIMARY, hoverAnim * 0.62f);
        LayoutRender2D.drawText(font, label, x + Math.max(m(2f, 2f), (w - tw) * 0.5f), ty, size, labelColor, false);
    }

    private static void renderChipButton(float x, float y, float w, float h, String label, float hoverAnim, boolean active) {
        TextRenderer font = UnifiedSettingsSkin.fontMedium();
        float radius = m(4f, 4f);
        if (active) {
            UnifiedSettingsSkin.drawAccent(x, y, w, h, radius, 0.26f + hoverAnim * 0.14f);
            UnifiedSettingsSkin.drawStroke(x, y, w, h, radius, m(0.7f, 0.45f), 0.52f + hoverAnim * 0.28f);
        } else if (UnifiedSettingsSkin.SURFACE_GRADIENT_ENABLED) {
            UnifiedSettingsSkin.drawSurface(x, y, w, h, radius, 0.62f + hoverAnim * 0.23f);
            UnifiedSettingsSkin.drawStroke(x, y, w, h, radius, m(0.7f, 0.45f), 0.28f + hoverAnim * 0.25f);
        } else {
            int bg = UnifiedSettingsSkin.mix(UnifiedSettingsSkin.SURFACE_SOFT, UnifiedSettingsSkin.SURFACE_HOVER, hoverAnim * 0.72f);
            LayoutRender2D.drawRoundedRect(x, y, w, h, radius, bg);
            LayoutRender2D.drawRoundedRectStroke(x, y, w, h, radius, m(0.7f, 0.45f),
                    UnifiedSettingsSkin.withAlpha(UnifiedSettingsSkin.TEXT_FAINT, 58 + Math.round(hoverAnim * 65f)));
        }
        float size = Math.min(m(13f, 6f), Math.max(m(10f, 4.8f), (w - m(4f, 4f)) / Math.max(1f, label.length()) * 1.45f));
        float tw = UnifiedSettingsSkin.textWidth(font, label, size);
        float ty = y + (h - UnifiedSettingsSkin.textHeight(font, size)) * 0.5f - m(0.2f, 0.2f);
        int color = active ? UnifiedSettingsSkin.ACCENT : UnifiedSettingsSkin.mix(UnifiedSettingsSkin.TEXT_MUTED, UnifiedSettingsSkin.TEXT_PRIMARY, 0.68f + hoverAnim * 0.32f);
        LayoutRender2D.drawText(font, label, x + Math.max(m(2f, 2f), (w - tw) * 0.5f), ty, size, color, false);
    }

    private static void renderChecker(float x, float y, float w, float h, float cell, float radius) {
        boolean clipped = ClipFunction.pushRoundedRect(x, y, w, h, radius);
        if (clipped) {
            try {
                renderCheckerCells(x, y, w, h, cell);
            } finally {
                ClipFunction.pop();
            }
        } else {
            int light = 0xFFE7E7E7;
            LayoutRender2D.drawRoundedRect(x, y, w, h, radius, light);
            float inset = Math.max(0.75f, Math.min(radius * 0.55f, Math.min(w, h) * 0.22f));
            float iw = Math.max(0f, w - inset * 2f);
            float ih = Math.max(0f, h - inset * 2f);
            if (iw > 0.5f && ih > 0.5f) renderCheckerCells(x + inset, y + inset, iw, ih, cell);
        }
        LayoutRender2D.drawRoundedRectStroke(x, y, w, h, radius, m(0.55f, 0.4f), 0x30000000);
    }

    private static void renderCheckerCells(float x, float y, float w, float h, float cell) {
        int light = 0xFFE7E7E7;
        int dark = 0xFF777777;
        LayoutRender2D.drawRect(x, y, w, h, light);
        float safeCell = Math.max(1f, cell);
        int cols = Math.max(1, (int) Math.ceil(w / safeCell));
        int rows = Math.max(1, (int) Math.ceil(h / safeCell));
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                if (((row + col) & 1) == 0) continue;
                float cx = x + col * safeCell;
                float cy = y + row * safeCell;
                LayoutRender2D.drawRect(cx, cy, Math.min(safeCell, x + w - cx), Math.min(safeCell, y + h - cy), dark);
            }
        }
    }

    private static float calculateTextBoxHeight(TextRenderer font, String text, float size, float maxW) {
        String safe = text == null || text.isEmpty() ? " " : text;
        int lines = Math.max(1, LayoutRender2D.wrapText(font, safe, size, maxW, 6).size());
        return m(5f, 5f) + lines * UnifiedSettingsSkin.textHeight(font, size) + Math.max(0, lines - 1) * m(1f, 1f);
    }

    private static void drawWrappedText(TextRenderer font, String text, float x, float y, float size, float maxW, int color, int maxLines) {
        java.util.List<String> lines = LayoutRender2D.wrapText(font, text == null ? "" : text, size, maxW, maxLines);
        float cy = y;
        for (String line : lines) {
            LayoutRender2D.drawText(font, line, x, cy, size, color, false);
            cy += UnifiedSettingsSkin.textHeight(font, size) + m(1f, 1f);
        }
    }

    private static void drawBindMarquee(
            TextRenderer font,
            String text,
            float x,
            float y,
            float fullWidth,
            float viewWidth,
            float fontSize,
            int color
    ) {
        final float speed = 22.0f;
        final float gap = 14.0f;
        final float pauseSec = 0.8f;

        if (text == null || text.isEmpty()) return;
        if (speed <= 0.0f) {
            LayoutRender2D.drawText(font, text, x, y, fontSize, color, false);
            return;
        }

        float cycleDistance = fullWidth + gap;
        float cycleTime = pauseSec + cycleDistance / speed;
        if (cycleTime <= 0.0f) {
            LayoutRender2D.drawText(font, text, x, y, fontSize, color, false);
            return;
        }

        float now = net.minecraft.util.Util.getMillis() / 1000.0f;
        float t = now % cycleTime;

        float offset = 0.0f;
        if (t > pauseSec) {
            offset = -(t - pauseSec) * speed;
        }

        LayoutRender2D.drawText(font, text, x + offset, y, fontSize, color, false);

        if (cycleDistance > viewWidth * 0.5f) {
            LayoutRender2D.drawText(font, text, x + offset + cycleDistance, y, fontSize, color, false);
        }
    }

    private record LayoutBoolean(String[] lines, float lineH, float labelY, float controlY, float rowH) {
    }
}
