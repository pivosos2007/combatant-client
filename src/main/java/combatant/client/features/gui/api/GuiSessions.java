/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.api;

import combatant.client.features.gui.presentation.ClickGuiSessionAdapter;
import combatant.client.features.gui.application.port.GuiSessionPort;
import java.util.Objects;

/** Composition access point for the active GUI session port. */
public final class GuiSessions {
    private static volatile GuiSessionPort installed;

    private GuiSessions() { }

    public static GuiSessionPort get() {
        GuiSessionPort current = installed;
        return current != null ? current : Default.session();
    }

    public static void install(GuiSessionPort port) {
        installed = Objects.requireNonNull(port, "port");
    }

    public static void reset() {
        installed = null;
    }

    private static final class Default {
        private static final GuiSessionPort PORT = new ClickGuiSessionAdapter();
        static GuiSessionPort session() { return PORT; }
    }
}
