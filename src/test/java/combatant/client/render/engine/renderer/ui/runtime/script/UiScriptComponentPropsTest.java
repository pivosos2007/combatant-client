/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Javet ingress keeps normalized immutable content identical in component props and scope. */
final class UiScriptComponentPropsTest {
    @Test
    void componentPropsAndScopeExposeTheSameNormalizedContent() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/component-props.js");
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(entry, """
                const Card = ui.component('CardProps', {}, (props, scope) => {
                  if (props.children !== scope.children || props.slots !== scope.slots ||
                      !Object.isFrozen(props.children) || !Object.isFrozen(props.slots) ||
                      props.children[0].props.text !== 'child' ||
                      props.slots.label[0].props.text !== 'slot') {
                    throw new Error('component props did not expose normalized content');
                  }
                  return ui.column({key:scope.key,children:[...props.children,...props.slots.label]});
                });
                export function render(ctx) {
                  return Card({key:ctx.props.id,slots:{label:[ui.text('slot')]},children:['child']});
                }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var root = UiScriptComponent.bind(instance, module).render(
                    new UiScriptRenderContext(1, 0, 0, 100, 40, new UiProps(Map.of("id", "card"))));
            assertTrue(root.isDetachedSnapshot());
            assertEquals("@component:9:CardProps:4:card:", root.key());
            assertEquals(2, root.children().size());
            assertEquals("child", root.children().get(0).props().string("text", ""));
            assertEquals("slot", root.children().get(1).props().string("text", ""));
        }
    }
}
