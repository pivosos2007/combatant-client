/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class BetterChatUxAndCacheTest {
    @AfterEach
    void cleanup() {
        BetterChatSearch.clearCache();
        BetterChatSearch.reset();
    }

    @Test
    void stripHoverDelimitersMatchesLegacyRegexAcrossInputs() {
        List<String> samples = List.of(
                "",
                "plain message",
                "  [Diamond Sword]  ",
                "<PlayerName> hello\u201A world",
                "[[<>]]\u201A",
                "no delimiters here"
        );
        for (String sample : samples) {
            String expected = sample.replaceAll("[\\[\\]<>\u201A]", "").trim();
            assertEquals(expected, BetterChatMessageLayout.stripHoverDelimiters(sample), sample);
        }
        assertEquals("", BetterChatMessageLayout.stripHoverDelimiters(null));
    }

    @Test
    void formatTimestampCachedMatchesFormatterAndReusesStrings() {
        long ms = 1_700_000_123_456L;
        LocalDateTime dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault());
        String expectedHhMm = dt.format(DateTimeFormatter.ofPattern("HH:mm"));
        String expectedHhMmSs = dt.format(DateTimeFormatter.ofPattern("HH:mm:ss"));

        String a = VisorChatMessagePainter.formatTimestampCached(ms, false, false);
        String b = VisorChatMessagePainter.formatTimestampCached(ms + 5_000L, false, false);
        assertEquals(expectedHhMm, a);
        assertSame(a, b);

        String c = VisorChatMessagePainter.formatTimestampCached(ms, true, true);
        String d = VisorChatMessagePainter.formatTimestampCached(ms + 100L, true, true);
        assertEquals("[" + expectedHhMmSs + "]", c);
        assertSame(c, d);
    }

    @Test
    void scrollStateTracksUnreadAndSupportsJumpHelpers() {
        VisorChatScrollState scroll = new VisorChatScrollState();
        scroll.maxScrollLines = 40;
        scroll.sbVisibleLines = 10;

        scroll.scrollOffsetLines = 2;
        scroll.onNewMessage();
        assertEquals(0, scroll.scrollOffsetLines);
        assertEquals(0, scroll.unreadCount);

        scroll.scrollOffsetLines = 5;
        scroll.onNewMessage();
        scroll.onNewMessage();
        assertEquals(2, scroll.unreadCount);

        scroll.scrollPage(1);
        assertEquals(14, scroll.scrollOffsetLines);
        assertEquals(2, scroll.unreadCount);

        scroll.scrollToTop();
        assertEquals(40, scroll.scrollOffsetLines);

        scroll.scrollToBottom();
        assertEquals(0, scroll.scrollOffsetLines);
        assertEquals(0, scroll.unreadCount);

        scroll.scrollOffsetLines = 8;
        scroll.onNewMessage();
        scroll.close();
        assertEquals(0, scroll.scrollOffsetLines);
        assertEquals(0, scroll.unreadCount);
    }

    @Test
    void editingAndClearingInvalidatePublishedAndQueuedSearches() {
        BetterChatStore store = new BetterChatStore();
        store.add(Component.literal("hello"), 1000L);
        BetterChatSearch.setText("hello");
        assertFalse(BetterChatSearch.hasCompletedQuery());
        BetterChatSearch.startSearch(store, Runnable::run);
        assertEquals(1, BetterChatSearch.matchCount());
        assertNull(BetterChatSearch.resultsFor(new BetterChatStore()));
        BetterChatSearch.append("!");
        assertFalse(BetterChatSearch.hasCompletedQuery());
        assertNull(BetterChatSearch.results());
        BetterChatSearch.startSearch(store, Runnable::run);
        assertTrue(BetterChatSearch.hasCompletedQuery());
        assertEquals(0, BetterChatSearch.matchCount());
        BetterChatSearch.backspace();
        var queued = new java.util.ArrayList<Runnable>();
        BetterChatSearch.startSearch(store, queued::add);
        assertTrue(BetterChatSearch.isBusy());
        store.clear();
        BetterChatSearch.clearCache();
        queued.getFirst().run();
        assertFalse(BetterChatSearch.isBusy());
        assertFalse(BetterChatSearch.hasQuery());
        assertNull(BetterChatSearch.results());
        assertEquals(0, BetterChatSearch.matchCount());
    }

    @Test
    void searchCachesLowercaseAndNarrowsIncrementallyOnSameRevision() {
        BetterChatStore store = new BetterChatStore();
        ChatLine l1 = new ChatLine(Component.literal("Hello Diamond World"), 1000L);
        ChatLine l2 = new ChatLine(Component.literal("Hello Emerald World"), 2000L);
        ChatLine l3 = new ChatLine(Component.literal("Goodbye Stone"), 3000L);
        List<ChatLine> all = List.of(l1, l2, l3);

        String lower1 = BetterChatSearch.cachedLower(l1);
        assertSame(lower1, BetterChatSearch.cachedLower(l1));
        assertEquals("hello diamond world", lower1);

        List<ChatLine> first = BetterChatSearch.filterLines(all, "hello");
        assertEquals(List.of(l1, l2), first);
        assertTrue(BetterChatSearch.canNarrow(store, 5L, store, 5L, "hello", "hello d", first));
        assertFalse(BetterChatSearch.canNarrow(store, 6L, store, 5L, "hello", "hello d", first));
        assertFalse(BetterChatSearch.canNarrow(store, 5L, store, 5L, "hello", "world", first));

        List<ChatLine> narrowed = BetterChatSearch.filterLines(first, "hello d");
        assertEquals(List.of(l1), narrowed);
    }

    @Test
    void searchMatchRangesMapExpandingLowercaseOffsetsBackToRawIndices() {
        String raw = "\u0130stanbul target";
        String lower = raw.toLowerCase(java.util.Locale.ROOT);
        List<int[]> target = VisorChatMessagePainter.findSearchMatchRanges(raw, lower, "target");
        assertEquals(1, target.size());
        assertEquals("target", raw.substring(target.getFirst()[0], target.getFirst()[1]));

        List<int[]> dottedI = VisorChatMessagePainter.findSearchMatchRanges(
                raw, lower, "\u0130".toLowerCase(java.util.Locale.ROOT));
        assertEquals(1, dottedI.size());
        assertEquals("\u0130", raw.substring(dottedI.getFirst()[0], dottedI.getFirst()[1]));
    }
}
