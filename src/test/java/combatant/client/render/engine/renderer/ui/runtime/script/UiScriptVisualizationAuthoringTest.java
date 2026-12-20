/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Actual Javet ingress for the A2-V25-007..010 visualization and path-paint authoring modules. */
final class UiScriptVisualizationAuthoringTest {
    private static UiScriptModule module(String body) throws Exception {
        var entry = UiScriptModuleId.of("combatant:test/visualization-authoring.js");
        var sources = new HashMap<UiScriptModuleId, String>();
        for (String file : new String[]{"range.js", "paint.js", "interaction.js", "control.js", "progress.js",
                "visualization.js"}) {
            sources.put(UiScriptModuleId.of("combatant:api/" + file), UiScriptTestModules.apiSource(file));
        }
        sources.put(entry, body);
        return UiScriptTestModules.load(sources, entry);
    }

    private static UiNodeSpec child(UiNodeSpec root, String key) {
        return root.children().stream().filter(child -> key.equals(child.key())).findFirst().orElseThrow();
    }

    @Test void sparklineAndChartReachNativePlotPathAndMetadataThroughJavet() throws Exception {
        var module = module("""
                import { ui } from '../api/ui.js';
                import { paint } from '../api/paint.js';
                import { visualization } from '../api/visualization.js';
                export function render(ctx) {
                  const chart = visualization.chart({
                    key: 'chart', label: 'Load', description: 'CPU and memory',
                    width: 200, height: 80, historySlots: 4, yDomain: [0, 100],
                    series: [
                      { key: 'cpu', label: 'CPU', values: ctx.props.values,
                        stroke: paint.solid('#FF3399FF'),
                        fill: paint.linear('#403399FF', '#003399FF'), baselineValue: 0 },
                      { key: 'mem', label: 'Memory', values: [40, 50],
                        stroke: paint.linear('#00000000', '#FFFF0000') }
                    ],
                    yTicks: [{ value: 0, label: '0' }, { value: 100, label: '100' }],
                    xTicks: [{ value: 0, label: 'a' }, { value: 3, label: 'b' }]
                  });
                  const spark = visualization.sparkline({ key: 'spark', label: 'Spark', width: 40, height: 10,
                    values: ctx.props.values, historySlots: 4, yDomain: [0, 100],
                    stroke: paint.solid('#FFFFFFFF') });
                  return ui.panel({ key: 'root' }, chart, spark);
                }
                """);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var values = List.of(10, 30, 20);
            var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 240, 120,
                    UiProps.fromDetachedSnapshot(Map.of("values", values))));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            assertTrue(result.root().isDetachedSnapshot());
            var root = result.root();
            assertEquals(UiNodeType.PANEL, root.type());
            var chart = child(root, "chart");
            assertEquals(UiNodeType.VECTOR, chart.type());
            assertEquals(10, chart.children().size());
            assertEquals(List.of("chart:tick:y:0", "chart:tick:y:1", "chart:tick:x:0", "chart:tick:x:1",
                    "chart:series:cpu", "chart:series:mem", "chart:tick:y:0:label", "chart:tick:y:1:label",
                    "chart:tick:x:0:label", "chart:tick:x:1:label"),
                    chart.children().stream().map(UiNodeSpec::key).toList());
            var cpu = child(chart, "chart:series:cpu");
            assertEquals(UiNodeType.PATH, cpu.type());
            assertEquals(4, cpu.props().number("historySlots", -1));
            assertEquals(values, ((List<?>) cpu.props().get("values")).stream()
                    .map(value -> ((Number) value).intValue()).toList());
            assertEquals("#FF3399FF", cpu.props().get("stroke"));
            assertEquals(Boolean.TRUE, cpu.props().get("area"));
            assertEquals("#403399FF", cpu.props().get("fillStartColor"));
            assertEquals("#003399FF", cpu.props().get("fillEndColor"));
            assertEquals(0, cpu.props().number("baselineValue", -1));
            var mem = child(chart, "chart:series:mem");
            assertEquals("#00000000", mem.props().get("strokeStartColor"));
            assertEquals("#FFFF0000", mem.props().get("strokeEndColor"));
            assertFalse(cpu.props().bool("interactive", true));
            assertEquals("none", cpu.props().string("pointerEvents", ""));
            var ticks = child(chart, "chart:tick:y:0");
            assertEquals(UiNodeType.PATH, ticks.type());
            assertEquals("viewBox", ticks.props().string("coordinateSpace", ""));
            assertEquals("0", child(chart, "chart:tick:y:0:label").props().get("text"));
            assertEquals("start", child(chart, "chart:tick:y:0:label").props().get("textAnchor"));
            var accessibility = (Map<?, ?>) chart.metadata().get("accessibility");
            assertEquals("img", accessibility.get("role"));
            assertEquals("Load", accessibility.get("label"));
            assertEquals("CPU and memory", accessibility.get("description"));
            assertEquals(2, ((List<?>) accessibility.get("series")).size());

            var spark = child(root, "spark");
            assertEquals(UiNodeType.VECTOR, spark.type());
            assertEquals(1, spark.children().size());
            var series = spark.children().getFirst();
            assertEquals("spark:series", series.key());
            assertEquals(UiNodeType.PATH, series.type());
            assertEquals(4, series.props().number("historySlots", -1));
            assertEquals(3, ((List<?>) series.props().get("values")).size());
            assertEquals("img", ((Map<?, ?>) spark.metadata().get("accessibility")).get("role"));
        }
    }

    @Test void gaugeAndExplicitXChartLowerToNativePrimitivesThroughJavet() throws Exception {
        var module = module("""
                import { ui } from '../api/ui.js';
                import { paint } from '../api/paint.js';
                import { visualization } from '../api/visualization.js';
                export function render(ctx) {
                  const chart = visualization.chart({ key: 'points', label: 'Points',
                    width: 160, height: 60, xDomain: [-2, 4], yDomain: [0, 10],
                    series: [{ key: 's', label: 'S', stroke: paint.solid('#FF112233'),
                      values: [{ x: -2, y: 1 }, { x: 0, y: 5 }, { x: 4, y: 10 }] }] });
                  const gauge = visualization.gauge({ key: 'gauge', label: 'Load', description: 'Load percent',
                    value: ctx.props.gauge, min: -10, max: 10, size: 32, thickness: 4,
                    track: '#FF000000', fill: '#FFFFFFFF' });
                  const paintPath = ui.path({ key: 'path', values: [1, 2, 3], historySlots: 4,
                    ...paint.path({ stroke: paint.solid('#FF112233'), strokeWidth: 2,
                      fill: paint.solid('#33112233'), baselineValue: 0 }) });
                  return ui.panel({ key: 'root' }, chart, gauge, paintPath);
                }
                """);
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            var result = instance.renderTracked(module, new UiScriptRenderContext(1, 0, 0, 200, 120,
                    UiProps.fromDetachedSnapshot(Map.of("gauge", 25))));
            assertTrue(result.success(), () -> String.valueOf(result.error()));
            var root = result.root();
            var chart = child(root, "points");
            assertEquals(UiNodeType.VECTOR, chart.type());
            var path = child(chart, "points:series:s");
            assertEquals(UiNodeType.PATH, path.type());
            assertTrue(path.props().get("values") instanceof List<?>);
            var firstPoint = (Map<?, ?>) ((List<?>) path.props().get("values")).getFirst();
            assertEquals(-2, ((Number) firstPoint.get("x")).intValue());
            assertEquals(1, ((Number) firstPoint.get("y")).intValue());
            assertNull(path.props().get("historySlots"));
            assertEquals(UiNodeType.STACK, child(root, "gauge").type());
            var gauge = child(root, "gauge");
            assertEquals(List.of("gauge:track", "gauge:value"),
                    gauge.children().stream().map(UiNodeSpec::key).toList());
            var meter = (Map<?, ?>) gauge.metadata().get("accessibility");
            assertEquals("meter", meter.get("role"));
            assertEquals(10, ((Number) meter.get("value")).intValue());
            assertEquals(-10, ((Number) meter.get("min")).intValue());
            assertEquals(10, ((Number) meter.get("max")).intValue());
            var valueArc = child(gauge, "gauge:value");
            assertEquals(UiNodeType.SHAPE, valueArc.type());
            assertEquals("arc", valueArc.props().get("shape"));
            assertEquals(360, ((Number) valueArc.props().get("endAngle")).intValue()
                    - ((Number) valueArc.props().get("startAngle")).intValue());
            var explicitPath = child(root, "path");
            assertEquals(UiNodeType.PATH, explicitPath.type());
            assertEquals("#FF112233", explicitPath.props().get("stroke"));
            assertEquals("#33112233", explicitPath.props().get("fill"));
            assertEquals(Boolean.TRUE, explicitPath.props().get("area"));
            assertEquals(2, explicitPath.props().number("strokeWidth", -1));
        }
    }
}
