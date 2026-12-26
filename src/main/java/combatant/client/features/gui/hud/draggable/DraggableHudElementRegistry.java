/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable;

import combatant.client.config.ConfigSingleton;
import combatant.client.render.engine.hud.HudRenderSpace;
import combatant.client.features.gui.chat.BetterChatRenderer;
import combatant.client.features.gui.hud.*;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.input.CombatantInput;
import combatant.client.input.InputScope;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.ui.geometry.UiRect;
import combatant.client.render.helpers.SystemCursor;
import combatant.client.runtime.RuntimeGate;
import combatant.client.runtime.error.ErrorHandler;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.screen.ClientScreen;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;

/**
 * Registry of HUD elements with drag support when chat is open.
 */
@ConfigSingleton
public enum DraggableHudElementRegistry {
    ;

    private static final List<DraggableHudElement> WIDGETS = new ArrayList<>();
    private static final Map<String, DraggableHudElement> WIDGETS_BY_ID = new HashMap<>();
    private static final List<DraggableHudElement> RENDER_LIST = new ArrayList<>();
    private static final Set<String> VISITING_ANCHORS = new HashSet<>();
    private static final Set<String> DESCENDANT_VISITED = new HashSet<>();
    private static final Set<String> DESCENDANT_APPLY_VISITED = new HashSet<>();
    private static final Set<String> LINKED_BOUNDS_VISITED = new HashSet<>();
    private static final float SNAP_DIST = 8f;
    private static final float PARENT_SNAP_DIST = 10f;
    private static final float PARENT_ALIGN_SNAP_DIST = 5f;
    private static final float PARENT_GAP = 6f;
    private static final float NUDGE_STEP = 1f;
    private static final float NUDGE_SHIFT_STEP = 10f;
    private static final HudDragOverlay DRAG_OVERLAY = new HudDragOverlay();
    private static final Map<DraggableHudElement, DragSnapshot> DRAG_SNAPSHOT = new LinkedHashMap<>();
    private static DraggableHudElement dragging;
    private static DraggableHudElement lastHoveredWidget;
    private static float dragOffsetX;
    private static float dragOffsetY;
    private static boolean draggingWithLeft;
    private static boolean prevLeft;
    private static boolean prevMiddle;
    private static long renderOrderSeq;
    private static boolean forceVisible;
    private static String editorWidgetId;
    private static boolean hudCursorActive;
    private static int lastScreenW = -1;
    private static int lastScreenH = -1;

    public static void register(DraggableHudElement widget) {
        if (!WIDGETS.contains(widget)) {
            widget.postInit();
            WIDGETS.add(widget);
            WIDGETS_BY_ID.put(widget.getId(), widget);
            DebugLog.config("[HUD] Registered widget: %s", widget.getId());
        }
    }

    public static void clearRuntimeReferences() {
        cancelDragging();
        WIDGETS.clear();
        WIDGETS_BY_ID.clear();
        RENDER_LIST.clear();
        VISITING_ANCHORS.clear();
        DESCENDANT_VISITED.clear();
        DESCENDANT_APPLY_VISITED.clear();
        LINKED_BOUNDS_VISITED.clear();
        lastHoveredWidget = null;
        editorWidgetId = null;
        forceVisible = false;
        DRAG_OVERLAY.clear();
    }

    public static List<DraggableHudElement> getWidgets() {
        return Collections.unmodifiableList(WIDGETS);
    }

    public static DraggableHudElement getById(String id) {
        return findById(id);
    }

    public static boolean isEnabled(String id) {
        if (!RuntimeGate.canRunHud()) return false;
        DraggableHudElement w = findById(id);
        return w != null && w.isEnabled();
    }

    public static <T extends DraggableHudElement> T get(Class<T> type) {
        if (type == null) return null;
        for (DraggableHudElement w : WIDGETS) {
            if (type.isInstance(w)) {
                return type.cast(w);
            }
        }
        return null;
    }

    public static <T extends DraggableHudElement> T widget(Class<T> type) {
        return get(type);
    }

    public static boolean isEnabled(Class<? extends DraggableHudElement> type) {
        if (!RuntimeGate.canRunHud()) return false;
        DraggableHudElement w = get(type);
        return w != null && w.isEnabled();
    }

    public static void tickAll() {
        for (DraggableHudElement w : WIDGETS) {
            w.tickSafely();
        }
    }

    public static boolean isForceVisible() {
        return forceVisible;
    }

    public static void setForceVisible(boolean value) {
        forceVisible = value;
        if (!value) cancelDragging();
    }

    public static String editorPreviewTargetId() {
        return editorWidgetId;
    }

    public static void setEditorWidgetId(String id) {
        editorWidgetId = id;
    }

    public static boolean hasEngineWork(HudAnchor phase, boolean foreground) {
        if (!RuntimeGate.canRunHud()) return false;
        if (foreground && dragging != null) return true;

        for (DraggableHudElement w : WIDGETS) {
            if (isRenderableCandidate(w, phase)) return true;
        }
        return false;
    }

    public static boolean hasEngineWidgetWork(String id) {
        if (!RuntimeGate.canRunHud()) return false;
        if (id == null || id.isBlank()) return false;
        if (editorWidgetId != null && !editorWidgetId.equals(id)) return false;

        DraggableHudElement w = findById(id);
        if (w == null) return false;
        if (!w.usesEngineRenderer()) return false;
        boolean bypassEnabled = forceVisible && editorWidgetId != null && editorWidgetId.equals(id);
        return bypassEnabled || w.isEnabled() || w.shouldRenderWhenDisabled();
    }

    public static void renderAllEngine(HudAnchor phase,
                                       UiDrawContext renderer,
                                       TextRenderer textRenderer,
                                       net.minecraft.client.gui.GuiGraphicsExtractor ctx,
                                       float tickDelta) {
        if (!RuntimeGate.canRunHud()) {
            cancelDragging();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        boolean allowOnlyModuleList = false;

        int fbw = mc.getWindow().getWidth();
        int fbh = mc.getWindow().getHeight();
        int screenW = Math.max(1, Math.round(HudScale.virtualWidth(fbw, fbh)));
        int screenH = Math.max(1, Math.round(HudScale.virtualHeight(fbw, fbh)));
        handleScreenResize(screenW, screenH);

        RENDER_LIST.clear();
        for (DraggableHudElement w : WIDGETS) {
            boolean singleEditorPreview = editorWidgetId != null;
            if (singleEditorPreview && (editorWidgetId.isEmpty() || !editorWidgetId.equals(w.getId()))) {
                continue;
            }
            boolean bypassEnabled = singleEditorPreview && forceVisible;
            if (!bypassEnabled && !w.isEnabled() && !w.shouldRenderWhenDisabled()) {
                continue;
            }
            if (!w.usesEngineRenderer()) {
                continue;
            }
            if (w.hudAnchor() != phase) {
                continue;
            }
            if (w.getRenderSpace() != HudRenderSpace.UNSCALED_LOGICAL) {
                continue;
            }
            ensurePositionInitialized(w, screenW, screenH);
            if (allowOnlyModuleList && !"module_list".equals(w.getId())) {
                continue;
            }
            RENDER_LIST.add(w);
        }

        for (int i = 0, n = RENDER_LIST.size(); i < n; i++) {
            DraggableHudElement w = RENDER_LIST.get(i);
            if (w == dragging) continue;
            if (w.getParentId() == null || w.getParentSide() == WidgetAnchorSide.NONE) {
                applyScreenAnchor(w, screenW, screenH);
            }
        }
        for (int i = 0, n = RENDER_LIST.size(); i < n; i++) {
            DraggableHudElement w = RENDER_LIST.get(i);
            if (w == dragging) continue;
            if (w.getParentId() != null && w.getParentSide() != WidgetAnchorSide.NONE) {
                VISITING_ANCHORS.clear();
                applyAnchors(w, screenW, screenH, VISITING_ANCHORS);
            }
        }

        for (int i = 0, n = RENDER_LIST.size(); i < n; i++) {
            DraggableHudElement w = RENDER_LIST.get(i);
            noteRendered(w);
            try (var dragTransform = dragVisualTransform(w);
                 var themeScope = themeAtWidget(w, screenW, screenH);
                 combatant.client.features.gui.preview.PreviewFontBoundary fontBoundary =
                         combatant.client.features.gui.preview.PreviewFontBoundary.capture()) {
                combatant.client.features.gui.hud.HudClimateSurface.withEnabled(
                    w.environmentalEffectsEnabled(),
                    () -> w.renderEngineSafely(renderer, textRenderer, ctx, tickDelta, screenW, screenH));
            }
        }
        RENDER_LIST.clear();
    }

    public static void renderAllEngineForeground(HudAnchor phase,
                                                 UiDrawContext renderer,
                                                 TextRenderer textRenderer,
                                                 net.minecraft.client.gui.GuiGraphicsExtractor ctx,
                                                 float tickDelta) {
        if (!RuntimeGate.canRunHud()) {
            cancelDragging();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        boolean allowOnlyModuleList = false;

        int fbw = mc.getWindow().getWidth();
        int fbh = mc.getWindow().getHeight();
        int screenW = Math.max(1, Math.round(HudScale.virtualWidth(fbw, fbh)));
        int screenH = Math.max(1, Math.round(HudScale.virtualHeight(fbw, fbh)));
        handleScreenResize(screenW, screenH);

        for (DraggableHudElement w : WIDGETS) {
            boolean singleEditorPreview = editorWidgetId != null;
            if (singleEditorPreview && (editorWidgetId.isEmpty() || !editorWidgetId.equals(w.getId()))) {
                continue;
            }
            boolean bypassEnabled = singleEditorPreview && forceVisible;
            if (!bypassEnabled && !w.isEnabled() && !w.shouldRenderWhenDisabled()) {
                continue;
            }
            if (!w.usesEngineRenderer()) {
                continue;
            }
            if (w.hudAnchor() != phase) {
                continue;
            }
            if (w.getRenderSpace() != HudRenderSpace.UNSCALED_LOGICAL) {
                continue;
            }
            if (allowOnlyModuleList && !"module_list".equals(w.getId())) {
                continue;
            }
            try (var dragTransform = dragVisualTransform(w);
                 var themeScope = themeAtWidget(w, screenW, screenH)) {
                w.renderEngineForegroundSafely(renderer, textRenderer, ctx, tickDelta, screenW, screenH);
            }
        }

        boolean clickGuiOwnsInput = forceVisible
                && ClientScreen.current() instanceof combatant.client.features.gui.clickgui.ClickGuiScreen;
        if (!clickGuiOwnsInput) renderDragOverlay(renderer, textRenderer, screenW, screenH);
        BetterChatRenderer.renderCapturedTooltip(ctx);
        if (phase == HudAnchor.AFTER_SUBTITLES && !clickGuiOwnsInput) {
            float uiScale = HudScale.scale(fbw, fbh);
            handleDragging(mc, screenW, screenH, uiScale);
        }
    }

    public static void renderNativeHudOverlays(HudAnchor phase,
                                               net.minecraft.client.gui.GuiGraphicsExtractor ctx) {
        if (!RuntimeGate.canRunHud() || ctx == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;

        int fbw = mc.getWindow().getWidth();
        int fbh = mc.getWindow().getHeight();
        int screenW = Math.max(1, Math.round(HudScale.virtualWidth(fbw, fbh)));
        int screenH = Math.max(1, Math.round(HudScale.virtualHeight(fbw, fbh)));

        for (DraggableHudElement w : WIDGETS) {
            if (w.hudAnchor() != phase || w.getRenderSpace() != HudRenderSpace.UNSCALED_LOGICAL) {
                continue;
            }
            try (var dragTransform = dragVisualTransform(w);
                 var themeScope = themeAtWidget(w, screenW, screenH)) {
                ctx.pose().pushMatrix();
                try {
                    if (dragTransform != null) {
                        var warp = RenderWarpStack.current();
                        float scale = ctx.guiWidth() / (float) Math.max(1, screenW);
                        ctx.pose().translate((float) (warp.mapX(0, 0) * scale), (float) (warp.mapY(0, 0) * scale));
                    }
                    w.renderNativeHudOverlaySafely(ctx, screenW, screenH);
                } finally {
                    ctx.pose().popMatrix();
                }
            }
        }
    }

    public static void renderEngineWidget(String id,
                                          UiDrawContext renderer,
                                          TextRenderer textRenderer,
                                          net.minecraft.client.gui.GuiGraphicsExtractor ctx,
                                          float tickDelta) {
        if (!RuntimeGate.canRunHud()) {
            cancelDragging();
            return;
        }
        if (editorWidgetId != null && (!editorWidgetId.equals(id))) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        boolean isChat = ClientScreen.current() instanceof net.minecraft.client.gui.screens.ChatScreen;
        boolean isInventory = ClientScreen.current() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>;
        boolean allowOnlyModuleList = isInventory && ClientScreen.current() != null;
        if (forceVisible) {
            allowOnlyModuleList = false;
        }
        boolean shouldHideHud = !forceVisible && ClientScreen.current() != null && !isChat && !allowOnlyModuleList;
        if (shouldHideHud) {
            return;
        }

        DraggableHudElement w = findById(id);
        if (w == null) return;
        if (!w.usesEngineRenderer()) return;
        boolean bypassEnabled = forceVisible && editorWidgetId != null && editorWidgetId.equals(id);
        if (!bypassEnabled && !w.isEnabled() && !w.shouldRenderWhenDisabled()) {
            return;
        }
        if (allowOnlyModuleList && !"module_list".equals(w.getId())) {
            return;
        }

        int fbw = mc.getWindow().getWidth();
        int fbh = mc.getWindow().getHeight();
        int screenW = Math.max(1, Math.round(HudScale.virtualWidth(fbw, fbh)));
        int screenH = Math.max(1, Math.round(HudScale.virtualHeight(fbw, fbh)));
        handleScreenResize(screenW, screenH);

        ensurePositionInitialized(w, screenW, screenH);
        if (w != dragging) {
            if (w.getParentId() == null || w.getParentSide() == WidgetAnchorSide.NONE) {
                applyScreenAnchor(w, screenW, screenH);
            } else {
                applyAnchors(w, screenW, screenH, new HashSet<>());
            }
        }

        noteRendered(w);
        try (var dragTransform = dragVisualTransform(w);
                 var themeScope = themeAtWidget(w, screenW, screenH)) {
            combatant.client.features.gui.hud.HudClimateSurface.withEnabled(
                    w.environmentalEffectsEnabled(),
                    () -> w.renderEngineSafely(renderer, textRenderer, ctx, tickDelta, screenW, screenH));
        }
        try (var dragTransform = dragVisualTransform(w);
                 var themeScope = themeAtWidget(w, screenW, screenH)) {
            w.renderEngineForegroundSafely(renderer, textRenderer, ctx, tickDelta, screenW, screenH);
        }
    }

    private static void ensurePositionInitialized(DraggableHudElement w, int screenW, int screenH) {
        if (w.isPositionInitialized()) return;
        DraggableLayoutValue.State saved = w.layoutValue().get();
        if (saved != null) {
            DraggableLayoutValue.State resolved = saved;
            if (!saved.logical()) {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.getWindow() != null) {
                    int fbw = mc.getWindow().getWidth();
                    int fbh = mc.getWindow().getHeight();
                    float uiScale = HudScale.scale(fbw, fbh);
                    float nx = HudScale.toVirtual(saved.x(), uiScale);
                    float ny = HudScale.toVirtual(saved.y(), uiScale);
                    float npx = HudScale.toVirtual(saved.parentOffsetX(), uiScale);
                    float npy = HudScale.toVirtual(saved.parentOffsetY(), uiScale);
                    resolved = new DraggableLayoutValue.State(
                            nx,
                            ny,
                            saved.anchorX(),
                            saved.anchorY(),
                            saved.parentId(),
                            saved.parentSide(),
                            npx,
                            npy,
                            true
                    );
                    w.layoutValue().set(resolved);
                    w.saveConfig();
                }
            }
            float safeW = w.getWidth() > 0f ? w.getWidth() : 20f;
            float safeH = w.getHeight() > 0f ? w.getHeight() : 20f;
            float clampedX = saved.anchorX() == HudAnchorX.FREE
                    ? Math.max(0, Math.min(resolved.x(), screenW - safeW))
                    : resolved.x();
            float clampedY = saved.anchorY() == HudAnchorY.FREE
                    ? Math.max(0, Math.min(resolved.y(), screenH - safeH))
                    : resolved.y();
            if (saved.anchorX() == HudAnchorX.FREE && saved.anchorY() == HudAnchorY.FREE
                    && (clampedX != resolved.x() || clampedY != resolved.y())) {
                DebugLog.config("[HUD] Saved position clamped for %s: (%.1f, %.1f) -> (%.1f, %.1f)",
                        w.getId(), resolved.x(), resolved.y(), clampedX, clampedY);
            } else {
                DebugLog.config("[HUD] Loaded saved position for %s: (%.1f, %.1f)", w.getId(), resolved.x(), resolved.y());
            }
            w.moveTo(clampedX, clampedY);
            w.setAnchors(resolved.anchorX(), resolved.anchorY(), clampedX, clampedY);
            if (resolved.parentId() != null && resolved.parentSide() != WidgetAnchorSide.NONE) {
                w.setParentAnchor(resolved.parentId(), resolved.parentSide(), resolved.parentOffsetX(), resolved.parentOffsetY());
            } else {
                w.clearParentAnchor();
            }
        } else {
            w.applyDefaultPosition(screenW, screenH);
            w.setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, w.getX(), w.getY());
            w.clearParentAnchor();
            DebugLog.config("[HUD] Applied default position for %s: (%.1f, %.1f)", w.getId(), w.getX(), w.getY());
        }
        w.markPositionInitialized();
    }

    /** Mouse coordinates here are unscaled logical UI coordinates, matching widget bounds. */
    public static boolean editorMouseButton(float x, float y, int button, boolean pressed) {
        if (!forceVisible) return false;
        if (button == combatant.client.input.InputKeys.MOUSE_RIGHT && pressed && dragging != null) {
            cancelDragging();
            return true;
        }
        if (button != combatant.client.input.InputKeys.MOUSE_LEFT
                && button != combatant.client.input.InputKeys.MOUSE_MIDDLE) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        int w = Math.max(1, Math.round(HudScale.virtualWidth(mc.getWindow().getWidth(), mc.getWindow().getHeight())));
        int h = Math.max(1, Math.round(HudScale.virtualHeight(mc.getWindow().getWidth(), mc.getWindow().getHeight())));
        if (!pressed) {
            if (dragging == null || draggingWithLeft != (button == combatant.client.input.InputKeys.MOUSE_LEFT)) return false;
            stopDragging(w, h);
            return true;
        }
        if (dragging != null) return true;
        if (button == combatant.client.input.InputKeys.MOUSE_LEFT
                && findTopVisibleWidget(x, y, true) != null) return false;
        DraggableHudElement widget = findTopVisibleWidget(x, y, false);
        if (widget == null) return false;
        beginDrag(widget);
        draggingWithLeft = button == combatant.client.input.InputKeys.MOUSE_LEFT;
        dragOffsetX = x - widget.getX();
        dragOffsetY = y - widget.getY();
        if (isWidgetAnchorModifierDown()) detachChildren(widget);
        widget.clearParentAnchor();
        widget.setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, widget.getX(), widget.getY());
        SystemCursor.set(SystemCursor.CursorType.MOVE);
        hudCursorActive = true;
        return true;
    }

    public static void editorMouseMoved(float x, float y) {
        if (!forceVisible) return;
        if (dragging == null) {
            lastHoveredWidget = findTopVisibleWidget(x, y, false);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        int w = Math.max(1, Math.round(HudScale.virtualWidth(mc.getWindow().getWidth(), mc.getWindow().getHeight())));
        int h = Math.max(1, Math.round(HudScale.virtualHeight(mc.getWindow().getWidth(), mc.getWindow().getHeight())));
        moveDraggedWidget(dragging, x, y, w, h);
        SystemCursor.set(SystemCursor.CursorType.MOVE);
        hudCursorActive = true;
    }

    /** Handles keyboard nudging (arrows, Shift x10) and quick layout reset (R) in HUD edit mode. */
    public static boolean editorKeyPressed(int key, boolean shift) {
        if (!forceVisible && !(ClientScreen.current() instanceof ChatScreen)) return false;
        DraggableHudElement target = dragging != null ? dragging : lastHoveredWidget;
        if (target == null || !isWidgetVisibleForEditor(target) || !target.isDraggable()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        int screenW = Math.max(1, Math.round(HudScale.virtualWidth(mc.getWindow().getWidth(), mc.getWindow().getHeight())));
        int screenH = Math.max(1, Math.round(HudScale.virtualHeight(mc.getWindow().getWidth(), mc.getWindow().getHeight())));
        float step = shift ? NUDGE_SHIFT_STEP : NUDGE_STEP;
        boolean changed = switch (key) {
            case combatant.client.input.InputKeys.LEFT -> nudgeWidget(target, -step, 0f, screenW, screenH);
            case combatant.client.input.InputKeys.RIGHT -> nudgeWidget(target, step, 0f, screenW, screenH);
            case combatant.client.input.InputKeys.UP -> nudgeWidget(target, 0f, -step, screenW, screenH);
            case combatant.client.input.InputKeys.DOWN -> nudgeWidget(target, 0f, step, screenW, screenH);
            case combatant.client.input.InputKeys.R -> resetWidgetLayout(target, screenW, screenH);
            default -> false;
        };
        if (changed) {
            target.layoutValue().set(target.snapshotLayout());
            target.saveConfig();
        }
        return changed;
    }

    static boolean nudgeWidget(DraggableHudElement widget, float dx, float dy, int screenW, int screenH) {
        if (widget == null || !widget.isDraggable()) return false;
        float nextX = clampX(widget.getX() + dx, widget, screenW);
        float nextY = clampY(widget.getY() + dy, widget, screenH);
        widget.clearParentAnchor();
        widget.moveTo(nextX, nextY);
        widget.setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, nextX, nextY);
        DESCENDANT_APPLY_VISITED.clear();
        applyDescendantAnchors(widget, screenW, screenH, DESCENDANT_APPLY_VISITED);
        if (widget == dragging) {
            DRAG_OVERLAY.target(nextX, nextY, widget.getWidth(), widget.getHeight(),
                    HudDragOverlay.formatAnchorSummary(widget.getAnchorX(), widget.getAnchorY(), false));
        }
        return true;
    }

    static boolean resetWidgetLayout(DraggableHudElement widget, int screenW, int screenH) {
        if (widget == null || !widget.isDraggable()) return false;
        widget.clearParentAnchor();
        widget.applyDefaultPosition(screenW, screenH);
        float clampedX = clampX(widget.getX(), widget, screenW);
        float clampedY = clampY(widget.getY(), widget, screenH);
        widget.moveTo(clampedX, clampedY);
        widget.setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, clampedX, clampedY);
        inferScreenAnchors(widget, screenW, screenH);
        widget.markPositionInitialized();
        DESCENDANT_APPLY_VISITED.clear();
        applyDescendantAnchors(widget, screenW, screenH, DESCENDANT_APPLY_VISITED);
        if (widget == dragging) {
            DRAG_OVERLAY.finish(clampedX, clampedY);
            DRAG_SNAPSHOT.clear();
            dragging = null;
            draggingWithLeft = false;
        }
        return true;
    }

    public static void renderEditorOverlay(UiDrawContext renderer, TextRenderer text,
                                           int screenW, int screenH) {
        if (!forceVisible) return;
        renderDragOverlay(renderer, text, screenW, screenH);
    }

    public static void cancelEditorDrag() {
        cancelDragging();
    }

    private static void handleDragging(Minecraft mc, int screenW, int screenH, float uiScale) {
        boolean chatOpen = ClientScreen.current() instanceof ChatScreen;
        boolean dragEditorOpen = forceVisible && ClientScreen.current() != null;
        boolean allowDragging = chatOpen || dragEditorOpen;
        float fbX = (float) combatant.client.input.MousePosition.xpos(mc);
        float fbY = (float) combatant.client.input.MousePosition.ypos(mc);
        float mx = HudScale.toVirtual(fbX, uiScale);
        float my = HudScale.toVirtual(fbY, uiScale);

        boolean left = combatant.client.input.CombatantInput.state().isPressed(
                combatant.client.input.InputDevice.MOUSE, combatant.client.input.InputKeys.MOUSE_LEFT);
        boolean middle = combatant.client.input.CombatantInput.state().isPressed(
                combatant.client.input.InputDevice.MOUSE, combatant.client.input.InputKeys.MOUSE_MIDDLE);

        if (!allowDragging) {
            cancelDragging();
            DRAG_OVERLAY.clear();
            prevLeft = left;
            prevMiddle = middle;
            return;
        }

        if (dragging != null && !isWidgetVisibleForEditor(dragging)) cancelDragging();
        if (dragging != null && CombatantInput.state().isPressed(
                combatant.client.input.InputDevice.MOUSE, combatant.client.input.InputKeys.MOUSE_RIGHT)) {
            cancelDragging();
            prevLeft = left;
            prevMiddle = middle;
            return;
        }

        if (left && !prevLeft && dragging == null) {
            DraggableHudElement clickTarget = null;
            long bestClickOrder = Long.MIN_VALUE;
            for (DraggableHudElement w : WIDGETS) {
                if (!isWidgetVisibleForEditor(w)) continue;
                if (!w.contains(mx, my)) continue;
                if (!w.isMouseOverInteractiveSafely(mx, my)) continue;
                long order = w.getRuntimeRenderOrder();
                if (order > bestClickOrder) {
                    bestClickOrder = order;
                    clickTarget = w;
                }
            }
            if (clickTarget != null) {
                if (clickTarget.mouseClickedSafely(mx, my, combatant.client.input.InputKeys.MOUSE_LEFT)) {
                    dragging = null;
                    draggingWithLeft = false;
                    prevLeft = left;
                    prevMiddle = middle;
                    return;
                }
                // interactive hitbox: do not start drag on left click
                prevLeft = left;
                prevMiddle = middle;
                return;
            } else {
                // start drag with left click if no interactive hitbox
                DraggableHudElement candidate = null;
                long bestOrder = Long.MIN_VALUE;
                for (DraggableHudElement w : WIDGETS) {
                    if (!isWidgetVisibleForEditor(w)) continue;
                    if (!w.isDraggable() || !w.contains(mx, my)) continue;
                    long order = w.getRuntimeRenderOrder();
                    if (order > bestOrder) {
                        bestOrder = order;
                        candidate = w;
                    }
                }
                if (candidate == null) {
                    for (int i = WIDGETS.size() - 1; i >= 0; i--) {
                        DraggableHudElement w = WIDGETS.get(i);
                        if (!isWidgetVisibleForEditor(w)) continue;
                        if (w.contains(mx, my) && w.isDraggable()) {
                            candidate = w;
                            break;
                        }
                    }
                }
                if (candidate != null) {
                    beginDrag(candidate);
                    draggingWithLeft = true;
                    dragOffsetX = mx - candidate.getX();
                    dragOffsetY = my - candidate.getY();
                    if (isWidgetAnchorModifierDown()) {
                        detachChildren(candidate);
                    }
                    dragging.clearParentAnchor();
                    dragging.setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, dragging.getX(), dragging.getY());
                    SystemCursor.set(SystemCursor.CursorType.MOVE);
                    hudCursorActive = true;
                }
            }
        }

        if (middle && !prevMiddle && dragging == null) {
            // start drag
            DraggableHudElement candidate = null;
            long bestOrder = Long.MIN_VALUE;
            for (DraggableHudElement w : WIDGETS) {
                if (!isWidgetVisibleForEditor(w)) continue;
                if (!w.isDraggable() || !w.contains(mx, my)) continue;
                long order = w.getRuntimeRenderOrder();
                if (order > bestOrder) {
                    bestOrder = order;
                    candidate = w;
                }
            }
            if (candidate == null) {
                for (int i = WIDGETS.size() - 1; i >= 0; i--) {
                    DraggableHudElement w = WIDGETS.get(i);
                    if (!isWidgetVisibleForEditor(w)) continue;
                    if (w.contains(mx, my) && w.isDraggable()) {
                        candidate = w;
                        break;
                    }
                }
            }
            if (candidate != null) {
                beginDrag(candidate);
                draggingWithLeft = false;
                dragOffsetX = mx - candidate.getX();
                dragOffsetY = my - candidate.getY();
                if (isWidgetAnchorModifierDown()) {
                    detachChildren(candidate);
                }
                dragging.clearParentAnchor();
                dragging.setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, dragging.getX(), dragging.getY());
                SystemCursor.set(SystemCursor.CursorType.MOVE);
                hudCursorActive = true;
            }
        } else if (!middle && prevMiddle && dragging != null && !draggingWithLeft) {
            stopDragging(screenW, screenH);
        }

        if (draggingWithLeft && !left && prevLeft && dragging != null) {
            stopDragging(screenW, screenH);
        }

        if (((draggingWithLeft && left) || (!draggingWithLeft && middle)) && dragging != null) {
            moveDraggedWidget(dragging, mx, my, screenW, screenH);
            SystemCursor.set(SystemCursor.CursorType.MOVE);
            hudCursorActive = true;
        } else if (dragging == null) {
            requestHoverCursor(mx, my);
        }

        prevLeft = left;
        prevMiddle = middle;
    }

    private static void beginDrag(DraggableHudElement widget) {
        if (dragging != null) cancelDragging();
        DRAG_SNAPSHOT.clear();
        for (DraggableHudElement member : WIDGETS) {
            if (member == widget || isDescendantOf(member, widget)) {
                DRAG_SNAPSHOT.put(member, new DragSnapshot(member.snapshotLayout(), member.getX(), member.getY()));
            }
        }
        dragging = widget;
        DRAG_OVERLAY.begin(widget);
    }

    private static RenderWarpStack.Scope dragVisualTransform(DraggableHudElement widget) {
        DraggableHudElement root = DRAG_OVERLAY.root();
        if (root == null || widget != root && !isDescendantOf(widget, root)) return null;
        return RenderWarpStack.push(DRAG_OVERLAY.widgetTransform(widget));
    }

    private static combatant.client.features.theme.Theme.Scope themeAtWidget(
            DraggableHudElement widget, int screenW, int screenH) {
        UiRect bounds = dragVisualBounds(widget);
        return combatant.client.features.theme.Theme.atNormalized(
                (bounds.x() + bounds.width() * 0.5f) / screenW,
                (bounds.y() + bounds.height() * 0.5f) / screenH);
    }

    private static UiRect dragVisualBounds(DraggableHudElement widget) {
        DraggableHudElement root = DRAG_OVERLAY.root();
        if (root != null && (widget == root || isDescendantOf(widget, root))) return DRAG_OVERLAY.visualBounds(widget);
        return UiRect.of(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
    }

    static UiRect dragWaveBounds() {
        if (dragging == null || !(forceVisible || ClientScreen.current() instanceof ChatScreen)) return null;
        return DRAG_OVERLAY.visualBounds(dragging);
    }

    private static void stopDragging(int screenW, int screenH) {
        if (dragging == null) return;
        DropPreview drop = resolveDrop(dragging, screenW, screenH);
        dragging.moveTo(drop.x(), drop.y());
        dragging.clearParentAnchor();
        if (drop.parent() != null) {
            WidgetAnchorCandidate parent = drop.parent();
            dragging.setParentAnchor(parent.parent().getId(), parent.side(), parent.offsetX(), parent.offsetY());
        } else {
            updateDragAnchors(dragging, screenW, screenH, !isWidgetAnchorModifierDown());
        }
        applyDescendantAnchors(dragging, screenW, screenH, new HashSet<>());
        for (DraggableHudElement member : DRAG_SNAPSHOT.keySet()) {
            member.layoutValue().set(member.snapshotLayout());
            member.saveConfig();
        }
        DRAG_OVERLAY.finish(dragging.getX(), dragging.getY());
        DRAG_SNAPSHOT.clear();
        dragging = null;
        draggingWithLeft = false;
        if (hudCursorActive) {
            SystemCursor.reset();
            hudCursorActive = false;
        }
    }

    private static void cancelDragging() {
        if (dragging != null) {
            for (var entry : DRAG_SNAPSHOT.entrySet()) {
                DraggableHudElement member = entry.getKey();
                DragSnapshot saved = entry.getValue();
                member.applyLayoutState(saved.layout());
                member.moveTo(saved.x(), saved.y());
            }
            DRAG_OVERLAY.finish(dragging.getX(), dragging.getY());
        }
        DRAG_SNAPSHOT.clear();
        dragging = null;
        draggingWithLeft = false;
        if (hudCursorActive) {
            SystemCursor.reset();
            hudCursorActive = false;
        }
    }

    private static void requestHoverCursor(float mx, float my) {
        DraggableHudElement interactive = findTopVisibleWidget(mx, my, true);
        if (interactive != null) {
            lastHoveredWidget = interactive;
            SystemCursor.set(SystemCursor.CursorType.HAND);
            hudCursorActive = true;
            return;
        }

        DraggableHudElement draggable = findTopVisibleWidget(mx, my, false);
        lastHoveredWidget = draggable;
        if (draggable != null) {
            SystemCursor.set(SystemCursor.CursorType.MOVE);
            hudCursorActive = true;
        }
    }

    private static DraggableHudElement findTopVisibleWidget(float mx, float my, boolean interactiveOnly) {
        DraggableHudElement best = null;
        long bestOrder = Long.MIN_VALUE;
        for (DraggableHudElement w : WIDGETS) {
            if (!isWidgetVisibleForEditor(w)) continue;
            if (!w.contains(mx, my)) continue;

            if (interactiveOnly) {
                if (!w.isMouseOverInteractiveSafely(mx, my)) continue;
            } else if (!w.isDraggable()) {
                continue;
            }

            long order = w.getRuntimeRenderOrder();
            if (order > bestOrder) {
                bestOrder = order;
                best = w;
            }
        }

        if (best != null) return best;
        for (int i = WIDGETS.size() - 1; i >= 0; i--) {
            DraggableHudElement w = WIDGETS.get(i);
            if (!isWidgetVisibleForEditor(w)) continue;
            if (!w.contains(mx, my)) continue;

            if (interactiveOnly) {
                if (!w.isMouseOverInteractiveSafely(mx, my)) continue;
            } else if (!w.isDraggable()) {
                continue;
            }

            return w;
        }

        return null;
    }

    private static boolean isWidgetVisibleForEditor(DraggableHudElement w) {
        if (w == null) return false;

        boolean singleEditorPreview = editorWidgetId != null;
        if (singleEditorPreview && (editorWidgetId.isEmpty() || !editorWidgetId.equals(w.getId()))) {
            return false;
        }

        boolean bypassEnabled = singleEditorPreview && forceVisible;
        if (!bypassEnabled && !w.isEnabled()) {
            return false;
        }

        if (!w.usesEngineRenderer()) return false;
        if (w.getRenderSpace() != HudRenderSpace.UNSCALED_LOGICAL) return false;
        return w.getRuntimeRenderOrder() > 0L;
    }

    private static boolean isRenderableCandidate(DraggableHudElement w, HudAnchor phase) {
        if (w == null) return false;
        if (!ErrorHandler.canRun(w)) return false;

        boolean singleEditorPreview = editorWidgetId != null;
        if (singleEditorPreview && (editorWidgetId.isEmpty() || !editorWidgetId.equals(w.getId()))) {
            return false;
        }

        boolean bypassEnabled = singleEditorPreview && forceVisible;
        if (!bypassEnabled && !w.isEnabled() && !w.shouldRenderWhenDisabled()) {
            return false;
        }

        if (!w.usesEngineRenderer()) return false;
        if (w.hudAnchor() != phase) return false;
        return w.getRenderSpace() == HudRenderSpace.UNSCALED_LOGICAL;
    }

    private static boolean isWidgetVisibleForLinkOverlay(DraggableHudElement w) {
        if (w == null) return false;
        if (!ErrorHandler.canRun(w)) return false;

        boolean singleEditorPreview = editorWidgetId != null;
        if (singleEditorPreview && (editorWidgetId.isEmpty() || !editorWidgetId.equals(w.getId()))) {
            return false;
        }

        boolean bypassEnabled = singleEditorPreview && forceVisible;
        if (!bypassEnabled && !w.isEnabled()) {
            return false;
        }

        return w.usesEngineRenderer() && w.getRenderSpace() == HudRenderSpace.UNSCALED_LOGICAL;
    }

    private static void applyAnchors(DraggableHudElement w, int screenW, int screenH) {
        applyAnchors(w, screenW, screenH, new HashSet<>());
    }

    private static void applyAnchors(DraggableHudElement w, int screenW, int screenH, Set<String> visiting) {
        if (w.getParentId() == null || w.getParentSide() == WidgetAnchorSide.NONE) {
            applyScreenAnchor(w, screenW, screenH);
            return;
        }
        DraggableHudElement parent = findById(w.getParentId());
        if (parent == null) {
            w.clearParentAnchor();
            applyScreenAnchor(w, screenW, screenH);
            return;
        }
        if (!visiting.add(w.getId())) {
            w.clearParentAnchor();
            applyScreenAnchor(w, screenW, screenH);
            return;
        }
        if (parent != dragging) {
            applyAnchors(parent, screenW, screenH, visiting);
        }
        if (isDescendantOf(parent, w)) {
            w.clearParentAnchor();
            applyScreenAnchor(w, screenW, screenH);
        } else {
            applyWidgetAnchor(w, parent, screenW, screenH);
        }
        visiting.remove(w.getId());
    }

    private static void applyScreenAnchor(DraggableHudElement w, int screenW, int screenH) {
        float x = w.getAnchorOffsetX();
        float y = w.getAnchorOffsetY();
        switch (w.getAnchorX()) {
            case LEFT -> x = w.getAnchorOffsetX();
            case CENTER -> x = screenW * 0.5f - w.getWidth() * 0.5f + w.getAnchorOffsetX();
            case RIGHT -> x = screenW - w.getWidth() - w.getAnchorOffsetX();
            case FREE -> x = w.getAnchorOffsetX();
        }
        switch (w.getAnchorY()) {
            case TOP -> y = w.getAnchorOffsetY();
            case CENTER -> y = screenH * 0.5f - w.getHeight() * 0.5f + w.getAnchorOffsetY();
            case BOTTOM -> y = screenH - w.getHeight() - w.getAnchorOffsetY();
            case FREE -> y = w.getAnchorOffsetY();
        }
        w.moveTo(clampX(x, w, screenW), clampY(y, w, screenH));
    }

    private static void applyWidgetAnchor(DraggableHudElement w, DraggableHudElement parent, int screenW, int screenH) {
        AnchorPosition position = anchorPosition(w, parent.getX(), parent.getY(), parent.getWidth(), parent.getHeight(),
                w.getParentSide(), w.getParentOffsetX(), w.getParentOffsetY());
        w.moveTo(clampX(position.x(), w, screenW), clampY(position.y(), w, screenH));
    }

    private static AnchorPosition anchorPosition(DraggableHudElement child, float x, float y, float width, float height,
                                                  WidgetAnchorSide side, float offsetX, float offsetY) {
        x += offsetX;
        y += offsetY;
        switch (side) {
            case TOP -> y -= child.getHeight() + PARENT_GAP;
            case BOTTOM -> y += height + PARENT_GAP;
            case LEFT -> x -= child.getWidth() + PARENT_GAP;
            case RIGHT -> x += width + PARENT_GAP;
            case NONE -> { return new AnchorPosition(child.getX(), child.getY()); }
        }
        return new AnchorPosition(x, y);
    }

    private static void updateDragAnchors(DraggableHudElement w, int screenW, int screenH, boolean allowWidgetAnchoring) {
        if (w.getWidth() <= 0 || w.getHeight() <= 0) {
            w.clearParentAnchor();
            w.setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, w.getX(), w.getY());
            return;
        }

        if (!allowWidgetAnchoring) {
            w.clearParentAnchor();
            w.setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, w.getX(), w.getY());
            return;
        }

        if (w.supportsWidgetAnchoring()) {
            WidgetAnchorCandidate candidate = findWidgetAnchorCandidate(w, screenW, screenH);
            if (candidate != null) {
                w.setParentAnchor(candidate.parent.getId(), candidate.side, candidate.offsetX, candidate.offsetY);
                return;
            }
        }
        w.clearParentAnchor();

        float x = w.getX();
        float y = w.getY();

        HudAnchorX ax = HudAnchorX.FREE;
        float offX = x;
        float leftDist = Math.abs(x);
        float rightDist = Math.abs((x + w.getWidth()) - screenW);
        float centerDistX = Math.abs((x + w.getWidth() * 0.5f) - screenW * 0.5f);
        if (leftDist <= SNAP_DIST) {
            ax = HudAnchorX.LEFT;
            offX = x;
        } else if (rightDist <= SNAP_DIST) {
            ax = HudAnchorX.RIGHT;
            offX = rightDist;
        } else if (centerDistX <= SNAP_DIST) {
            ax = HudAnchorX.CENTER;
            offX = (x + w.getWidth() * 0.5f) - screenW * 0.5f;
        }

        HudAnchorY ay = HudAnchorY.FREE;
        float offY = y;
        float topDist = Math.abs(y);
        float bottomDist = Math.abs((y + w.getHeight()) - screenH);
        float centerDistY = Math.abs((y + w.getHeight() * 0.5f) - screenH * 0.5f);
        if (topDist <= SNAP_DIST) {
            ay = HudAnchorY.TOP;
            offY = y;
        } else if (bottomDist <= SNAP_DIST) {
            ay = HudAnchorY.BOTTOM;
            offY = bottomDist;
        } else if (centerDistY <= SNAP_DIST) {
            ay = HudAnchorY.CENTER;
            offY = (y + w.getHeight() * 0.5f) - screenH * 0.5f;
        }

        w.setAnchors(ax, ay, offX, offY);
    }

    private static void handleScreenResize(int screenW, int screenH) {
        if (screenW <= 0 || screenH <= 0) return;
        if (lastScreenW <= 0 || lastScreenH <= 0) {
            lastScreenW = screenW;
            lastScreenH = screenH;
            return;
        }
        if (lastScreenW == screenW && lastScreenH == screenH) return;

        int oldW = lastScreenW;
        int oldH = lastScreenH;
        lastScreenW = screenW;
        lastScreenH = screenH;

        for (DraggableHudElement w : WIDGETS) {
            if (!w.isPositionInitialized()) continue;
            if (w.getParentId() != null && w.getParentSide() != WidgetAnchorSide.NONE) {
                // Parent-anchored widgets will be handled when anchors are applied.
                continue;
            }
            if (w.getWidth() <= 0 || w.getHeight() <= 0) continue;

            boolean changed = false;
            if (w.getAnchorX() == HudAnchorX.FREE && w.getAnchorY() == HudAnchorY.FREE) {
                changed |= inferScreenAnchors(w, oldW, oldH);
            }

            applyScreenAnchor(w, screenW, screenH);
            changed |= clampToScreenIfFree(w, screenW, screenH);

            if (changed) {
                w.layoutValue().set(w.snapshotLayout());
                w.saveConfig();
            }
        }
    }

    private static boolean inferScreenAnchors(DraggableHudElement w, int screenW, int screenH) {
        float x = w.getX();
        float y = w.getY();
        boolean changed = false;

        HudAnchorX ax = w.getAnchorX();
        float offX = w.getAnchorOffsetX();
        float leftDist = Math.abs(x);
        float rightDist = Math.abs((x + w.getWidth()) - screenW);
        float centerDistX = Math.abs((x + w.getWidth() * 0.5f) - screenW * 0.5f);
        if (leftDist <= SNAP_DIST) {
            ax = HudAnchorX.LEFT;
            offX = x;
        } else if (rightDist <= SNAP_DIST) {
            ax = HudAnchorX.RIGHT;
            offX = rightDist;
        } else if (centerDistX <= SNAP_DIST) {
            ax = HudAnchorX.CENTER;
            offX = (x + w.getWidth() * 0.5f) - screenW * 0.5f;
        }

        HudAnchorY ay = w.getAnchorY();
        float offY = w.getAnchorOffsetY();
        float topDist = Math.abs(y);
        float bottomDist = Math.abs((y + w.getHeight()) - screenH);
        float centerDistY = Math.abs((y + w.getHeight() * 0.5f) - screenH * 0.5f);
        if (topDist <= SNAP_DIST) {
            ay = HudAnchorY.TOP;
            offY = y;
        } else if (bottomDist <= SNAP_DIST) {
            ay = HudAnchorY.BOTTOM;
            offY = bottomDist;
        } else if (centerDistY <= SNAP_DIST) {
            ay = HudAnchorY.CENTER;
            offY = (y + w.getHeight() * 0.5f) - screenH * 0.5f;
        }

        if (ax != w.getAnchorX() || ay != w.getAnchorY()
                || offX != w.getAnchorOffsetX() || offY != w.getAnchorOffsetY()) {
            w.setAnchors(ax, ay, offX, offY);
            changed = true;
        }
        return changed;
    }

    private static boolean clampToScreenIfFree(DraggableHudElement w, int screenW, int screenH) {
        boolean changed = false;
        float newX = w.getX();
        float newY = w.getY();
        if (w.getAnchorX() == HudAnchorX.FREE) {
            float maxX = Math.max(0f, screenW - w.getWidth());
            newX = Math.max(0f, Math.min(newX, maxX));
        }
        if (w.getAnchorY() == HudAnchorY.FREE) {
            float maxY = Math.max(0f, screenH - w.getHeight());
            newY = Math.max(0f, Math.min(newY, maxY));
        }
        if (newX != w.getX() || newY != w.getY()) {
            w.moveTo(newX, newY);
            if (w.getAnchorX() == HudAnchorX.FREE || w.getAnchorY() == HudAnchorY.FREE) {
                w.setAnchors(w.getAnchorX(), w.getAnchorY(),
                        w.getAnchorX() == HudAnchorX.FREE ? newX : w.getAnchorOffsetX(),
                        w.getAnchorY() == HudAnchorY.FREE ? newY : w.getAnchorOffsetY());
            }
            changed = true;
        }
        return changed;
    }


    private static boolean isWidgetAnchorModifierDown() {
        return CombatantInput.bindings().isChordHeld("LEFT_ALT", InputScope.GLOBAL)
                || CombatantInput.bindings().isChordHeld("RIGHT_ALT", InputScope.GLOBAL);
    }

    private static void detachChildren(DraggableHudElement parent) {
        String parentId = parent.getId();
        for (DraggableHudElement w : WIDGETS) {
            if (w == parent) continue;
            if (parentId.equals(w.getParentId()) && w.getParentSide() != WidgetAnchorSide.NONE) {
                w.clearParentAnchor();
                w.setAnchors(HudAnchorX.FREE, HudAnchorY.FREE, w.getX(), w.getY());
            }
        }
    }

    private static WidgetAnchorCandidate findWidgetAnchorCandidate(DraggableHudElement dragging, int screenW, int screenH) {
        return findWidgetAnchorCandidate(dragging, dragging.getX(), dragging.getY(), screenW, screenH);
    }

    private static WidgetAnchorCandidate findWidgetAnchorCandidate(DraggableHudElement dragging, float x, float y,
                                                                   int screenW, int screenH) {
        float bestDist = Float.MAX_VALUE;
        WidgetAnchorCandidate best = null;
        for (DraggableHudElement target : WIDGETS) {
            if (target == dragging) continue;
            if (!isWidgetVisibleForLinkOverlay(target)) continue;
            if (isDescendantOf(target, dragging)) continue;
            if (target.getWidth() <= 0 || target.getHeight() <= 0) continue;

            float dxOverlap = overlap(x, x + dragging.getWidth(),
                    target.getX(), target.getX() + target.getWidth());
            float dyOverlap = overlap(y, y + dragging.getHeight(),
                    target.getY(), target.getY() + target.getHeight());

            float distTop = Math.abs((y + dragging.getHeight()) - (target.getY() - PARENT_GAP));
            if (dxOverlap > 0 && distTop <= PARENT_SNAP_DIST && distTop < bestDist) {
                float offsetX = parentAxisOffset(x - target.getX());
                float desiredY = target.getY() - PARENT_GAP - dragging.getHeight();
                float desiredX = target.getX() + offsetX;
                if (!fitsLinkedBoundsAt(dragging, desiredX, desiredY, screenW, screenH)) continue;
                float offsetY = 0f;
                bestDist = distTop;
                best = new WidgetAnchorCandidate(target, WidgetAnchorSide.TOP, offsetX, offsetY);
            }

            float distBottom = Math.abs(y - (target.getY() + target.getHeight() + PARENT_GAP));
            if (dxOverlap > 0 && distBottom <= PARENT_SNAP_DIST && distBottom < bestDist) {
                float offsetX = parentAxisOffset(x - target.getX());
                float desiredY = target.getY() + target.getHeight() + PARENT_GAP;
                float desiredX = target.getX() + offsetX;
                if (!fitsLinkedBoundsAt(dragging, desiredX, desiredY, screenW, screenH)) continue;
                float offsetY = 0f;
                bestDist = distBottom;
                best = new WidgetAnchorCandidate(target, WidgetAnchorSide.BOTTOM, offsetX, offsetY);
            }

            float distLeft = Math.abs((x + dragging.getWidth()) - (target.getX() - PARENT_GAP));
            if (dyOverlap > 0 && distLeft <= PARENT_SNAP_DIST && distLeft < bestDist) {
                float offsetY = parentAxisOffset(y - target.getY());
                float desiredX = target.getX() - PARENT_GAP - dragging.getWidth();
                float desiredY = target.getY() + offsetY;
                if (!fitsLinkedBoundsAt(dragging, desiredX, desiredY, screenW, screenH)) continue;
                float offsetX = 0f;
                bestDist = distLeft;
                best = new WidgetAnchorCandidate(target, WidgetAnchorSide.LEFT, offsetX, offsetY);
            }

            float distRight = Math.abs(x - (target.getX() + target.getWidth() + PARENT_GAP));
            if (dyOverlap > 0 && distRight <= PARENT_SNAP_DIST && distRight < bestDist) {
                float offsetY = parentAxisOffset(y - target.getY());
                float desiredX = target.getX() + target.getWidth() + PARENT_GAP;
                float desiredY = target.getY() + offsetY;
                if (!fitsLinkedBoundsAt(dragging, desiredX, desiredY, screenW, screenH)) continue;
                float offsetX = 0f;
                bestDist = distRight;
                best = new WidgetAnchorCandidate(target, WidgetAnchorSide.RIGHT, offsetX, offsetY);
            }
        }
        return best;
    }

    private static float parentAxisOffset(float offset) {
        return Math.abs(offset) <= PARENT_ALIGN_SNAP_DIST ? 0f : offset;
    }

    private static float overlap(float a0, float a1, float b0, float b1) {
        float left = Math.max(a0, b0);
        float right = Math.min(a1, b1);
        return right - left;
    }

    private static DraggableHudElement findById(String id) {
        if (id == null) return null;
        if (WIDGETS_BY_ID.size() == WIDGETS.size()) {
            DraggableHudElement cached = WIDGETS_BY_ID.get(id);
            if (cached != null) return cached;
        }
        for (DraggableHudElement w : WIDGETS) {
            if (id.equals(w.getId())) return w;
        }
        return null;
    }

    private static void moveDraggedWidget(DraggableHudElement w, float mx, float my, int screenW, int screenH) {
        float newX = mx - dragOffsetX;
        float newY = my - dragOffsetY;
        Bounds groupBounds = collectLinkedBounds(w, screenW, screenH);
        float dx = newX - w.getX();
        float dy = newY - w.getY();

        if (groupBounds != null && groupBounds.width() <= screenW && groupBounds.height() <= screenH) {
            dx = clamp(dx, -groupBounds.minX(), screenW - groupBounds.maxX());
            dy = clamp(dy, -groupBounds.minY(), screenH - groupBounds.maxY());
            w.moveTo(w.getX() + dx, w.getY() + dy);
            DESCENDANT_APPLY_VISITED.clear();
            applyDescendantAnchors(w, screenW, screenH, DESCENDANT_APPLY_VISITED);
            return;
        }

        w.moveTo(clampX(newX, w, screenW), clampY(newY, w, screenH));
        DESCENDANT_APPLY_VISITED.clear();
        applyDescendantAnchors(w, screenW, screenH, DESCENDANT_APPLY_VISITED);
    }

    private static StickySnap findStickySnap(DraggableHudElement dragging, int screenW, int screenH) {
        float bestX = 0f;
        float bestY = 0f;
        float guideX = Float.NaN;
        float guideY = Float.NaN;
        float bestXDist = Float.MAX_VALUE;
        float bestYDist = Float.MAX_VALUE;
        boolean hasX = false;
        boolean hasY = false;

        float dragW = dragging.getWidth();
        float dragH = dragging.getHeight();
        float dragLeft = dragging.getX();
        float dragCenterX = dragLeft + dragW * 0.5f;
        float dragRight = dragLeft + dragW;
        float dragTop = dragging.getY();
        float dragCenterY = dragTop + dragH * 0.5f;
        float dragBottom = dragTop + dragH;

        for (DraggableHudElement target : WIDGETS) {
            if (target == dragging || isDescendantOf(target, dragging)) continue;
            if (!target.isEnabled()) continue;
            if (target.getWidth() <= 0 || target.getHeight() <= 0) continue;

            float tLeft = target.getX();
            float tCenterX = tLeft + target.getWidth() * 0.5f;
            float tRight = tLeft + target.getWidth();
            float distLeft = Math.abs(tLeft - dragLeft);
            if (distLeft <= PARENT_SNAP_DIST && distLeft < bestXDist) {
                bestXDist = distLeft;
                bestX = tLeft;
                guideX = tLeft;
                hasX = true;
            }
            float distRight = Math.abs(tRight - dragRight);
            if (distRight <= PARENT_SNAP_DIST && distRight < bestXDist) {
                bestXDist = distRight;
                bestX = tRight - dragW;
                guideX = tRight;
                hasX = true;
            }
            float distCenterX = Math.abs(tCenterX - dragCenterX);
            if (distCenterX <= PARENT_SNAP_DIST && distCenterX < bestXDist) {
                bestXDist = distCenterX;
                bestX = tCenterX - dragW * 0.5f;
                guideX = tCenterX;
                hasX = true;
            }

            float tTop = target.getY();
            float tCenterY = tTop + target.getHeight() * 0.5f;
            float tBottom = tTop + target.getHeight();
            float distTop = Math.abs(tTop - dragTop);
            if (distTop <= PARENT_SNAP_DIST && distTop < bestYDist) {
                bestYDist = distTop;
                bestY = tTop;
                guideY = tTop;
                hasY = true;
            }
            float distBottom = Math.abs(tBottom - dragBottom);
            if (distBottom <= PARENT_SNAP_DIST && distBottom < bestYDist) {
                bestYDist = distBottom;
                bestY = tBottom - dragH;
                guideY = tBottom;
                hasY = true;
            }
            float distCenterY = Math.abs(tCenterY - dragCenterY);
            if (distCenterY <= PARENT_SNAP_DIST && distCenterY < bestYDist) {
                bestYDist = distCenterY;
                bestY = tCenterY - dragH * 0.5f;
                guideY = tCenterY;
                hasY = true;
            }
        }

        // Screen edge and center guides
        float distScreenLeft = Math.abs(dragLeft);
        if (distScreenLeft <= SNAP_DIST && distScreenLeft < bestXDist) {
            bestXDist = distScreenLeft;
            bestX = 0f;
            guideX = 0f;
            hasX = true;
        }
        float screenCenterX = screenW * 0.5f;
        float distScreenCenterX = Math.abs(dragCenterX - screenCenterX);
        if (distScreenCenterX <= SNAP_DIST && distScreenCenterX < bestXDist) {
            bestXDist = distScreenCenterX;
            bestX = screenCenterX - dragW * 0.5f;
            guideX = screenCenterX;
            hasX = true;
        }
        float distScreenRight = Math.abs(dragRight - screenW);
        if (distScreenRight <= SNAP_DIST && distScreenRight < bestXDist) {
            bestX = screenW - dragW;
            guideX = screenW;
            hasX = true;
        }

        float distScreenTop = Math.abs(dragTop);
        if (distScreenTop <= PARENT_SNAP_DIST && distScreenTop < bestYDist) {
            bestYDist = distScreenTop;
            bestY = 0f;
            guideY = 0f;
            hasY = true;
        }
        float screenCenterY = screenH * 0.5f;
        float distScreenCenterY = Math.abs(dragCenterY - screenCenterY);
        if (distScreenCenterY <= SNAP_DIST && distScreenCenterY < bestYDist) {
            bestYDist = distScreenCenterY;
            bestY = screenCenterY - dragH * 0.5f;
            guideY = screenCenterY;
            hasY = true;
        }
        float distScreenBottom = Math.abs(dragBottom - screenH);
        if (distScreenBottom <= SNAP_DIST && distScreenBottom < bestYDist) {
            bestY = screenH - dragH;
            guideY = screenH;
            hasY = true;
        }

        return new StickySnap(hasX, hasY, bestX, bestY, guideX, guideY);
    }

    private static void renderDragOverlay(UiDrawContext renderer, TextRenderer text, int screenW, int screenH) {
        boolean editing = forceVisible || ClientScreen.current() instanceof ChatScreen;
        if (!editing) {
            DRAG_OVERLAY.clear();
            return;
        }
        renderAnchorLinks(renderer);
        float guideX = Float.NaN, guideY = Float.NaN;
        if (dragging != null) {
            DropPreview drop = resolveDrop(dragging, screenW, screenH);
            String anchorSummary = previewAnchorSummary(dragging, drop, screenW, screenH);
            DRAG_OVERLAY.target(drop.x(), drop.y(), dragging.getWidth(), dragging.getHeight(), anchorSummary);
            guideX = drop.guideX();
            guideY = drop.guideY();
            if (drop.parent() != null) {
                HudDragOverlay.link(renderer, drop.parent().parent(), drop.x(), drop.y(),
                        dragging.getWidth(), dragging.getHeight(), drop.parent().side(), 1);
            }
        }
        DRAG_OVERLAY.render(renderer, text, screenW, screenH, guideX, guideY);
    }

    private static String previewAnchorSummary(DraggableHudElement widget, DropPreview drop, int screenW, int screenH) {
        if (drop.parent() != null) return HudDragOverlay.formatAnchorSummary(HudAnchorX.FREE, HudAnchorY.FREE, true);
        float x = drop.x();
        float y = drop.y();
        HudAnchorX ax = HudAnchorX.FREE;
        if (Math.abs(x) <= SNAP_DIST) ax = HudAnchorX.LEFT;
        else if (Math.abs(x + widget.getWidth() - screenW) <= SNAP_DIST) ax = HudAnchorX.RIGHT;
        else if (Math.abs(x + widget.getWidth() * 0.5f - screenW * 0.5f) <= SNAP_DIST) ax = HudAnchorX.CENTER;
        HudAnchorY ay = HudAnchorY.FREE;
        if (Math.abs(y) <= SNAP_DIST) ay = HudAnchorY.TOP;
        else if (Math.abs(y + widget.getHeight() - screenH) <= SNAP_DIST) ay = HudAnchorY.BOTTOM;
        else if (Math.abs(y + widget.getHeight() * 0.5f - screenH * 0.5f) <= SNAP_DIST) ay = HudAnchorY.CENTER;
        return HudDragOverlay.formatAnchorSummary(ax, ay, false);
    }

    private static void renderAnchorLinks(UiDrawContext renderer) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        float scale = HudScale.scale(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        float mx = HudScale.toVirtual((float) combatant.client.input.MousePosition.xpos(mc), scale);
        float my = HudScale.toVirtual((float) combatant.client.input.MousePosition.ypos(mc), scale);
        for (DraggableHudElement child : WIDGETS) {
            if (child == dragging || !isWidgetVisibleForLinkOverlay(child)) continue;
            if (child.getParentId() == null || child.getParentSide() == WidgetAnchorSide.NONE) continue;
            DraggableHudElement parent = findById(child.getParentId());
            if (!isWidgetVisibleForLinkOverlay(parent)) continue;
            if (parent != dragging && !isDescendantOf(child, dragging)
                    && !parent.contains(mx, my) && !child.contains(mx, my)) continue;
            HudDragOverlay.link(renderer, dragVisualBounds(parent), dragVisualBounds(child), child.getParentSide(), 0.65f);
        }
    }

    private static DropPreview resolveDrop(DraggableHudElement widget, int screenW, int screenH) {
        return resolveDrop(widget, screenW, screenH, isWidgetAnchorModifierDown());
    }

    static DropPreview resolveDrop(DraggableHudElement widget, int screenW, int screenH, boolean detach) {
        float x = widget.getX(), y = widget.getY();
        if (detach || widget.getWidth() <= 0 || widget.getHeight() <= 0) {
            return new DropPreview(x, y, Float.NaN, Float.NaN, null);
        }
        StickySnap snap = findStickySnap(widget, screenW, screenH);
        if (snap.hasX()) x = clampX(snap.x(), widget, screenW);
        if (snap.hasY()) y = clampY(snap.y(), widget, screenH);
        WidgetAnchorCandidate parent = widget.supportsWidgetAnchoring()
                ? findWidgetAnchorCandidate(widget, x, y, screenW, screenH) : null;
        if (parent != null) {
            DraggableHudElement target = parent.parent();
            AnchorPosition position = anchorPosition(widget, target.getX(), target.getY(), target.getWidth(), target.getHeight(),
                    parent.side(), parent.offsetX(), parent.offsetY());
            x = position.x();
            y = position.y();
        }
        float guideX = snap.hasX() && Math.abs(x - snap.x()) < 0.01f ? snap.guideX() : Float.NaN;
        float guideY = snap.hasY() && Math.abs(y - snap.y()) < 0.01f ? snap.guideY() : Float.NaN;
        return new DropPreview(x, y, guideX, guideY, parent);
    }

    private static void applyDragAnchorLock(DraggableHudElement w, int screenW, int screenH) {
        if (w.getParentId() != null && w.getParentSide() != WidgetAnchorSide.NONE) {
            DraggableHudElement parent = findById(w.getParentId());
            if (parent != null) {
                applyWidgetAnchor(w, parent, screenW, screenH);
            }
            return;
        }
        if (w.getAnchorX() != HudAnchorX.FREE || w.getAnchorY() != HudAnchorY.FREE) {
            applyScreenAnchor(w, screenW, screenH);
        }
    }

    private static float clampX(float x, DraggableHudElement w, int screenW) {
        float maxX = Math.max(0f, screenW - Math.max(0f, w.getWidth()));
        return clamp(x, 0f, maxX);
    }

    private static float clampY(float y, DraggableHudElement w, int screenH) {
        float maxY = Math.max(0f, screenH - Math.max(0f, w.getHeight()));
        return clamp(y, 0f, maxY);
    }

    private static float clamp(float value, float min, float max) {
        if (max < min) return min;
        return Math.max(min, Math.min(value, max));
    }

    private static void applyDescendantAnchors(DraggableHudElement parent, int screenW, int screenH, Set<String> visited) {
        if (parent == null || !visited.add(parent.getId())) return;
        String parentId = parent.getId();
        for (DraggableHudElement child : WIDGETS) {
            if (child == parent) continue;
            if (!parentId.equals(child.getParentId()) || child.getParentSide() == WidgetAnchorSide.NONE) continue;
            applyWidgetAnchor(child, parent, screenW, screenH);
            applyDescendantAnchors(child, screenW, screenH, visited);
        }
    }

    private static Bounds collectLinkedBounds(DraggableHudElement root, int screenW, int screenH) {
        if (root == null) return null;
        LINKED_BOUNDS_VISITED.clear();
        return collectLinkedBounds(root, root.getX(), root.getY(), screenW, screenH, LINKED_BOUNDS_VISITED);
    }

    private static Bounds collectLinkedBounds(DraggableHudElement root, float x, float y, int screenW, int screenH,
                                               Set<String> visited) {
        if (!visited.add(root.getId())) return null;
        Bounds bounds = new Bounds(x, y, x + root.getWidth(), y + root.getHeight());
        String parentId = root.getId();
        for (DraggableHudElement child : WIDGETS) {
            if (child == root) continue;
            if (!parentId.equals(child.getParentId()) || child.getParentSide() == WidgetAnchorSide.NONE) continue;
            AnchorPosition position = anchorPosition(child, x, y, root.getWidth(), root.getHeight(),
                    child.getParentSide(), child.getParentOffsetX(), child.getParentOffsetY());
            bounds = Bounds.union(bounds, collectLinkedBounds(child, clampX(position.x(), child, screenW),
                    clampY(position.y(), child, screenH), screenW, screenH, visited));
        }
        return bounds;
    }

    private static boolean fitsLinkedBoundsAt(DraggableHudElement root,
                                              float desiredRootX,
                                              float desiredRootY,
                                              int screenW,
                                              int screenH) {
        Bounds bounds = collectLinkedBounds(root, screenW, screenH);
        if (bounds == null) return false;
        float dx = desiredRootX - root.getX();
        float dy = desiredRootY - root.getY();
        return bounds.minX() + dx >= 0f
                && bounds.minY() + dy >= 0f
                && bounds.maxX() + dx <= screenW
                && bounds.maxY() + dy <= screenH;
    }

    private static boolean isDescendantOf(DraggableHudElement possibleDescendant, DraggableHudElement ancestor) {
        if (possibleDescendant == null || ancestor == null) return false;
        String ancestorId = ancestor.getId();
        DESCENDANT_VISITED.clear();
        DraggableHudElement current = possibleDescendant;
        while (current != null && current.getParentId() != null && current.getParentSide() != WidgetAnchorSide.NONE) {
            if (!DESCENDANT_VISITED.add(current.getId())) return false;
            if (ancestorId.equals(current.getParentId())) return true;
            current = findById(current.getParentId());
        }
        return false;
    }

    private static void noteRendered(DraggableHudElement w) {
        if (w == null) return;
        w.markRendered(++renderOrderSeq);
    }

    private record StickySnap(boolean hasX, boolean hasY, float x, float y, float guideX, float guideY) {
    }

    record WidgetAnchorCandidate(DraggableHudElement parent, WidgetAnchorSide side, float offsetX,
                                         float offsetY) {
    }

    record DropPreview(float x, float y, float guideX, float guideY, WidgetAnchorCandidate parent) { }

    private record AnchorPosition(float x, float y) { }

    private record DragSnapshot(DraggableLayoutValue.State layout, float x, float y) { }

    private record Bounds(float minX, float minY, float maxX, float maxY) {
        static Bounds union(Bounds a, Bounds b) {
            if (a == null) return b;
            if (b == null) return a;
            return new Bounds(
                    Math.min(a.minX, b.minX),
                    Math.min(a.minY, b.minY),
                    Math.max(a.maxX, b.maxX),
                    Math.max(a.maxY, b.maxY)
            );
        }

        float width() {
            return maxX - minX;
        }

        float height() {
            return maxY - minY;
        }
    }
}
