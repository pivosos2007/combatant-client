/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.gui.hud.draggable.impl.BetterChat;
import java.util.List;
import net.minecraft.util.Mth;

final class VisorChatViewState {
    private long lastNs;
    private long nowMs;
    private float open;
    private float delta;
    private float scrollShift;
    private ChatLine lastTail;

    void advance(boolean active, BetterChat settings) {
        long now = System.nanoTime();
        delta = lastNs == 0L ? 0f : Math.min(0.05f, Math.max(0f, (now - lastNs) / 1e9f));
        lastNs = now;
        nowMs = System.currentTimeMillis();
        float target = active ? 1f : 0f;
        float step = delta / Math.max(0.01f, settings.transitionSeconds());
        open = target > open ? Math.min(target, open + step) : Math.max(target, open - step);
        scrollShift *= (float) Math.exp(-delta * 15f);
        if (scrollShift < 0.05f) scrollShift = 0f;
    }

    void reset() {
        lastNs = 0L;
        open = 0f;
        scrollShift = 0f;
        lastTail = null;
    }

    float approach(float value, float target, float rate) {
        return target + (value - target) * (float) Math.exp(-delta * rate);
    }

    float openness() { return smooth(open); }

    float updateTail(List<BetterChatMessageLayout.VisualLine> lines, boolean follow,
                     float lineHeight, float groupGap, float maxShift) {
        if (lines.isEmpty() || !follow) {
            lastTail = lines.isEmpty() ? null : lines.getLast().message();
            scrollShift = 0f;
            return 0f;
        }
        ChatLine newest = lines.getLast().message();
        if (lastTail != null && lastTail != newest) {
            int previous = -1;
            for (int i = lines.size() - 1; i >= 0; i--) {
                if (lines.get(i).message() == lastTail) { previous = i; break; }
            }
            if (previous >= 0) {
                float shift = 0f;
                for (int i = previous + 1; i < lines.size(); i++) {
                    shift += lineHeight;
                    if (lines.get(i).messageGroup() != lines.get(i - 1).messageGroup()) shift += groupGap;
                }
                scrollShift = Math.min(maxShift, scrollShift + shift);
            }
        }
        lastTail = newest;
        return scrollShift;
    }

    float reveal(ChatLine message, BetterChat settings) {
        float t = Math.clamp((nowMs - message.timestampMs()) / (1000f * settings.revealSeconds()), 0f, 1f);
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    float offset(ChatLine message, BetterChat settings) {
        return (1f - reveal(message, settings)) * 10f;
    }

    float alpha(ChatLine message, BetterChat settings, boolean preview) {
        if (preview) return settings.textOpacity();
        float age = Math.max(0f, (nowMs - message.timestampMs()) / 1000f);
        float life = settings.fadeSeconds();
        float duration = Math.min(2f, Math.max(0.35f, life * 0.18f));
        float remaining = 1f - Math.clamp((age - Math.max(0f, life - duration)) / duration, 0f, 1f);
        float fade = remaining * remaining * remaining;
        return settings.textOpacity() * reveal(message, settings) * (fade + (1f - fade) * openness());
    }

    private static float smooth(float t) { return t * t * (3f - 2f * t); }
}
