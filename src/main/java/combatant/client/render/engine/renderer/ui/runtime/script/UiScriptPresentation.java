/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Common synchronous presentation boundary; does not own the engine, instance or publication. */
final class UiScriptPresentation {
    private UiScriptPresentation() { }

    static Map<String, Object> authoredProps(UiScriptRenderContext context, Set<String> reserved, String family) {
        Map<String, Object> authored = context.props().values();
        for (String name : authored.keySet()) {
            if (name == null || reserved.contains(name)) {
                throw new IllegalArgumentException("Reserved " + family + " prop: " + name);
            }
        }
        return new LinkedHashMap<>(authored);
    }

    static UiNodeSpec render(UiScriptComponent presentation, UiScriptRenderContext context, Map<String, Object> props) {
        UiProps detached = UiProps.fromDetachedSnapshot(UiScriptSnapshot.capture(props));
        return presentation.render(new UiScriptRenderContext(context.frame(), context.time(), context.delta(),
                context.width(), context.height(), detached));
    }
}
