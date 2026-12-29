/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application.port;

import combatant.client.features.gui.domain.GuiInputSnapshot;
import combatant.client.features.gui.domain.GuiSurface;

/** Presentation-side session port consumed by non-GUI modules. */
public interface GuiSessionPort {
    GuiSurface surfaceOf(Object screen);
    GuiInputSnapshot snapshotFor(Object screen);
    boolean isCurrentScreenGui();
    boolean canActivate();
    boolean canOpenSession();
    void beginOpenAnimation();
    void openScreen();
    void beginCloseAnimation();
    void finishCloseImmediately();
    void playCloseSound();
    void clearCurrentGuiScreen();
}
