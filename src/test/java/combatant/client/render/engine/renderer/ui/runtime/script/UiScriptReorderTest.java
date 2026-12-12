/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiCollectionOrder;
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
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptReorderTest {
    private static final long A = 9007199254740993L;
    private static final String ID = "reorder:界😀";

    private static UiScriptModule module(boolean virtual) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/reorder-contract.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import {ui} from '../api/ui.js';
                import {reorder} from '../api/reorder.js';
                const List = reorder.%s('reorder:界😀', {
                  presentItem:item=>ui.text({text:String(item.id)}),
                  presentMove:p=>({children:p.direction})
                });
                export function render(ctx) { return List(ctx.props); }
                """.formatted(virtual ? "virtual" : "define"));
        for (String file : new String[]{"reorder.js", "collection.js", "control.js", "interaction.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptReorderTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static void publish(UiRuntime runtime, UiScriptEngine.Instance instance, UiScriptModule module,
                                List<Long> order, long revision, boolean readOnly, int first, int end) {
        var rows = new ArrayList<Map<String, Object>>();
        for (int i = first; i < end; i++) {
            long key = order.get(i);
            rows.add(Map.of("id", key, "canMoveEarlier", i > 0, "canMoveLater", i + 1 < order.size(),
                    "onMoveEarlier", "@mounted.1.earlier:" + revision, "onMoveLater", "@mounted.1.later:" + revision));
        }
        var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 100, 100,
                new UiProps(Map.of("key", "list", "items", rows, "readOnly", readOnly,
                        "style", Map.of("width", 100, "height", 40)))));
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        runtime.setTree(result.root());
    }

    private static UiNode row(UiRuntime runtime, int index, boolean virtual) {
        var direct = runtime.root().children().get(index);
        return virtual ? direct.children().getFirst() : direct;
    }

    @Test void nativeCapturedActionRequestsOwnerOrderAndRetiresOnUnmount() throws Exception {
        for (boolean virtual : new boolean[]{false, true}) {
            var module = module(virtual);
            var runtime = new UiRuntime();
            var order = new AtomicReference<>(List.of(1L, A, 3L));
            var revision = new AtomicLong();
            try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
                try {
                    // A is first in this projected window, but not first in the model.
                    int first = virtual ? 1 : 0;
                    publish(runtime, instance, module, order.get(), 0, false, first, 3);
                    var a = row(runtime, 1 - first, virtual);
                    var earlier = a.children().get(1);
                    var later = a.children().get(2);
                    assertFalse(earlier.state().disabled());
                    assertFalse(later.state().disabled());
                    if (virtual) assertEquals(new UiVirtualCollectionKeys(ID).key(A), runtime.root().children().getFirst().key());
                    var identity = a.componentIdentities().getLast();
                    runtime.actions().scoped(identity.owner()).registerMounted(identity, "later", UiPointerEvent.class,
                            ref -> ref.argument().equals(Long.toString(revision.get())), (ctx, pointer) -> {
                                var proposal = UiCollectionOrder.step(order.get(), Function.identity(), A, UiCollectionOrder.Direction.LATER);
                                if (!proposal.changed()) return false;
                                order.set(proposal.items()); // Test host publication; production model owns commit.
                                revision.incrementAndGet();
                                return true;
                            });
                    var pointer = new UiPointerEvent(0, 0, 0);
                    var capture = runtime.actions().capture("@mounted.1.later:0", later);
                    assertNotNull(capture);
                    assertTrue(runtime.actions().dispatchCaptured(capture, new UiActionContext(later, null, pointer)));
                    assertEquals(List.of(1L, 3L, A), order.get());
                    assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(later, null, pointer)));
                    publish(runtime, instance, module, order.get(), revision.get(), false, first, 3);
                    var moved = row(runtime, 2 - first, virtual);
                    assertSame(a, moved);
                    assertSame(identity, moved.componentIdentities().getLast());
                    assertSame(later, moved.children().get(2));
                    assertTrue(later.state().disabled());
                    publish(runtime, instance, module, order.get(), revision.get(), true, first, 3);
                    assertTrue(moved.children().get(1).state().disabled());
                    runtime.setTree(null);
                    assertFalse(runtime.actions().dispatchCaptured(capture, new UiActionContext(later, null, pointer)));
                } finally { runtime.releaseDocument(); }
            }
        }
    }
}
