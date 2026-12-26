/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.mainmenu;

import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.theme.Theme;
import combatant.client.features.theme.Themes;
import combatant.client.input.minecraft.MinecraftInputAdapter;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlowComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.util.proxy.ProxyBackend;
import combatant.client.util.proxy.ProxyEntry;
import combatant.client.util.proxy.ProxyType;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.text.SingleLineTextInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public final class CombatantProxyManagerScreen extends Screen {
    private static final float SCALE = 2.28f;
    private static final float TEXT_SCALE = 1.30f;
    private static final float PANEL_W = 184f * SCALE;
    private static final float PANEL_H = 184f * SCALE;
    private static final float PANEL_R = 6f * SCALE;
    private static final float FIELD_H = 14f * SCALE;
    private static final float BUTTON_H = 16f * SCALE;
    private static final float GAP = 5f * SCALE;
    private static final float TITLE_FONT = 0.84f * TEXT_SCALE;
    private static final float LABEL_FONT = 0.55f * TEXT_SCALE;
    private static final float FIELD_FONT = 0.60f * TEXT_SCALE;
    private static final float BUTTON_FONT = 0.58f * TEXT_SCALE;
    private static final int FIELD_COUNT = 3;

    private final Screen parent;
    private final String[] values = {"", "", ""};
    private final SingleLineTextInput[] editors = {
            new SingleLineTextInput(96, cp -> cp >= 32 && cp <= 126),
            new SingleLineTextInput(64, cp -> cp >= 32 && cp <= 126),
            new SingleLineTextInput(64, cp -> cp >= 32 && cp <= 126)
    };
    private final float[] fieldHover = new float[FIELD_COUNT];
    private final float[] fieldFocus = new float[FIELD_COUNT];
    private Field focusedField;
    private ProxyType type = ProxyType.SOCKS5;
    private boolean enabled;
    private String status = "";
    private float fixedWidth;
    private float fixedHeight;
    private float openAnim;
    private float enableHover;
    private float enablePress;
    private float socks4Hover;
    private float socks5Hover;
    private float socks4Press;
    private float socks5Press;
    private float saveHover;
    private float savePress;
    private float clearHover;
    private float clearPress;
    private float backHover;
    private float backPress;
    private TextRenderer titleRenderer;
    private TextRenderer bodyRenderer;

    public CombatantProxyManagerScreen(Screen parent) {
        super(Component.translatable("screen.combatant.proxy_manager.title"));
        this.parent = parent;
    }

    private static float animate(float current, float target, float dt, float speed) {
        float next = ScalarInterpolation.stepByRateIeee(current, target, dt, speed);
        return ScalarInterpolation.snapWithinIeee(next, target, 0.001f);
    }

    private static boolean inside(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static int withAlpha(int rgb, int alpha) {
        return (rgb & 0x00FFFFFF) | (Math.clamp(alpha, 0, 255) << 24);
    }

    private static String tr(String key, Object... args) {
        return I18n.get(key, args);
    }

    @Override
    protected void init() {
        titleRenderer = BuiltinFontCatalog.ONEST_BOLD.renderer(TextRenderer.get());
        bodyRenderer = BuiltinFontCatalog.ONEST_MEDIUM.renderer(titleRenderer);
        loadProxy();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        updateUiMetrics();
        float fx = toFixedX(mouseX);
        float fy = toFixedY(mouseY);
        updateAnimations(fx, fy);

        ViewportContext.beginUnscaledLogical(context);
        CombatantRenderSystem.ui().drawContext().beginLayer();
        try {
            MainMenuBackdrop.GridLayout backdropGrid = MainMenuBackdrop.layout(fixedWidth, fixedHeight);
            MainMenuBackdrop.render(fixedWidth, fixedHeight, 1f, fx, fy, backdropGrid, null);
            renderDimmer();
            renderPanel(fx, fy);
        } finally {
            CombatantRenderSystem.ui().drawContext().endLayer();
            ViewportContext.end(context);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context) {
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() != combatant.client.input.InputKeys.MOUSE_LEFT) return true;
        return handleClick(toFixedX((float) click.x()), toFixedY((float) click.y()));
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        SingleLineTextInput.mouseMoved(toFixedX((float) mouseX));
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (click.button() == combatant.client.input.InputKeys.MOUSE_LEFT) SingleLineTextInput.mouseReleased();
        return super.mouseReleased(click);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (focusedField != null) {
            int key = input.key();
            if (editors[focusedField.index].keyPressed(
                    MinecraftInputAdapter.key(input), MinecraftInputAdapter.modifiers(input))) {
                values[focusedField.index] = editors[focusedField.index].text();
                return true;
            }
            if (key == 258) {
                focusedField = focusedField.next();
                return true;
            }
            if (key == combatant.client.input.InputKeys.ENTER || key == combatant.client.input.InputKeys.KP_ENTER) {
                saveProxy();
                return true;
            }
            if (key == combatant.client.input.InputKeys.ESCAPE) {
                editors[focusedField.index].unfocus();
                focusedField = null;
                return true;
            }
            return true;
        }

        if (input.key() == combatant.client.input.InputKeys.ESCAPE) {
            closeToParent();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (focusedField == null) return super.charTyped(input);
        int cp = input.codepoint();
        if (cp < 32 || cp > 126) return true;
        int index = focusedField.index;
        if (cp <= Character.MAX_VALUE) editors[index].type((char) cp);
        values[index] = editors[index].text();
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    private void renderPanel(float mouseX, float mouseY) {
        Bounds b = bounds();
        float open = Easing.OUT_CUBIC.applyClampedIeee(openAnim);
        PanelColors c = colors(open);

        CombatantRenderSystem.ui().drawContext().submit(UiBlurComponent.blurRect(b.x, b.y, PANEL_W, PANEL_H, PANEL_R, 15f, 1.0f, 0.30f, 0xFFFFFF));
        CombatantRenderSystem.ui().drawContext().submit(UiGlowComponent.roundedRectSoftShadow(b.x, b.y, PANEL_W, PANEL_H, PANEL_R, 12f * SCALE, 0.022f + open * 0.012f, c.shadow));
        CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectGradientQuad(b.x, b.y, PANEL_W, PANEL_H, PANEL_R, 1f, c.bgTopLeft, c.bgTopRight, c.bgBottomRight, c.bgBottomLeft));
        CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectMaskedQuad(b.x, b.y, PANEL_W, 22f * SCALE, b.x, b.y, PANEL_W, PANEL_H, PANEL_R, 1f,
                c.headerTopLeft, c.headerTopRight, c.headerBottomRight, c.headerBottomLeft));
        CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectStrokeGradient(b.x, b.y, PANEL_W, PANEL_H, PANEL_R, 1f, 1f, HudRenderUtil.mixColor(c.stroke, 0xFFFFFFFF, 0.04f), c.stroke, 90f));

        drawCentered(titleRenderer, tr("screen.combatant.proxy_manager.header"), b.x + PANEL_W * 0.5f, b.y + 7f * SCALE, TITLE_FONT, c.title);

        float innerX = b.x + 8f * SCALE;
        float innerW = PANEL_W - 16f * SCALE;
        float rowY = b.y + 28f * SCALE;
        renderToggle(innerX, rowY, 66f * SCALE, 13f * SCALE, tr(enabled ? "screen.combatant.proxy_manager.enabled" : "screen.combatant.proxy_manager.disabled"), enabled, enableHover, enablePress, c);
        renderTypeToggle(innerX + 72f * SCALE, rowY, innerW - 72f * SCALE, 13f * SCALE, c);

        float fieldY = b.y + 53f * SCALE;
        renderField(Field.ADDRESS, tr("screen.combatant.proxy_manager.address"), tr("screen.combatant.proxy_manager.placeholder.address"), innerX, fieldY, innerW, c);
        renderField(Field.USERNAME, tr("screen.combatant.proxy_manager.username"), tr("screen.combatant.proxy_manager.placeholder.optional"), innerX, fieldY + 27f * SCALE, innerW, c);
        renderField(Field.PASSWORD, tr("screen.combatant.proxy_manager.password"), tr("screen.combatant.proxy_manager.placeholder.optional"), innerX, fieldY + 54f * SCALE, innerW, c);

        float buttonY = b.y + PANEL_H - 26f * SCALE;
        float third = (innerW - GAP * 2f) / 3f;
        renderAction(innerX, buttonY, third, BUTTON_H, tr("screen.combatant.proxy_manager.save"), false, saveHover, savePress, c);
        renderAction(innerX + third + GAP, buttonY, third, BUTTON_H, tr("screen.combatant.proxy_manager.clear"), true, clearHover, clearPress, c);
        renderAction(innerX + (third + GAP) * 2f, buttonY, third, BUTTON_H, tr("screen.combatant.proxy_manager.back"), false, backHover, backPress, c);

        String info = status.isBlank() ? currentSummary() : status;
        draw(bodyRenderer, ellipsize(info, FIELD_FONT, innerW), innerX, b.y + PANEL_H - 42f * SCALE, FIELD_FONT, c.muted);
    }

    private void renderField(Field field, String label, String placeholder, float x, float y, float w, PanelColors c) {
        int i = field.index;
        draw(bodyRenderer, label, x, y, LABEL_FONT, c.label);
        float fy = y + 9f * SCALE;
        boolean focused = focusedField == field;
        float hoverAnim = Easing.OUT_CUBIC.applyClampedIeee(fieldHover[i]);
        float focusAnim = Easing.OUT_CUBIC.applyClampedIeee(fieldFocus[i]);
        int fillTop = HudRenderUtil.mixColor(withAlpha(c.surface, 188), withAlpha(c.surfaceHover, 208), hoverAnim * 0.45f + focusAnim * 0.16f);
        int fillBottom = HudRenderUtil.mixColor(withAlpha(c.surface, 176), withAlpha(c.shadow, 196), 0.18f);
        int stroke = focused ? HudRenderUtil.mixColor(c.strokeSoft, c.accentSoft, 0.55f) : HudRenderUtil.mixColor(c.stroke, c.strokeSoft, hoverAnim * 0.72f);
        CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectGradientQuad(x, fy, w, FIELD_H, 3f * SCALE, 1f, fillTop, fillTop, fillBottom, fillBottom));
        CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectStrokeGradient(x, fy, w, FIELD_H, 3f * SCALE, 1f, 0.5f, HudRenderUtil.mixColor(stroke, 0xFFFFFFFF, 0.04f), stroke, 90f));
        if (focusAnim > 0.01f) {
            CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectGradientQuad(x + 1.2f * SCALE, fy + FIELD_H - 1.6f * SCALE, w - 2.4f * SCALE, 1.1f * SCALE, 0.6f * SCALE, 1f,
                    withAlpha(c.accentSoft, Math.round(48f * focusAnim)), withAlpha(c.accent, Math.round(28f * focusAnim)),
                    withAlpha(c.accent, Math.round(28f * focusAnim)), withAlpha(c.accentSoft, Math.round(48f * focusAnim))));
        }

        if (editors[i].text().isEmpty() && !focused) {
            draw(bodyRenderer, ellipsize(placeholder, FIELD_FONT, w - 8f * SCALE),
                    x + 4f * SCALE, fy + 4.3f * SCALE, FIELD_FONT, c.mutedLabel);
        } else {
            editors[i].render(x + 4f * SCALE, fy + 4.3f * SCALE, w - 8f * SCALE, FIELD_H,
                    bodyRenderer, FIELD_FONT, c.title, withAlpha(c.accentSoft, 110), focused, field == Field.PASSWORD);
        }
    }

    private void renderTypeToggle(float x, float y, float w, float h, PanelColors c) {
        float gap = 2f * SCALE;
        float itemW = (w - gap) * 0.5f;
        renderChoice(x, y, itemW, h, "SOCKS5", type == ProxyType.SOCKS5, socks5Hover, socks5Press, c);
        renderChoice(x + itemW + gap, y, itemW, h, "SOCKS4", type == ProxyType.SOCKS4, socks4Hover, socks4Press, c);
    }

    private void renderToggle(float x, float y, float w, float h, String label, boolean selected, float hover, float press, PanelColors c) {
        renderChoice(x, y, w, h, label, selected, hover, press, c);
    }

    private void renderChoice(float x, float y, float w, float h, String label, boolean selected, float hover, float press, PanelColors c) {
        float hoverAnim = Easing.OUT_CUBIC.applyClampedIeee(hover);
        float pressAnim = Easing.OUT_CUBIC.applyClampedIeee(press);
        float active = selected ? 1f : 0f;
        int fillTop = HudRenderUtil.mixColor(withAlpha(c.surface, 170), withAlpha(c.surfaceHover, 210), hoverAnim * 0.42f + active * 0.38f + pressAnim * 0.10f);
        int fillBottom = HudRenderUtil.mixColor(withAlpha(c.surface, 158), withAlpha(c.accentSoft, 210), active * 0.24f + hoverAnim * 0.16f);
        int stroke = HudRenderUtil.mixColor(c.stroke, selected ? c.accentSoft : c.strokeSoft, active * 0.70f + hoverAnim * 0.30f + pressAnim * 0.10f);
        int text = selected ? HudRenderUtil.mixColor(c.title, c.accent, 0.28f) : HudRenderUtil.mixColor(c.muted, c.title, hoverAnim * 0.35f);
        CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectGradientQuad(x, y, w, h, 3f * SCALE, 1f, fillTop, fillTop, fillBottom, fillBottom));
        CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectStrokeGradient(x, y, w, h, 3f * SCALE, 1f, 0.5f, HudRenderUtil.mixColor(stroke, 0xFFFFFFFF, 0.04f), stroke, 90f));
        drawCentered(bodyRenderer, label, x + w * 0.5f, y + 4.1f * SCALE - pressAnim * 0.35f * SCALE, BUTTON_FONT, text);
    }

    private void renderAction(float x, float y, float w, float h, String label, boolean destructive, float hover, float press, PanelColors c) {
        float hoverAnim = Easing.OUT_CUBIC.applyClampedIeee(hover);
        float pressAnim = Easing.OUT_CUBIC.applyClampedIeee(press);
        int fillTop;
        int fillBottom;
        int stroke;
        int text;
        if (destructive) {
            fillTop = HudRenderUtil.mixColor(withAlpha(0x1A1416, 170), withAlpha(0x4B2224, 212), 0.25f + hoverAnim * 0.45f + pressAnim * 0.12f);
            fillBottom = HudRenderUtil.mixColor(withAlpha(0x120E10, 165), withAlpha(0x261012, 220), 0.20f + hoverAnim * 0.40f + pressAnim * 0.10f);
            stroke = HudRenderUtil.mixColor(withAlpha(0x352A2A, 215), withAlpha(0x8C5054, 235), 0.22f + hoverAnim * 0.58f + pressAnim * 0.12f);
            text = HudRenderUtil.mixColor(withAlpha(0xD0A0A0, 255), withAlpha(0xFFB2B2, 255), 0.24f + hoverAnim * 0.56f + pressAnim * 0.08f);
        } else {
            fillTop = HudRenderUtil.mixColor(withAlpha(c.surface, 176), withAlpha(c.accentSoft, 212), 0.20f + hoverAnim * 0.44f + pressAnim * 0.10f);
            fillBottom = HudRenderUtil.mixColor(withAlpha(c.surface, 166), withAlpha(c.accentSoft, 220), 0.12f + hoverAnim * 0.34f + pressAnim * 0.08f);
            stroke = HudRenderUtil.mixColor(c.stroke, withAlpha(c.strokeSoft, 228), 0.18f + hoverAnim * 0.50f + pressAnim * 0.10f);
            text = HudRenderUtil.mixColor(withAlpha(c.label, 255), withAlpha(c.title, 255), 0.18f + hoverAnim * 0.38f + pressAnim * 0.08f);
        }
        CombatantRenderSystem.ui().drawContext().submit(UiGlowComponent.roundedRectSoftShadow(x, y, w, h, 3f * SCALE, 7f * SCALE, 0.018f + hoverAnim * 0.015f, c.shadow));
        CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectGradientQuad(x, y, w, h, 3f * SCALE, 1f, fillTop, fillTop, fillBottom, fillBottom));
        CombatantRenderSystem.ui().drawContext().submit(UiBoxComponent.roundedRectStrokeGradient(x, y, w, h, 3f * SCALE, 1f, 0.5f, HudRenderUtil.mixColor(stroke, 0xFFFFFFFF, 0.04f), stroke, 90f));
        drawCentered(bodyRenderer, label, x + w * 0.5f, y + 5f * SCALE - (hoverAnim * 0.65f + pressAnim * 0.55f) * SCALE, BUTTON_FONT, text);
    }

    private boolean handleClick(float mouseX, float mouseY) {
        Bounds b = bounds();
        float innerX = b.x + 8f * SCALE;
        float innerW = PANEL_W - 16f * SCALE;
        float rowY = b.y + 28f * SCALE;
        focusedField = null;

        if (inside(mouseX, mouseY, innerX, rowY, 66f * SCALE, 13f * SCALE)) {
            enabled = !enabled;
            enablePress = 1f;
            status = enabled ? tr("screen.combatant.proxy_manager.status.enabled") : tr("screen.combatant.proxy_manager.status.disabled");
            return true;
        }

        float typeX = innerX + 72f * SCALE;
        float typeW = innerW - 72f * SCALE;
        float typeItemW = (typeW - 2f * SCALE) * 0.5f;
        if (inside(mouseX, mouseY, typeX, rowY, typeItemW, 13f * SCALE)) {
            type = ProxyType.SOCKS5;
            socks5Press = 1f;
            return true;
        }
        if (inside(mouseX, mouseY, typeX + typeItemW + 2f * SCALE, rowY, typeItemW, 13f * SCALE)) {
            type = ProxyType.SOCKS4;
            socks4Press = 1f;
            return true;
        }

        float fieldY = b.y + 53f * SCALE;
        for (Field field : Field.values()) {
            float y = fieldY + field.index * 27f * SCALE + 9f * SCALE;
            if (inside(mouseX, mouseY, innerX, y, innerW, FIELD_H)) {
                focusedField = field;
                editors[field.index].layout(innerX + 4f * SCALE, innerW - 8f * SCALE, bodyRenderer,
                        FIELD_FONT, field == Field.PASSWORD);
                editors[field.index].beginDrag(mouseX, false);
                return true;
            }
        }

        float buttonY = b.y + PANEL_H - 26f * SCALE;
        float third = (innerW - GAP * 2f) / 3f;
        if (inside(mouseX, mouseY, innerX, buttonY, third, BUTTON_H)) {
            savePress = 1f;
            saveProxy();
            return true;
        }
        if (inside(mouseX, mouseY, innerX + third + GAP, buttonY, third, BUTTON_H)) {
            clearPress = 1f;
            clearProxy();
            return true;
        }
        if (inside(mouseX, mouseY, innerX + (third + GAP) * 2f, buttonY, third, BUTTON_H)) {
            backPress = 1f;
            closeToParent();
            return true;
        }
        return true;
    }

    private void loadProxy() {
        ProxyEntry proxy = ProxyBackend.getDefaultProxy();
        type = proxy.type();
        values[Field.ADDRESS.index] = proxy.ipPort();
        values[Field.USERNAME.index] = proxy.username();
        values[Field.PASSWORD.index] = proxy.password();
        for (int i = 0; i < values.length; i++) {
            editors[i].setText(values[i]);
            editors[i].moveToEnd();
        }
        enabled = ProxyBackend.isEnabled();
        status = "";
    }

    private void saveProxy() {
        String address = values[Field.ADDRESS.index].trim();
        if (!address.isEmpty() && !ProxyEntry.isValidIpPort(address)) {
            status = tr("screen.combatant.proxy_manager.status.invalid_address");
            return;
        }
        if (address.isEmpty()) {
            enabled = false;
        }
        ProxyEntry entry = address.isEmpty()
                ? ProxyEntry.empty()
                : new ProxyEntry(type, address, values[Field.USERNAME.index], values[Field.PASSWORD.index]);
        ProxyBackend.setDefaultProxy(entry);
        ProxyBackend.setEnabled(enabled);
        status = address.isEmpty()
                ? tr("screen.combatant.proxy_manager.status.cleared")
                : tr("screen.combatant.proxy_manager.status.saved", type.name());
    }

    private void clearProxy() {
        values[0] = "";
        values[1] = "";
        values[2] = "";
        for (SingleLineTextInput editor : editors) editor.clear();
        enabled = false;
        type = ProxyType.SOCKS5;
        focusedField = null;
        ProxyBackend.setDefaultProxy(ProxyEntry.empty());
        ProxyBackend.setEnabled(false);
        status = tr("screen.combatant.proxy_manager.status.cleared");
    }

    private String currentSummary() {
        if (!enabled) return tr("screen.combatant.proxy_manager.status.disabled");
        String address = values[Field.ADDRESS.index].trim();
        if (address.isEmpty()) return tr("screen.combatant.proxy_manager.status.enabled_no_address");
        return type.name() + " " + address;
    }

    private void updateAnimations(float mouseX, float mouseY) {
        float dt = FastFps.frameTiming().frameDeltaSeconds();
        openAnim = animate(openAnim, 1f, dt, 7f);
        Bounds b = bounds();
        float innerX = b.x + 8f * SCALE;
        float innerW = PANEL_W - 16f * SCALE;
        float rowY = b.y + 28f * SCALE;
        enableHover = animate(enableHover, inside(mouseX, mouseY, innerX, rowY, 66f * SCALE, 13f * SCALE) ? 1f : 0f, dt, 11f);
        enablePress = animate(enablePress, 0f, dt, 8f);

        float typeX = innerX + 72f * SCALE;
        float typeW = innerW - 72f * SCALE;
        float itemW = (typeW - 2f * SCALE) * 0.5f;
        socks5Hover = animate(socks5Hover, inside(mouseX, mouseY, typeX, rowY, itemW, 13f * SCALE) ? 1f : 0f, dt, 11f);
        socks4Hover = animate(socks4Hover, inside(mouseX, mouseY, typeX + itemW + 2f * SCALE, rowY, itemW, 13f * SCALE) ? 1f : 0f, dt, 11f);
        socks5Press = animate(socks5Press, 0f, dt, 8f);
        socks4Press = animate(socks4Press, 0f, dt, 8f);

        float fieldY = b.y + 53f * SCALE;
        for (Field field : Field.values()) {
            float y = fieldY + field.index * 27f * SCALE + 9f * SCALE;
            fieldHover[field.index] = animate(fieldHover[field.index], inside(mouseX, mouseY, innerX, y, innerW, FIELD_H) ? 1f : 0f, dt, 11f);
            fieldFocus[field.index] = animate(fieldFocus[field.index], focusedField == field ? 1f : 0f, dt, 10f);
        }

        float buttonY = b.y + PANEL_H - 26f * SCALE;
        float third = (innerW - GAP * 2f) / 3f;
        saveHover = animate(saveHover, inside(mouseX, mouseY, innerX, buttonY, third, BUTTON_H) ? 1f : 0f, dt, 11f);
        clearHover = animate(clearHover, inside(mouseX, mouseY, innerX + third + GAP, buttonY, third, BUTTON_H) ? 1f : 0f, dt, 11f);
        backHover = animate(backHover, inside(mouseX, mouseY, innerX + (third + GAP) * 2f, buttonY, third, BUTTON_H) ? 1f : 0f, dt, 11f);
        savePress = animate(savePress, 0f, dt, 8f);
        clearPress = animate(clearPress, 0f, dt, 8f);
        backPress = animate(backPress, 0f, dt, 8f);
    }

    private PanelColors colors(float alpha) {
        int titleAlpha = Math.round(alpha * 255f);
        int labelAlpha = Math.round(alpha * 155f);
        Themes.Theme t = Theme.theme();
        int bg = t != null ? t.windowBg() : 0xFF0D0F14;
        int header = t != null ? t.windowHeader() : 0xFF14171F;
        int surface = t != null ? t.surface() : 0xFF1A1D24;
        int surfaceHover = t != null ? t.surfaceHover() : 0xFF1A1F28;
        int stroke = t != null ? t.windowStroke() : 0xFF252A36;
        int strokeSoft = t != null ? t.strokeSoft() : 0xFF3A4A5A;
        int text = t != null ? t.textPrimary() : 0xFFFFFFFF;
        int muted = t != null ? t.textMuted() : 0xFF808890;
        int accent = t != null ? t.accent() : 0xFFFFD700;
        int accentSoft = t != null ? t.accentSoft() : accent;
        int bgBase = HudRenderUtil.mixColor(bg, 0xFF000000, 0.30f);
        int bgLight = HudRenderUtil.mixColor(bg, surface, 0.18f);
        int bgDark = HudRenderUtil.mixColor(bg, 0xFF000000, 0.55f);
        int headerBase = HudRenderUtil.mixColor(header, 0xFF000000, 0.12f);
        int headerLight = HudRenderUtil.mixColor(header, surface, 0.30f);
        int headerDark = HudRenderUtil.mixColor(header, 0xFF000000, 0.30f);
        int shadow = HudRenderUtil.mixColor(bg, 0xFF000000, 0.80f);
        return new PanelColors(
                withAlpha(bgBase, Math.round(alpha * 120f)),
                withAlpha(bgLight, Math.round(alpha * 120f)),
                withAlpha(bgBase, Math.round(alpha * 120f)),
                withAlpha(bgDark, Math.round(alpha * 120f)),
                withAlpha(headerBase, Math.round(alpha * 150f)),
                withAlpha(headerLight, Math.round(alpha * 150f)),
                withAlpha(headerBase, Math.round(alpha * 150f)),
                withAlpha(headerDark, Math.round(alpha * 150f)),
                withAlpha(stroke, Math.round(alpha * 100f)),
                withAlpha(strokeSoft, Math.round(alpha * 150f)),
                withAlpha(shadow, Math.round(alpha * 80f)),
                withAlpha(text, titleAlpha),
                withAlpha(text, labelAlpha),
                withAlpha(HudRenderUtil.mixColor(muted, text, 0.22f), titleAlpha),
                withAlpha(muted, Math.max(labelAlpha, Math.round(alpha * 190f))),
                withAlpha(surface, Math.round(alpha * 160f)),
                withAlpha(surfaceHover, Math.round(alpha * 200f)),
                withAlpha(accent, titleAlpha),
                withAlpha(accentSoft, Math.round(alpha * 180f))
        );
    }

    private void renderDimmer() {
        Themes.Theme t = Theme.theme();
        int soft = withAlpha(HudRenderUtil.mixColor(t.windowBg(), 0xFF000000, 0.46f), 140);
        int deep = withAlpha(HudRenderUtil.mixColor(t.windowBg(), 0xFF000000, 0.68f), 180);
        CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(0, 0, fixedWidth, fixedHeight, soft, soft, deep, deep));
    }

    private void updateUiMetrics() {
        Minecraft mc = minecraft;
        if (mc == null) {
            fixedWidth = width;
            fixedHeight = height;
            return;
        }
        int fbw = mc.getWindow().getWidth();
        int fbh = mc.getWindow().getHeight();
        fixedWidth = Math.max(1f, HudScale.virtualWidth(fbw, fbh));
        fixedHeight = Math.max(1f, HudScale.virtualHeight(fbw, fbh));
    }

    private float toFixedX(float screenX) {
        Minecraft mc = minecraft;
        if (mc == null) return screenX;
        float hudScale = HudScale.scale(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        if (hudScale <= 0f) return screenX;
        return screenX * mc.getWindow().getGuiScale() / hudScale;
    }

    private float toFixedY(float screenY) {
        Minecraft mc = minecraft;
        if (mc == null) return screenY;
        float hudScale = HudScale.scale(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        if (hudScale <= 0f) return screenY;
        return screenY * mc.getWindow().getGuiScale() / hudScale;
    }

    private Bounds bounds() {
        return new Bounds(fixedWidth * 0.5f - PANEL_W * 0.5f, fixedHeight * 0.5f - PANEL_H * 0.5f);
    }

    private void closeToParent() {
        if (minecraft != null) ClientScreen.show(minecraft, parent);
    }

    private void draw(TextRenderer renderer, String text, float x, float y, float size, int argb) {
        if (renderer == null || text == null || text.isEmpty()) return;
        renderer.setAlpha(1.0);
        renderer.begin(size, false, false);
        renderer.render(text, x, y, new RenderColor(argb), false);
        renderer.end();
    }

    private void drawCentered(TextRenderer renderer, String text, float centerX, float y, float size, int argb) {
        draw(renderer, text, centerX - width(renderer, text, size) * 0.5f, y, size, argb);
    }

    private float width(TextRenderer renderer, String text, float size) {
        if (renderer == null || text == null) return 0f;
        renderer.begin(size, true, false);
        float w = (float) renderer.getWidth(text, false);
        renderer.end();
        return w;
    }

    private String ellipsize(String text, float size, float maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (width(bodyRenderer, text, size) <= maxWidth) return text;
        String out = text;
        while (out.length() > 3 && width(bodyRenderer, out + "...", size) > maxWidth) {
            out = out.substring(0, out.length() - 1);
        }
        return out + "...";
    }

    private enum Field {
        ADDRESS(0),
        USERNAME(1),
        PASSWORD(2);

        private final int index;

        Field(int index) {
            this.index = index;
        }

        private Field next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    private record Bounds(float x, float y) {
    }

    private record PanelColors(
            int bgTopLeft,
            int bgTopRight,
            int bgBottomRight,
            int bgBottomLeft,
            int headerTopLeft,
            int headerTopRight,
            int headerBottomRight,
            int headerBottomLeft,
            int stroke,
            int strokeSoft,
            int shadow,
            int title,
            int label,
            int muted,
            int mutedLabel,
            int surface,
            int surfaceHover,
            int accent,
            int accentSoft
    ) {
    }
}
