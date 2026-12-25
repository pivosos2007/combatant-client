/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.command.CommandOutput;
import combatant.client.features.gui.chat.BetterChatFrameLayout.FrameLine;
import combatant.client.features.gui.chat.BetterChatFrameLayout.MessageClipBounds;
import combatant.client.features.gui.chat.BetterChatFrameLayout.MessageGroup;
import combatant.client.features.gui.chat.ChatHoverUtil.HoverTip;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.features.gui.hud.draggable.impl.BetterChat;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.helpers.SystemCursor;
import combatant.client.util.screen.ClientScreen;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;

public enum BetterChatRenderer {
    ;
    private static final VisorChatViewState VIEW = new VisorChatViewState();
    private static final VisorChatInputPresenter INPUT = new VisorChatInputPresenter();
    private static final VisorChatSuggestionPresenter SUGGESTIONS = new VisorChatSuggestionPresenter();
    private static final VisorChatScrollState SCROLL = new VisorChatScrollState();
    private static final VisorChatInteraction INTERACTION = new VisorChatInteraction(INPUT, SUGGESTIONS, SCROLL);
    private static final VisorChatTooltipPresenter TOOLTIP = new VisorChatTooltipPresenter();
    private static VisorChatProjection projection = VisorChatProjection.identity();
    private static boolean lastWarpActive;
    private static float inputReserve = 36f;
    private static BetterChatStore previewStore;

    public static void markLayoutDirty() { BetterChatMessageLayout.invalidateLayouts(); }

    static void clearMessageCaches() {
        BetterChatMessageLayout.clear();
        BetterChatRuntimeMessages.clear();
        BetterChatSearch.clearCache();
        INTERACTION.reset();
    }

    public static void renderEngine(UiDrawContext renderer, TextRenderer fallback, GuiGraphicsExtractor ctx,
                                    int screenW, float baseX, float baseY) {
        SystemCursor.beginFrame(ctx);
        try {
            renderFrame(renderer, ctx, screenW, baseX, baseY);
        } finally {
            SystemCursor.endFrame();
        }
    }

    private static void renderFrame(UiDrawContext renderer, GuiGraphicsExtractor ctx, int screenW, float baseX, float baseY) {
        BetterChat settings = BetterChat.get();
        boolean preview = DraggableHudElementRegistry.isForceVisible();
        Minecraft mc = Minecraft.getInstance();
        if (settings == null || !settings.isEnabled() && !preview || mc == null
                || !preview && (mc.player == null || mc.isPaused())) {
            resetVisualFrame();
            return;
        }
        BetterChatStore store = preview && mc.player == null ? buildPreviewStore() : BetterChatStoreManager.getActiveStore(mc);
        if (store == null && preview) store = buildPreviewStore();
        if (store == null) { resetVisualFrame(); return; }

        boolean chatOpen = ClientScreen.current() instanceof ChatScreen;
        VIEW.advance(chatOpen || preview, settings);
        if (!chatOpen) {
            INTERACTION.close();
            INPUT.close();
            SUGGESTIONS.close();
            SCROLL.close();
            if (BetterChatSearch.isActive() || BetterChatSearch.hasQuery()) BetterChatSearch.deactivate();
        } else {
            INPUT.updateSearchHotkey(mc, true);
        }
        INPUT.resetFrame();
        TOOLTIP.begin(chatOpen ? ctx : null);
        if (!chatOpen && store.size() == 0 && CommandOutput.recentMessages().isEmpty()) {
            if (preview) store = buildPreviewStore();
            else if (VIEW.openness() <= 0.001f) { resetVisualFrame(); return; }
        }

        int visibleLimit = Math.max(1, chatOpen ? settings.maxLines() : Math.min(settings.maxLines(), 12));
        float fontSize = 16f * settings.fontScale();
        float width = VisorChatLayout.computeWidth(screenW, settings.widthRatio());
        float screenH = HudScale.virtualHeight(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        float stableHeight = VisorChatLayout.stableHeight(settings, fontSize);
        float fixedInputY = baseY + stableHeight + VisorChatLayout.MESSAGE_INPUT_GAP + (1f - VIEW.openness()) * 5f;
        float targetReserve = chatOpen ? INPUT.reserveHeight(fontSize, width) : Math.max(36f, fontSize + 16f);
        inputReserve = targetReserve >= inputReserve ? targetReserve : VIEW.approach(inputReserve, targetReserve, 16f);
        boolean autoFollow = SCROLL.scrollOffsetLines == 0 && (!chatOpen || SCROLL.smoothScrollOffsetLines <= 0.035f);
        boolean showTs = settings.timestampEnabled() && (!settings.timestampActiveOnly() || chatOpen);
        VisorChatLayout.History history = VisorChatLayout.history(store, settings, chatOpen, visibleLimit, SCROLL);
        projection = VisorChatProjection.create(settings, VIEW.openness(), baseX, baseY, width,
                stableHeight + VisorChatLayout.MESSAGE_INPUT_GAP + inputReserve + fontSize + 5f, screenW, screenH);
        if (lastWarpActive != projection.warp().active()) {
            BetterChatMessageLayout.invalidateLayouts();
            lastWarpActive = projection.warp().active();
        }
        VisorChatPainter paint = new VisorChatPainter(renderer, settings, VIEW.openness());
        VisorChatMouse mouse = VisorChatMouse.resolve(projection, combatant.client.input.MousePosition.xpos(mc), combatant.client.input.MousePosition.ypos(mc));
        try (var ignoredWarp = RenderWarpStack.push(projection.warp())) {
            VisorChatLayout.Frame layout = VisorChatLayout.build(history, settings, SCROLL, VIEW, autoFollow,
                    preview, showTs, visibleLimit, baseX, baseY, width, stableHeight, fontSize);
            BetterChatFrameLayout frame = layout.geometry();
            INTERACTION.updateFrame(projection, frame, history.messages(), fontSize);
            HoverTip hoverTip = paintMessages(renderer, settings, preview, chatOpen, showTs, frame, layout.lineHeight(), fontSize, mouse);
            if (chatOpen) {
                INPUT.renderInput(paint, VIEW, mouse, fontSize, width, baseX, fixedInputY);
                float bottom = INPUT.hasBounds() ? INPUT.bottom() : fixedInputY;
                INTERACTION.bounds(baseX, frame.y(), width, Math.max(frame.h(), bottom - frame.y()));
                SUGGESTIONS.renderSuggestions(paint, INPUT, projection, mouse, fontSize);
                SCROLL.renderScrollbar(paint, VIEW, frame.x(), frame.y(), frame.w(), frame.h(),
                        Math.max(0f, SCROLL.sbTotalLines - SCROLL.sbVisibleLines - SCROLL.smoothScrollOffsetLines),
                        SCROLL.sbVisibleLines, SCROLL.sbTotalLines, mouse.fx(), mouse.fy());
                SCROLL.renderJumpToBottom(paint, VIEW, frame.x(), frame.y(), frame.w(), frame.h(),
                        fontSize, mouse.fx(), mouse.fy());
                hoverTip = INTERACTION.resolveHover(mc, mouse, hoverTip);
                if (hoverTip != null) TOOLTIP.captureTooltip(hoverTip, mouse.rawX(), mouse.rawY(), ctx);
                INTERACTION.renderMenu(paint, mouse, fontSize);
            } else if (!preview && VIEW.openness() > 0.001f) {
                paint.drawBlurredPanel(baseX, fixedInputY, width, inputReserve, 1f, settings.blurOpacity(), false);
            }
        }
    }

    private static HoverTip paintMessages(UiDrawContext renderer, BetterChat settings, boolean preview, boolean chatOpen,
                                           boolean showTs, BetterChatFrameLayout frame, float lineHeight, float fontSize, VisorChatMouse mouse) {
        HoverTip hoverTip = null;
        TextRenderer tsRenderer = showTs ? BetterChatTextSupport.interRegular() : null;
        float tsFontSize = Math.max(9f, fontSize * 0.72f);
        float tsTextHeight = tsRenderer == null ? 0f : BetterChatTextSupport.height(tsRenderer, tsFontSize);
        MessageClipBounds bounds = frame.messageClipBounds(VisorChatLayout.PADDING);
        if (bounds == null) return null;
        if (chatOpen) VisorChatMessagePainter.drawSelection(renderer, INTERACTION.selection(), frame.lines(),
                VIEW, settings, preview, lineHeight, bounds);
        try (var clip = VisorChatProjection.clip(bounds.x(), bounds.y(), bounds.w(), bounds.h())) {
            List<FrameLine> lines = frame.lines();
            List<MessageGroup> groups = frame.groups();
            if (!clip.shape()) {
                float minY = bounds.y();
                float maxY = bounds.y() + bounds.h();
                ArrayList<FrameLine> visibleLines = new ArrayList<>(lines.size());
                for (int i = 0, n = lines.size(); i < n; i++) {
                    FrameLine line = lines.get(i);
                    if (line.y0() >= minY && line.y1() <= maxY) visibleLines.add(line);
                }
                ArrayList<MessageGroup> visibleGroups = new ArrayList<>(groups.size());
                for (int i = 0, n = groups.size(); i < n; i++) {
                    MessageGroup group = groups.get(i);
                    if (group.lastLine().y0() >= minY && group.lastLine().y1() <= maxY) visibleGroups.add(group);
                }
                lines = visibleLines;
                groups = visibleGroups;
            }
            if (chatOpen) {
                VisorChatMessagePainter.drawHoveredMessageHighlight(renderer, groups, VIEW, settings, preview,
                        mouse.fx(), mouse.fy(), mouse.valid());
                if (BetterChatSearch.hasQuery()) {
                    VisorChatMessagePainter.drawSearchHighlights(renderer, lines, VIEW, settings, preview,
                            lineHeight, bounds, BetterChatSearch.getText());
                }
            }
            VisorChatMessagePainter.renderGlyphs(renderer, settings, VIEW, preview, lines, fontSize, lineHeight);
            if (showTs && tsRenderer != null) {
                hoverTip = VisorChatMessagePainter.renderTimestamps(settings, VIEW, preview, mouse.fx(), mouse.fy(), mouse.valid(),
                        VisorChatLayout.MESSAGE_PAD_X, tsRenderer, groups, tsFontSize, tsTextHeight, settings.timestampSeconds(),
                        settings.timestampColor(), settings.timestampHoverDate(),
                        settings.timestampHoverUnix(), chatOpen, hoverTip);
            }
        }
        return hoverTip;
    }

    private static void resetVisualFrame() {
        VIEW.reset();
        inputReserve = 36f;
        projection = VisorChatProjection.identity();
        INTERACTION.reset();
        INPUT.close();
        SUGGESTIONS.close();
        SCROLL.resetScroll();
        TOOLTIP.reset();
    }

    public static boolean onMouseButton(double x, double y, int button, boolean pressed) { return INTERACTION.onMouseButton(x, y, button, pressed); }
    public static void onMouseMove(double x, double y) { INTERACTION.onMouseMove(x, y); }
    public static boolean onScroll(double delta) { return INTERACTION.onScroll(delta); }
    public static boolean onSuggestionKey(int key) { return SUGGESTIONS.onKey(key); }
    public static boolean consumeProtectedClipboard(boolean cut) { return INPUT.consumeProtectedClipboard(cut); }
    public static boolean copySelectionToClipboard() { return INTERACTION.copySelectionToClipboard(); }
    public static void togglePasswordRevealFromBind() { INPUT.togglePasswordRevealFromBind(); }
    public static void setSuggestionContext(ChatScreen screen, GuiGraphicsExtractor context, int mouseX, int mouseY) { SUGGESTIONS.setSuggestionContext(screen, context, mouseX, mouseY); }
    public static void renderCapturedTooltip(GuiGraphicsExtractor ctx) { TOOLTIP.renderCapturedTooltip(ctx); }
    public static void resetScroll() { SCROLL.resetScroll(); }
    public static void onNewMessage() { SCROLL.onNewMessage(); }
    public static float getLastWidth() { return projection.projectedBounds().width(); }
    public static float getLastHeight() { return projection.projectedBounds().height(); }
    public static boolean isInteractive(float x, float y) { return INTERACTION.isInteractive(x, y); }
    public static boolean contains(float x, float y) {
        if (DraggableHudElementRegistry.isForceVisible()) {
            var b = projection.projectedBounds();
            return x >= b.x() && x <= b.x() + b.width() && y >= b.y() && y <= b.y() + b.height();
        }
        return INTERACTION.isInteractive(x, y);
    }
    public static void applyAutoPrefixIfNeeded(EditBox field) {}

    private static BetterChatStore buildPreviewStore() {
        if (previewStore == null) {
            BetterChatStore store = new BetterChatStore();
            store.add(Component.literal("Better Chat"));
            store.add(Component.literal("Drag to position"));
            store.add(Component.literal("Messages appear here"));
            previewStore = store;
        }
        return previewStore;
    }
    public record Layout(float x, float y) {}
}
