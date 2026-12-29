/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

public enum UiScriptEngineProvider {
    ;

    public static UiScriptEngine javet() {
        return new HybridUiScriptEngine();
    }

    /** Direct V8 engine for tests and explicit legacy execution; normal runtime uses {@link #javet()}. */
    public static UiScriptEngine v8() {
        return new JavetUiEngine();
    }
}
