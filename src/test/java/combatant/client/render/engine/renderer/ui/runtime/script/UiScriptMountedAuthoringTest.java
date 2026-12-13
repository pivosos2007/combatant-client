/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.action.UiActionContext;
import combatant.client.render.engine.renderer.ui.runtime.core.UiComponentIdentity;
import combatant.client.render.engine.renderer.ui.runtime.core.UiEnvironment;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.input.UiPointerEvent;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiMountedState.WriteResult.APPLIED;
import static org.junit.jupiter.api.Assertions.*;

class UiScriptMountedAuthoringTest {
    private static final long INITIAL = 9007199254740993L;
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.LongCell> LONG = UiComponentIdentity.longState(INITIAL);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.BooleanCell> ENABLED = UiComponentIdentity.booleanState(true);
    private static final UiComponentIdentity.StateKey<UiComponentIdentity.DoubleCell> AMOUNT = UiComponentIdentity.doubleState(0.0);
    private static final UiMountedState.Definition STATE = new UiMountedState.Definition(
            new UiMountedState.LongField("count", LONG),
            new UiMountedState.BooleanField("enabled", ENABLED),
            new UiMountedState.DoubleField("amount", AMOUNT),
            new UiMountedState.EnvironmentField("language", UiMountedState.EnvironmentValue.LOCALE));
    private static final String SOURCE = """
            import { mounted } from '../api/mounted.js';
            const read = mounted.define({count:'long', enabled:'boolean', amount:'double', language:'locale'});
            export function render(ctx) {
              const p = ctx.props;
              return ui.text({key:'out', text:(read.enabled(p) ? String(read.count(p)) : 'off') + ':' + read.language(p)});
            }
            """;

    private static UiScriptModule module() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/mounted-authoring.js");
        var library = UiScriptModuleId.of("combatant:api/mounted.js");
        try (var stream = Objects.requireNonNull(UiScriptMountedAuthoringTest.class
                .getResourceAsStream("/assets/combatant/ui/api/mounted.js"))) {
            String source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(
                    Map.of(entry, SOURCE, library, source)), entry);
        }
    }

    private static UiNodeSpec row(String key) {
        return new UiNodeSpec(key, UiNodeType.BUTTON, UiProps.EMPTY, UiStyle.DEFAULT, "",
                Map.of("click", "@mounted.toggle"), Map.of(), List.of());
    }

    private static UiScriptRenderResult render(UiScriptEngine.Instance instance, UiScriptModule module,
                                              UiScriptDataStore.Snapshot snapshot, long frame, String expected) {
        var result = instance.renderForOwner(module,
                new UiScriptRenderContext(frame, 0, 0, 100, 40, UiProps.fromDetachedSnapshot(snapshot)), true);
        assertTrue(result.success(), () -> String.valueOf(result.error()));
        assertTrue(result.root().isDetachedSnapshot());
        assertEquals(expected, result.root().props().string("text", ""));
        return result;
    }

    @Test void namedReadsPreserveNativeBranchDependenciesAndMountedLifetime() throws Exception {
        var module = module();
        try (var services = new OwnerScope(UiScriptSources.class, OwnerScope.Lifetime.CLIENT, () -> true);
             var engine = new JavetUiEngine(); var first = engine.openInstance(); var second = engine.openInstance()) {
            new UiScriptSources().start(services);
            var runtime = new UiRuntime();
            try {
                var left = row("@component:3:Row:1:a:");
                var right = row("@component:3:Row:1:b:");
                runtime.setTree(UiNodeSpec.root(left, right));
                var nodeA = runtime.root().children().get(0);
                var nodeB = runtime.root().children().get(1);
                var a = nodeA.componentIdentities().getFirst();
                var b = nodeB.componentIdentities().getFirst();
                runtime.setEnvironment(UiEnvironment.EMPTY.with(UiEnvironment.LOCALE, Locale.ENGLISH));
                runtime.setComponentEnvironment(a, UiEnvironment.EMPTY.with(UiEnvironment.LOCALE, Locale.FRENCH));
                var av = STATE.bind(a);
                var bv = STATE.bind(b);
                var observedA = av.view().snapshot();
                var observedB = bv.view().snapshot();
                var resultA = render(first, module, observedA, 1, INITIAL + ":fr");
                var resultB = render(second, module, observedB, 1, INITIAL + ":en");
                assertEquals(APPLIED, av.writeDouble(a.instanceId(), observedA.revision(), 2, -0.0));
                assertTrue(av.view().acceptsMountedPublication(observedA, resultA.dependencies()));
                var current = av.view().snapshot();
                runtime.actions().scoped(a.owner()).registerMounted(a, "toggle", UiPointerEvent.class,
                        ref -> ref.argument().isEmpty(), (context, pointer) ->
                                av.writeBoolean(a.instanceId(), current.revision(), 1, false) == APPLIED);
                var event = new UiActionContext(nodeA, null, new UiPointerEvent(10, 10, 0));
                assertTrue(runtime.actions().dispatch("@mounted.toggle", event));
                assertFalse(runtime.actions().dispatch("@mounted.toggle", event));
                assertFalse(av.view().acceptsMountedPublication(observedA, resultA.dependencies()));
                assertTrue(bv.view().acceptsMountedPublication(observedB, resultB.dependencies()));
                assertFalse(first.completeOwnerRender(resultA, false));
                assertTrue(second.completeOwnerRender(resultB, true));

                runtime.setTree(UiNodeSpec.root(right, left));
                assertSame(a, runtime.root().children().get(1).componentIdentities().getFirst());
                assertSame(av, STATE.bind(a));
                var off = av.view().snapshot();
                var retry = render(first, module, off, 2, "off:fr");
                assertEquals(APPLIED, av.writeLong(a.instanceId(), off.revision(), 0, Long.MAX_VALUE));
                assertTrue(av.view().acceptsMountedPublication(off, retry.dependencies()));
                assertTrue(first.completeOwnerRender(retry, true));
                runtime.setComponentEnvironment(a, UiEnvironment.EMPTY.with(UiEnvironment.LOCALE, Locale.GERMAN));
                var next = av.view().snapshot();
                var localized = render(first, module, next, 3, "off:de");
                runtime.setTree(UiNodeSpec.root(right));
                assertNull(av.view().snapshot());
                assertFalse(av.view().acceptsMountedPublication(next, localized.dependencies()));
                assertFalse(first.completeOwnerRender(localized, false));
                assertEquals(INITIAL, bv.view().snapshot().getLong(0));
            } finally { runtime.releaseDocument(); }
        }
    }
}
