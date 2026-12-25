/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.clickgui.sections;

import java.nio.file.Path;
import java.util.List;

// TODO: Replace section-specific render/layout/input contract with declarative content composition and explicit section lifecycle. Preserve section visibility, focus and return behavior.
public interface ClickGuiSection {
    void layout(float x, float y, float w, float h);

    void render(float mouseX, float mouseY);

    default void renderGlassPass(float alphaFactor) {
    }

    /** Pointer movement delivered by CombatantInput as it arrives, without tick-lag. */
    default void mouseMoved(float mouseX, float mouseY) {
    }

    /** Whether HUD preview owns the pointer at this location instead of this UI. */
    default boolean allowsHudPreviewPointer(float mouseX, float mouseY) { return false; }

    default boolean mousePressed(float mouseX, float mouseY, int button) {
        return false;
    }

    default void mouseReleased(float mouseX, float mouseY, int button) {
    }

    default boolean mouseScrolled(float mouseX, float mouseY, double amount) {
        return false;
    }

    default boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return false;
    }

    /** First-chance cancellation event, before ClickGUI decides whether ESC closes the screen. */
    default boolean onCancel() { return false; }

    /** True when this section currently owns text/modal input and movement must be suppressed. */
    default boolean blocksMovementInput() { return false; }

    default boolean charTyped(char chr, int modifiers) {
        return false;
    }

    default boolean onFilesDrop(List<Path> paths) {
        return false;
    }

    default void onSelected() {
    }

    default void onDeselected() {
    }

    default boolean isAvailable() {
        return true;
    }

    default boolean usesFullViewport() {
        return false;
    }

    default boolean isVisible() {
        return true;
    }
}
