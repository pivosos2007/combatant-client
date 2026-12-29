/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.hud.gauges;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GaugeRegistryTest {

    private static final class WebProbe {
        float fill = 0.42f;
        boolean ready = false;
        boolean visible = true;
        Float threshold = Float.NaN;
        GaugeRegistry.Flow flow = null;
        String detail = "detail";

        @GaugeConnect(id = "web", labelKey = "hud.gauges.test.web",
                readiness = GaugeRegistry.Readiness.THRESHOLD, threshold = 0.35f, hideAfterMillis = 1200)
        private GaugeRegistry.Sample web() {
            return new GaugeRegistry.Sample(fill, ready, visible, flow, detail, threshold);
        }
    }

    private static final class MessageProbe {
        @GaugeConnect(id = "ready", labelKey = "hud.gauges.test.ready",
                readiness = GaugeRegistry.Readiness.FULL, kind = GaugeRegistry.Kind.MESSAGE,
                flow = GaugeRegistry.Flow.DRAIN, hideAfterMillis = 0)
        private GaugeRegistry.Sample ready() {
            return new GaugeRegistry.Sample(1.4f, true, true, null, "Ready", Float.NaN);
        }
    }

    private static final class ContinuousProbe {
        @GaugeConnect(id = "continuous", labelKey = "hud.gauges.test.continuous",
                readiness = GaugeRegistry.Readiness.CONTINUOUS, threshold = 0.7f)
        private GaugeRegistry.Sample continuous() {
            return new GaugeRegistry.Sample(-0.2f, true, true);
        }
    }

    @Test
    void annotatedStatePreservesValuesUnitsKeysOrderAndVisibility() {
        WebProbe web = new WebProbe();
        MessageProbe message = new MessageProbe();
        ContinuousProbe continuous = new ContinuousProbe();
        try {
            GaugeRegistry.removeOwner("alpha");
            GaugeRegistry.removeOwner("beta");
            GaugeRegistry.removeOwner("gamma");
            GaugeRegistry.removeOwner("ephemeral");

            GaugeRegistry.updateAnnotated("alpha", web);
            GaugeRegistry.updateAnnotated("beta", message);
            GaugeRegistry.updateAnnotated("gamma", continuous);
            List<GaugeRegistry.Gauge> values = GaugeRegistry.snapshot();
            assertEquals(List.of("alpha:web", "beta:ready", "gamma:continuous"),
                    values.stream().map(GaugeRegistry.Gauge::id).toList());

            GaugeRegistry.Gauge webGauge = values.get(0);
            assertEquals(0.42f, webGauge.fill(), 1e-6f);
            assertEquals(GaugeRegistry.Readiness.THRESHOLD, webGauge.readiness());
            assertEquals(0.35f, webGauge.threshold(), 1e-6f);
            assertEquals(0.35f, webGauge.target(), 1e-6f);
            assertFalse(webGauge.ready());
            assertEquals(GaugeRegistry.Flow.FILL, webGauge.flow());
            assertEquals("detail", webGauge.detail());
            assertEquals(GaugeRegistry.Kind.BAR, webGauge.kind());

            GaugeRegistry.Gauge messageGauge = values.get(1);
            assertEquals(1.0f, messageGauge.fill(), 1e-6f);
            assertEquals(GaugeRegistry.Readiness.FULL, messageGauge.readiness());
            assertEquals(1.0f, messageGauge.threshold(), 1e-6f);
            assertEquals(1.0f, messageGauge.target(), 1e-6f);
            assertTrue(messageGauge.ready());
            assertEquals(GaugeRegistry.Flow.DRAIN, messageGauge.flow());
            assertEquals(GaugeRegistry.Kind.MESSAGE, messageGauge.kind());
            assertEquals("Ready", messageGauge.detail());

            GaugeRegistry.Gauge continuousGauge = values.get(2);
            assertEquals(0.0f, continuousGauge.fill(), 1e-6f);
            assertEquals(GaugeRegistry.Readiness.CONTINUOUS, continuousGauge.readiness());
            assertEquals(0.0f, continuousGauge.target(), 1e-6f);
            assertEquals(GaugeRegistry.Flow.FILL, continuousGauge.flow());
            assertEquals("", continuousGauge.detail());

            web.threshold = 0.25f;
            web.flow = GaugeRegistry.Flow.DRAIN;
            web.ready = true;
            web.detail = "updated";
            GaugeRegistry.updateAnnotated("alpha", web);
            GaugeRegistry.Gauge updated = GaugeRegistry.snapshot().stream()
                    .filter(item -> "alpha:web".equals(item.id())).findFirst().orElseThrow();
            assertEquals(0.25f, updated.threshold(), 1e-6f);
            assertEquals(GaugeRegistry.Flow.DRAIN, updated.flow());
            assertTrue(updated.ready());
            assertEquals("updated", updated.detail());

            web.visible = false;
            GaugeRegistry.updateAnnotated("alpha", web);
            List<GaugeRegistry.Gauge> lingering = GaugeRegistry.snapshot();
            assertTrue(lingering.stream().anyMatch(item -> "alpha:web".equals(item.id())),
                    "hidden sample stays visible for hideAfterMillis");
            assertEquals("updated", lingering.stream().filter(item -> "alpha:web".equals(item.id()))
                    .findFirst().orElseThrow().detail());

            GaugeRegistry.removeOwner("alpha");
            assertEquals(List.of("beta:ready", "gamma:continuous"),
                    GaugeRegistry.snapshot().stream().map(GaugeRegistry.Gauge::id).toList());

            GaugeRegistry.Gauge direct = new GaugeRegistry.Gauge("id", "Label",
                    0.5f, GaugeRegistry.Readiness.THRESHOLD, 0.2f, false, GaugeRegistry.Flow.FILL, "", GaugeRegistry.Kind.BAR);
            GaugeRegistry.publishSample("ephemeral", direct, false, 0L);
            assertTrue(GaugeRegistry.snapshot().stream().noneMatch(item -> item.id().startsWith("ephemeral:")));
            GaugeRegistry.publish("ephemeral", direct);
            assertTrue(GaugeRegistry.snapshot().stream().anyMatch(item -> "ephemeral:id".equals(item.id())));
            GaugeRegistry.publishSample("ephemeral", direct, false, 0L);
            assertTrue(GaugeRegistry.snapshot().stream().noneMatch(item -> item.id().startsWith("ephemeral:")));
        } finally {
            GaugeRegistry.removeOwner("alpha");
            GaugeRegistry.removeOwner("beta");
            GaugeRegistry.removeOwner("gamma");
            GaugeRegistry.removeOwner("ephemeral");
        }

        assertEquals(0.25f, GaugeRegistry.consumptionThreshold(100.0, 100.0, 25.0), 1e-6f);
        assertEquals(1.0f, GaugeRegistry.consumptionThreshold(0.0, 10.0, 1.0), 1e-6f);
        assertTrue(GaugeRegistry.canConsume(75.0, 100.0, 25.0));
        assertFalse(GaugeRegistry.canConsume(75.1, 100.0, 25.0));
        assertFalse(GaugeRegistry.canConsume(Double.NaN, 100.0, 25.0));
        assertFalse(GaugeRegistry.canConsume(10.0, 100.0, -1.0));
    }

    @Test
    void consumerAnnotationKeysReadinessAndVisibilityStayStable() throws Exception {
        Map<String, Map<String, Expected>> expected = new LinkedHashMap<>();
        expected.put("combatant.client.features.module.modules.movement.ElytraFly", Map.of(
                "speed", new Expected("hud.gauges.elytrafly.speed", GaugeRegistry.Readiness.CONTINUOUS,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L),
                "acceleration", new Expected("hud.gauges.elytrafly.acceleration", GaugeRegistry.Readiness.CONTINUOUS,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L),
                "vertical", new Expected("hud.gauges.elytrafly.vertical", GaugeRegistry.Readiness.CONTINUOUS,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L)));
        expected.put("combatant.client.features.module.modules.movement.EntityControl", Map.of(
                "entity_speed", new Expected("hud.gauges.entitycontrol.entity_speed", GaugeRegistry.Readiness.THRESHOLD,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L),
                "boat_fly_horizontal", new Expected("hud.gauges.entitycontrol.boat_horizontal", GaugeRegistry.Readiness.THRESHOLD,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L),
                "boat_fly_ascent", new Expected("hud.gauges.entitycontrol.boat_ascent", GaugeRegistry.Readiness.THRESHOLD,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L),
                "boat_fly_hover", new Expected("hud.gauges.entitycontrol.boat_hover", GaugeRegistry.Readiness.THRESHOLD,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L),
                "mount_speed", new Expected("hud.gauges.entitycontrol.mount_speed", GaugeRegistry.Readiness.THRESHOLD,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L)));
        expected.put("combatant.client.features.module.modules.movement.EntityFlight", Map.of(
                "ascent", new Expected("hud.gauges.entityflight.ascent", GaugeRegistry.Readiness.THRESHOLD,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L),
                "hover", new Expected("hud.gauges.entityflight.hover", GaugeRegistry.Readiness.THRESHOLD,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L),
                "horizontal", new Expected("hud.gauges.entityflight.horizontal", GaugeRegistry.Readiness.THRESHOLD,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L)));
        expected.put("combatant.client.features.module.modules.movement.LongJump", Map.of(
                "boat_ready", new Expected("hud.gauges.longjump_boat", GaugeRegistry.Readiness.CONTINUOUS,
                        GaugeRegistry.Kind.MESSAGE, GaugeRegistry.Flow.FILL, 0f, 0L),
                "shulker_ready", new Expected("hud.gauges.longjump_shulker", GaugeRegistry.Readiness.CONTINUOUS,
                        GaugeRegistry.Kind.MESSAGE, GaugeRegistry.Flow.FILL, 0f, 0L)));
        expected.put("combatant.client.features.module.modules.movement.Speed", Map.of(
                "vulcan297_friction", new Expected("hud.gauges.speed.friction", GaugeRegistry.Readiness.THRESHOLD,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L)));
        expected.put("combatant.client.features.module.modules.movement.Timer", Map.of(
                "energy", new Expected("hud.gauges.timer", GaugeRegistry.Readiness.THRESHOLD,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1100L)));
        expected.put("combatant.client.features.module.modules.movement.NoStun", Map.of(
                "web", new Expected("hud.gauges.nostun.web", GaugeRegistry.Readiness.THRESHOLD,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1000L),
                "slowness", new Expected("hud.gauges.nostun.slowness", GaugeRegistry.Readiness.CONTINUOUS,
                        GaugeRegistry.Kind.BAR, GaugeRegistry.Flow.FILL, 0f, 1000L)));

        for (Map.Entry<String, Map<String, Expected>> entry : expected.entrySet()) {
            Class<?> type = Class.forName(entry.getKey(), false, GaugeRegistryTest.class.getClassLoader());
            Map<String, GaugeConnect> actual = new LinkedHashMap<>();
            for (var method : type.getDeclaredMethods()) {
                GaugeConnect annotation = method.getAnnotation(GaugeConnect.class);
                if (annotation != null) actual.put(annotation.id(), annotation);
            }
            assertEquals(entry.getValue().keySet(), actual.keySet(), entry.getKey());
            for (Map.Entry<String, Expected> wanted : entry.getValue().entrySet()) {
                GaugeConnect annotation = actual.get(wanted.getKey());
                Expected value = wanted.getValue();
                assertEquals(value.labelKey(), annotation.labelKey(), entry.getKey() + ":" + wanted.getKey());
                assertEquals(value.readiness(), annotation.readiness(), entry.getKey() + ":" + wanted.getKey());
                assertEquals(value.kind(), annotation.kind(), entry.getKey() + ":" + wanted.getKey());
                assertEquals(value.flow(), annotation.flow(), entry.getKey() + ":" + wanted.getKey());
                assertEquals(value.threshold(), annotation.threshold(), 0f, entry.getKey() + ":" + wanted.getKey());
                assertEquals(value.hideAfterMillis(), annotation.hideAfterMillis(), entry.getKey() + ":" + wanted.getKey());
            }
        }
    }

    @Test
    void gaugeStateAndDrawingStaySeparatedForAllConsumers() throws Exception {
        List<String> consumers = List.of(
                "combatant/client/features/module/modules/movement/ElytraFly",
                "combatant/client/features/module/modules/movement/EntityControl",
                "combatant/client/features/module/modules/movement/EntityFlight",
                "combatant/client/features/module/modules/movement/LongJump",
                "combatant/client/features/module/modules/movement/Speed",
                "combatant/client/features/module/modules/movement/Timer",
                "combatant/client/features/module/modules/movement/NoStun");
        String oldPackage = "combatant/client/features/gui/hud/gauges";
        String statePackage = "combatant/client/features/module/hud/gauges";
        for (String consumer : consumers) {
            String resource = consumer + ".class";
            byte[] bytes;
            try (InputStream stream = GaugeRegistryTest.class.getClassLoader().getResourceAsStream(resource)) {
                assertNotNull(stream, resource);
                bytes = stream.readAllBytes();
            }
            String constants = new String(bytes, StandardCharsets.ISO_8859_1);
            assertFalse(constants.contains(oldPackage), resource + " still references GUI package");
            assertTrue(constants.contains(statePackage), resource + " should use neutral gauge state package");
        }
        Path gaugesDrawing = Path.of("src/main/java/combatant/client/features/gui/hud/draggable/impl/Gauges.java");
        String drawing = Files.readString(gaugesDrawing, StandardCharsets.UTF_8);
        assertTrue(drawing.contains("GaugeRegistry.snapshot()"));
        assertTrue(drawing.contains("renderEngine("));
        assertFalse(drawing.contains("@GaugeConnect"));
        assertFalse(drawing.contains("updateAnnotated("));
        assertFalse(Files.exists(Path.of("src/main/java/combatant/client/features/gui/hud/gauges/GaugeRegistry.java")));
    }

    private record Expected(String labelKey, GaugeRegistry.Readiness readiness, GaugeRegistry.Kind kind,
                            GaugeRegistry.Flow flow, float threshold, long hideAfterMillis) {
    }
}
