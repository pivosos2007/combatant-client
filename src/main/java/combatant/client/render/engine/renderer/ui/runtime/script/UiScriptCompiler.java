/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import com.caoccao.javet.exceptions.JavetException;

/** A compiler batch is lane-owned and releases its V8 function after transforming source files. */
final class UiScriptCompiler implements AutoCloseable {
    private final JavetScriptSession.Function function;

    private UiScriptCompiler(JavetScriptSession.Function function) { this.function = function; }

    static UiScriptCompiler open(JavetScriptSession session) throws JavetException {
        return new UiScriptCompiler(session.retainFunction(UiScriptCompilerProgram.open(session.runtime()), "UI compiler"));
    }

    UiScriptCompilerProgram.Result transform(UiScriptModuleId id, String source) throws JavetException {
        return UiScriptCompilerProgram.decode(id.toString(), function.invoke(id.toString(), source));
    }

    @Override public void close() { function.close(); }
}
