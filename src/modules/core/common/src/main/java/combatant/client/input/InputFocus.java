/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.input;

public final class InputFocus {
    private volatile Object screenOwner;
    private volatile Object textOwner;

    public void updateScreen(Object owner) {
        screenOwner = owner;
    }

    public void claimText(Object owner) {
        if (owner != null) textOwner = owner;
    }

    public void releaseText(Object owner) {
        if (textOwner == owner) textOwner = null;
    }

    public boolean hasTextOwner() {
        return textOwner != null;
    }

    public boolean isTextOwnedBy(Object owner) {
        return owner != null && textOwner == owner;
    }

    public void clear() {
        screenOwner = null;
        textOwner = null;
    }

    /** Identity checks for retained input hosts; the capability itself is never exported. */
    public boolean ownsText(Object candidate) {
        return candidate != null && textOwner == candidate;
    }

    public boolean hasForeignTextOwner(Object candidate) {
        Object current = textOwner;
        return current != null && current != candidate;
    }

    public Snapshot snapshot() {
        return new Snapshot(screenOwner != null, textOwner != null);
    }

    public record Snapshot(boolean screenFocused, boolean textFocused) {
        public boolean allowsGameBindings() {
            return !screenFocused && !textFocused;
        }
    }
}
