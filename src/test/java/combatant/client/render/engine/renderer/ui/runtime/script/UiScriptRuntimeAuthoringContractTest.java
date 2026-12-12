/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptRuntimeAuthoringContractTest {
    @Test void exactHostIntegersAndNormalizedFragmentCrossThePacket() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/runtime-contract.js");
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(entry, """
                import { ui } from '../api/ui.js';
                export function render(ctx) {
                  const p = ctx.props;
                  return [ui.text(typeof ctx.frame + ':' + String(ctx.frame)),
                    ui.fragment(new Set([ui.text([typeof p.small, typeof p.large, String(p.large),
                      typeof p.huge, String(p.huge), p.empty === null, p.missing === undefined].join(':'))])),
                    [false, null, ui.node('shape', { key:'shape', interactive:false, disabled:true,
                       pointerEvents:'none', intrinsicWidth:12, intrinsicHeight:8, onSecondaryClick:'alternate' })]];
                }
                """));
        var module = UiScriptModuleLoader.load(sources, entry);
        var props = new LinkedHashMap<String, Object>();
        props.put("small", 42L);
        props.put("large", Long.MAX_VALUE);
        props.put("huge", new BigInteger("123456789012345678901"));
        props.put("empty", null);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            for (long frame : new long[]{42L, Long.MAX_VALUE}) {
                var result = instance.render(module, new UiScriptRenderContext(frame, 0, 0, 100, 50, new UiProps(props)));
                assertTrue(result.success(), () -> String.valueOf(result.error()));
                assertEquals(UiNodeType.ROOT, result.root().type());
                var children = result.root().children();
                assertEquals(3, children.size());
                assertEquals((frame == 42 ? "number:" : "bigint:") + frame, children.get(0).props().string("text", ""));
                assertEquals("number:bigint:9223372036854775807:bigint:123456789012345678901:true:true",
                        children.get(1).props().string("text", ""));
                assertEquals("none", children.get(2).props().string("pointerEvents", ""));
                assertEquals("alternate", children.get(2).events().get("secondaryClick"));
            }
        }
    }

    @Test void binderAcceptsTheDeclaredEntryShapes() throws Exception {
        String[] exports = {
                "export function render() { return ui.text('ok'); }",
                "export function buildTemplate() { return ui.text('ok'); }",
                "export default () => ui.text('ok');",
                "export default { label:'ok', render() { return ui.text(this.label); } };",
                "export default { label:'ok', buildTemplate() { return ui.text(this.label); } };"
        };
        var entry = UiScriptModuleId.of("combatant:test/entry-contract.js");
        try (var engine = new JavetUiEngine()) {
            for (String source : exports) {
                var sources = new UiScriptModuleLoader.SourceSet(Map.of(entry, "import { ui } from '../api/ui.js';\n" + source));
                var module = UiScriptModuleLoader.load(sources, entry);
                try (var instance = engine.openInstance()) {
                    var result = instance.render(module, new UiScriptRenderContext(1, 0, 0, 100, 50, UiProps.EMPTY));
                    assertTrue(result.success(), () -> source + ": " + result.error());
                    assertEquals("ok", result.root().props().string("text", ""));
                }
            }
        }
    }

    @Test void rawIterableIsNotAResultPacketRoot() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/raw-iterable.js");
        var sources = new UiScriptModuleLoader.SourceSet(Map.of(entry, """
                import { ui } from '../api/ui.js';
                export function render() { return new Set([ui.text('bad')]); }
                """));
        var module = UiScriptModuleLoader.load(sources, entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            assertFalse(instance.render(module, new UiScriptRenderContext(1, 0, 0, 100, 50, UiProps.EMPTY)).success());
        }
    }
}
