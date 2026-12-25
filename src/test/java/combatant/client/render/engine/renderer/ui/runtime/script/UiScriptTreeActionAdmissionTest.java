/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptTreeActionAdmissionTest {
    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/tree-action-admission.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import {ui} from '../api/ui.js';
                import {SpectrumTreeView} from '../api/kits/adobe/spectrum2/tree-view.js';
                const TreeOwner = ui.component('TreeOwner', {}, (props, scope) => ui.panel({
                  key:scope.key, children:SpectrumTreeView.render({key:'tree', width:240,
                    readOnly:props.readOnly, expanded:['branch'], selected:'leaf', items:[
                      {id:'branch', label:'Branch', onToggle:'@mounted.toggle:branch', children:[
                        {id:'leaf', label:'Leaf'},
                        {id:'active', label:'Active', ...(props.removeAction ? {} : {onClick:'@mounted.select:active'})}
                      ]}
                    ]})}));
                export function render(ctx) { return TreeOwner({key:'owner', ...ctx.props}); }
                """);
        for (String file : new String[]{"control.js", "interaction.js", "collection-view.js", "collection.js",
                "action-group.js", "collection-actions.js", "navigation-route.js", "layout.js", "layout-size.js",
                "range.js", "paint.js", "theme.js", "kits/common/base.js", "kits/common/abstract.js",
                "kits/common/field.js", "kits/adobe/spectrum2/tree-view.js", "kits/adobe/spectrum2/foundation.js",
                "kits/adobe/spectrum2/navigation-presentation.js", "kits/adobe/spectrum2/collection-view-presentation.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptTreeActionAdmissionTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static void publish(UiRuntime runtime, UiScriptEngine.Instance instance, UiScriptModule module,
                                boolean readOnly, boolean removeAction) {
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 240, 160,
                new UiProps(Map.of("readOnly", readOnly, "removeAction", removeAction))));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        runtime.setTree(result.root());
    }

    private static UiNode find(UiNode node, String key) {
        if (key.equals(node.key())) return node;
        for (var child : node.children()) {
            var found = find(child, key);
            if (found != null) return found;
        }
        return null;
    }

    @Test void treeActionsRequireExplicitAdmissionAndRemovalInvalidatesCapturedInput() throws Exception {
        var module = module();
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            publish(runtime, instance, module, false, false);
            var owner = runtime.root().componentIdentities().getFirst();
            var scope = runtime.actions().scoped(owner.owner());
            var calls = new ArrayList<String>();
            scope.registerMounted(owner, "select", UiPointerEvent.class, ref -> true,
                    (ctx, pointer) -> calls.add("select:" + ctx.ref().argument()));
            scope.registerMounted(owner, "toggle", UiPointerEvent.class, ref -> true,
                    (ctx, pointer) -> calls.add("toggle:" + ctx.ref().argument()));
            var branch = Objects.requireNonNull(find(runtime.root(), "tree:item:branch"));
            var leaf = Objects.requireNonNull(find(runtime.root(), "tree:item:leaf"));
            var toggle = Objects.requireNonNull(find(runtime.root(), "tree:item:branch:toggle"));
            var active = Objects.requireNonNull(find(runtime.root(), "tree:item:active"));
            var pointer = new UiPointerEvent(0, 0, 0);
            assertTrue(branch.events().isEmpty());
            assertTrue(leaf.events().isEmpty());
            assertFalse(leaf.isInputEligible(runtime.root()));
            assertNull(runtime.actions().capture("@mounted.select:leaf", leaf));
            assertTrue(runtime.actions().dispatch(toggle.events().get("click"), new UiActionContext(toggle, null, pointer)));
            var capture = runtime.actions().capture(active.events().get("click"), active);
            assertNotNull(capture);
            assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(active, null, pointer)));
            assertEquals(List.of("toggle:branch", "select:active"), calls);

            publish(runtime, instance, module, true, false);
            assertSame(active, find(runtime.root(), "tree:item:active"));
            assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(active, null, pointer)));
            assertFalse(toggle.isInputEligible(runtime.root()));
            publish(runtime, instance, module, false, true);
            assertSame(active, find(runtime.root(), "tree:item:active"));
            assertTrue(active.events().isEmpty());
            assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(active, null, pointer)));
            assertTrue(toggle.isInputEligible(runtime.root()));
            assertEquals(List.of("toggle:branch", "select:active"), calls);
        } finally { runtime.releaseDocument(); }
    }
}
