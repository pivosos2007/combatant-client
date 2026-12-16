/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.input.InputKeys;
import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiAnchoredOverlay;
import combatant.client.render.engine.renderer.ui.runtime.input.UiKeyboardEvent;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptPortalAuthoringTest {
    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/portal-authoring.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import { ui } from '../api/ui.js';
                import { portal } from '../api/portal.js';
                import { menu } from '../api/menu.js';
                const Owner = ui.component('PortalOwner', {}, (props, scope) =>
                  ui.panel({key:scope.key,children:ui.panel({key:'anchor'})}));
                export function render(ctx) {
                  const policy = {side:'bottom',gap:4,minWidth:5,minHeight:5};
                  const opening = ctx.props.modal
                    ? portal.opening({...policy,mode:'modal',width:60,height:30})
                    : menu.opening(60,30,policy);
                  return {type:'panel',key:'root',children:[Owner({key:'owner'}),
                    {type:'panel',key:'outside'},
                    {type:'panel',key:'portal',style:{position:'absolute',width:60,height:30},props:{opening}}]};
                }
                """);
        for (String file : new String[]{"portal.js", "menu.js", "collection.js", "action-group.js",
                "collection-actions.js", "control.js", "interaction.js", "layout.js", "virtual-navigation.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptPortalAuthoringTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    @Test void authoredModalAndMenuUseOneShotNativeOpeningEdges() throws Exception {
        var module = module();
        for (boolean modal : new boolean[]{true, false}) {
            try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
                var runtime = new UiRuntime();
                try {
                    var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 200, 150,
                            new UiProps(Map.of("modal", modal))));
                    assertTrue(result.success(), () -> String.valueOf(result.error()));
                    assertTrue(result.root().isDetachedSnapshot());
                    runtime.setTree(result.root());
                    var root = runtime.root();
                    var owner = root.children().getFirst();
                    var anchor = owner.children().getFirst();
                    var surface = root.children().getLast();
                    root.setBounds(new UiBounds(0, 0, 200, 150));
                    owner.setBounds(new UiBounds(10, 10, 100, 100));
                    anchor.setBounds(new UiBounds(20, 20, 40, 20));
                    root.children().get(1).setBounds(new UiBounds(120, 10, 50, 50));
                    surface.state().setVisible(false);
                    var declaration = assertInstanceOf(Map.class, surface.props().get("opening"));
                    assertEquals(13, declaration.size());
                    assertEquals(modal ? "modal" : "non-modal", declaration.get("mode"));
                    var slot = UiAnchoredOverlay.mount(runtime, owner.componentIdentities().getFirst());
                    var input = runtime.input();
                    input.focus(anchor);
                    var edge = slot.preparePortal(anchor, surface);
                    assertNotNull(edge);
                    var first = UiScriptContainers.completePortal(slot, edge, anchor, surface, declaration);
                    assertNotNull(first);
                    assertFalse(first.presented());
                    runtime.portalLayer().refresh(null);
                    assertTrue(first.presented());
                    assertEquals(new UiBounds(20, 44, 60, 30), first.placement().bounds());
                    assertTrue(input.keyDown(root, new UiKeyboardEvent(InputKeys.ESCAPE, InputKeys.ESCAPE, 0)));
                    assertTrue(first.isClosed());
                    assertFalse(surface.state().visible());
                    assertSame(anchor, input.state().focusedNode());
                    assertNull(UiScriptContainers.completePortal(slot, edge, anchor, surface, declaration));
                    var next = slot.preparePortal(anchor, surface);
                    assertNotNull(next);
                    var second = UiScriptContainers.completePortal(slot, next, anchor, surface, declaration);
                    assertNotNull(second);
                    runtime.portalLayer().refresh(null);
                    assertTrue(second.presented());
                    first.close();
                    assertTrue(second.presented());
                    second.close();
                    assertFalse(surface.state().visible());
                } finally { runtime.releaseDocument(); }
            }
        }
    }
}
