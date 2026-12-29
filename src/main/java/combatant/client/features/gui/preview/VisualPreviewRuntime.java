/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.preview;

import combatant.client.util.screen.ClientScreen;

/** Screen-aware lookup facade for preview mixins and scene renderers. */
public enum VisualPreviewRuntime {
    ;

    public static boolean isActive() {
        return ClientScreen.current() instanceof VisualPreviewScreen screen && screen.data().isActive();
    }

    public static VisualPreviewScreen activeScreen() {
        return ClientScreen.current() instanceof VisualPreviewScreen screen && screen.data().isActive()
                ? screen : null;
    }

    public static boolean isRenderingSubject() {
        return VisualPreviewData.isRenderingSubject();
    }

    /** True while the named module owns the active preview screen. */
    public static boolean isPreviewingModule(String moduleId) {
        return isActive() && VisualPreviewData.isPreviewingModule(moduleId);
    }

    public static VisualPreviewData.Scope enterSubjectRender() {
        return VisualPreviewData.enterSubjectRender();
    }
}
