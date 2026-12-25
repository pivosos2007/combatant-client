/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.preview;

import combatant.client.features.gui.clickgui.settings.Setting;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import java.util.List;

public interface VisualPreviewProvider {
    String id();

    String title();

    /** True when the preview requires real player/level render state. */
    default boolean requiresWorld() { return false; }

    VisualPreviewControlMode controlMode();

    default VisualPreviewInteractionProfile interactionProfile() {
        return VisualPreviewInteractionProfile.fromLegacy(controlMode());
    }

    default List<Setting> settings() {
        return List.of();
    }

    default float initialZoom() {
        return 1.0f;
    }

    default boolean showSceneTitle() {
        return true;
    }

    void renderSubject(VisualPreviewSceneContext context);

    default void renderOverlay(VisualPreviewSceneContext context, UiDrawContext renderer) {
    }

    default float leftPanelWidth(float viewportWidth) { return 0f; }
    default boolean mousePressed(float x, float y, int button) { return false; }
    default void mouseReleased(float x, float y, int button) {}
    default boolean mouseScrolled(float x, float y, double amount) { return false; }
    default void close() {}
}
