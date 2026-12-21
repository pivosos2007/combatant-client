/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiFlexWrap;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Actual Javet authoring and retained-layout fixture for wrapped flex fields. */
final class UiScriptFlexWrapAuthoringTest {
    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/flex-wrap-authoring.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        for (String file : new String[]{"layout-size.js", "layout.js"}) {
            sources.put(UiScriptModuleId.of("combatant:api/" + file), UiScriptTestModules.apiSource(file));
        }
        sources.put(entry, """
                import { ui } from '../api/ui.js';
                import { layout } from '../api/layout.js';
                const shapes = (prefix, spec) => spec.map(([key, w, h]) =>
                  ui.shape({ key: prefix + ':' + key, intrinsicWidth: w, intrinsicHeight: h }));
                export function render(ctx) {
                  if (ctx.props.mode === 'nested') {
                    return layout.flow({ direction: 'row', gap: 5, lineGap: 6, wrap: 'wrap' })(
                      ui.panel({ key: 'nested', style: { width: 70, height: 60 } },
                        ui.shape({ key: 'nested:a', intrinsicWidth: 30, intrinsicHeight: 10 }),
                        ui.shape({ key: 'nested:b', intrinsicWidth: 30, intrinsicHeight: 10 }),
                        ui.shape({ key: 'nested:c', intrinsicWidth: 30, intrinsicHeight: 20 })));
                  }
                  if (ctx.props.mode === 'defaults') {
                    return ui.panel({ key: 'defaults', style: { display: 'flex', flexDirection: 'row',
                        width: 100, height: 30 } },
                      ui.shape({ key: 'defaults:a', intrinsicWidth: 40, intrinsicHeight: 10 }),
                      ui.shape({ key: 'defaults:b', intrinsicWidth: 40, intrinsicHeight: 10 }));
                  }
                  return layout.flow({ direction: 'row', gap: ctx.props.gap, lineGap: ctx.props.lineGap,
                    wrap: ctx.props.wrap, justify: ctx.props.justify, alignContent: ctx.props.alignContent })(
                    ui.panel({ key: 'outer', style: { width: 100, height: 100 } },
                      ui.shape({ key: 'outer:a', intrinsicWidth: 40, intrinsicHeight: 20 }),
                      ui.shape({ key: 'outer:b', intrinsicWidth: 40, intrinsicHeight: 20 }),
                      ui.shape({ key: 'outer:c', intrinsicWidth: 40, intrinsicHeight: 20 })));
                }
                """);
        return UiScriptTestModules.load(sources, entry);
    }

    private static void near(double expected, double actual) {
        assertTrue(Math.abs(expected - actual) <= 0.0002 * Math.max(1.01, Math.abs(expected)),
                () -> "expected " + expected + " but was " + actual);
    }

    private static void bounds(combatant.client.render.engine.renderer.ui.runtime.core.UiNode node,
                               double x, double y, double width, double height) {
        near(x, node.bounds().x());
        near(y, node.bounds().y());
        near(width, node.bounds().width());
        near(height, node.bounds().height());
    }

    @Test void wrappedFlowFieldsReachNativeLayoutAndReactToJsAuthoredChanges() throws Exception {
        var module = module();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var firstContext = new UiScriptRenderContext(1, 4, 0, 500, 500,
                    UiProps.fromDetachedSnapshot(Map.of("mode", "outer", "gap", 5, "wrap", "wrap", "lineGap", 7,
                            "justify", "space-around", "alignContent", "space-between")));
            var first = instance.renderTracked(module, firstContext);
            assertTrue(first.success(), () -> String.valueOf(first.error()));
            var runtime = new UiRuntime();
            runtime.setTree(first.root());
            runtime.layout(null, 0, 0, 500, 500);
            var outer = runtime.root();
            assertEquals("outer", outer.key());
            assertEquals(UiFlexWrap.WRAP, outer.style().flexWrap());
            assertEquals("around", first.root().inlineStyle().values().get("justifycontent"));
            assertEquals("between", first.root().inlineStyle().values().get("aligncontent"));
            // 40 + 5 + 40 = 85 fits line one; c wraps to line two (aligned to bottom by space-between).
            bounds(outer.children().get(0), 3.75, 0, 40, 20);
            bounds(outer.children().get(1), 56.25, 0, 40, 20);
            bounds(outer.children().get(2), 30, 80, 40, 20);

            // Re-render with changed fields on the same retained tree: nowrap and space-evenly.
            var secondContext = new UiScriptRenderContext(2, 10, 1, 500, 500,
                    UiProps.fromDetachedSnapshot(Map.of("mode", "outer", "gap", 5, "wrap", "nowrap", "lineGap", 0,
                            "justify", "space-evenly", "alignContent", "center")));
            var second = instance.renderTracked(module, secondContext);
            assertTrue(second.success(), () -> String.valueOf(second.error()));
            runtime.setTree(second.root());
            runtime.layout(null, 0, 0, 500, 500);
            assertEquals(UiFlexWrap.NOWRAP, outer.style().flexWrap());
            assertEquals("evenly", second.root().inlineStyle().values().get("justifycontent"));
            // With overflow constrained by the defined width, nowrap keeps all three on line one.
            bounds(outer.children().get(0), 0, 0, 40, 20);
            bounds(outer.children().get(1), 45, 0, 40, 20);
            bounds(outer.children().get(2), 90, 0, 40, 20);

            var nested = instance.renderTracked(module, new UiScriptRenderContext(3, 0, 0, 500, 500,
                    UiProps.fromDetachedSnapshot(Map.of("mode", "nested"))));
            assertTrue(nested.success(), () -> String.valueOf(nested.error()));
            runtime.setTree(nested.root());
            runtime.layout(null, 0, 0, 500, 500);
            var nestedRoot = runtime.root();
            bounds(nestedRoot.children().get(0), 0, 0, 30, 10);
            bounds(nestedRoot.children().get(1), 35, 0, 30, 10);
            bounds(nestedRoot.children().get(2), 0, 16, 30, 20);

            var defaults = instance.renderTracked(module, new UiScriptRenderContext(4, 0, 0, 500, 500,
                    UiProps.fromDetachedSnapshot(Map.of("mode", "defaults"))));
            assertTrue(defaults.success(), () -> String.valueOf(defaults.error()));
            assertFalse(defaults.root().inlineStyle().values().containsKey("flexwrap"));
            assertFalse(defaults.root().inlineStyle().values().containsKey("linegap"));
            assertFalse(defaults.root().inlineStyle().values().containsKey("aligncontent"));
            runtime.setTree(defaults.root());
            runtime.layout(null, 0, 0, 500, 500);
            var defaultRoot = runtime.root();
            bounds(defaultRoot.children().get(0), 0, 0, 40, 10);
            bounds(defaultRoot.children().get(1), 40, 0, 40, 10);
        }
    }

    @Test void negativeGapAndNonFiniteWrappedFieldsFailBeforePublishing() throws Exception {
        var module = module();
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            for (var props : List.of(
                    Map.<String, Object>of("mode", "outer", "gap", -1, "wrap", "wrap", "lineGap", 4,
                            "justify", "start", "alignContent", "start"),
                    Map.<String, Object>of("mode", "outer", "gap", 5, "wrap", "wrap", "lineGap", -1,
                            "justify", "start", "alignContent", "start"),
                    Map.<String, Object>of("mode", "outer", "gap", "5", "wrap", "wrap", "lineGap", 4,
                            "justify", "start", "alignContent", "start"),
                    Map.<String, Object>of("mode", "outer", "gap", 5, "wrap", "wrap", "lineGap", "4",
                            "justify", "start", "alignContent", "start"))) {
                var result = instance.renderTracked(module, new UiScriptRenderContext(5, 0, 0, 500, 500,
                        UiProps.fromDetachedSnapshot(props)));
                assertFalse(result.success(), () -> "expected failure for " + props);
            }
        }
    }
}
