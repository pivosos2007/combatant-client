/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiColorControl;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntimeException;
import combatant.client.render.engine.renderer.ui.runtime.core.UiValueControl;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptColorControlTest {
    private static final String ACTION = "@mounted.activate:7";
    private static final int ARGB = 0x806699CC;

    private static UiScriptRenderContext context(UiProps props) {
        return new UiScriptRenderContext(1, 0, 0, 200, 40, props);
    }

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/color-contract.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        sources.put(entry, """
                import {ui} from '../api/ui.js';
                import {colorControl} from '../api/color-control.js';
                const Control = colorControl.define('Color', {
                  present:(p,v)=>({children:ui.text({text:p.prefix+v.hex+':'+p.channel+':'+v.alphaByte})})
                });
                export function render(ctx) { return Control(ctx.props); }
                """);
        for (String file : new String[]{"color-control.js", "paint.js", "range.js", "control.js", "interaction.js", "setting-control.js", "settings.js", "actions.js", "collection.js"}) {
            try (var stream = Objects.requireNonNull(UiScriptColorControlTest.class
                    .getResourceAsStream("/assets/combatant/ui/api/" + file))) {
                sources.put(UiScriptModuleId.of("combatant:api/" + file),
                        new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(sources), entry);
    }

    private static UiColorControl.State state(UiColorControl.Channel channel, boolean alpha,
                                             boolean disabled, boolean readOnly, boolean reduced) {
        return new UiColorControl.State("界😀", ARGB, channel, 123, alpha, ACTION, disabled, readOnly, reduced);
    }

    @Test void sharesResolvedColorAndActivationAcrossJavaAndScript() throws Exception {
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var presentation = UiScriptComponent.bind(instance, module());
            UiColorControl<UiColorControl.State> control = UiScriptValueControls.color(presentation,
                    s -> context(UiProps.of("prefix", "v=")));
            UiValueControl<Integer, UiColorControl.State> common = control;
            for (var channel : UiColorControl.Channel.values()) {
                for (boolean alpha : new boolean[]{true, false}) {
                    for (boolean readOnly : new boolean[]{true, false}) {
                        var root = common.render(state(channel, alpha, false, readOnly, true));
                        assertTrue(root.isDetachedSnapshot());
                        assertEquals("@component:5:Color:3:界😀:", root.key());
                        assertEquals("v=#806699CC:" + channel.scriptName() + ":128",
                                root.children().getFirst().props().get("text"));
                        assertEquals(ACTION, root.events().get("click"));
                        assertEquals(readOnly || channel == UiColorControl.Channel.ALPHA && !alpha,
                                root.props().get("disabled"));
                        assertEquals("none", root.children().getFirst().props().get("pointerEvents"));
                    }
                }
            }
            UiColorControl<UiColorControl.State> conflict = UiScriptValueControls.color(presentation,
                    s -> context(UiProps.of("hueHint", 0)));
            assertThrows(IllegalArgumentException.class, () -> conflict.render(state(UiColorControl.Channel.HUE,
                    true, false, false, false)));
        }
    }

    private static UiNodeSpec root(String action, boolean disabled, List<UiNodeSpec> children) {
        return new UiNodeSpec("界😀", UiNodeType.BUTTON, new UiProps(Map.of("interactive", true,
                "disabled", disabled, "stateValues", Map.of("disabled", disabled))),
                UiStyle.DEFAULT, "", Map.of("click", action), Map.of(), children);
    }

    @Test void rejectsChangedActionsActiveDecorationAndUnsupportedAlphaActivation() {
        var valid = root(ACTION, false, List.of());
        var state = state(UiColorControl.Channel.ALPHA, true, false, false, false);
        UiColorControl<UiColorControl.State> c = ignored -> valid;
        assertSame(valid, c.render(state));
        assertThrows(UiRuntimeException.class, () -> c.render(state(UiColorControl.Channel.ALPHA,
                false, false, false, false)));
        UiColorControl<UiColorControl.State> changed = ignored -> root("wrong", false, List.of());
        assertThrows(UiRuntimeException.class, () -> changed.render(state));
        UiColorControl<UiColorControl.State> nested = ignored -> root(ACTION, false, List.of(valid));
        assertThrows(UiRuntimeException.class, () -> nested.render(state));
        assertThrows(IllegalArgumentException.class, () -> new UiColorControl.State("x", 0,
                UiColorControl.Channel.HUE, Double.NaN, true, ACTION, false, false, false));
    }
}
