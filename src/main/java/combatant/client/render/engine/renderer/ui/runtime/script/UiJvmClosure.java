/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

/** A function value produced by JVM-compiled UI bytecode; invoking it enters generated code. */
final class UiJvmClosure implements UiVm.Callable {
    private static final Object[] EMPTY = new Object[0];

    final UiCompiledRuntime runtime;
    final int function;
    final UiJvmFrame parent;

    UiJvmClosure(UiCompiledRuntime runtime, int function, UiJvmFrame parent) {
        this.runtime = runtime;
        this.function = function;
        this.parent = parent;
    }

    @Override public Object call(UiVm ignored, Object thisArg, Object[] args) {
        return runtime.invoke(function, parent, args != null ? args : EMPTY, null);
    }
}
