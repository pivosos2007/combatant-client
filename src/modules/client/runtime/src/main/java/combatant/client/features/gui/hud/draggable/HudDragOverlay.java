/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.features.gui.hud.draggable;

import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.WidgetAnchorSide;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiDragOverlayComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlassComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.engine.ui.material.LiquidGlassPreset;
import net.minecraft.client.resources.language.I18n;

final class HudDragOverlay {
    private static final float HINT_FONT_SIZE = 18.0f;
    private static final float HINT_PADDING_X = 8.0f;
    private static final float HINT_PADDING_Y = 4.0f;
    private float originX, originY, originWidth, originHeight;
    private float landingX, landingY, width, height;
    private float targetX, targetY;
    private float alpha;
    private float displayX, displayY;
    private DraggableHudElement root;
    private long jitterFrame = Long.MIN_VALUE;
    private float jitterX, jitterY;
    private long lastUpdate;
    private boolean active;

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
        jitterFrame = Long.MIN_VALUE;
        lastUpdate = System.nanoTime();
    }

    void target(float x, float y, float width, float height) {
        targetX = x;
        targetY = y;
        this.width = width;
        this.height = height;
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
    }

    DraggableHudElement root() {
        return root;
    }

    RenderWarp widgetTransform(DraggableHudElement widget) {
        advance();
        if (root == null) return RenderWarp.IDENTITY;
        updateJitter();
        float dx = displayX + jitterX - root.getX(), dy = displayY + jitterY - root.getY();
        return RenderWarp.corners(widget.getX(), widget.getY(), Math.max(1, widget.getWidth()),
                Math.max(1, widget.getHeight()), dx, dy, dx, dy, dx, dy, dx, dy);
    }

    UiRect visualBounds(DraggableHudElement widget) {
        RenderWarp transform = widgetTransform(widget);
        return UiRect.of(transform.mapX(widget.getX(), widget.getY()), transform.mapY(widget.getX(), widget.getY()),
                widget.getWidth(), widget.getHeight());
    }

    private void updateJitter() {
        if (!active) {
            jitterX = jitterY = 0;
            return;
        }
        var context = CombatantRenderSystem.currentContext();
        long frame = context != null ? context.frameId() : CombatantRenderSystem.resources().frameId();
        if (frame == jitterFrame) return;
        jitterFrame = frame;
        float phase = (System.currentTimeMillis() % 500L) / 500f;
        float triangle = 2 * Math.min(phase, 1 - phase);
        float eased = triangle < 0.5f ? 4 * triangle * triangle * triangle
                : 1 - (float) Math.pow(-2 * triangle + 2, 3) * 0.5f;
        float reach = 2 * eased * eased;
        var random = java.util.concurrent.ThreadLocalRandom.current();
        jitterX = (random.nextFloat() * 2 - 1) * reach;
        jitterY = (random.nextFloat() * 2 - 1) * reach;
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
        if (alpha <= 0.1f) {
            return;
        }
        int color = white(alpha);
        dash(renderer, landingX - 1.5f, landingY - 1.5f, originX, originY, color);
        dash(renderer, landingX + width + 1.5f, landingY - 1.5f, originX + originWidth, originY, color);
        dash(renderer, landingX + width + 1.5f, landingY + height + 1.5f,
                originX + originWidth, originY + originHeight, color);
        dash(renderer, landingX - 1.5f, landingY + height + 1.5f, originX, originY + originHeight, color);
        ripple(renderer, landingX, landingY, width, height, alpha);
        if (active) hint(renderer, fallback, screenW, screenH);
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

    private void hint(UiDrawContext renderer, TextRenderer fallback, int screenW, int screenH) {
        TextRenderer text = BuiltinFontCatalog.MONTSERRAT_MEDIUM.renderer(fallback != null ? fallback : TextRenderer.get());
        if (text == null) return;
        String hint = I18n.get("hud.drag.cancel_hint");
        text.beginSize(HINT_FONT_SIZE);
        try {
            float textWidth = (float) text.getWidth(hint, false);
            float boxWidth = textWidth + HINT_PADDING_X * 2;
            float boxHeight = (float) text.getHeight(false) + HINT_PADDING_Y * 2;
            float x = Math.clamp(landingX + (width - boxWidth) * 0.5f, 5, Math.max(5, screenW - boxWidth - 5));
            float y = landingY + height + 12;
            if (y + boxHeight > screenH - 2) y = landingY - boxHeight - 12;
            y = Math.clamp(y, 2, Math.max(2, screenH - boxHeight - 2));
            renderer.submit(UiGlassComponent.liquidGlassRect(x, y, boxWidth, boxHeight, 6,
                    HudRenderUtil.glassBackgroundRgb(), alpha, LiquidGlassPreset.HUD_SURFACE_SMALL));
            text.render(hint, x + HINT_PADDING_X, y + HINT_PADDING_Y, new RenderColor(white(alpha)), false);
        } finally {
            text.end();
        }
    }
}
