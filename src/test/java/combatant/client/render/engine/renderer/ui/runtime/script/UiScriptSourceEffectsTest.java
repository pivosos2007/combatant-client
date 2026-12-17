/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.reconcile.UiReconciler;
import combatant.client.render.engine.ui.effect.UiCoverageProgram;
import combatant.client.render.engine.ui.effect.UiEffectChain;
import combatant.client.render.engine.ui.effect.UiEffectScope;
import combatant.client.render.engine.ui.effect.UiSurfaceResponse;
import combatant.client.runtime.OwnerScope;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static combatant.client.render.engine.renderer.ui.runtime.script.UiScriptSourceEffects.Operation.*;
import static combatant.client.render.engine.ui.effect.UiSurfaceRole.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiScriptSourceEffectsTest {
    private static UiScriptSourceEffects.Grant grant(UiEffectScope.Inheritance inheritance) {
        return new UiScriptSourceEffects.Grant(Set.of(CONTENT, BORDER), EnumSet.allOf(UiScriptSourceEffects.Operation.class),
                UiEffectScope.CoordinateSpace.ROOT_NORMALIZED, inheritance);
    }

    /** Detached maps must permit the explicit null field for full coverage. */
    private static Map<String, Object> scope(Map<String, ?> roles, Object field) {
        var result = new HashMap<String, Object>();
        result.put("roles", roles);
        result.put("field", field);
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, Object> invert(double strength) {
        return Map.of("kind", "invert", "strength", strength);
    }

    @Test void roleChainsKeepOrderAndExplicitNone() {
        var source = new UiEffectChain.Color(.2f, .4f, .6f, .8f);
        var declaration = UiScriptSourceEffects.decode(scope(Map.of(
                "CONTENT", List.of(Map.of("kind", "brightness", "factor", .5), invert(1)),
                "BORDER", List.of(Map.of("kind", "opacity", "multiplier", .5))), null),
                grant(UiEffectScope.Inheritance.APPEND));
        var content = declaration.scope().chain(CONTENT);
        var border = declaration.scope().chain(BORDER);
        assertInstanceOf(UiSurfaceResponse.Brightness.class, content.steps().get(0).response());
        assertInstanceOf(UiSurfaceResponse.SourceInvert.class, content.steps().get(1).response());
        assertSame(UiCoverageProgram.FULL, content.steps().getFirst().field());
        assertSame(content.steps().getFirst().field(), border.steps().getFirst().field());
        var color = content.sample(source, 0, 0);
        assertEquals(.9f, color.r(), 1e-6f);
        assertEquals(.8f, color.g(), 1e-6f);
        assertEquals(.7f, color.b(), 1e-6f);
        assertEquals(.8f, color.a(), 1e-6f);
        var suppress = UiScriptSourceEffects.decode(scope(Map.of("CONTENT", List.of()), null),
                grant(UiEffectScope.Inheritance.OVERRIDE));
        var resolved = declaration.scope().resolve(suppress);
        assertSame(UiEffectChain.NONE, resolved.chain(CONTENT));
        assertSame(border, resolved.chain(BORDER));
    }

    @Test void rawValuesCannotWidenOwnerAuthorityOrRoundIntoAdmission() {
        var onlyInvert = new UiScriptSourceEffects.Grant(Set.of(CONTENT), Set.of(INVERT),
                UiEffectScope.CoordinateSpace.TARGET, UiEffectScope.Inheritance.APPEND);
        for (var raw : List.of(scope(Map.of("BORDER", List.of(invert(1))), null),
                scope(Map.of("CONTENT", List.of(Map.of("kind", "opacity", "multiplier", 1))), null),
                scope(Map.of("CONTENT", List.of(invert(1.00000001))), null),
                scope(Map.of("CONTENT", List.of(invert(1e-100))), null),
                scope(Map.of("CONTENT", List.of(Map.of("kind", "invert", "strength", 1, "extra", true))), null),
                scope(Map.of("CONTENT", Collections.nCopies(65, invert(0))), null),
                scope(Map.of("BACKDROP", List.of(invert(1))), null))) {
            assertThrows(IllegalArgumentException.class, () -> UiScriptSourceEffects.decode(raw, onlyInvert));
        }
        assertThrows(IllegalArgumentException.class, () -> UiScriptSourceEffects.decode(scope(Map.of("CONTENT",
                List.of(Map.of("kind", "mix", "rgb", 0xff000000L, "strength", 1))), null), grant(UiEffectScope.Inheritance.APPEND)));
        assertThrows(IllegalArgumentException.class, () -> UiScriptSourceEffects.decode(scope(Map.of("CONTENT",
                List.of(invert(1))), Map.of("x0", 0, "y0", 0, "x1", 1e-100, "y1", 0,
                "from", 0, "to", 1, "curve", "LINEAR")), onlyInvert));
    }

    @Test void detachedV8PolicyUsesExistingSemanticResolverAndOwnerLifetime() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/source-effect.js");
        var api = UiScriptModuleId.of("combatant:api/surface-effects.js");
        String library;
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream("/assets/combatant/ui/api/surface-effects.js"))) {
            library = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(api, library, entry, """
                import { surfaceEffects } from '../api/surface-effects.js';
                const fx = surfaceEffects.source;
                const Card = surfaceEffects.define({}, (_props, scope) => ui.panel({key:scope.key,
                  meta:{policy:fx.scope({CONTENT:[fx.invert()],BORDER:[fx.opacity(.5)]},fx.linear(0,0,1,0))}}));
                export function render(ctx) { return Card({key:'card'}); }
                """)), entry);
        try (var owner = new OwnerScope(UiScriptSourceEffectsTest.class, OwnerScope.Lifetime.DOCUMENT, () -> true);
             var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var script = UiScriptComponent.bind(instance, module);
            var candidate = script.render(new UiScriptRenderContext(1, 0, 0, 200, 80, UiProps.EMPTY));
            assertTrue(candidate.isDetachedSnapshot());
            var values = Map.of("card", candidate.metadata().get("policy"));
            var grants = Map.of("card", grant(UiEffectScope.Inheritance.APPEND));
            var resolver = UiScriptSourceEffects.prepare(owner, Map.of(), values, grants);
            assertNotNull(resolver);
            var mounted = new UiReconciler().reconcile(null, candidate);
            var bounds = new UiBounds(10, 20, 200, 80);
            var local = resolver.resolve(mounted, bounds);
            assertNotNull(local);
            var content = local.scope().chain(CONTENT);
            var border = local.scope().chain(BORDER);
            assertSame(content.steps().getFirst().field(), border.steps().getFirst().field());
            var source = new UiEffectChain.Color(.2f, .4f, .6f, .8f);
            var halfway = content.sample(source, 110, 40);
            assertEquals(.5f, halfway.r(), 1e-6f);
            assertEquals(.8f, halfway.a(), 1e-6f);
            assertEquals(.6f, border.sample(source, 110, 40).a(), 1e-6f);
            assertSame(local, resolver.resolve(mounted, bounds));
            // Preparation failure does not replace the old resolver or mounted state.
            assertThrows(IllegalArgumentException.class, () -> UiScriptSourceEffects.prepare(owner, Map.of(), values, Map.of()));
            assertSame(local, resolver.resolve(mounted, bounds));
            assertThrows(IllegalArgumentException.class, () -> UiScriptSourceEffects.prepare(owner,
                    Map.of("card", (node, anchor) -> local), values, grants));
            var uniform = UiScriptSourceEffects.prepare(owner, Map.of(),
                    Map.of("card", scope(Map.of("CONTENT", List.of(invert(1))), null)), grants);
            assertNotNull(uniform.resolve(mounted, new UiBounds(0, 0, 0, 0)));
            owner.close();
            assertNull(resolver.resolve(mounted, bounds));
            assertThrows(IllegalStateException.class, () -> UiScriptSourceEffects.prepare(owner, Map.of(), values, grants));
        }
    }
}
