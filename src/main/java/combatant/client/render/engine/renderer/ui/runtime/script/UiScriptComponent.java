/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiComponent;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntimeException;

import java.util.Objects;

/** Synchronous script-backed declaration; shares Java's component composition and native node model. */
@FunctionalInterface
public interface UiScriptComponent extends UiComponent<UiScriptRenderContext> {
    UiScriptRenderResult renderResult(UiScriptRenderContext context);

    @Override
    default UiNodeSpec render(UiScriptRenderContext context) {
        UiScriptRenderResult result = renderResult(context);
        if (result.publication() != null) {
            throw new IllegalStateException("Deferred script publication requires the owner acknowledgement path");
        }
        if (!result.success()) {
            UiScriptRuntimeError error = result.error();
            throw new UiRuntimeException("Script component " + error.moduleId() + " (" + error.phase()
                    + "): " + error.message(), error.cause());
        }
        return Objects.requireNonNull(result.root(), "script component root");
    }

    /**
     * Borrows an existing lane-owned instance for one module. The caller owns its lifetime and must
     * invoke the component on that lane. This synchronous path must not be used to consume pending
     * renderForOwner publications; their acknowledgement protocol remains in the script runtime.
     */
    static UiScriptComponent bind(UiScriptEngine.Instance instance, UiScriptModule module) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(module, "module");
        return context -> instance.render(module, context);
    }
}
