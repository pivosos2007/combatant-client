/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import java.util.Map;

/** Implemented by JVM bytecode classes generated from {@link UiProgram}. */
public interface UiJvmCode {
    Object invoke(UiCompiledRuntime runtime, int function, UiJvmFrame parent,
                  Object[] args, Map<String, Object> namespace);
}
