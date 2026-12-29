/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.presentation;

import combatant.client.features.gui.application.port.GuiSessionPort;
import combatant.client.features.gui.domain.GuiInputSnapshot;
import combatant.client.features.gui.domain.GuiSurface;
import combatant.client.features.gui.mainmenu.CombatantMainMenuScreen;
import combatant.client.features.gui.workspace.GuiWorkspaceScreen;
import combatant.client.util.screen.ClientScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Presentation session port connecting the ClickGui module to the scripted workspace host. */
public final class ClickGuiSessionAdapter implements GuiSessionPort {
    @Override
    public GuiSurface surfaceOf(Object screen) {
        return screen instanceof GuiWorkspaceScreen ? GuiSurface.MAIN : GuiSurface.OTHER;
    }

    @Override
    public GuiInputSnapshot snapshotFor(Object screen) {
        return screen instanceof GuiWorkspaceScreen workspace
                ? workspace.inputSnapshot() : GuiInputSnapshot.quiescent();
    }

    @Override
    public boolean isCurrentScreenGui() {
        return ClientScreen.current() instanceof GuiWorkspaceScreen;
    }

    @Override
    public boolean canActivate() {
        Screen current = ClientScreen.current();
        return current == null || current instanceof CombatantMainMenuScreen;
    }

    @Override
    public boolean canOpenSession() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;
        Screen current = ClientScreen.current();
        return current == null || current instanceof CombatantMainMenuScreen;
    }

    @Override
    public void beginOpenAnimation() {
    }

    @Override
    public void openScreen() {
        Screen current = ClientScreen.current();
        if (current instanceof GuiWorkspaceScreen) return;
        if (current != null && !(current instanceof CombatantMainMenuScreen)) return;
        GuiWorkspaceScreen.open(current);
    }

    @Override
    public void beginCloseAnimation() {
        if (ClientScreen.current() instanceof GuiWorkspaceScreen workspace) workspace.animateClose(false);
    }

    @Override
    public void finishCloseImmediately() {
        if (ClientScreen.current() instanceof GuiWorkspaceScreen workspace) workspace.closeFromSession();
    }

    @Override
    public void playCloseSound() {
        GuiSound.CLOSE.feedback();
    }

    @Override
    public void clearCurrentGuiScreen() {
        if (ClientScreen.current() instanceof GuiWorkspaceScreen workspace) workspace.closeFromSession();
    }
}
