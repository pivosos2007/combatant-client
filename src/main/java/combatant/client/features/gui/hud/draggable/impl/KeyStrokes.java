/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import com.mojang.blaze3d.platform.InputConstants;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ModeValue;
import combatant.client.config.values.NumberValue;
import combatant.client.config.values.RGBAColorValue;
import combatant.client.config.values.RGBColorValue;
import combatant.client.events.EventHandler;
import combatant.client.events.Events;
import combatant.client.features.gui.hud.HudElementInfo;
import combatant.client.features.gui.hud.HudGlobalConfig;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.theme.Themes;
import combatant.client.input.InputAction;
import combatant.client.input.InputDevice;
import combatant.client.input.InputKey;
import combatant.client.input.event.InputButtonEvent;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlowComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.TextSizing;
import combatant.client.util.screen.ClientScreen;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;

import static combatant.client.features.theme.Theme.theme;

@HudElementInfo(
        id = "key_strokes",
        displayName = "KeyStrokes",
        enabledByDefault = false,
        order = 200,
        description = "hud.draggable.key_strokes.description")
public final class KeyStrokes extends DraggableHudElement {

    {
        defaultLayout(16f, 120f);
    }

    private static final String PULSE = "Pulse";
    private static final String RIPPLE = "Ripple";
    private static final String ORBIT = "Orbit";
    private static final String MINIMAL = "Minimal";

    private final Minecraft mc = Minecraft.getInstance();
    private final HudGlobalConfig hud = HudGlobalConfig.get();

    private final NumberValue<Double> scale = num("scale", 1.0, 0.5, 5.0);
    private final NumberValue<Double> keySize = num("key_size", 22.0, 15.0, 35.0);
    private final NumberValue<Double> keyGap = num("key_gap", 2.5, 2.0, 10.0);
    private final NumberValue<Double> radius = num("radius", 4.5, 1.0, 17.5);
    private final BooleanValue showMouse = bool("show_mouse", true);
    private final BooleanValue showCps = visibleWhen(bool("show_cps", true), showMouse::get);
    private final BooleanValue showSpace = bool("show_space", true);
    private final ModeValue effect = mode("press_effect", PULSE,
            new String[]{PULSE, RIPPLE, ORBIT, MINIMAL});
    private final NumberValue<Double> motionSpeed = num("motion_speed", 1.0, 0.5, 2.0);
    private final NumberValue<Double> effectStrength = num("effect_strength", 0.75, 0.0, 1.0);
    private final BooleanValue syncTheme = bool("sync_theme", true);
    private final BooleanValue gradient = visibleWhen(bool("gradient", true), syncTheme::get);
    private final RGBAColorValue customBackground = visibleWhen(
            color("background", "#CA11151C"), () -> !syncTheme.get());
    private final RGBColorValue customAccent = visibleWhen(
            colorNoAlpha("accent", "#75D9FA"), () -> !syncTheme.get());
    private final RGBColorValue customText = visibleWhen(
            colorNoAlpha("text_color", "#FFFFFF"), () -> !syncTheme.get());
    private final NumberValue<Integer> bgAlpha = num("bg_alpha", 180, 0, 255);
    private final BooleanValue blur = bool("blur", false);
    private final NumberValue<Integer> blurAlpha = visibleWhen(num("blur_alpha", 140, 0, 255), blur::get);

    private final KeyVisual forward = new KeyVisual();
    private final KeyVisual left = new KeyVisual();
    private final KeyVisual back = new KeyVisual();
    private final KeyVisual right = new KeyVisual();
    private final KeyVisual jump = new KeyVisual();
    private final KeyVisual attack = new KeyVisual();
    private final KeyVisual use = new KeyVisual();
    private final KeyVisual[] cells = {forward, left, back, right, attack, use, jump};
    private final KeyStrokesState.ClickWindow leftClicks = new KeyStrokesState.ClickWindow();
    private final KeyStrokesState.ClickWindow rightClicks = new KeyStrokesState.ClickWindow();
    private Object inputWorld;
    private final RenderColor glyphColor = new RenderColor(0xFFFFFFFF);

    @Override
    protected void onLoaded() {
        Events.BUS.register(InputListener.INSTANCE);
    }

    @Override
    public void onTick() {
        refreshInputContext();
    }

    private boolean refreshInputContext() {
        if (inputWorld != mc.level) {
            inputWorld = mc.level;
            leftClicks.clear();
            rightClicks.clear();
            for (KeyVisual cell : cells) cell.animation.reset();
        }
        boolean gameplay = enabledValue().get() && mc.level != null && mc.player != null
                && ClientScreen.current(mc) == null;
        if (!gameplay || !showMouse.get() || !showCps.get()) {
            leftClicks.clear();
            rightClicks.clear();
        }
        return gameplay;
    }

    private void recordClick(InputButtonEvent event) {
        if (!refreshInputContext() || !showMouse.get() || !showCps.get() || mc.options == null) return;
        long now = Util.getMillis();
        if (matches(mc.options.keyAttack, event.key())) leftClicks.add(mc.options.keyAttack.saveString(), now);
        if (matches(mc.options.keyUse, event.key())) rightClicks.add(mc.options.keyUse.saveString(), now);
    }

    private static boolean matches(KeyMapping mapping, InputKey key) {
        if (mapping.isUnbound()) return false;
        InputConstants.Key bound = InputConstants.getKey(mapping.saveString());
        return (bound.getType() == InputConstants.Type.MOUSE ? InputDevice.MOUSE : InputDevice.KEYBOARD)
                == key.device() && bound.getValue() == key.physicalKey();
    }

    /** Process-wide subscriber; resolves the current HUD instance rather than retaining replaced widgets. */
    private enum InputListener {
        INSTANCE;

        @EventHandler(priority = -10000)
        private void onInput(InputButtonEvent event) {
            if (event.action() != InputAction.PRESS || event.isCancelled() || !event.focus().allowsGameBindings()) return;
            KeyStrokes widget = DraggableHudElementRegistry.get(KeyStrokes.class);
            if (widget != null) widget.recordClick(event);
        }
    }

    @Override
    public void applyDefaultPosition(int screenW, int screenH) {
        x = 16f;
        y = 120f;
    }

    @Override
    public boolean usesEngineRenderer() {
        return true;
    }

    @Override
    public void renderEngine(UiDrawContext renderer,
                             TextRenderer textRenderer,
                             GuiGraphicsExtractor ctx,
                             float tickDelta,
                             int screenW,
                             int screenH) {
        if (mc.options == null) return;

        long now = Util.getMillis();
        boolean gameplay = refreshInputContext();
        float speed = motionSpeed.get().floatValue();
        forward.advance(mc.options.keyUp, gameplay, now, speed);
        left.advance(mc.options.keyLeft, gameplay, now, speed);
        back.advance(mc.options.keyDown, gameplay, now, speed);
        right.advance(mc.options.keyRight, gameplay, now, speed);
        attack.advance(mc.options.keyAttack, gameplay, now, speed);
        use.advance(mc.options.keyUse, gameplay, now, speed);
        jump.advance(mc.options.keyJump, gameplay, now, speed);

        float s = HudScale.scale(screenW, screenH)
                * TextSizing.scaleForSize(hud.getFontSize()) * scale.get().floatValue();
        float key = keySize.get().floatValue() * s;
        float gap = keyGap.get().floatValue() * s;
        float step = key + gap;
        float gridWidth = KeyStrokesState.gridWidth(key, gap);
        float bottom = y + step + key;
        float yRow = bottom + gap;

        forward.place(x + step, y, key, key, true);
        left.place(x, y + step, key, key, true);
        back.place(x + step, y + step, key, key, true);
        right.place(x + 2f * step, y + step, key, key, true);

        if (showMouse.get()) {
            float half = (gridWidth - gap) * 0.5f;
            float mouseHeight = KeyStrokesState.mouseHeight(key);
            attack.place(x, yRow, half, mouseHeight, true);
            use.place(x + half + gap, yRow, half, mouseHeight, true);
            bottom = yRow + mouseHeight;
            yRow = bottom + gap;
        } else {
            attack.visible = false;
            use.visible = false;
        }

        if (showSpace.get()) {
            float spaceHeight = KeyStrokesState.spaceHeight(key);
            jump.place(x, yRow, gridWidth, spaceHeight, true);
            bottom = yRow + spaceHeight;
        } else {
            jump.visible = false;
        }

        width = gridWidth;
        height = bottom - y;
        int leftCps = showCps.get() ? leftClicks.count(attack.binding.saveString(), now) : 0;
        int rightCps = showCps.get() ? rightClicks.count(use.binding.saveString(), now) : 0;
        boolean spacePill = "key.keyboard.space".equals(jump.binding.saveString());
        for (KeyVisual cell : cells) {
            if (!cell.visible) continue;
            cell.label = cell == jump && spacePill ? null : bindingLabel(cell.binding);
        }
        if (leftCps > 0) attack.label = leftCps + " CPS";
        if (rightCps > 0) use.label = rightCps + " CPS";

        boolean themed = syncTheme.get();
        boolean useGradient = themed && gradient.get();
        Themes.Theme palette = theme();
        Themes.GradientSpec bgGradient = themed && useGradient ? Themes.hudBackgroundGradient() : null;
        HudRenderUtil.ThemeGradient accent = themed
                ? HudRenderUtil.themeSelectionGradient(255)
                : new HudRenderUtil.ThemeGradient(customAccent.getArgb(), customAccent.getArgb(), 90f);
        int alpha = themed ? bgAlpha.get() :
                Math.round(((customBackground.getArgb() >>> 24) & 0xFF) * (bgAlpha.get() / 255f));
        int start = HudRenderUtil.setAlpha(
                bgGradient != null ? bgGradient.start() : themed ? palette.windowBg() : customBackground.getArgb(), alpha);
        int end = HudRenderUtil.setAlpha(
                bgGradient != null ? bgGradient.end() : themed ? palette.windowBg() : customBackground.getArgb(), alpha);
        int textColor = themed ? palette.textPrimary() : 0xFF000000 | (customText.getArgb() & 0xFFFFFF);
        float strength = effectStrength.get().floatValue();
        float corner = radius.get().floatValue() * s;
        float angle = bgGradient != null ? bgGradient.angleDeg() : 90f;
        float phase = (now % 2250L) * 0.16f;
        String style = effect.get();

        for (KeyVisual cell : cells) {
            if (cell.visible) {
                drawCell(renderer, cell, start, end, accent, corner, angle,
                        useGradient, strength, key, phase, style);
            }
        }

        if (jump.visible && spacePill) {
            float pillWidth = jump.drawW * 0.42f;
            float pillHeight = key * (2.5f / 22f);
            renderer.submit(UiBoxComponent.roundedRect(jump.drawX + (jump.drawW - pillWidth) * 0.5f,
                    jump.drawY + (jump.drawH - pillHeight) * 0.5f,
                    pillWidth, pillHeight, pillHeight * 0.5f, labelColor(textColor, jump.press)));
        }

        TextRenderer fallback = textRenderer != null ? textRenderer : TextRenderer.get();
        TextRenderer font = BuiltinFontCatalog.ONEST_MEDIUM.renderer(fallback);
        drawLabels(font, false, key * (8.5f / 22f), key, textColor);
        drawLabels(font, true, key * (7f / 22f), key, textColor);
    }

    private void drawLabels(TextRenderer font, boolean mouseRow, float size, float key, int textColor) {
        font.beginSize(size);
        for (KeyVisual cell : cells) {
            if (!cell.visible || cell.label == null || mouseRow != (cell == attack || cell == use)) continue;
            float maxWidth = Math.max(1f, cell.drawW - key * (6f / 22f));
            double measured = font.getWidth(cell.label, false);
            cell.fittedSize = measured > maxWidth ? (float) (size * maxWidth / measured) : size;
            if (cell.fittedSize == size) renderLabel(font, cell, textColor);
        }
        font.end();
        for (KeyVisual cell : cells) {
            if (!cell.visible || cell.label == null || mouseRow != (cell == attack || cell == use)
                    || cell.fittedSize == size) continue;
            font.beginSize(cell.fittedSize);
            renderLabel(font, cell, textColor);
            font.end();
        }
    }

    private void renderLabel(TextRenderer font, KeyVisual cell, int textColor) {
        int argb = labelColor(textColor, cell.press);
        glyphColor.a = (argb >>> 24) & 255;
        glyphColor.r = (argb >>> 16) & 255;
        glyphColor.g = (argb >>> 8) & 255;
        glyphColor.b = argb & 255;
        font.render(cell.label, cell.drawX + (cell.drawW - font.getWidth(cell.label, false)) * 0.5,
                cell.drawY + (cell.drawH - font.getHeight(false)) * 0.5, glyphColor, false);
    }

    private static int labelColor(int color, float press) {
        return HudRenderUtil.setAlpha(color, Math.round((color >>> 24) * (0.72f + 0.28f * press)));
    }

    private void drawCell(UiDrawContext renderer, KeyVisual cell,
                          int backgroundStart, int backgroundEnd,
                          HudRenderUtil.ThemeGradient accent, float radius, float angle,
                          boolean gradientEnabled, float strength, float key, float phase, String style) {
        float s = key / 22f;
        float p = ScalarInterpolation.clampUnitIeee(cell.press);
        float kick = cell.pressAge < 0.34f
                ? (float) Math.sin(Math.PI * ScalarInterpolation.clampUnitIeee(cell.pressAge / 0.34f))
                    * (float) Math.exp(-cell.pressAge * 9f) : 0f;
        float indent = KeyStrokesState.inset(key, p);
        cell.drawX = cell.x + indent;
        cell.drawY = cell.y + indent;
        cell.drawW = cell.w - 2f * indent;
        cell.drawH = cell.h - 2f * indent;
        float r = Math.min(radius, Math.min(cell.drawW, cell.drawH) * 0.5f);
        float active = ScalarInterpolation.clampUnitIeee(p * strength);
        int start = HudRenderUtil.mixRgb(backgroundStart, accent.start(), active);
        int end = HudRenderUtil.mixRgb(backgroundEnd, accent.end(), active);

        if (PULSE.equals(style) && p > 0.035f && strength > 0.01f) {
            int glowAlpha = Math.round(96f * p * strength);
            renderer.submit(UiGlowComponent.roundedRectSoftShadowGradient(cell.drawX, cell.drawY, cell.drawW, cell.drawH,
                    r, 3.2f * s, 0.045f,
                    HudRenderUtil.setAlpha(accent.start(), glowAlpha),
                    HudRenderUtil.setAlpha(accent.end(), glowAlpha), accent.angleDeg()));
        }
        if (blur.get()) {
            renderer.submit(UiBlurComponent.blurRect(cell.drawX, cell.drawY, cell.drawW, cell.drawH,
                    r,
                    hud.getBlurRadius(), 1f, blurAlpha.get() / 255f, 0xFFFFFF));
        }
        if (gradientEnabled || (active > 0f && accent.start() != accent.end())) {
            renderer.submit(UiBoxComponent.roundedRectGradient(cell.drawX, cell.drawY, cell.drawW, cell.drawH,
                    r, 0.7f * s, start, end, ScalarInterpolation.lerpClampedNativePrecision(angle, accent.angleDeg(), active)));
        } else {
            renderer.submit(UiBoxComponent.roundedRect(cell.drawX, cell.drawY, cell.drawW, cell.drawH,
                    r, 0.7f * s, start));
        }

        int idleStroke = HudRenderUtil.setAlpha(0xFFFFFFFF, Math.round(26f * bgAlpha.get() / 255f));
        int strokeStart = HudRenderUtil.mixColor(idleStroke, HudRenderUtil.setAlpha(accent.start(), 150), active);
        int strokeEnd = HudRenderUtil.mixColor(idleStroke, HudRenderUtil.setAlpha(accent.end(), 150), active);
        renderer.submit(UiBoxComponent.roundedRectStrokeGradient(cell.drawX, cell.drawY, cell.drawW, cell.drawH,
                r, 0.5f * s, strokeStart, strokeEnd, accent.angleDeg()));

        if (MINIMAL.equals(style) || strength <= 0.005f) return;
        float outline = Math.max(p, kick * 0.75f);
        if (RIPPLE.equals(style)) {
            if (outline > 0.025f) {
                drawStroke(renderer, cell, r, 1.05f * s,
                        accent, Math.round(130f * outline * strength), accent.angleDeg());
            }
            float progress = ScalarInterpolation.clampUnitIeee(cell.pressAge / 0.43f);
            if (progress < 1f && strength > 0.01f) {
                float inset = (1f - Easing.OUT_CUBIC.applyClampedIeee(progress)) * Math.min(cell.w, cell.h) * 0.28f;
                float rw = cell.drawW - inset * 2f;
                float rh = cell.drawH - inset * 2f;
                if (rw > 2f * s && rh > 2f * s) {
                    int a = Math.round(150f * (1f - progress) * (1f - progress) * strength);
                    renderer.submit(UiBoxComponent.roundedRectStrokeGradient(cell.drawX + inset, cell.drawY + inset, rw, rh,
                            Math.max(0f, r - inset * 0.7f), 1.1f * s,
                            HudRenderUtil.setAlpha(accent.start(), a),
                            HudRenderUtil.setAlpha(accent.end(), a), accent.angleDeg()));
                }
            }
        } else if (ORBIT.equals(style)) {
            if (outline > 0.025f) {
                drawStroke(renderer, cell, r, 1.3f * s, accent,
                        Math.round(210f * outline * strength), phase);
            }
        } else if (outline > 0.025f) {
            float extra = Math.min(indent, kick * 1.5f * s * strength);
            int a = Math.round((125f * p + 110f * kick) * strength);
            renderer.submit(UiBoxComponent.roundedRectStrokeGradient(cell.drawX - extra, cell.drawY - extra,
                    cell.drawW + extra * 2f, cell.drawH + extra * 2f,
                    r + extra, (0.9f + 0.35f * kick) * s,
                    HudRenderUtil.setAlpha(accent.start(), a),
                    HudRenderUtil.setAlpha(accent.end(), a), accent.angleDeg()));
        }
    }

    private static void drawStroke(UiDrawContext renderer, KeyVisual cell, float radius, float thickness,
                                   HudRenderUtil.ThemeGradient accent, int alpha, float angle) {
        renderer.submit(UiBoxComponent.roundedRectStrokeGradient(cell.drawX, cell.drawY, cell.drawW, cell.drawH,
                radius, thickness,
                HudRenderUtil.setAlpha(accent.start(), alpha),
                HudRenderUtil.setAlpha(accent.end(), alpha), angle));
    }

    private static String bindingLabel(KeyMapping binding) {
        String name = binding.saveString();
        if (binding.isUnbound()) return "?";
        if ("key.mouse.left".equals(name)) return "LMB";
        if ("key.mouse.right".equals(name)) return "RMB";
        if ("key.mouse.middle".equals(name)) return "MMB";
        if (name.startsWith("key.keyboard.")) {
            return name.substring("key.keyboard.".length()).replace('.', ' ').toUpperCase(Locale.ROOT);
        }
        if (name.startsWith("key.mouse.")) {
            return "M " + name.substring("key.mouse.".length()).toUpperCase(Locale.ROOT);
        }
        return binding.getTranslatedKeyMessage().getString().toUpperCase(Locale.ROOT);
    }

    private static final class KeyVisual {
        private final KeyStrokesState.Press animation = new KeyStrokesState.Press();
        private KeyMapping binding;
        private String boundKey;
        private String label;
        private boolean visible;
        private float press;
        private float pressAge = 1f;
        private float fittedSize;
        private float x, y, w, h;
        private float drawX, drawY, drawW, drawH;

        private void advance(KeyMapping key, boolean gameplay, long now, float speed) {
            binding = key;
            String nextKey = key.saveString();
            if (!nextKey.equals(boundKey)) {
                boundKey = nextKey;
                animation.reset();
            }
            press = animation.update(gameplay && key.isDown(), now, speed);
            pressAge = animation.pressAge(now, speed);
        }

        private void place(float x, float y, float w, float h, boolean visible) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.visible = visible;
        }
    }
}
