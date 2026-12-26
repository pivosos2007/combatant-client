/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.render.engine.text.RuntimeTextLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;

/** Maintains BetterChat search state and dispatches asynchronous searches. */
public enum BetterChatSearch {
    ;
    private static volatile boolean active = false;
    private static final combatant.client.input.minecraft.CombatantTextInputTarget INPUT_TARGET = value -> {
        if (!active || value == null || value.isEmpty()) return false;
        append(value);
        return true;
    };
    private static long requestGeneration;
    private static final int MAX_QUERY_CHARS = 256;
    private static final WeakHashMap<ChatLine, String> LOWERCASE_CACHE = new WeakHashMap<>();
    private static volatile String text = "";
    private static volatile boolean busy = false;
    private static volatile List<ChatLine> results = null;
    private static volatile int matchCount = 0;
    private static volatile String lastCompletedNeedle = "";
    private static volatile long lastStoreRevision = -1L;
    private static volatile BetterChatStore lastStore = null;
    private static volatile List<ChatLine> lastCompletedResults = null;

    public static boolean isActive() {
        return active;
    }

    public static void setActive(boolean v) {
        active = v;
        if (v) {
            net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
            if (minecraft != null && minecraft.getWindow() != null) {
                combatant.client.input.minecraft.CombatantTextInputBridge.focus(
                        INPUT_TARGET, 0, 0, minecraft.getWindow().getScreenWidth(), minecraft.getWindow().getScreenHeight());
            }
        } else {
            combatant.client.input.minecraft.CombatantTextInputBridge.blur(INPUT_TARGET);
        }
    }

    public static void deactivate() {
        active = false;
        combatant.client.input.minecraft.CombatantTextInputBridge.blur(INPUT_TARGET);
        reset();
    }

    public static String getText() {
        return text;
    }

    public static synchronized void setText(String value) {
        String cleaned = value == null ? "" : value.replace("\r", " ").replace("\n", " ");
        String next = cleaned.substring(0, RuntimeTextLayout.safeUtf16End(cleaned, MAX_QUERY_CHARS));
        if (next.equals(text)) return;
        invalidateResults();
        text = next;
    }

    private static void invalidateResults() {
        requestGeneration++;
        results = null;
        matchCount = 0;
        busy = false;
    }

    public static boolean hasCompletedQuery() {
        return results != null;
    }

    static synchronized List<ChatLine> resultsFor(BetterChatStore store) {
        return store == lastStore ? results : null;
    }

    public static boolean hasQuery() {
        return !text.isEmpty();
    }

    public static boolean isBusy() {
        return busy;
    }

    public static int matchCount() {
        return matchCount;
    }

    public static List<ChatLine> results() {
        return results;
    }

    static synchronized void clearCache() {
        LOWERCASE_CACHE.clear();
        invalidateResults();
        text = "";
        lastCompletedNeedle = "";
        lastCompletedResults = null;
        lastStoreRevision = -1L;
        lastStore = null;
    }

    static synchronized String cachedLower(ChatLine line) {
        if (line == null) return "";
        String cached = LOWERCASE_CACHE.get(line);
        if (cached != null) return cached;
        String lower = line.text().getString().toLowerCase(Locale.ROOT);
        LOWERCASE_CACHE.put(line, lower);
        return lower;
    }

    static List<ChatLine> filterLines(List<ChatLine> candidates, String needle) {
        if (candidates == null || candidates.isEmpty() || needle == null || needle.isEmpty()) return List.of();
        List<ChatLine> out = new ArrayList<>();
        for (int i = 0, n = candidates.size(); i < n; i++) {
            ChatLine line = candidates.get(i);
            if (cachedLower(line).contains(needle)) {
                out.add(line);
            }
        }
        return List.copyOf(out);
    }

    static boolean canNarrow(BetterChatStore currentStore, long currentRevision,
                             BetterChatStore prevStore, long prevRevision,
                             String prevNeedle, String nextNeedle,
                             List<ChatLine> prevResults) {
        return currentStore != null
                && currentStore == prevStore
                && currentRevision == prevRevision
                && prevResults != null
                && prevNeedle != null
                && !prevNeedle.isEmpty()
                && nextNeedle != null
                && nextNeedle.startsWith(prevNeedle);
    }

    public static void append(int codePoint) {
        if (!Character.isValidCodePoint(codePoint) || codePoint < 32
                || codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE) return;
        append(new String(Character.toChars(codePoint)));
    }

    public static synchronized void append(String value) {
        if (value == null || value.isEmpty()) return;
        if (text.length() < MAX_QUERY_CHARS) setText(text + value);
    }

    public static void clearText() {
        reset();
    }

    public static synchronized void backspace() {
        if (text.isEmpty()) return;
        setText(text.substring(0, RuntimeTextLayout.previousClusterStart(text, text.length())));
    }

    public static void reset() {
        clearCache();
    }

    /** Narrow a completed search only while the store and its revision still match. */
    public static void startSearch(BetterChatStore store) {
        startSearch(store, ForkJoinPool.commonPool());
    }

    static synchronized void startSearch(BetterChatStore store, Executor executor) {
        invalidateResults();
        if (store == null || text.isEmpty()) return;
        final long req = requestGeneration;
        final String needle = text.toLowerCase(Locale.ROOT);
        final long storeRevision = store.revision();
        final List<ChatLine> narrowedBase = canNarrow(store, storeRevision,
                lastStore, lastStoreRevision, lastCompletedNeedle, needle, lastCompletedResults)
                ? lastCompletedResults : null;
        busy = true;
        CompletableFuture.runAsync(() -> {
            if (!isCurrent(req)) return;
            List<ChatLine> source = narrowedBase != null ? narrowedBase : store.snapshot();
            List<ChatLine> out = filterLines(source, needle);
            publish(req, store, storeRevision, needle, out);
        }, executor);
    }

    private static synchronized boolean isCurrent(long request) {
        return requestGeneration == request;
    }

    private static synchronized void publish(long request,
                                             BetterChatStore store,
                                             long storeRevision,
                                             String needle,
                                             List<ChatLine> matches) {
        if (!isCurrent(request)) return;
        results = matches;
        matchCount = matches.size();
        lastStore = store;
        lastStoreRevision = storeRevision;
        lastCompletedNeedle = needle;
        lastCompletedResults = matches;
        busy = false;
    }
}
