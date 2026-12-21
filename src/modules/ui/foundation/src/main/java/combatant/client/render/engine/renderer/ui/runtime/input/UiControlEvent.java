/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.input;

/** Logical owner-side control input. The dispatcher/host owns physical capture and focus. */
public sealed interface UiControlEvent permits UiPointerEvent, UiKeyboardEvent,
        UiControlEvent.Drag, UiControlEvent.Focus, UiControlEvent.Text, UiControlEvent.Activate, UiControlEvent.Hold {
    enum Phase { BEGIN, UPDATE, END }

    /** One semantic keyboard activation; no pointer position or synthetic pointer press. */
    record Activate(int physicalKey, int shortcutKey, int modifiers) implements UiControlEvent { }

    /** Logical document coordinates; the initiating button is retained throughout a drag. */
    record Drag(Phase phase, float x, float y, int button) implements UiControlEvent {
        public Drag {
            java.util.Objects.requireNonNull(phase);
            if (!Float.isFinite(x) || !Float.isFinite(y) || button < 0) {
                throw new IllegalArgumentException("Invalid control drag event");
            }
        }
    }

    /** One exclusive hold recognition; release does not synthesize a click. */
    record Hold(float x, float y, int button, long elapsedNanos) implements UiControlEvent {
        public Hold {
            if (!Float.isFinite(x) || !Float.isFinite(y) || button < 0 || elapsedNanos < 0) {
                throw new IllegalArgumentException("Invalid control hold event");
            }
        }
    }

    /** Committed Unicode input, not a physical key or transient IME preedit. */
    record Text(String text) implements UiControlEvent {
        public static final int MAX_UTF16_UNITS = 16_384;
        public Text {
            java.util.Objects.requireNonNull(text);
            if (text.isEmpty() || text.length() > MAX_UTF16_UNITS) {
                throw new IllegalArgumentException("Invalid committed UI text size");
            }
        }
    }

    /** Focus loss must also be delivered directly to the route when node dispatch is unavailable. */
    record Focus(boolean focused) implements UiControlEvent { }
}
