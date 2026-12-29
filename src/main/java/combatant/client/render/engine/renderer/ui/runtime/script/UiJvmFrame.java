/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

/** Lexical frame of a JVM-compiled UI program; locals use boxed values for JS semantics. */
final class UiJvmFrame {
    final Object[] locals;
    final UiJvmFrame parent;

    UiJvmFrame(Object[] locals, UiJvmFrame parent) {
        this.locals = locals;
        this.parent = parent;
    }
}
