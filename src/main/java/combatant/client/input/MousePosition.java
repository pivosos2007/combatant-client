/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.input;

import combatant.client.mixininterface.IMouseHandlerAccess;
import net.minecraft.client.Minecraft;

public final class MousePosition {
    private MousePosition() {}

    public static double xpos(Minecraft mc) {
        return mc == null || mc.mouseHandler == null ? 0.0
                : ((IMouseHandlerAccess) (Object) mc.mouseHandler).combatant$xpos();
    }

    public static double ypos(Minecraft mc) {
        return mc == null || mc.mouseHandler == null ? 0.0
                : ((IMouseHandlerAccess) (Object) mc.mouseHandler).combatant$ypos();
    }
}
