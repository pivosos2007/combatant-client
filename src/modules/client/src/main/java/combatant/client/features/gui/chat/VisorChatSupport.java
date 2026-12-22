/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import combatant.client.features.module.modules.misc.NameProtect;
import combatant.client.mixins.accessors.TextFieldWidgetAccessor;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.render.engine.text.RuntimeTextLayout;
import combatant.client.render.engine.text.TextRenderer;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.util.Mth;


final class VisorChatSupport {
    static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    static int mulAlpha(int argb, float a) {
        int alpha = (int) (((argb >>> 24) & 0xFF) * a);
        return (argb & 0x00FFFFFF) | (Math.clamp(alpha, 0, 255) << 24);
    }
    static String fitText(TextRenderer font, String text, float size, float maxWidth) {
        text = NameProtect.applyDisplay(text);
        if (text == null) return "";
        if (BetterChatTextSupport.width(font, text, size) <= maxWidth) return text;
        String suffix = "...";
        if (BetterChatTextSupport.width(font, suffix, size) > maxWidth) return "";
        int[] ends = RuntimeTextLayout.clusterEnds(text);
        for (int i = ends.length - 2; i >= 0; i--) {
            String candidate = text.substring(0, ends[i]) + suffix;
            if (BetterChatTextSupport.width(font, candidate, size) <= maxWidth) return candidate;
        }
        return suffix;
    }
    static String safeSub(String s, int start, int end) {
        if (s == null) return "";
        int len = s.length();
        start = Math.max(0, Math.min(len, start));
        end = Math.max(0, Math.min(len, end));
        if (end < start) {
            int t = start;
            start = end;
            end = t;
        }
        return s.substring(start, end);
    }

    static int selectionStart(EditBox field, int fallback) {
        if (field == null) return fallback;
        return Math.clamp(field.getCursorPosition(), 0, field.getValue().length());
    }

    static int selectionEnd(EditBox field, int fallback) {
        if (field == null) return fallback;
        try {
            return Math.clamp(((TextFieldWidgetAccessor) field).combatant$getSelectionEnd(), 0, field.getValue().length());
        } catch (Throwable ignored) {
            String selected = field.getHighlighted();
            int cursor = selectionStart(field, fallback);
            if (selected == null || selected.isEmpty()) return cursor;
            return Math.clamp(cursor + selected.length(), 0, field.getValue().length());
        }
    }

    static void setCursorSafe(EditBox field, int pos) {
        if (field == null) return;
        field.moveCursorTo(Math.clamp(pos, 0, field.getValue().length()), false);
    }

    static String wordAt(String text, int charIndex) {
        if (text == null || text.isEmpty()) return "";
        int idx = Math.clamp(charIndex, 0, Math.max(0, text.length() - 1));
        int start = idx;
        while (start > 0 && !Character.isWhitespace(text.charAt(start - 1))) start--;
        int end = idx;
        while (end < text.length() && !Character.isWhitespace(text.charAt(end))) end++;
        if (end <= start) return "";
        return text.substring(start, end).replaceAll("[<>:\\[\\]]", "");
    }

    static float staggeredAppear(float progress, int index, int count) {
        if (count <= 1) return Easing.IN_OUT_CUBIC.applyClampedIeee(progress);
        float maxDelay = 0.34f;
        float delay = maxDelay * ((float) index / (float) Math.max(1, count - 1));
        float local = ScalarInterpolation.clampUnitIeee((progress - delay) / Math.max(0.001f, 1f - delay));
        return Easing.IN_OUT_CUBIC.applyClampedIeee(local);
    }

}
