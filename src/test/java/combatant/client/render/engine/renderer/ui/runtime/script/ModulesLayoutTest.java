/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.layout.UiScrollRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.renderer.ui.runtime.input.UiKeyboardEvent;
import combatant.client.input.InputKeys;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static combatant.client.render.engine.renderer.ui.runtime.script.CultHaloLayoutTest.find;
import static org.junit.jupiter.api.Assertions.*;

final class ModulesLayoutTest {
    @Test
    void nativeLayoutReservesRevealSpaceAndHitsTheVisibleRows() throws Exception {
        var sources = CultHaloLayoutTest.sources(false);
        sources.keySet().removeIf(id -> id.path().startsWith("api/kits/") || id.path().equals("api/kit.js"));
        Path dir = Path.of("src/main/resources/assets/combatant/ui/modules/clickgui");
        for (String name : new String[]{"workspace.js", "modules.js", "module_settings.js",
                "controls.js", "search.js", "color.js"}) {
            sources.put(UiScriptModuleId.of("combatant:modules/clickgui/" + name), Files.readString(dir.resolve(name)));
        }
        var entry = UiScriptModuleId.of("combatant:test/modules.js");
        sources.put(entry, Files.readString(Path.of("tools/ui-script-compiler/modules-fixture.js")) + """
                import { buildTemplate } from '../modules/clickgui/workspace.js';
                export function render(ctx) {
                  return buildTemplate({props:modulesFixture(ctx.width,ctx.height,ctx.props.progress)});
                }
                """);
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var runtime = new UiRuntime();
            var font = CultHaloLayoutTest.fakeFont();
            try {
                for (int[] size : new int[][]{{1920,1080}, {2560,1080}, {1440,1080}, {1260,1260}, {1080,1920}, {1920,3200}}) {
                    int w = size[0], h = size[1];
                    float last = -1;
                    for (float progress : new float[]{0, .45f, 1}) {
                        var result = instance.render(module, new UiScriptRenderContext(1, 0, 0, w, h,
                                UiProps.of("progress", progress)));
                        assertTrue(result.success(), () -> String.valueOf(result.error()));
                        runtime.setTree(result.root());
                        runtime.layout(font, 0, 0, w, h);
                        UiNode root = runtime.root();
                        float bottom = -1;
                        for (String key : new String[]{"mode", "flag", "color", "range", "items"}) {
                            var box = find(root, key).bounds();
                            assertTrue(box.y() >= bottom && box.height() > 0, key + " " + box + " after " + bottom);
                            bottom = box.y() + box.height();
                        }
                        assertTrue(bottom > last, "subsequent rows must follow the reveal");
                        last = bottom;
                        assertNull(find(root, "workspace:search"));
                        var panel = find(root, "category:misc").bounds();
                        assertTrue(panel.x() + panel.width() <= w && panel.y() + panel.height() <= h, panel.toString());
                        assertTrue(panel.y() > 0);
                        if (w == 1920 && h == 1080) {
                            double scale = (1920 - 56) * .94 / 631;
                            var first = find(root, "category:combat").bounds();
                            assertEquals(28 + (1920 - 56) * .03, first.x(), 0.2);
                            assertEquals(52 + (1010 - 260 * scale) / 2, first.y(), 0.2);
                            assertEquals(115 * scale, first.width(), 0.2);
                            assertEquals(255 * scale, first.height(), 0.2);
                            assertEquals(14 * scale, find(root, "category:movement").bounds().x()
                                    - first.x() - first.width(), 0.2);
                            assertEquals(20 * scale, find(root, "module:movement").bounds().height(), 0.2);
                            assertEquals(first.x() + 97 * scale, find(root, "category:combat:icon").bounds().x(), 0.2);
                        }
                        var trigger = find(root, "mode:option:b");
                        var box = trigger.bounds();
                        var hit = runtime.input().updateHover(root, box.x() + box.width() / 2, box.y() + box.height() / 2).node();
                        var settings = find(root, "category:combat:list:alpha");
                        assertSame(trigger, hit, () -> "hit " + (hit == null ? "null" : hit.key()) + " expected "
                                + box + " list " + settings.bounds() + " content " + settings.state().contentHeight()
                                + " mode " + find(root, "mode").bounds() + " parent " + settings.parent().bounds());
                        if (progress == 0) assertNull(find(root, "color:sv"));
                        if (progress == 1) {
                            var reveal = find(root, "color:reveal").bounds();
                            var lastRow = find(root, "color:tools").bounds();
                            assertEquals(reveal.y() + reveal.height(), lastRow.y() + lastRow.height(), 0.1);
                        }
                        var list = find(root, "category:movement:list:basic");
                        var tabs = find(root, "groups:movement");
                        assertTrue(UiScrollRuntime.maxScrollY(list) > 100 && list.bounds().height() > 200,
                                list.bounds() + " content " + list.state().contentHeight());
                        assertTrue(UiScrollRuntime.maxScrollX(tabs) > 20,
                                tabs.bounds() + " content " + tabs.state().contentWidth());
                        var actions = new java.util.ArrayList<String>();
                        runtime.actions().register("workspace", event -> actions.add(event.ref().argument()));
                        runtime.input().focus(trigger);
                        assertTrue(runtime.input().keyDown(root, new UiKeyboardEvent(InputKeys.ENTER, 0, 0)));
                        assertTrue(runtime.input().keyDown(root, new UiKeyboardEvent(InputKeys.SPACE, 0, 0)));
                        assertEquals(java.util.List.of("option:b", "option:b"), actions);
                        actions.clear();
                        var point = find(root, "module:movement").bounds();
                        for (int button : new int[]{0, 1, 2}) {
                            var click = new UiPointerEvent(point.x() + 24, point.y() + 25, button);
                            runtime.input().pointerDown(root, click);
                            runtime.input().pointerUp(root, click);
                        }
                        assertEquals(java.util.List.of("module:toggle:movement", "module:select:movement",
                                "bind:module:movement/bind"), actions);
                    }
                }
            } finally {
                runtime.releaseDocument();
            }
        }
    }
}
