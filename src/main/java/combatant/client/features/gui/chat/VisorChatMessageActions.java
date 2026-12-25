/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.command.CommandManager;
import combatant.client.features.gui.chat.BetterChatFrameLayout.GlyphBox;
import combatant.client.features.gui.chat.BetterChatFrameLayout.PickResult;
import combatant.client.features.gui.chat.ChatHoverUtil.HoverTip;
import combatant.client.features.gui.chat.actions.ChatMessageActions;
import combatant.client.features.gui.chat.actions.MessageActionRegistry;
import combatant.client.features.gui.chat.rich.BetterChatMessage;
import combatant.client.features.gui.chat.rich.ItemNode;
import combatant.client.features.gui.chat.rich.TextNode;
import combatant.client.features.gui.hud.draggable.impl.BetterChat;
import combatant.client.mixins.accessors.ChatScreenAccessor;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.text.ChatNameUtil;
import combatant.client.util.text.ClipboardUtil;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;

import static combatant.client.features.gui.chat.VisorChatSupport.setCursorSafe;
import static combatant.client.features.gui.chat.VisorChatSupport.wordAt;

final class VisorChatMessageActions {
    static ItemStack resolveItemFromStyle(Style style) {
        if (style == null) return ItemStack.EMPTY;
        HoverEvent hover = style.getHoverEvent();
        if (!(hover instanceof HoverEvent.ShowItem(net.minecraft.world.item.ItemStackTemplate template))) {
            return ItemStack.EMPTY;
        }
        return resolveCachedItem(template.create());
    }
    static ItemStack resolveCachedItem(ItemStack source) {
        if (source == null || source.isEmpty()) return ItemStack.EMPTY;
        BetterChatHoverCache cache = BetterChatStoreManager.getActiveCache();
        if (cache == null) return source.copy();
        String key = BetterChatStoreManager.hoverItemKey(source);
        ItemStack cached = cache.getItem(key);
        return cached.isEmpty() ? source.copy() : cached;
    }
    static ItemStack resolvePreviewItem(PickResult pick, boolean exactGlyphHit) {
        if (pick == null) return ItemStack.EMPTY;
        GlyphBox glyph = pick.glyph();
        if (exactGlyphHit && glyph != null) {
            if (glyph.item() != null && !glyph.item().isEmpty()) return glyph.item().copy();
            ItemStack styled = resolveItemFromStyle(glyph.style());
            if (!styled.isEmpty()) return styled;
        }

        if (exactGlyphHit && pick.line() != null && pick.line().message() != null) {
            String raw = pick.line().message().text().getString();
            HoverTip inferred = ChatHoverUtil.inferFromDisplay(
                    wordAt(raw, glyph == null ? 0 : glyph.charIndex()),
                    true,
                    Minecraft.getInstance()
            );
            if (inferred != null && inferred.item() != null && !inferred.item().isEmpty()) {
                return inferred.item().copy();
            }
        }

        BetterChatMessage message = pick.line() != null && pick.line().message() != null
                ? pick.line().message().message()
                : null;
        if (message == null) return ItemStack.EMPTY;

        ItemStack found = ItemStack.EMPTY;
        for (var node : message.nodes()) {
            ItemStack candidate = ItemStack.EMPTY;
            if (node instanceof ItemNode item) {
                candidate = resolveCachedItem(item.stack());
            } else if (node instanceof TextNode text) {
                final ItemStack[] fromText = {ItemStack.EMPTY};
                text.component().visitWithoutResult((style, value) -> {
                    if (fromText[0].isEmpty()) fromText[0] = resolveItemFromStyle(style);
                    return java.util.Optional.empty();
                }, Style.EMPTY);
                candidate = fromText[0];
            }
            if (candidate.isEmpty()) continue;
            if (!found.isEmpty() && !sameItemIdentity(found, candidate)) {
                return ItemStack.EMPTY;
            }
            found = candidate.copy();
        }
        return found;
    }
    static boolean sameItemIdentity(ItemStack left, ItemStack right) {
        return left.getItem() == right.getItem()
                && left.getCount() == right.getCount()
                && java.util.Objects.equals(left.getComponents(), right.getComponents());
    }
    static List<VisorChatContextMenu.MenuEntry> entries(PickResult pick, boolean exactGlyphHit, String selected) {
        List<VisorChatContextMenu.MenuEntry> entries = new ArrayList<>();
        ChatLine msg = pick.line().message();
        String full = msg.text().getString();
        BetterChat settings = BetterChat.get();
        long ts = msg.timestampMs();
        boolean tsEnabled = settings != null && settings.timestampEnabled();
        boolean tsUnix = settings != null && settings.timestampHoverUnix();

        if (selected != null) {
            entries.add(new VisorChatContextMenu.MenuEntry(I18n.get("better_chat.context.copy_selection"), () -> ClipboardUtil.copy(selected)));
        } else {
            entries.add(new VisorChatContextMenu.MenuEntry(I18n.get("better_chat.context.copy_message"), () -> ClipboardUtil.copy(full)));
        }

        ItemStack previewItem = resolvePreviewItem(pick, exactGlyphHit);
        if (!previewItem.isEmpty()) {
            ItemStack stack = previewItem.copy();
            entries.add(new VisorChatContextMenu.MenuEntry(
                    I18n.get("better_chat.context.preview_item"),
                    () -> BetterChatItemInteraction.tryOpenPreview(stack)
            ));
        }

        ContextActionResolution resolved = resolveMessageContextActions(pick, exactGlyphHit);
        if (resolved.targetNick() != null && isOnlinePlayer(resolved.targetNick())) {
            String nickToTell = resolved.targetNick();
            entries.add(new VisorChatContextMenu.MenuEntry(I18n.get("better_chat.context.reply"), () -> prefillTell(nickToTell)));
        }

        if (resolved.entityUuid() != null && !resolved.entityUuid().isEmpty()) {
            String uuidToCopy = resolved.entityUuid();
            entries.add(new VisorChatContextMenu.MenuEntry(I18n.get("better_chat.context.copy_uuid"), () -> ClipboardUtil.copy(uuidToCopy)));
        }

        appendResolvedClickActions(entries, resolved.clickEvents());
        String actionToken = msg.rawMessage().actionToken();
        if (actionToken != null) {
            for (MessageActionRegistry.OfferedAction offered : ChatMessageActions.actions(actionToken)) {
                String actionId = offered.qualifiedId();
                MessageActionRegistry.Action action = offered.action();
                if (action.enabled()) {
                    entries.add(new VisorChatContextMenu.MenuEntry(action.label(), () -> ChatMessageActions.invoke(actionToken, actionId)));
                }
            }
        }

        if (tsEnabled) {
            entries.add(new VisorChatContextMenu.MenuEntry(I18n.get("better_chat.context.copy_time"), () -> ClipboardUtil.copy(VisorChatMessagePainter.formatTimestamp(ts, settings.timestampSeconds()))));
            entries.add(new VisorChatContextMenu.MenuEntry(I18n.get("better_chat.context.copy_date"), () -> ClipboardUtil.copy(VisorChatMessagePainter.formatDate(ts))));
            if (tsUnix) {
                entries.add(new VisorChatContextMenu.MenuEntry(I18n.get("better_chat.context.copy_unix"), () -> ClipboardUtil.copy(String.valueOf(ts / 1000L))));
            }
        }

        return entries;
    }
    static ContextActionResolution resolveMessageContextActions(PickResult pick, boolean exactGlyphHit) {
        if (pick == null || pick.line() == null || pick.line().message() == null) {
            return ContextActionResolution.empty();
        }

        ChatLine line = pick.line().message();
        BetterChatMessage message = line.message();
        String full = line.text().getString();
        GlyphBox glyph = pick.glyph();

        String targetNick = null;
        List<String> nickCandidates = ChatNameUtil.extractNicks(full);
        if (exactGlyphHit && glyph != null) {
            String hovered = ChatNameUtil.normalizeNickCandidate(wordAt(full, glyph.charIndex()));
            if (!hovered.isEmpty()
                    && ChatNameUtil.isNickLike(hovered)
                    && nickCandidates.stream().anyMatch(n -> n.equalsIgnoreCase(hovered))) {
                targetNick = hovered;
            }
        }
        if (targetNick == null && nickCandidates.size() == 1) {
            targetNick = nickCandidates.getFirst();
        }

        String exactUuid = exactGlyphHit && glyph != null ? entityUuidFromStyle(glyph.style()) : null;
        String entityUuid = exactUuid != null ? exactUuid : uniqueEntityUuid(message);
        if (entityUuid == null && targetNick != null) {
            entityUuid = onlinePlayerUuid(targetNick);
        }

        LinkedHashMap<String, ClickEvent> clickEvents = new LinkedHashMap<>();
        if (exactGlyphHit && glyph != null) {
            addContextClickEvent(clickEvents, glyph.style() == null ? null : glyph.style().getClickEvent());
        }
        collectMessageClickEvents(message, clickEvents);

        return new ContextActionResolution(targetNick, entityUuid, List.copyOf(clickEvents.values()));
    }
    static void appendResolvedClickActions(List<VisorChatContextMenu.MenuEntry> entries, List<ClickEvent> events) {
        if (events == null || events.isEmpty()) return;
        for (ClickEvent evt : events) {
            if (evt instanceof ClickEvent.RunCommand run && ChatMessageActions.isLocalActionCommand(run.command())) continue;
            switch (evt) {
                case ClickEvent.OpenUrl openUrl -> {
                    String value = openUrl.uri().toString();
                    String summary = contextValueSummary(value);
                    entries.add(new VisorChatContextMenu.MenuEntry(
                            I18n.get("better_chat.context.open_link", summary),
                            () -> handleClickEvent(evt, true)
                    ));
                    entries.add(new VisorChatContextMenu.MenuEntry(
                            I18n.get("better_chat.context.copy_link", summary),
                            () -> ClipboardUtil.copy(value)
                    ));
                }
                case ClickEvent.OpenFile openFile -> {
                    String value = openFile.path();
                    entries.add(new VisorChatContextMenu.MenuEntry(
                            I18n.get("better_chat.context.open_file", contextValueSummary(value)),
                            () -> handleClickEvent(evt, true)
                    ));
                }
                case ClickEvent.RunCommand run -> {
                    String value = run.command();
                    entries.add(new VisorChatContextMenu.MenuEntry(
                            I18n.get("better_chat.context.insert_command", contextValueSummary(value)),
                            () -> prefillChat(value)
                    ));
                }
                case ClickEvent.SuggestCommand suggest -> {
                    String value = suggest.command();
                    entries.add(new VisorChatContextMenu.MenuEntry(
                            I18n.get("better_chat.context.insert_command", contextValueSummary(value)),
                            () -> prefillChat(value)
                    ));
                }
                case ClickEvent.CopyToClipboard copy -> {
                    String value = copy.value();
                    entries.add(new VisorChatContextMenu.MenuEntry(
                            I18n.get("better_chat.context.copy_value", contextValueSummary(value)),
                            () -> ClipboardUtil.copy(value)
                    ));
                }
                default -> {
                }
            }
        }
    }
    static void collectMessageClickEvents(BetterChatMessage message, Map<String, ClickEvent> out) {
        if (message == null || out == null) return;
        for (var node : message.nodes()) {
            if (!(node instanceof TextNode text)) continue;
            text.component().visitWithoutResult((style, value) -> {
                addContextClickEvent(out, style == null ? null : style.getClickEvent());
                return java.util.Optional.empty();
            }, Style.EMPTY);
        }
    }
    static void addContextClickEvent(Map<String, ClickEvent> out, ClickEvent evt) {
        if (out == null || evt == null) return;
        String value = clickEventValue(evt);
        if (value == null || value.isEmpty()) return;
        String family = switch (evt) {
            case ClickEvent.OpenUrl ignored -> "open_url";
            case ClickEvent.OpenFile ignored -> "open_file";
            case ClickEvent.RunCommand ignored -> "insert_command";
            case ClickEvent.SuggestCommand ignored -> "insert_command";
            case ClickEvent.CopyToClipboard ignored -> "copy_value";
            default -> null;
        };
        if (family == null) return;
        out.putIfAbsent(family + '\u0000' + value, evt);
    }
    static String uniqueEntityUuid(BetterChatMessage message) {
        if (message == null) return null;
        String[] found = {null};
        boolean[] ambiguous = {false};
        for (var node : message.nodes()) {
            if (!(node instanceof TextNode text)) continue;
            text.component().visitWithoutResult((style, value) -> {
                String uuid = entityUuidFromStyle(style);
                if (uuid != null) {
                    if (found[0] == null) {
                        found[0] = uuid;
                    } else if (!found[0].equals(uuid)) {
                        ambiguous[0] = true;
                    }
                }
                return java.util.Optional.empty();
            }, Style.EMPTY);
            if (ambiguous[0]) return null;
        }
        return found[0];
    }
    static String entityUuidFromStyle(Style style) {
        if (style == null) return null;
        HoverEvent hover = style.getHoverEvent();
        if (hover instanceof HoverEvent.ShowEntity(HoverEvent.EntityTooltipInfo entity)) {
            return entity.uuid.toString();
        }
        return null;
    }
    static String contextValueSummary(String value) {
        if (value == null) return "";
        String normalized = value.replace('\n', ' ').replace('\r', ' ').trim();
        final int max = 34;
        if (normalized.length() <= max) return normalized;
        return normalized.substring(0, max - 1) + "…";
    }
    static boolean handleClickEvent(Style style, boolean ctrlDown) {
        if (style == null) return false;
        return handleClickEvent(style.getClickEvent(), ctrlDown);
    }
    static boolean handleClickEvent(ClickEvent evt, boolean ctrlDown) {
        if (evt == null) return false;
        String val = clickEventValue(evt);
        if (val == null || val.isEmpty()) return false;
        try {
            if (evt instanceof ClickEvent.OpenUrl || evt instanceof ClickEvent.OpenFile) {
                Minecraft mc = Minecraft.getInstance();
                java.net.URI uri = evt instanceof ClickEvent.OpenFile
                        ? java.nio.file.Path.of(val).toUri() : java.net.URI.create(val);
                if (ClientScreen.current() instanceof ChatScreen chat) {
                    ClientScreen.show(mc, new ConfirmLinkScreen(confirm -> {
                        if (confirm) com.mojang.blaze3d.Blaze3D.openUri(uri);
                        ClientScreen.show(mc, chat);
                    }, uri, false));
                } else {
                    com.mojang.blaze3d.Blaze3D.openUri(uri);
                }
                return true;
            } else if (evt instanceof ClickEvent.CopyToClipboard) {
                ClipboardUtil.copy(val);
                return true;
            } else if (evt instanceof ClickEvent.RunCommand && ChatMessageActions.isLocalActionCommand(val)) {
                return CommandManager.handle(val);
            } else if (evt instanceof ClickEvent.RunCommand && val.startsWith("@")) {
                return CommandManager.handle(val);
            } else if (evt instanceof ClickEvent.SuggestCommand || evt instanceof ClickEvent.RunCommand) {

                if (!ctrlDown) return false;
                prefillChat(val);
                return true;
            } else {
                return false;
            }
        } catch (Exception e) {
            return false;
        }
    }
    static String clickEventValue(ClickEvent evt) {
        return switch (evt) {
            case ClickEvent.OpenUrl openUrl -> openUrl.uri().toString();
            case ClickEvent.OpenFile openFile -> openFile.path();
            case ClickEvent.RunCommand run -> run.command();
            case ClickEvent.SuggestCommand sug -> sug.command();
            case ClickEvent.CopyToClipboard copy -> copy.value();
            case ClickEvent.ShowDialog showDialog -> showDialog.dialog().value().toString();
            case ClickEvent.ChangePage changePage -> String.valueOf(changePage.page());
            case ClickEvent.Custom custom -> custom.id().toString();
            default -> null;
        };
    }
    static boolean tryPrefillTellFromClick(ChatLine message, int charIndex) {
        if (message == null) return false;
        String full = message.text().getString();
        List<String> nickCandidates = ChatNameUtil.extractNicks(full);
        if (nickCandidates.isEmpty()) return false;

        String hovered = ChatNameUtil.normalizeNickCandidate(wordAt(full, charIndex));
        String targetNick = null;
        if (!hovered.isEmpty()
                && ChatNameUtil.isNickLike(hovered)
                && nickCandidates.stream().anyMatch(n -> n.equalsIgnoreCase(hovered))) {
            targetNick = hovered;
        } else if (nickCandidates.size() == 1) {
            targetNick = nickCandidates.getFirst();
        }
        if (!isOnlinePlayer(targetNick)) return false;
        prefillTell(targetNick);
        return true;
    }
    static void prefillChat(String value) {
        if (value == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (!(ClientScreen.current() instanceof ChatScreen chatScreen)) return;
        EditBox field = ((ChatScreenAccessor) chatScreen).getChatField();
        if (field == null) return;
        field.setValue(value);
        setCursorSafe(field, value.length());
    }
    static void prefillTell(String nick) {
        Minecraft mc = Minecraft.getInstance();
        if (!(ClientScreen.current() instanceof ChatScreen chatScreen)) return;
        if (!isOnlinePlayer(nick)) return;
        EditBox field = ((ChatScreenAccessor) chatScreen).getChatField();
        if (field == null) return;
        String value = "/tell " + nick + " ";
        field.setValue(value);
    }
    static boolean isOnlinePlayer(String nick) {
        return onlinePlayerUuid(nick) != null;
    }
    static String onlinePlayerUuid(String nick) {
        if (nick == null || nick.isEmpty()) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.player.connection == null) return null;
        return mc.player.connection.getOnlinePlayers().stream()
                .filter(e -> e.getProfile() != null && nick.equalsIgnoreCase(e.getProfile().name()))
                .map(e -> e.getProfile().id().toString())
                .findFirst()
                .orElse(null);
    }


    private record ContextActionResolution(String targetNick, String entityUuid, List<ClickEvent> clickEvents) {
    static ContextActionResolution empty() {
            return new ContextActionResolution(null, null, List.of());
        }
    }

}
