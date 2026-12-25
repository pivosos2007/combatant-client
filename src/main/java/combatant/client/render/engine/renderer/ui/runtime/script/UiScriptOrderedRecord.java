/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import java.util.Map;

/** Ordered detached record consumed directly by the packet and dependency readers. */
interface UiScriptOrderedRecord extends Map<String, Object> {
    String keyAt(int ordinal);
    void writePacket(int ordinal, UiScriptPacket packet, int depth);
    void readDependency(int ordinal, UiScriptDependencies.Cursor out);
    boolean readDependency(String key, UiScriptDependencies.Cursor out);
}
