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

class UiScriptTagActionAdmissionTest {
    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/tag-action-admission.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import {ui} from '../api/ui.js';
                import {SpectrumTagGroup} from '../api/kits/adobe/spectrum2/tag-group.js';
                const Owner = ui.component('TagOwner', {}, (props, scope) => ui.panel({key:scope.key,
                  children:SpectrumTagGroup.render({key:'tags', width:240,
                    readOnly:props.readOnly, selectionMode:'single', selectedIds:['a'],
                    items:(props.remove ? [] : ['a','b']).map(id=>({id,label:id,removable:true,
                      onSelect:'@mounted.select:'+id,onRemove:'@mounted.remove:'+id}))})}));
                export function render(ctx) { return Owner({key:'owner',...ctx.props}); }
                """);
        for (String file : new String[]{"control.js", "interaction.js", "collection-actions.js", "collection.js",
                "range.js", "paint.js", "theme.js", "kits/common/base.js", "kits/common/abstract.js",
                "kits/common/field.js", "kits/adobe/spectrum2/tag-group.js", "kits/adobe/spectrum2/foundation.js",
                "kits/adobe/spectrum2/navigation-presentation.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptTagActionAdmissionTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static void publish(UiRuntime runtime, UiScriptEngine.Instance instance, UiScriptModule module,
                                boolean readOnly, boolean remove) {
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 240, 160,
                new UiProps(Map.of("readOnly", readOnly, "remove", remove))));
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

    @Test void distinctMountedChannelsAreRetiredByReadOnlyAndRemoval() throws Exception {
        var module = module();
        var runtime = new UiRuntime();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            publish(runtime, instance, module, false, false);
            var owner = runtime.root().componentIdentities().getFirst();
            var scope = runtime.actions().scoped(owner.owner());
            var calls = new ArrayList<String>();
            scope.registerMounted(owner, "select", UiPointerEvent.class, ref -> "a".equals(ref.argument()),
                    (ctx, pointer) -> calls.add("select:" + ctx.ref().argument()));
            scope.registerMounted(owner, "remove", UiPointerEvent.class, ref -> "a".equals(ref.argument()),
                    (ctx, pointer) -> calls.add("remove:" + ctx.ref().argument()));
            var select = Objects.requireNonNull(find(runtime.root(), "tags:item:a"));
            var remove = Objects.requireNonNull(find(runtime.root(), "tags:remove:a"));
            var pointer = new UiPointerEvent(0, 0, 0);
            var selection = runtime.actions().capture(select.events().get("click"), select);
            var removal = runtime.actions().capture(remove.events().get("click"), remove);
            assertNotNull(selection);
            assertNotNull(removal);
            assertTrue(runtime.actions().dispatchCaptured(selection, new UiActionContext(select, null, pointer)));
            assertTrue(runtime.actions().dispatchCaptured(removal, new UiActionContext(remove, null, pointer)));
            assertEquals(List.of("select:a", "remove:a"), calls);

            publish(runtime, instance, module, true, false);
            assertSame(select, find(runtime.root(), "tags:item:a"));
            assertSame(remove, find(runtime.root(), "tags:remove:a"));
            assertTrue(select.events().isEmpty());
            assertTrue(remove.events().isEmpty());
            assertFalse(runtime.actions().dispatchCaptured(selection, new UiActionContext(select, null, pointer)));
            assertFalse(runtime.actions().dispatchCaptured(removal, new UiActionContext(remove, null, pointer)));
            publish(runtime, instance, module, false, true);
            assertNull(find(runtime.root(), "tags:item:a"));
            assertNull(find(runtime.root(), "tags:remove:a"));
            assertFalse(runtime.actions().dispatchCaptured(selection, new UiActionContext(select, null, pointer)));
            assertFalse(runtime.actions().dispatchCaptured(removal, new UiActionContext(remove, null, pointer)));
            assertEquals(List.of("select:a", "remove:a"), calls);
        } finally { runtime.releaseDocument(); }
    }
}
