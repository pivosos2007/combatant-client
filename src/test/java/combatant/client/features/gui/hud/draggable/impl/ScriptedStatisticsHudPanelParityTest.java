/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.render.engine.renderer.ui.runtime.core.UiDynamicPatchBuffer;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.render.UiRenderTransform;
import combatant.client.render.engine.renderer.ui.runtime.script.UiScriptColor;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class ScriptedStatisticsHudPanelParityTest {
    private static final List<Float> GRAPH_VALUES = List.of(1f, 2.5f, 4f);

    private static ScriptedListHudPanel.Palette palette() {
        return new ScriptedListHudPanel.Palette(
                0xFF112233, 0xFF223344, 0xFF334455, 0xFF445566, 0xFF556677,
                0xFFFFFFFF, 0xFFAABBCC, 0xFFDDEEFF, 0xFFFFFFFF, 0x66FFFFFF, 0x55FFFFFF);
    }

    private static LinkedHashMap<String, Object> infoRow(String key, String label, String value,
                                                         String valueColor, float animation) {
        LinkedHashMap<String, Object> row = new LinkedHashMap<>();
        row.put("key", key);
        row.put("label", label);
        row.put("value", value);
        row.put("valueColor", valueColor);
        row.put("animation", animation);
        return row;
    }

    private static List<LinkedHashMap<String, Object>> rows(String games, String kd, String blockOre) {
        List<LinkedHashMap<String, Object>> rows = new ArrayList<>();
        rows.add(infoRow("games", "Games", games, "#FFDDEEFF", 1f));
        rows.add(infoRow("kd", "K/D", kd, "#FFFFFFFF", 0.75f));
        rows.add(infoRow("blockesp:minecraft:iron_ore", "Iron Ore", blockOre, "#FFDDEEFF", 1f));
        return rows;
    }

    private static ScriptedStatisticsHudPanel.Panel panel(List<LinkedHashMap<String, Object>> rows,
                                                         boolean showPlayTime,
                                                         boolean showGraph,
                                                         String playTime,
                                                         String averageSpeed,
                                                         float arcEndAngle,
                                                         float arcHashTime,
                                                         int headerIconColor,
                                                         int headerIconGradientStart,
                                                         int headerIconGradientEnd) {
        return new ScriptedStatisticsHudPanel.Panel(
                20, 30, 100, 64, 40, 54, 5, 1f, 14f, 8f, 8f,
                playTime, averageSpeed, arcEndAngle, arcHashTime,
                showPlayTime, showGraph, false,
                true, 0.5f, "Split Header",
                true, 0.5f, true, 0xFF112233, 0xFF445566, 0xFF00FF00, 0xFF0000FF,
                headerIconColor, true, headerIconGradientStart, headerIconGradientEnd, 45f, true,
                palette(), rows, 24f, GRAPH_VALUES, "");
    }

    private static String string(Object value) {
        return value instanceof String s ? s : "";
    }

    private static void putPatch(LinkedHashMap<String, LinkedHashMap<String, Object>> patches,
                                 String key,
                                 String prop,
                                 Object value) {
        patches.computeIfAbsent(key, ignored -> new LinkedHashMap<>()).put(prop, value);
    }

    /** Reference copy of the previous per-frame map patch builder. */
    private static LinkedHashMap<String, LinkedHashMap<String, Object>> legacyPatches(ScriptedStatisticsHudPanel.Panel p) {
        LinkedHashMap<String, LinkedHashMap<String, Object>> patches = new LinkedHashMap<>();
        for (Map<String, Object> row : p.rows()) {
            String key = string(row.get("key"));
            putPatch(patches, "stat:" + key + ":value", "text", string(row.get("value")));
        }
        if (p.showPlayTime()) {
            putPatch(patches, "playtime:value", "text", p.playTime());
            putPatch(patches, "playtime:arc", "endAngle", p.arcEndAngle());
            putPatch(patches, "playtime:arc", "hashTime", p.arcHashTime());
        }
        putPatch(patches, "header:icon", "tint", UiScriptColor.hex(p.headerIconColor()));
        putPatch(patches, "header:icon", "gradientStartColor", UiScriptColor.hex(p.headerIconGradientStart()));
        putPatch(patches, "header:icon", "gradientEndColor", UiScriptColor.hex(p.headerIconGradientEnd()));
        if (p.showGraph()) {
            putPatch(patches, "graph:average", "text", "Average: " + p.averageSpeed());
            putPatch(patches, "graph:series", "values", p.graphValues());
        }
        return patches;
    }

    private static UiNodeSpec statsSpec(Collection<String> keys, Map<String, Map<String, Object>> initialProps) {
        List<UiNodeSpec> children = new ArrayList<>();
        for (String key : keys) {
            Map<String, Object> initial = initialProps.get(key);
            UiProps props = initial != null ? new UiProps(initial) : UiProps.EMPTY;
            children.add(new UiNodeSpec(key, UiNodeType.SHAPE, props, UiStyle.DEFAULT, "", List.of()));
        }
        return new UiNodeSpec("panel:statistics", UiNodeType.ROOT, UiProps.EMPTY,
                UiStyle.DEFAULT, "", children);
    }

    private static UiRuntime runtimeFor(Collection<String> keys) {
        return runtimeFor(keys, Map.of());
    }

    private static UiRuntime runtimeFor(Collection<String> keys, Map<String, Map<String, Object>> initialProps) {
        UiRuntime runtime = new UiRuntime();
        runtime.setTree(statsSpec(keys, initialProps));
        return runtime;
    }

    private static UiNode findNode(UiNode node, String key) {
        if (node == null) return null;
        if (node.key().equals(key)) return node;
        for (UiNode child : node.children()) {
            UiNode match = findNode(child, key);
            if (match != null) return match;
        }
        return null;
    }

    private static UiNode node(UiRuntime runtime, String key) {
        UiNode node = findNode(runtime.root(), key);
        assertNotNull(node, key);
        return node;
    }

    private static void assertParity(ScriptedStatisticsHudPanel.Panel p) {
        var legacy = legacyPatches(p);
        var keys = legacy.keySet();
        var legacyRuntime = runtimeFor(keys);
        var dynamicRuntime = runtimeFor(keys);
        try {
            int legacyChanged = legacyRuntime.patchPropsByKey(legacy);
            assertTrue(legacyChanged > 0);
            var buffer = new UiDynamicPatchBuffer();
            buffer.beginFrame();
            p.writeDynamicPatches(buffer);
            int dynamicChanged = dynamicRuntime.applyDynamicProps(buffer);
            assertTrue(dynamicChanged > 0);
            for (String key : keys) {
                UiNode legacyNode = node(legacyRuntime, key);
                UiNode dynamicNode = node(dynamicRuntime, key);
                for (String prop : legacy.get(key).keySet()) {
                    assertEquals(legacyNode.props().get(prop), dynamicNode.props().get(prop), key + "." + prop);
                }
                assertEquals(legacyNode.props().values().size(), dynamicNode.props().values().size(), key);
            }
        } finally {
            legacyRuntime.releaseDocument();
            dynamicRuntime.releaseDocument();
        }
    }

    @Test
    void dynamicPatchesMatchLegacyPropsAcrossFlagsAndValues() {
        var rows = rows("3", "1.50", "14");
        assertParity(panel(rows, true, true, "01:23", "2.75 BPS",
                123.5f, 2.25f, 0xFF112233, 0xFF445566, 0xFF778899));
        assertParity(panel(rows("0", "0.00", "0"), true, false, "00:00", "0.00 BPS",
                0f, 0f, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFFFFFFF));
        assertParity(panel(rows("8", "2.50", "42"), false, true, "12:34", "5.00 BPS",
                -90f, 1.5f, 0xFF00FF00, 0xFF0000FF, 0xFFFF0000));
        assertParity(panel(rows("1", "1.00", "1"), false, false, "00:01", "1.00 BPS",
                359.5f, 0.25f, 0xFF123456, 0xFF654321, 0xFFABCDEF));
    }

    @Test
    void stableDynamicStreamSkipsLookupsAndOnlyAppliesChangedValues() {
        var rowsA = rows("3", "1.50", "14");
        var rowsB = rows("4", "1.50", "14");
        var base = panel(rowsA, true, true, "01:23", "2.75 BPS",
                123.5f, 2.25f, 0xFF112233, 0xFF445566, 0xFF778899);
        var keys = legacyPatches(base).keySet();
        var runtime = runtimeFor(keys);
        try {
            var cache = new ScriptedStatisticsHudPanel.PatchCache();
            var buffer = new UiDynamicPatchBuffer();
            cache.bind(base);
            buffer.beginFrame();
            cache.write(buffer);
            assertTrue(runtime.applyDynamicProps(buffer) > 0);
            assertEquals("Average: 2.75 BPS", node(runtime, "graph:average").props().get("text"));
            assertEquals("01:23", node(runtime, "playtime:value").props().get("text"));
            assertEquals("#FF112233", node(runtime, "header:icon").props().get("tint"));
            assertEquals(UiScriptColor.hex(0xFF445566),
                    node(runtime, "header:icon").props().get("gradientStartColor"));
            assertEquals(UiScriptColor.hex(0xFF778899),
                    node(runtime, "header:icon").props().get("gradientEndColor"));

            buffer.beginFrame();
            cache.write(buffer);
            assertEquals(0, runtime.applyDynamicProps(buffer));
            assertEquals(0, buffer.keyLookups());

            var changedRow = panel(rowsB, true, true, "01:23", "2.75 BPS",
                    123.5f, 2.25f, 0xFF112233, 0xFF445566, 0xFF778899);
            cache.bind(changedRow);
            buffer.beginFrame();
            cache.write(buffer);
            assertEquals(1, runtime.applyDynamicProps(buffer));
            assertEquals(0, buffer.keyLookups());
            assertEquals("4", node(runtime, "stat:games:value").props().get("text"));

            var changedArc = panel(rowsB, true, true, "01:23", "2.75 BPS",
                    133.5f, 2.25f, 0xFF112233, 0xFF445566, 0xFF778899);
            cache.bind(changedArc);
            buffer.beginFrame();
            cache.write(buffer);
            assertEquals(1, runtime.applyDynamicProps(buffer));
            assertEquals(0, buffer.keyLookups());
            assertEquals(Float.floatToIntBits(133.5f),
                    Float.floatToIntBits((Float) node(runtime, "playtime:arc").props().get("endAngle")));

            var changedAverage = panel(rowsB, true, true, "01:23", "3.50 BPS",
                    133.5f, 2.25f, 0xFF112233, 0xFF445566, 0xFF778899);
            cache.bind(changedAverage);
            buffer.beginFrame();
            cache.write(buffer);
            assertEquals(1, runtime.applyDynamicProps(buffer));
            assertEquals(0, buffer.keyLookups());
            assertEquals("Average: 3.50 BPS", node(runtime, "graph:average").props().get("text"));

            var flagsOff = panel(rowsB, false, false, "01:23", "3.50 BPS",
                    133.5f, 2.25f, 0xFF112233, 0xFF445566, 0xFF778899);
            cache.bind(flagsOff);
            buffer.beginFrame();
            cache.write(buffer);
            assertEquals(0, runtime.applyDynamicProps(buffer));
            assertEquals("01:23", node(runtime, "playtime:value").props().get("text"));
            assertEquals("Average: 3.50 BPS", node(runtime, "graph:average").props().get("text"));

            buffer.beginFrame();
            cache.write(buffer);
            assertEquals(0, runtime.applyDynamicProps(buffer));
            assertEquals(0, buffer.keyLookups());

            var freshBuffer = new UiDynamicPatchBuffer();
            freshBuffer.beginFrame();
            flagsOff.writeDynamicPatches(freshBuffer);
            assertEquals(6, freshBuffer.activeSlotCount());
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void patchCacheReusesKeysColorsAndAverageText() {
        var cache = new ScriptedStatisticsHudPanel.PatchCache();
        assertSame(cache.statValueKey("games"), cache.statValueKey("games"));
        assertEquals("stat:games:value", cache.statValueKey("games"));
        assertEquals("stat:blockesp:minecraft:iron_ore:value",
                cache.statValueKey("blockesp:minecraft:iron_ore"));

        String average = cache.averageText("2.75 BPS");
        assertSame(average, cache.averageText("2.75 BPS"));
        assertEquals("Average: 2.75 BPS", average);
        assertNotSame(average, cache.averageText("3.50 BPS"));
        assertEquals("Average: 3.50 BPS", cache.averageText("3.50 BPS"));

        String icon = cache.iconColorHex(0xFF112233);
        assertSame(icon, cache.iconColorHex(0xFF112233));
        assertEquals("#FF112233", icon);
        assertNotSame(icon, cache.iconColorHex(0xFF445566));
        assertEquals("#FF445566", cache.iconColorHex(0xFF445566));

        String start = cache.gradientStartHex(0xFF445566);
        assertSame(start, cache.gradientStartHex(0xFF445566));
        assertEquals("#FF445566", start);
        String end = cache.gradientEndHex(0xFF778899);
        assertSame(end, cache.gradientEndHex(0xFF778899));
        assertEquals("#FF778899", end);
    }

    @Test
    void rowAnimationProgressPreservesTreeSignatureAndPatchesBoundsIdempotently() {
        var animA = panel(rows("3", "1.50", "14"), true, true, "01:23", "2.75 BPS",
                123.5f, 2.25f, 0xFF112233, 0xFF445566, 0xFF778899);
        var updatedRows = new ArrayList<LinkedHashMap<String, Object>>();
        updatedRows.add(infoRow("games", "Games", "3", "#FFDDEEFF", 0.25f));
        updatedRows.add(infoRow("kd", "K/D", "1.50", "#FFFFFFFF", 1.0f));
        updatedRows.add(infoRow("blockesp:minecraft:iron_ore", "Iron Ore", "14", "#FFDDEEFF", 0.5f));
        var animB = panel(updatedRows, true, true, "01:23", "2.75 BPS",
                123.5f, 2.25f, 0xFF112233, 0xFF445566, 0xFF778899);
        assertEquals(animA.treeSignature(), animB.treeSignature());

        UiNode root = UiNode.fromSpec(new UiNodeSpec("panel:statistics", UiNodeType.ROOT, UiProps.EMPTY,
                UiStyle.DEFAULT, "", List.of(
                new UiNodeSpec("stat:games", UiNodeType.ROW, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of(
                        new UiNodeSpec("stat:games:label", UiNodeType.TEXT, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of()))),
                new UiNodeSpec("stat:kd", UiNodeType.ROW, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of()),
                new UiNodeSpec("stat:blockesp:minecraft:iron_ore", UiNodeType.ROW, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of()))));
        var gamesRow = findNode(root, "stat:games");
        var gamesLabel = findNode(root, "stat:games:label");
        var kdRow = findNode(root, "stat:kd");
        var oreRow = findNode(root, "stat:blockesp:minecraft:iron_ore");
        assertNotNull(gamesRow);
        assertNotNull(gamesLabel);
        assertNotNull(kdRow);
        assertNotNull(oreRow);
        gamesRow.setBounds(new combatant.client.render.engine.renderer.ui.runtime.core.UiBounds(7, 23, 31, 12));
        gamesLabel.setBounds(new combatant.client.render.engine.renderer.ui.runtime.core.UiBounds(12, 23, 18, 12));
        kdRow.setBounds(new combatant.client.render.engine.renderer.ui.runtime.core.UiBounds(7, 35, 31, 12));
        oreRow.setBounds(new combatant.client.render.engine.renderer.ui.runtime.core.UiBounds(7, 47, 31, 12));

        var cache = ScriptedStatisticsHudPanel.BoundsCache.forRoot(root);
        animB.patchAnimatedBounds(root, cache);
        assertEquals(0.25f, gamesRow.props().get("runtimeOpacity"));
        assertEquals(23f, gamesRow.bounds().y(), 0.001f);
        assertEquals(26f, kdRow.bounds().y(), 0.001f);
        assertEquals(38f, oreRow.bounds().y(), 0.001f);
        float labelXOnce = gamesLabel.bounds().x();
        animB.patchAnimatedBounds(root, cache);
        assertEquals(labelXOnce, gamesLabel.bounds().x(), 0.001f);
        assertEquals(26f, kdRow.bounds().y(), 0.001f);

        // The retained tree is local. The projection adds the panel origin once.
        for (int i = 0; i < 32; i++) {
            animB.patchAnimatedBounds(root, cache);
            animA.patchAnimatedBounds(root, cache);
        }
        assertEquals(7f, gamesRow.bounds().x(), 0.001f);
        assertEquals(12f, gamesLabel.bounds().x(), 0.001f);
        assertEquals(12f, gamesRow.bounds().height(), 0.001f);
        assertEquals(1f, gamesRow.props().get("runtimeOpacity"));
        var transform = UiRenderTransform.scaleAt(animA.x(), animA.y(), 1.5f);
        var projected = transform.bounds(gamesLabel.bounds());
        assertEquals(38f, projected.x(), 0.001f);
        assertEquals(64.5f, projected.y(), 0.001f);
    }

    @Test
    void cachedPatchWriterSurvivesTreeAndRevisionReplacement() {
        var rows = rows("3", "1.50", "14");
        var p = panel(rows, true, true, "01:23", "2.75 BPS",
                123.5f, 2.25f, 0xFF112233, 0xFF445566, 0xFF778899);
        var keys = legacyPatches(p).keySet();
        var cache = new ScriptedStatisticsHudPanel.PatchCache();
        var buffer = new UiDynamicPatchBuffer();
        cache.bind(p);

        var fresh = runtimeFor(keys, Map.of(
                "stat:games:value", Map.<String, Object>of("text", "stale"),
                "header:icon", Map.<String, Object>of("tint", "#FF000000")));
        try {
            buffer.beginFrame();
            cache.write(buffer);
            assertTrue(fresh.applyDynamicProps(buffer) > 0);
            assertEquals("3", node(fresh, "stat:games:value").props().get("text"));
            assertEquals("#FF112233", node(fresh, "header:icon").props().get("tint"));
            assertEquals("Average: 2.75 BPS", node(fresh, "graph:average").props().get("text"));
        } finally {
            fresh.releaseDocument();
        }

        var changing = panel(rows("9", "2.00", "21"), true, true, "02:00", "4.00 BPS",
                200f, 3.5f, 0xFF0A0B0C, 0xFF111111, 0xFF222222);
        cache.bind(changing);
        var runtime = runtimeFor(keys);
        try {
            buffer.beginFrame();
            cache.write(buffer);
            assertTrue(runtime.applyDynamicProps(buffer) > 0);
            assertEquals("9", node(runtime, "stat:games:value").props().get("text"));
            assertEquals("#FF0A0B0C", node(runtime, "header:icon").props().get("tint"));
            assertEquals("Average: 4.00 BPS", node(runtime, "graph:average").props().get("text"));

            long before = runtime.treeRevision();
            runtime.setTree(statsSpec(keys, Map.of(
                    "stat:games:value", Map.<String, Object>of("text", "stale"),
                    "header:icon", Map.<String, Object>of("tint", "#00000000"))));
            assertNotEquals(before, runtime.treeRevision());

            cache.bind(p);
            buffer.beginFrame();
            cache.write(buffer);
            assertTrue(runtime.applyDynamicProps(buffer) > 0);
            assertEquals("3", node(runtime, "stat:games:value").props().get("text"));
            assertEquals("#FF112233", node(runtime, "header:icon").props().get("tint"));
            assertEquals("Average: 2.75 BPS", node(runtime, "graph:average").props().get("text"));
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void templatePropsRemainCompleteForLazyRebuild() {
        var rows = rows("3", "1.50", "14");
        var p = panel(rows, true, true, "01:23", "2.75 BPS",
                123.5f, 2.25f, 0xFF112233, 0xFF445566, 0xFF778899);
        Map<String, Object> props = p.toProps();
        assertEquals("statistics", props.get("id"));
        assertEquals("Statistics", props.get("title"));
        assertEquals("chart-spline", props.get("headerIconAsset"));
        assertEquals(100f, props.get("width"));
        assertEquals(64f, props.get("height"));
        assertEquals(40f, props.get("mainHeight"));
        assertEquals(54f, props.get("graphHeight"));
        assertEquals(5f, props.get("graphGap"));
        assertEquals(14f, props.get("fontSize"));
        assertEquals(8f, props.get("headerTextHeight"));
        assertEquals(8f, props.get("rowTextHeight"));
        assertEquals("01:23", props.get("playTime"));
        assertEquals("2.75 BPS", props.get("averageSpeed"));
        assertEquals(123.5f, props.get("arcEndAngle"));
        assertEquals(2.25f, props.get("arcHashTime"));
        assertEquals(true, props.get("showPlayTime"));
        assertEquals(true, props.get("showGraph"));
        assertEquals(false, props.get("separateGraph"));
        assertEquals("#FF112233", props.get("strokeStartColor"));
        assertEquals("#FF445566", props.get("strokeEndColor"));
        assertEquals("#FF00FF00", props.get("accentStartColor"));
        assertEquals("#FF0000FF", props.get("accentEndColor"));
        assertEquals("#FF112233", props.get("headerIconColor"));
        assertEquals("#FF445566", props.get("headerIconGradientStart"));
        assertEquals("#FF778899", props.get("headerIconGradientEnd"));
        Map<?, ?> paletteProps = (Map<?, ?>) props.get("palette");
        assertEquals("#FF112233", paletteProps.get("headerLeft"));
        assertEquals("#55FFFFFF", paletteProps.get("blurTint"));
        assertArrayEquals(rows.toArray(), (Object[]) props.get("rows"));
        assertArrayEquals(GRAPH_VALUES.toArray(), (Object[]) props.get("graphValues"));
        Map<?, ?> variant = (Map<?, ?>) props.get("variant");
        assertEquals(18f, variant.get("headerDividerX"));
        assertEquals(5f, variant.get("titleIconX"));
        assertEquals(22f, variant.get("titleTextX"));
    }
}
