/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.gui.chat.BetterChatFrameLayout.FrameLine;
import combatant.client.features.gui.chat.BetterChatFrameLayout.GlyphBox;
import combatant.client.features.gui.chat.BetterChatFrameLayout.PickResult;
import combatant.client.features.gui.chat.ChatHoverUtil.HoverTip;
import combatant.client.features.gui.hud.draggable.impl.BetterChat;
import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.text.ChatNameUtil;
import combatant.client.util.text.ClipboardUtil;
import combatant.client.util.text.TextSelection;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;

import static combatant.client.features.gui.chat.VisorChatSupport.safeSub;
import static combatant.client.features.gui.chat.VisorChatSupport.wordAt;

final class VisorChatInteraction {
    private final VisorChatInputPresenter input;
    private final VisorChatSuggestionPresenter suggestions;
    private final VisorChatScrollState scroll;
    private final VisorChatContextMenu contextMenu = new VisorChatContextMenu();
    private final TextSelection selection = new TextSelection();
    private BetterChatFrameLayout frame = BetterChatFrameLayout.empty();
    private VisorChatProjection projection = VisorChatProjection.identity();
    private List<ChatLine> lastMessages = List.of();
    private float lastFontSizeForUi = 16f;
    private boolean selecting;
    private boolean leftPending;
    private double leftDownFx, leftDownFy;
    private int leftDownMsgIndex = -1, leftDownCharIndex = -1;
    private Style leftDownStyle;
    private float chatHitX, chatHitY, chatHitW, chatHitH;
    private static final double DRAG_SELECT_THRESHOLD = 4.0;
    private static final float LINE_SPACING = 2f;

    VisorChatInteraction(VisorChatInputPresenter input, VisorChatSuggestionPresenter suggestions, VisorChatScrollState scroll) {
        this.input = input;
        this.suggestions = suggestions;
        this.scroll = scroll;
    }

    void updateFrame(VisorChatProjection projection, BetterChatFrameLayout frame, List<ChatLine> messages, float fontSize) {
        this.projection = projection;
        this.frame = frame;
        if (leftPending || selection.hasRange()) {
            if (leftPending && !sameMessageAt(leftDownMsgIndex, messages)
                    || selection.hasRange() && (!sameMessageAt(selection.startContext(), messages)
                    || !sameMessageAt(selection.endContext(), messages))) {
                clearSelection();
            }
        }
        lastMessages = messages;
        lastFontSizeForUi = fontSize;
    }

    private boolean sameMessageAt(int index, List<ChatLine> messages) {
        return index >= 0 && index < lastMessages.size() && index < messages.size()
                && lastMessages.get(index) == messages.get(index);
    }

    TextSelection selection() { return selection; }

    void clearSelection() {
        selection.clear();
        selecting = false;
        leftPending = false;
    }

    void close() {
        clearSelection();
        contextMenu.close();
        chatHitW = chatHitH = 0f;
    }

    void reset() {
        close();
        frame = BetterChatFrameLayout.empty();
        projection = VisorChatProjection.identity();
        lastMessages = List.of();
    }

    void bounds(float x, float y, float w, float h) {
        chatHitX = x; chatHitY = y; chatHitW = w; chatHitH = h;
    }

    void renderMenu(VisorChatPainter paint, VisorChatMouse mouse, float fontSize) {
        if (contextMenu.isOpen()) {
            try (var ignored = RenderWarpStack.push(RenderWarp.IDENTITY)) {
                contextMenu.render(paint, (float) mouse.screenX(), (float) mouse.screenY(), fontSize);
            }
        }
    }

    HoverTip resolveHover(Minecraft mc, VisorChatMouse mouse, HoverTip hoverTip) {
        if (!mouse.valid()) return null;
        PickResult hover = frame.pick(mouse.fx(), mouse.fy());
        boolean overSuggestWindow = suggestions.isInsideSuggestWindow(mouse.fx(), mouse.fy());
        if (hover != null && hover.glyph().item() != null && !hover.glyph().item().isEmpty() && !overSuggestWindow) {
            hoverTip = ChatHoverUtil.buildItemTip(hover.glyph().item(), mc, false);
        } else if (hover != null && hover.glyph().hover() != null && !overSuggestWindow) {
            hoverTip = ChatHoverUtil.fromHover(hover.glyph().hover(), mc);

        }

        if (selecting) {
            hoverTip = null;

        }

        if (!selecting && !overSuggestWindow && hoverTip == null && hover != null) {
            String raw = hover.line().message().text().getString();
            String word = wordAt(raw, hover.glyph().charIndex());
            if (!word.isEmpty()) {
                boolean looksLikeItem = (word.startsWith("[") && word.contains("]"));
                HoverTip cached = ChatHoverUtil.inferFromDisplay(word, looksLikeItem, mc);
                if (cached != null) {
                    hoverTip = cached;

                }
            }
            if (hoverTip == null) {
                List<String> nickCandidates = ChatNameUtil.extractNicks(raw);
                String normalized = ChatNameUtil.normalizeNickCandidate(word);
                String targetNick = null;
                if (!normalized.isEmpty()
                        && ChatNameUtil.isNickLike(normalized)
                        && nickCandidates.stream().anyMatch(n -> n.equalsIgnoreCase(normalized))) {
                    targetNick = normalized;
                } else if (nickCandidates.size() == 1) {
                    targetNick = nickCandidates.getFirst();
                }
                if (targetNick != null) {
                    hoverTip = ChatHoverUtil.inferFromNick(targetNick, mc);

                }
            }
        }

        if (overSuggestWindow || contextMenu.isOpen()) {
            hoverTip = null;

        }
        return hoverTip;
    }

    boolean onScroll(double delta) {
        if (!BetterChat.isActive() || !(ClientScreen.current() instanceof ChatScreen)) return false;
        Minecraft mc = Minecraft.getInstance();
        VisorChatMouse mouse = VisorChatMouse.resolve(projection, combatant.client.input.MousePosition.xpos(mc), combatant.client.input.MousePosition.ypos(mc));
        if (suggestions.onScroll(mouse.fx(), mouse.fy(), delta)) return true;
        scroll.wheel(delta);
        return false;
    }

    boolean onMouseButton(double mx, double my, int button, boolean pressed) {
        if (!BetterChat.isActive() || !(ClientScreen.current() instanceof ChatScreen)) return false;
        VisorChatMouse mouse = VisorChatMouse.resolve(projection, mx, my);
        double fx = mouse.fx(), fy = mouse.fy();
        boolean left = button == combatant.client.input.InputKeys.MOUSE_LEFT;
        if (left && !pressed && leftPending) {
            leftPending = false;
            if (selecting) {
                selecting = false;
                return true;
            }
            PickResult released = frame.pick(fx, fy);
            if (released == null || released.line().messageIndex() != leftDownMsgIndex
                    || released.glyph().charIndex() != leftDownCharIndex) {
                return true;
            }
            boolean ctrlDown = controlDown();
            boolean handled = VisorChatMessageActions.handleClickEvent(leftDownStyle, ctrlDown);
            if (!handled && ctrlDown && leftDownMsgIndex >= 0 && leftDownMsgIndex < lastMessages.size()) {
                handled = VisorChatMessageActions.tryPrefillTellFromClick(lastMessages.get(leftDownMsgIndex), leftDownCharIndex);
            }
            if (!handled) selection.clear();
            return true;
        }
        if (contextMenu.onButton(mouse.screenX(), mouse.screenY(), left, pressed)) return true;
        if (!mouse.valid()) return false;
        if (suggestions.onButton(fx, fy, left, pressed)) return true;
        if (scroll.onJumpButton(fx, fy, left, pressed)) return true;
        if (scroll.onButton(fx, fy, left, pressed)) return true;
        if (left && input.onSearchButton(fx, fy, pressed)) return true;
        if (left && input.onCaretButton(projection, fx, fy, pressed)) {
            contextMenu.close();
            clearSelection();
            return true;
        }

        boolean contextPress = button == combatant.client.input.InputKeys.MOUSE_RIGHT && pressed;
        PickResult pick = contextPress ? frame.pickContext(fx, fy) : frame.pick(fx, fy);
        if (pick == null) {
            if (pressed && button == combatant.client.input.InputKeys.MOUSE_LEFT) {
                selection.clear();
                selecting = false;
                leftPending = false;
            }
            if (!pressed && button == combatant.client.input.InputKeys.MOUSE_LEFT) {
                selecting = false;
            }
            contextMenu.close();
            return false;
        }

        if (left) {
            if (pressed) {
                leftPending = true;
                leftDownFx = fx;
                leftDownFy = fy;
                leftDownMsgIndex = pick.line().messageIndex();
                leftDownCharIndex = pick.glyph().charIndex();
                leftDownStyle = isExactGlyphHit(pick, fx, fy) ? pick.glyph().style() : null;
                selecting = false;
                contextMenu.close();
                return true;
            }
        } else if (button == combatant.client.input.InputKeys.MOUSE_RIGHT) {
            if (pressed) {
                openContextMenu(pick, mouse.screenX(), mouse.screenY(), isExactGlyphHit(pick, fx, fy));
                return true;
            }
        }
        return false;
    }

    private static boolean controlDown() {
        return combatant.client.input.CombatantInput.state().isPressed(
                combatant.client.input.InputDevice.KEYBOARD, combatant.client.input.InputKeys.LEFT_CONTROL)
                || combatant.client.input.CombatantInput.state().isPressed(
                combatant.client.input.InputDevice.KEYBOARD, combatant.client.input.InputKeys.RIGHT_CONTROL);
    }

    void onMouseMove(double mx, double my) {
        if (!BetterChat.isActive() || !(ClientScreen.current() instanceof ChatScreen)) return;
        VisorChatMouse mouse = VisorChatMouse.resolve(projection, mx, my);
        double fx = mouse.fx(), fy = mouse.fy();
        if (!mouse.valid()) return;
        if (!leftPending && !selecting && (scroll.onMove(fy) || suggestions.onMove(fx, fy) || input.onCaretMove(projection, fx, fy))) return;
        if (leftPending && !selecting) {
            double dx = fx - leftDownFx;
            double dy = fy - leftDownFy;
            if (dx * dx + dy * dy >= DRAG_SELECT_THRESHOLD * DRAG_SELECT_THRESHOLD) {
                selection.begin(leftDownMsgIndex, leftDownCharIndex);
                selecting = true;
            } else {
                return;
            }
        }

        if (!selecting) return;
        PickResult pick = frame.pick(mouse.fx(), mouse.fy());
        if (pick == null) {
            pick = nearestFramePick(mouse.fx(), mouse.fy());
        }
        if (pick == null) return;
        selection.updateCaret(pick.line().messageIndex(), selectionCaretIndex(pick.glyph()));
    }

    boolean isInteractive(float mx, float my) {
        boolean inContext = contextMenu.contains(mx, my);
        double[] local = new double[2];
        if (!projection.warp().inverse(mx, my, local)) return inContext;
        double x = local[0], y = local[1];
        return inContext || input.contains(x, y) || suggestions.isInsideSuggestWindow(x, y)
                || scroll.isJumpButtonHovered(x, y)
                || scroll.isScrollbarHovered(x, y)
                || chatHitW > 0f && x >= chatHitX && x <= chatHitX + chatHitW
                && y >= chatHitY && y <= chatHitY + chatHitH;
    }

    int selectionCaretIndex(GlyphBox glyph) {
        if (glyph == null) return 0;
        return Math.max(glyph.charIndex(), glyph.charEndExclusive() - 1);
    }
    PickResult nearestFramePick(double mx, double my) {
        if (frame == null || frame.lines() == null || frame.lines().isEmpty()) return null;

        FrameLine bestLine = null;
        float bestDist = Float.MAX_VALUE;
        for (FrameLine line : frame.lines()) {
            float dy;
            if (my < line.y0()) {
                dy = (float) (line.y0() - my);
            } else if (my > line.y1() + LINE_SPACING) {
                dy = (float) (my - (line.y1() + LINE_SPACING));
            } else {
                dy = 0.0f;
            }

            if (dy < bestDist) {
                bestDist = dy;
                bestLine = line;
            }
        }

        if (bestLine == null || bestLine.glyphs().isEmpty()) return null;
        GlyphBox first = bestLine.glyphs().getFirst();
        GlyphBox last = bestLine.glyphs().getLast();
        GlyphBox glyph = mx <= first.x0() ? first : last;
        return new PickResult(bestLine, glyph);
    }
    private void openContextMenu(PickResult pick, double mx, double my, boolean exactGlyphHit) {
        String selected = selection.appliesTo(pick.line().messageIndex()) && selection.hasRange() ? selectedText() : null;
        contextMenu.show(mx, my, VisorChatMessageActions.entries(pick, exactGlyphHit, selected), lastFontSizeForUi);
    }

    boolean isExactGlyphHit(PickResult pick, double mx, double my) {
        if (pick == null || pick.glyph() == null) return false;
        GlyphBox glyph = pick.glyph();
        return mx >= glyph.x0() && mx <= glyph.x1() && my >= glyph.y0() && my <= glyph.y1();
    }
    boolean copySelectionToClipboard() {
        String selected = selectedText();
        if (selected.isEmpty()) return false;
        ClipboardUtil.copy(selected);
        return true;
    }
    String selectedText() {
        if (!selection.hasRange()) return "";
        if (lastMessages == null || lastMessages.isEmpty()) return "";

        int startMsg = Math.clamp(selection.startContext(), 0, lastMessages.size() - 1);
        int endMsg = Math.clamp(selection.endContext(), 0, lastMessages.size() - 1);
        if (endMsg < startMsg) return "";

        StringBuilder out = new StringBuilder();
        for (int msgIdx = startMsg; msgIdx <= endMsg; msgIdx++) {
            ChatLine line = lastMessages.get(msgIdx);
            if (line == null || line.text() == null) continue;

            String full = line.text().getString();
            int len = full.length();
            int start = selection.startForLine(msgIdx);
            int end = selection.endForLine(msgIdx);

            int from = start == Integer.MIN_VALUE ? 0 : Math.clamp(start, 0, len);
            int toInclusive = end == Integer.MAX_VALUE ? Math.max(0, len - 1) : Math.clamp(end, 0, Math.max(0, len - 1));
            int to = Math.clamp(toInclusive + 1, 0, len);

            if (to > from) {
                if (!out.isEmpty()) out.append(' ');
                out.append(safeSub(full, from, to));
            }
        }
        return out.toString();
    }
}
