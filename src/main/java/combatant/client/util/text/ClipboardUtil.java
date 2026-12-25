/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.text;

import net.minecraft.client.Minecraft;

/**
 * Synchronous access to the platform clipboard through Minecraft's keyboard handler.
 *
 * <p>Calls do not schedule work onto the client thread; callers must use a context
 * suitable for the underlying keyboard handler. Clipboard failures are suppressed
 * by the read and write helpers rather than reported to the caller as exceptions.
 */
public enum ClipboardUtil {
    ;

    /**
     * Attempts to replace clipboard text, discarding the outcome of {@link #tryCopy(String)}.
     * @param text text to copy; {@code null} is treated as an empty string
     */
    public static void copy(String text) { tryCopy(text); }

    /**
     * Attempts to replace clipboard text using the current keyboard handler.
     *
     * @param text text to copy; {@code null} is treated as an empty string
     * @return {@code true} if the handler's setter returned normally, not a read-back
     *         guarantee; {@code false} if the client or handler is absent or the setter throws
     */
    public static boolean tryCopy(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.keyboardHandler != null) {
            try {
                mc.keyboardHandler.setClipboard(text == null ? "" : text);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /**
     * Reads text from the current keyboard handler.
     * @return clipboard text, or the empty string if the client or handler is absent,
     *         the getter returns null or the getter throws; these cases are indistinguishable
     *         from an empty clipboard
     */
    public static String get() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.keyboardHandler != null) {
            try {
                String clip = mc.keyboardHandler.getClipboard();
                return clip == null ? "" : clip;
            } catch (Throwable ignored) {
            }
        }
        return "";
    }
}
