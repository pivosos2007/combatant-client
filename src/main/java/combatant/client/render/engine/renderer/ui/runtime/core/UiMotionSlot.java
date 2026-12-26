/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;

/** Native paint signal slots. Ordinals are local storage indices, not wire identifiers. */
public enum UiMotionSlot {
    REACTIVE_HOVER,
    REACTIVE_HOVERED,
    REACTIVE_PRESS,
    REACTIVE_PRESSED,
    REACTIVE_FOCUS,
    REACTIVE_FOCUSED,
    REACTIVE_FOCUS_VISIBLE,
    REACTIVE_FOCUS_VISIBLE_DASHED,
    SCROLLBAR_VISIBLE,
    SCROLLBAR_HOVER,
    SCROLLBAR_DRAG;

    static final int COUNT = values().length;

    /**
     * Resolves the native paint target for an authored reactive signal. Unknown names
     * remain dynamic signals; distinct aliases retain independent authored policies.
     */
    public static UiMotionSlot forReactiveName(String name) {
        if (name == null) return null;
        return switch (name) {
            case "hover" -> REACTIVE_HOVER;
            case "hovered" -> REACTIVE_HOVERED;
            case "press" -> REACTIVE_PRESS;
            case "pressed" -> REACTIVE_PRESSED;
            case "focus" -> REACTIVE_FOCUS;
            case "focused" -> REACTIVE_FOCUSED;
            case "focusVisible" -> REACTIVE_FOCUS_VISIBLE;
            case "focus-visible" -> REACTIVE_FOCUS_VISIBLE_DASHED;
            default -> null;
        };
    }

    // Keep distinct authored spellings: their motion policies can differ.
    static UiMotionSlot forName(String name) {
        return switch (name) {
            case "reactive:hover" -> REACTIVE_HOVER;
            case "reactive:hovered" -> REACTIVE_HOVERED;
            case "reactive:press" -> REACTIVE_PRESS;
            case "reactive:pressed" -> REACTIVE_PRESSED;
            case "reactive:focus" -> REACTIVE_FOCUS;
            case "reactive:focused" -> REACTIVE_FOCUSED;
            case "reactive:focusVisible" -> REACTIVE_FOCUS_VISIBLE;
            case "reactive:focus-visible" -> REACTIVE_FOCUS_VISIBLE_DASHED;
            case "scrollbar:visible" -> SCROLLBAR_VISIBLE;
            case "scrollbar:hover" -> SCROLLBAR_HOVER;
            case "scrollbar:drag" -> SCROLLBAR_DRAG;
            default -> null;
        };
    }
}
