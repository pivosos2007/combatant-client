/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Javet resolves theme token references while preserving native style authors. */
final class UiScriptThemedCascadeTest {
    private static String source(String name) throws Exception {
        try (var stream = UiScriptThemedCascadeTest.class.getResourceAsStream("/assets/combatant/ui/api/" + name)) {
            assertNotNull(stream, name);
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void themedCascadeRulesReachNativeNodeStylesThroughJavet() throws Exception {
        var sources = new LinkedHashMap<UiScriptModuleId, String>();
        for (String name : new String[]{"theme.js", "style-cascade.js", "layout-size.js",
                "paint.js", "range.js", "interaction.js"}) {
            sources.put(UiScriptModuleId.of("combatant:api/" + name), source(name));
        }
        var entry = UiScriptModuleId.of("combatant:test/themed-cascade.js");
        sources.put(entry, """
                import { theme } from '../api/theme.js';
                import { styleCascade } from '../api/style-cascade.js';
                const roles = Object.fromEntries(
                  'background surface raised field border muted text accent accentHover accentPress onAccent danger disabled control controlMuted disabledSurface selected focus'
                    .split(' ').map(key => [key, '#ff102030']));
                const density = height => ({ controlHeight: height, rowHeight: height, controlPaddingX: 4, controlGap: 3 });
                const scope = theme.define({
                  colors: roles, spacing: { xs: 2, sm: 4, md: 8, lg: 12, xl: 16 },
                  radii: { sm: 2, md: 4, lg: 8, xl: 12 },
                  typography: Object.fromEntries(['display', 'heading', 'body', 'action', 'label', 'identity', 'numeric', 'technical']
                    .map(role => [role, { fontSize: 12, lineHeight: 16 }])),
                  densities: { compact: density(20), regular: density(28), comfortable: density(36) },
                  interaction: { hoverAlpha: .2, pressAlpha: .3, disabledOpacity: .5, focusRingWidth: 1 },
                });
                const child = theme.derive(scope, { colors: { accent: '#ff445566' }, spacing: { md: 10 } });
                const rules = styleCascade.define([
                  { when: {}, style: { padding: 2 } },
                  { when: { states: { selected: true } }, style: {
                    padding: theme.ref('spacing', 'md'),
                    backgroundColor: theme.ref('colors', 'accent'),
                    borderRadius: theme.ref('radii', 'lg'),
                  } },
                ], { theme: child });
                const Card = ui.component('ThemedCard', {}, (props, componentScope) =>
                  ui.modify(ui.panel({ key: componentScope.key }),
                    rules({ states: { selected: props.selected === true } })));
                export function render(ctx) { return Card({ key: 'card', selected: ctx.props.selected === true }); }
                """);
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var script = UiScriptComponent.bind(instance, module);
            var base = script.render(new UiScriptRenderContext(1, 0, 0, 120, 40, new UiProps(Map.of("selected", false))));
            assertEquals(2, ((Number) base.inlineStyle().values().get("paddingleft")).doubleValue(), 0.001);
            assertFalse(base.inlineStyle().values().containsKey("backgroundcolor"));
            var selected = script.render(new UiScriptRenderContext(2, 0, 0, 120, 40, new UiProps(Map.of("selected", true))));
            assertEquals(10, ((Number) selected.inlineStyle().values().get("paddingleft")).doubleValue(), 0.001);
            assertEquals("#FF445566", selected.inlineStyle().values().get("backgroundcolor"));
            assertEquals(8, ((Number) selected.inlineStyle().values().get("borderradius")).doubleValue(), 0.001);
            assertEquals(base.key(), selected.key());
        }
    }
}
