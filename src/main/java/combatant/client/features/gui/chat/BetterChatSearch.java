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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

/** Maintains BetterChat search state and dispatches asynchronous searches. */
public enum BetterChatSearch {
    ;
    private static boolean active = false;
    private static final combatant.client.input.minecraft.CombatantTextInputTarget INPUT_TARGET = value -> {
        if (!active || value == null || value.isEmpty()) return false;
        append(value);
        return true;
    };
    private static final AtomicLong REQUEST = new AtomicLong(0);
    private static final int MAX_QUERY_CHARS = 256;
    private static String text = "";
    private static volatile boolean busy = false;
    private static volatile List<ChatLine> results = null;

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
        if (value == null || value.isEmpty()) {
            REQUEST.incrementAndGet();
            text = "";
            results = null;
            busy = false;
            return;
        }
        String cleaned = value.replace("\r", " ").replace("\n", " ");
        text = cleaned.substring(0, RuntimeTextLayout.safeUtf16End(cleaned, MAX_QUERY_CHARS));
    }

    public static boolean hasQuery() {
        return !text.isEmpty();
    }

    public static boolean isBusy() {
        return busy;
    }

    public static List<ChatLine> results() {
        return results;
    }

    public static void append(int codePoint) {
        if (!Character.isValidCodePoint(codePoint) || codePoint < 32
                || codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE) return;
        append(new String(Character.toChars(codePoint)));
    }

    public static void append(String value) {
        if (value == null || value.isEmpty()) return;
        String cleaned = value.replace("\r", " ").replace("\n", " ");
        if (cleaned.isEmpty()) return;
        if (text.length() >= MAX_QUERY_CHARS) return;
        String combined = text + cleaned;
        int end = RuntimeTextLayout.safeUtf16End(combined, MAX_QUERY_CHARS);
        if (end >= text.length()) text = combined.substring(0, end);
    }

    public static synchronized void clearText() {
        REQUEST.incrementAndGet();
        text = "";
        results = null;
        busy = false;
    }

    public static void backspace() {
        if (text.isEmpty()) return;
        text = text.substring(0, RuntimeTextLayout.previousClusterStart(text, text.length()));
    }

    public static synchronized void reset() {
        REQUEST.incrementAndGet();
        text = "";
        busy = false;
        results = null;
    }

    /**
     * Start async search across full store.
     */
    public static synchronized void startSearch(BetterChatStore store) {
        if (store == null) {
            busy = false;
            return;
        }
        if (text.isEmpty()) {
            busy = false;
            results = null;
            return;
        }
        final long req = REQUEST.incrementAndGet();
        busy = true;
        String needle = text.toLowerCase(Locale.ROOT);
        CompletableFuture.runAsync(() -> {
            List<ChatLine> snap = store.snapshot();
            List<ChatLine> out = new ArrayList<>(snap.size());
            for (ChatLine line : snap) {
                if (line.text().getString().toLowerCase(Locale.ROOT).contains(needle)) {
                    out.add(line);
                }
            }
            publish(req, out);
        });
    }
    private static synchronized void publish(long request, List<ChatLine> matches) {
        if (REQUEST.get() != request) return;
        results = List.copyOf(matches);
        busy = false;
    }
}
