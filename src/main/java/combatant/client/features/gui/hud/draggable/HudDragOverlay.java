/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.features.gui.hud.draggable;

import combatant.client.features.gui.hud.HudAnchorX;
import combatant.client.features.gui.hud.HudAnchorY;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.WidgetAnchorSide;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiDragOverlayComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlassComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.LiquidGlassPreset;
import net.minecraft.client.resources.language.I18n;

final class HudDragOverlay {
    private static final float HINT_FONT_SIZE = 18.0f;
    private static final float READOUT_FONT_SIZE = 16.0f;
    private static final float HINT_PADDING_X = 8.0f;
    private static final float HINT_PADDING_Y = 4.0f;
    private static final RenderColor SCRATCH_COLOR = new RenderColor(0xFFFFFFFF);
    private float originX, originY, originWidth, originHeight;
    private float landingX, landingY, width, height;
    private float targetX, targetY;
    private float alpha;
    private float displayX, displayY;
    private DraggableHudElement root;
    private long lastUpdate;
    private boolean active;
    private String lastCancelRaw = "";
    private String lastResetRaw = "";
    private String lastNudgeRaw = "";
    private String cachedHintLine = "";
    private float cachedHintWidth = -1f;
    private TextRenderer cachedHintRenderer;
    private String cachedReadoutText = "";
    private int cachedReadoutX = Integer.MIN_VALUE;
    private int cachedReadoutY = Integer.MIN_VALUE;
    private String cachedReadoutAnchor = "";
    private float cachedReadoutWidth = -1f;
    private TextRenderer cachedReadoutRenderer;
    private String anchorLabel = "";

    void begin(DraggableHudElement widget) {
        root = widget;
        originX = landingX = targetX = widget.getX();
        originY = landingY = targetY = widget.getY();
        displayX = originX;
        displayY = originY;
        originWidth = width = widget.getWidth();
        originHeight = height = widget.getHeight();
        alpha = 0;
        active = true;
        anchorLabel = "";
        cachedReadoutWidth = -1f;
        lastUpdate = System.nanoTime();
    }

    void target(float x, float y, float width, float height) {
        target(x, y, width, height, "");
    }

    void target(float x, float y, float width, float height, String anchorLabel) {
        targetX = x;
        targetY = y;
        this.width = width;
        this.height = height;
        this.anchorLabel = anchorLabel != null ? anchorLabel : "";
    }

    void finish(float x, float y) {
        targetX = x;
        targetY = y;
        // Released tethers collapse into the committed or restored position.
        originX = x;
        originY = y;
        originWidth = width;
        originHeight = height;
        active = false;
    }

    void clear() {
        active = false;
        alpha = 0;
        lastUpdate = 0;
        root = null;
        anchorLabel = "";
    }

    DraggableHudElement root() {
        return root;
    }

    RenderWarp widgetTransform(DraggableHudElement widget) {
        advance();
        if (root == null) return RenderWarp.IDENTITY;
        float dx = displayX - root.getX(), dy = displayY - root.getY();
        if (dx == 0f && dy == 0f) return RenderWarp.IDENTITY;
        return RenderWarp.corners(widget.getX(), widget.getY(), Math.max(1, widget.getWidth()),
                Math.max(1, widget.getHeight()), dx, dy, dx, dy, dx, dy, dx, dy);
    }

    UiRect visualBounds(DraggableHudElement widget) {
        RenderWarp transform = widgetTransform(widget);
        return UiRect.of(transform.mapX(widget.getX(), widget.getY()), transform.mapY(widget.getX(), widget.getY()),
                widget.getWidth(), widget.getHeight());
    }

    private void advance() {
        if (lastUpdate == 0) return;
        long now = System.nanoTime();
        float dt = Math.clamp((now - lastUpdate) / 1_000_000_000f, 0, 0.05f);
        lastUpdate = now;
        landingX = approach(landingX, targetX, 0.1f, dt);
        landingY = approach(landingY, targetY, 0.1f, dt);
        alpha = approach(alpha, active ? 1 : 0, 0.04f, dt);
        if (!active) {
            if (root == null) {
                clear();
                return;
            }
            displayX = approach(displayX, root.getX(), 0.08f, dt);
            displayY = approach(displayY, root.getY(), 0.08f, dt);
            if (alpha <= 0.01f && Math.hypot(displayX - root.getX(), displayY - root.getY()) < 0.05) clear();
        }
    }

    void render(UiDrawContext renderer, TextRenderer fallback, int screenW, int screenH,
                float guideX, float guideY) {
        advance();
        if (alpha <= 0.01f) {
            return;
        }
        int color = white(alpha);
        dash(renderer, landingX - 1.5f, landingY - 1.5f, originX, originY, color);
        dash(renderer, landingX + width + 1.5f, landingY - 1.5f, originX + originWidth, originY, color);
        dash(renderer, landingX + width + 1.5f, landingY + height + 1.5f,
                originX + originWidth, originY + originHeight, color);
        dash(renderer, landingX - 1.5f, landingY + height + 1.5f, originX, originY + originHeight, color);
        ripple(renderer, landingX, landingY, width, height, alpha);
        if (active) {
            readout(renderer, fallback, screenW, screenH);
            hint(renderer, fallback, screenW, screenH);
        }
        if (Float.isFinite(guideX)) renderer.submit(UiDragOverlayComponent.line(guideX, 0, guideX, screenH, 1, false, color));
        if (Float.isFinite(guideY)) renderer.submit(UiDragOverlayComponent.line(0, guideY, screenW, guideY, 1, false, color));
    }

    static float approach(float value, float target, float speed, float dt) {
        return value + (target - value) * (1 - (float) Math.pow(1 - speed * 2, dt * 100));
    }

    static void ripple(UiDrawContext renderer, float x, float y, float width, float height, float alpha) {
        float phase = (System.currentTimeMillis() % 1000L) / 1000f;
        for (int i = 0; i < 3; i++) {
            float grow = 2.5f * i;
            float pulse = 0.5f + 0.5f * (float) Math.sin((phase - i / 3f) * Math.PI * 2);
            renderer.submit(UiDragOverlayComponent.outline(x - grow, y - grow, width + grow * 2,
                    height + grow * 2, 7 + grow, 1.2f, white(alpha * pulse)));
        }
    }

    static void link(UiDrawContext renderer, DraggableHudElement parent, float x, float y,
                     float width, float height, WidgetAnchorSide side, float alpha) {
        link(renderer, UiRect.of(parent.getX(), parent.getY(), parent.getWidth(), parent.getHeight()),
                UiRect.of(x, y, width, height), side, alpha);
    }

    static void link(UiDrawContext renderer, UiRect parent, UiRect child, WidgetAnchorSide side, float alpha) {
        float px = parent.x(), py = parent.y(), pw = parent.width(), ph = parent.height();
        float x = child.x(), y = child.y(), width = child.width(), height = child.height();
        float fromX = x + width * 0.5f, fromY = y + height * 0.5f;
        float toX = px + pw * 0.5f, toY = py + ph * 0.5f;
        switch (side) {
            case TOP -> { fromY = y + height; toY = py; }
            case BOTTOM -> { fromY = y; toY = py + ph; }
            case LEFT -> { fromX = x + width; toX = px; }
            case RIGHT -> { fromX = x; toX = px + pw; }
            case NONE -> { return; }
        }
        dash(renderer, fromX, fromY, toX, toY, white(alpha));
        renderer.submit(UiDragOverlayComponent.outline(px, py, pw, ph, 7, 1.2f, white(alpha * 0.55f)));
        renderer.submit(UiDragOverlayComponent.outline(x, y, width, height, 7, 1.2f, white(alpha * 0.55f)));
    }

    private static void dash(UiDrawContext renderer, float x1, float y1, float x2, float y2, int color) {
        renderer.submit(UiDragOverlayComponent.line(x1, y1, x2, y2, 1.5f, true, color));
    }

    private static int white(float alpha) {
        return Math.round(Math.clamp(alpha, 0, 1) * 255) << 24 | 0xFFFFFF;
    }

    static String formatAnchorSummary(HudAnchorX anchorX, HudAnchorY anchorY, boolean linked) {
        if (linked) return translate("hud.drag.anchor.linked", "Linked");
        String xLabel = switch (anchorX != null ? anchorX : HudAnchorX.FREE) {
            case LEFT -> translate("hud.drag.anchor.left", "Left");
            case CENTER -> translate("hud.drag.anchor.center", "Center");
            case RIGHT -> translate("hud.drag.anchor.right", "Right");
            case FREE -> translate("hud.drag.anchor.free", "Free");
        };
        String yLabel = switch (anchorY != null ? anchorY : HudAnchorY.FREE) {
            case TOP -> translate("hud.drag.anchor.top", "Top");
            case CENTER -> translate("hud.drag.anchor.center", "Center");
            case BOTTOM -> translate("hud.drag.anchor.bottom", "Bottom");
            case FREE -> translate("hud.drag.anchor.free", "Free");
        };
        return xLabel.equals(yLabel) ? xLabel : xLabel + "/" + yLabel;
    }

    static String formatReadout(int x, int y, String anchorSummary) {
        if (anchorSummary == null || anchorSummary.isEmpty()) return x + ", " + y;
        return x + ", " + y + " \u2022 " + anchorSummary;
    }

    private static String translate(String key, String fallback) {
        String value = I18n.get(key);
        return value == null || value.equals(key) ? fallback : value;
    }

    private void ensureHintText(TextRenderer text) {
        String cancel = translate("hud.drag.cancel_hint", "RMB — cancel dragging");
        String reset = translate("hud.drag.reset_hint", "R — reset position");
        String nudge = translate("hud.drag.nudge_hint", "Arrows — nudge (Shift \u00d710)");
        if (cachedHintLine.isEmpty()
                || !cancel.equals(lastCancelRaw)
                || !reset.equals(lastResetRaw)
                || !nudge.equals(lastNudgeRaw)) {
            lastCancelRaw = cancel;
            lastResetRaw = reset;
            lastNudgeRaw = nudge;
            cachedHintLine = cancel + "  \u2022  " + reset + "  \u2022  " + nudge;
            cachedHintWidth = -1f;
            cachedReadoutWidth = -1f;
        }
        if (cachedHintWidth < 0f || cachedHintRenderer != text) {
            cachedHintRenderer = text;
            cachedHintWidth = (float) text.getWidth(cachedHintLine, false);
        }
    }

    private void ensureReadoutText(TextRenderer text) {
        int rx = Math.round(targetX);
        int ry = Math.round(targetY);
        String anchor = anchorLabel != null ? anchorLabel : "";
        if (rx != cachedReadoutX || ry != cachedReadoutY || !anchor.equals(cachedReadoutAnchor)) {
            cachedReadoutX = rx;
            cachedReadoutY = ry;
            cachedReadoutAnchor = anchor;
            cachedReadoutText = formatReadout(rx, ry, anchor);
            cachedReadoutWidth = -1f;
        }
        if (cachedReadoutWidth < 0f || cachedReadoutRenderer != text) {
            cachedReadoutRenderer = text;
            cachedReadoutWidth = (float) text.getWidth(cachedReadoutText, false);
        }
    }

    private static void setScratchWhite(float alpha) {
        SCRATCH_COLOR.a = Math.round(Math.clamp(alpha, 0, 1) * 255);
        SCRATCH_COLOR.r = 255;
        SCRATCH_COLOR.g = 255;
        SCRATCH_COLOR.b = 255;
    }

    static UiRect readoutBounds(float left, float top, float width, float height,
                                float boxWidth, float boxHeight, int screenW, int screenH) {
        // The outer ripple extends five units past the widget.
        float gap = 12f, margin = 4f;
        float maxX = screenW - margin - boxWidth, maxY = screenH - margin - boxHeight;
        if (maxX < margin || maxY < margin) return null;
        float x = Math.clamp(left + (width - boxWidth) * 0.5f, margin, maxX);
        float y = top - gap - boxHeight;
        if (y < margin) y = top + height + gap;
        if (y > maxY) {
            y = Math.clamp(top + (height - boxHeight) * 0.5f, margin, maxY);
            x = left + width + gap;
            if (x > maxX) x = left - gap - boxWidth;
            if (x < margin) return null;
        }
        return UiRect.of(x, y, boxWidth, boxHeight);
    }

    private void readout(UiDrawContext renderer, TextRenderer fallback, int screenW, int screenH) {
        TextRenderer text = BuiltinFontCatalog.MONTSERRAT_MEDIUM.renderer(fallback != null ? fallback : TextRenderer.get());
        if (text == null) return;
        text.beginSize(READOUT_FONT_SIZE);
        try {
            ensureReadoutText(text);
            float boxWidth = cachedReadoutWidth + HINT_PADDING_X * 2;
            float boxHeight = (float) text.getHeight(false) + HINT_PADDING_Y * 2;
            UiRect box = readoutBounds(landingX, landingY, width, height, boxWidth, boxHeight, screenW, screenH);
            if (box == null) return;
            float x = box.x(), y = box.y();
            renderer.submit(UiGlassComponent.liquidGlassRect(x, y, boxWidth, boxHeight, 5,
                    0x10141C, alpha, LiquidGlassPreset.HUD_SURFACE_SMALL));
            renderer.submit(UiBoxComponent.roundedRect(x, y, boxWidth, boxHeight, 5f,
                    HudRenderUtil.setAlpha(0x10141C, Math.round(205f * alpha))));
            renderer.submit(UiDragOverlayComponent.outline(x, y, boxWidth, boxHeight, 5f, 0.8f, white(0.24f * alpha)));
            setScratchWhite(alpha);
            text.render(cachedReadoutText, x + HINT_PADDING_X, y + HINT_PADDING_Y, SCRATCH_COLOR, false);
        } finally {
            text.end();
        }
    }

    private void hint(UiDrawContext renderer, TextRenderer fallback, int screenW, int screenH) {
        TextRenderer text = BuiltinFontCatalog.MONTSERRAT_MEDIUM.renderer(fallback != null ? fallback : TextRenderer.get());
        if (text == null) return;
        text.beginSize(HINT_FONT_SIZE);
        try {
            ensureHintText(text);
            float boxWidth = cachedHintWidth + HINT_PADDING_X * 2;
            float boxHeight = (float) text.getHeight(false) + HINT_PADDING_Y * 2;
            float x = Math.clamp((screenW - boxWidth) * 0.5f, 5, Math.max(5, screenW - boxWidth - 5));
            float y = screenH - boxHeight - 10;
            if (landingY + height + 4 > y && landingY < y + boxHeight + 4) {
                y = 10;
            }
            y = Math.clamp(y, 2, Math.max(2, screenH - boxHeight - 2));
            renderer.submit(UiGlassComponent.liquidGlassRect(x, y, boxWidth, boxHeight, 6,
                    HudRenderUtil.glassBackgroundRgb(), alpha, LiquidGlassPreset.HUD_SURFACE_SMALL));
            setScratchWhite(alpha);
            text.render(cachedHintLine, x + HINT_PADDING_X, y + HINT_PADDING_Y, SCRATCH_COLOR, false);
        } finally {
            text.end();
        }
    }
}
