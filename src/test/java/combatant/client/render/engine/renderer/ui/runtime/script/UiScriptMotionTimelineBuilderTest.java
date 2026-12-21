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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Javet authoring through the timeline builders lowers into the existing motion catalog contract. */
final class UiScriptMotionTimelineBuilderTest {
    @Test
    void builtTimelineCompilesAndPublishesTargetsThroughJavet() throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/motion-builders.js");
        var api = UiScriptModuleId.of("combatant:api/motion.js");
        var animation = UiScriptModuleId.of("combatant:api/animation.js");
        String motionSource, animationSource;
        try (var stream = UiScriptMotionTimelineBuilderTest.class
                .getResourceAsStream("/assets/combatant/ui/api/motion.js")) {
            assertNotNull(stream);
            motionSource = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (var stream = UiScriptMotionTimelineBuilderTest.class
                .getResourceAsStream("/assets/combatant/ui/api/animation.js")) {
            assertNotNull(stream);
            animationSource = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        var module = UiScriptModuleLoader.load(new UiScriptModuleLoader.SourceSet(Map.of(
                api, motionSource, animation, animationSource,
                entry, """
                import { motion } from '../api/motion.js';
                const fade = { kind: 'tween', from: 0, to: 1, durationMs: 100, easing: 'OUT_CUBIC' };
                const combo = motion.timeline(['opacity', 'offset'], motion.sequence([
                  motion.parallel([
                    motion.track('fade', { target: 'opacity' }),
                    motion.at(5, motion.rate(2, 1, motion.track('fade', { target: 'offset', mode: 'additive' }))),
                  ]),
                  motion.stagger(10, [motion.marker(7), motion.wait(15)]),
                ]), { delayMs: 5, iterations: 2, direction: 'alternate', fill: 'forwards' });
                const catalog = motion.define({ fade, combo });
                export function render(ctx) {
                  return ui.text({ key: 'out', text: catalog.names.join(',') + '|' +
                    motion.timelineTargets(catalog, 'combo').join(',') + '|' + combo.kind });
                }
                """)), entry);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderTracked(module,
                    new UiScriptRenderContext(1, 0, 0, 100, 40, UiProps.EMPTY));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(result.root().isDetachedSnapshot());
            assertEquals("fade,combo|opacity,offset|timeline",
                    result.root().props().string("text", ""));
        }
    }
}
