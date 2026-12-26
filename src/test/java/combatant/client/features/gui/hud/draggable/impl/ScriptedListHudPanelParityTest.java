/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;

import combatant.client.render.engine.renderer.ui.runtime.core.UiBounds;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNode;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeType;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import combatant.client.render.engine.renderer.ui.runtime.core.UiRuntime;
import combatant.client.render.engine.renderer.ui.runtime.style.UiStyle;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class ScriptedListHudPanelParityTest {
    private static ScriptedListHudPanel.Palette palette() {
        return new ScriptedListHudPanel.Palette(
                0xFF112233, 0xFF223344, 0xFF334455, 0xFF445566, 0xFF556677,
                0xFFFFFFFF, 0xFFAABBCC, 0xFFDDEEFF, 0xFFFFFFFF, 0x66FFFFFF, 0x55FFFFFF);
    }

    private static ScriptedListHudPanel.Panel panel(ScriptedListHudPanel.Variant variant,
                                                    float width,
                                                    float height,
                                                    int count,
                                                    List<LinkedHashMap<String, Object>> rows) {
        return new ScriptedListHudPanel.Panel(variant, palette(),
                20, 30, width, height, 1f,
                1f, 8f, 8f, 8f, 20f, 6f,
                count, true, 0.5f, 0xFF00FF00, true, 0xFF102030, 0xFF405060, 45f,
                "Split Header", true, 0.5f, true, 0xFFAA0000, 0xFF0000AA, true, rows, "");
    }

    private static String string(Object value) {
        return value instanceof String s ? s : "";
    }

    private static float floatValue(Object value) {
        return value instanceof Number n ? n.floatValue() : 0f;
    }

    private static LinkedHashMap<String, Object> timePillRow(String key, float progress, float alpha, String rightText) {
        LinkedHashMap<String, Object> row = ScriptedListHudPanel.row(key, "item", "minecraft:potion",
                List.of(ScriptedListHudPanel.textPart("Speed", 0xFFFFFFFF, 0f),
                        ScriptedListHudPanel.textPart(" II", 0xFFAABBCC, 18f)),
                rightText, 0xFFFFFFFF, 0x66FFFFFF, alpha);
        ScriptedListHudPanel.timePill(row, 15f, 225f, 0x38282828, 0x40101010,
                0x66808080, 0x66AAAAAA, 0x4AFFFFFF, 0xFF00FF00, 0xFF0000FF);
        ScriptedListHudPanel.rowLayoutProgress(row, progress);
        ScriptedListHudPanel.timePillTextWidth(row, 18f);
        return row;
    }

    private static LinkedHashMap<String, Object> gaugeRow(String key,
                                                          String meterStyle,
                                                          float fill,
                                                          float threshold,
                                                          boolean thresholdVisible,
                                                          float progress) {
        LinkedHashMap<String, Object> row = ScriptedListHudPanel.row(key, "", "",
                List.of(ScriptedListHudPanel.textPart("CPU", 0xFFFFFFFF, 0f)),
                Math.round(fill * 100f) + "%", 0xFFFFFFFF, 0x66FFFFFF, 1f);
        row.put("rightMode", "gauge");
        row.put("meterStyle", meterStyle);
        row.put("meterFill", fill);
        row.put("meterThreshold", threshold);
        row.put("meterThresholdVisible", thresholdVisible);
        row.put("meterColor", "#FF00FF00");
        row.put("meterTrack", "#5500FF00");
        row.put("rightTextWidth", 24f);
        ScriptedListHudPanel.rowLayoutProgress(row, progress);
        return row;
    }

    private static List<LinkedHashMap<String, Object>> representativeRows() {
        List<LinkedHashMap<String, Object>> rows = new ArrayList<>();
        rows.add(timePillRow("alpha", 1f, 1f, "12s"));
        rows.add(gaugeRow("gaugebar", "Bar", 0.42f, 0.7f, true, 1f));
        rows.add(gaugeRow("gaugeseg", "Segments", 0.63f, 0.2f, false, 0.8f));
        LinkedHashMap<String, Object> head = ScriptedListHudPanel.row("head", "head", "minecraft:steve",
                List.of(ScriptedListHudPanel.textPart("Steve", 0xFFFFFFFF, 0f)),
                "Online", 0xFFFF00FF, 0x66FFFFFF, 0.5f);
        rows.add(head);
        rows.add(ScriptedListHudPanel.row("texture", "texture", "combatant:textures/icon.png",
                List.of(ScriptedListHudPanel.textPart("Icon", 0xFFFFFFFF, 0f)),
                "1", 0xFFFFFFFF, 0x66FFFFFF, 1f));
        rows.add(ScriptedListHudPanel.row("svg", "svg", "chart-spline",
                List.of(ScriptedListHudPanel.textPart("Chart", 0xFFFFFFFF, 0f)),
                "2", 0xFFFFFFFF, 0x66FFFFFF, 1f));
        rows.add(ScriptedListHudPanel.row("text", "", "",
                List.of(ScriptedListHudPanel.textPart("Plain", 0xFFFFFFFF, 0f)),
                "3", 0xFFFFFFFF, 0x66FFFFFF, 1f));
        return rows;
    }

    @Test
    void reusablePatchCacheMatchesLegacyMapsAndPrunesStaleEntries() {
        var cache = new ScriptedListHudPanel.PatchCache();
        var rows = representativeRows();
        var firstPanel = panel(ScriptedListHudPanel.POTIONS, 100, 45, 3, rows);
        Map<String, ?> first = cache.fill(firstPanel);
        assertEquals(firstPanel.patches(), first);
        assertEquals("3", ((Map<?, ?>) first.get("header:count-value")).get("text"));
        assertEquals("minecraft:potion", ((Map<?, ?>) first.get("row:alpha:item")).get("item"));
        assertEquals("#FF00FF00", ((Map<?, ?>) first.get("row:gaugeseg:meter:segment:5")).get("fill"));
        assertEquals("#5500FF00", ((Map<?, ?>) first.get("row:gaugeseg:meter:segment:6")).get("fill"));
        assertEquals(15f, ((Map<?, ?>) first.get("row:alpha:time-arc")).get("startAngle"));
        assertEquals(225f, ((Map<?, ?>) first.get("row:alpha:time-arc")).get("endAngle"));
        assertEquals("#FF0000FF", ((Map<?, ?>) first.get("row:alpha:time-arc")).get("endColor"));
        assertEquals(" II", ((Map<?, ?>) first.get("row:alpha:name:1")).get("text"));
        assertTrue(first.containsKey("row:gaugebar:meter:threshold"));
        assertFalse(first.containsKey("row:gaugeseg:meter:threshold"));

        Map<String, ?> second = cache.fill(firstPanel);
        assertSame(first, second);
        assertEquals(firstPanel.patches(), second);

        var trimmedRows = new ArrayList<LinkedHashMap<String, Object>>();
        trimmedRows.add(rows.get(0));
        var trimmedPanel = panel(ScriptedListHudPanel.POTIONS, 100, 45, 1, trimmedRows);
        Map<String, ?> third = cache.fill(trimmedPanel);
        assertSame(first, third);
        assertEquals(trimmedPanel.patches(), third);
        assertFalse(third.containsKey("row:gaugeseg:meter:segment:6"));
        assertFalse(third.containsKey("row:gaugeseg:divider"));
        assertEquals("1", ((Map<?, ?>) third.get("header:count-value")).get("text"));

        var gaugesRows = new ArrayList<LinkedHashMap<String, Object>>();
        gaugesRows.add(rows.get(0));
        var gaugesPanel = panel(ScriptedListHudPanel.GAUGES, 100, 45, 1, gaugesRows);
        Map<String, ?> gaugesPatches = cache.fill(gaugesPanel);
        assertEquals(gaugesPanel.patches(), gaugesPatches);
        assertEquals(Set.of("tint"), ((Map<?, ?>) gaugesPatches.get("header:icon")).keySet());
        assertEquals("#FF00FF00", ((Map<?, ?>) gaugesPatches.get("header:icon")).get("tint"));

        var potionsPanel = panel(ScriptedListHudPanel.POTIONS, 100, 45, 1, gaugesRows);
        Map<String, ?> potionsPatches = cache.fill(potionsPanel);
        assertEquals(potionsPanel.patches(), potionsPatches);
        assertEquals(Set.of("color", "gradientStartColor", "gradientEndColor"),
                ((Map<?, ?>) potionsPatches.get("header:icon")).keySet());
        assertEquals("#FF00FF00", ((Map<?, ?>) potionsPatches.get("header:icon")).get("color"));
    }

    @Test
    void cachedPatchesApplyIdenticallyToLegacyPatchesOnRuntimeNodes() {
        var rows = representativeRows();
        var expectedPanel = panel(ScriptedListHudPanel.POTIONS, 100, 45, 5, rows);
        var legacyPatches = expectedPanel.patches();
        var cache = new ScriptedListHudPanel.PatchCache();
        var cachedPatches = cache.fill(expectedPanel);
        assertEquals(legacyPatches, cachedPatches);

        List<UiNodeSpec> legacyChildren = new ArrayList<>();
        List<UiNodeSpec> cachedChildren = new ArrayList<>();
        for (String key : legacyPatches.keySet()) {
            Map<String, Object> initial = new LinkedHashMap<>();
            initial.put("fill", "#00000000");
            initial.put("text", "");
            initial.put("color", "#00000000");
            legacyChildren.add(new UiNodeSpec(key, UiNodeType.SHAPE, new UiProps(initial), UiStyle.DEFAULT, "", List.of()));
            cachedChildren.add(new UiNodeSpec(key, UiNodeType.SHAPE, new UiProps(initial), UiStyle.DEFAULT, "", List.of()));
        }
        var legacyRuntime = new UiRuntime();
        var cachedRuntime = new UiRuntime();
        try {
            legacyRuntime.setTree(new UiNodeSpec("panel:potions", UiNodeType.ROOT, UiProps.EMPTY,
                    UiStyle.DEFAULT, "", legacyChildren));
            cachedRuntime.setTree(new UiNodeSpec("panel:potions", UiNodeType.ROOT, UiProps.EMPTY,
                    UiStyle.DEFAULT, "", cachedChildren));
            int legacyChanged = legacyRuntime.patchPropsByKey(legacyPatches);
            int cachedChanged = cachedRuntime.patchPropsByKey(cachedPatches);
            assertTrue(legacyChanged > 0);
            assertEquals(legacyChanged, cachedChanged);
            for (String key : legacyPatches.keySet()) {
                UiNode legacyNode = findNode(legacyRuntime.root(), key);
                UiNode cachedNode = findNode(cachedRuntime.root(), key);
                assertNotNull(legacyNode, key);
                assertNotNull(cachedNode, key);
                for (String prop : legacyPatches.get(key).keySet()) {
                    assertEquals(legacyNode.props().get(prop), cachedNode.props().get(prop), key + "." + prop);
                }
            }
        } finally {
            legacyRuntime.releaseDocument();
            cachedRuntime.releaseDocument();
        }
    }

    @Test
    void templatePropsRemainComplete() {
        var rows = representativeRows();
        var p = panel(ScriptedListHudPanel.POTIONS, 100, 45, 3, rows);
        Map<String, Object> props = p.toProps();
        assertEquals("potions", props.get("id"));
        assertEquals("Potions", props.get("title"));
        assertEquals(95f, props.get("width"));
        assertEquals(18.5f + 6.5f + rows.size() * 11f + 8f, props.get("height"));
        Object[] normalizedRows = (Object[]) props.get("rows");
        assertEquals(rows.size(), normalizedRows.length);
        Map<?, ?> firstNormalized = (Map<?, ?>) normalizedRows[0];
        assertEquals("alpha", firstNormalized.get("key"));
        assertEquals(1.0f, firstNormalized.get("layoutProgress"));
        Map<?, ?> thirdNormalized = (Map<?, ?>) normalizedRows[2];
        assertEquals("gaugeseg", thirdNormalized.get("key"));
        assertEquals(1.0f, thirdNormalized.get("layoutProgress"));
        Map<?, ?> paletteProps = (Map<?, ?>) props.get("palette");
        assertEquals("#FF112233", paletteProps.get("headerLeft"));
        assertEquals("#55FFFFFF", paletteProps.get("blurTint"));
        Map<?, ?> variantProps = (Map<?, ?>) props.get("variant");
        assertEquals(95f, variantProps.get("minWidth"));
        assertEquals(2.1f, variantProps.get("rowCenterOffset"));
        assertEquals("", variantProps.get("headerIconAsset"));
    }

    private static UiNodeSpec nodeSpec(String key) {
        return new UiNodeSpec(key, UiNodeType.SHAPE, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of());
    }

    private static UiNodeSpec containerSpec(String key, UiNodeSpec... children) {
        return new UiNodeSpec(key, UiNodeType.STACK, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of(children));
    }

    private static UiNodeSpec boundsSpec() {
        UiNodeSpec[] alphaChildren = {
                nodeSpec("row:alpha:item"),
                nodeSpec("row:alpha:divider"),
                nodeSpec("row:alpha:name:0"),
                nodeSpec("row:alpha:time-pill"),
                nodeSpec("row:alpha:time-arc-base"),
                nodeSpec("row:alpha:time-arc"),
                nodeSpec("row:alpha:time-text")
        };
        UiNodeSpec[] gaugeBarChildren = {
                nodeSpec("row:gaugebar:name:0"),
                nodeSpec("row:gaugebar:meter:track"),
                nodeSpec("row:gaugebar:meter:fill"),
                nodeSpec("row:gaugebar:meter:threshold"),
                nodeSpec("row:gaugebar:right")
        };
        List<UiNodeSpec> gaugeSegChildren = new ArrayList<>();
        gaugeSegChildren.add(nodeSpec("row:gaugeSeg:name:0"));
        gaugeSegChildren.add(nodeSpec("row:gaugeSeg:meter:track"));
        for (int i = 0; i < 10; i++) gaugeSegChildren.add(nodeSpec("row:gaugeSeg:meter:segment:" + i));
        gaugeSegChildren.add(nodeSpec("row:gaugeSeg:meter:threshold"));
        gaugeSegChildren.add(nodeSpec("row:gaugeSeg:right"));
        UiNodeSpec rowsClip = containerSpec("rows:clip",
                containerSpec("row:alpha:clip", alphaChildren),
                containerSpec("row:gaugebar:clip", gaugeBarChildren),
                containerSpec("row:gaugeSeg:clip", gaugeSegChildren.toArray(new UiNodeSpec[0])));
        return new UiNodeSpec("panel:potions", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT, "", List.of(
                nodeSpec("blur:header"),
                nodeSpec("header"),
                nodeSpec("header:top-glint"),
                nodeSpec("blur:plate"),
                nodeSpec("plate"),
                nodeSpec("plate:top-glint"),
                nodeSpec("header:separator"),
                nodeSpec("blur:body"),
                nodeSpec("body"),
                nodeSpec("body:top-glint"),
                nodeSpec("header:count-label"),
                nodeSpec("header:count-value"),
                nodeSpec("header:icon"),
                nodeSpec("header:title"),
                rowsClip));
    }

    private static UiNode boundsTree() {
        UiNode root = UiNode.fromSpec(boundsSpec());
        seed(root, "panel:potions", 0, 0, 100, 45);
        seed(root, "blur:header", 0, 0, 100, 15.5f);
        seed(root, "header", 0, 0, 100, 15.5f);
        seed(root, "header:top-glint", 1, 1, 98, 6.51f);
        seed(root, "blur:plate", 0, 0, 100, 45);
        seed(root, "plate", 0, 0, 100, 45);
        seed(root, "plate:top-glint", 1, 1, 98, 8.06f);
        seed(root, "header:separator", 6, 16.9f, 88, 1);
        seed(root, "blur:body", 0, 18.5f, 100, 26.5f);
        seed(root, "body", 0, 18.5f, 100, 26.5f);
        seed(root, "body:top-glint", 1, 19.5f, 98, 4.77f);
        seed(root, "header:count-label", 68, 5.5f, 16, 8);
        seed(root, "header:count-value", 88, 5.5f, 8, 8);
        seed(root, "header:icon", 4, 3.75f, 8, 8);
        seed(root, "header:title", 17.75f, 5.5f, 46.25f, 8);
        seed(root, "rows:clip", 0, 18.5f, 100, 26.5f);
        seed(root, "row:alpha:clip", 0, 21.6f, 100, 11);
        seed(root, "row:alpha:item", 4, 23, 8, 8);
        seed(root, "row:alpha:divider", 15, 23.5f, 0.5f, 6);
        seed(root, "row:alpha:name:0", 18, 23, 30, 8);
        seed(root, "row:alpha:time-pill", 70, 23, 25, 8.4f);
        seed(root, "row:alpha:time-arc-base", 72, 24, 6.5f, 6.5f);
        seed(root, "row:alpha:time-arc", 72, 24, 6.5f, 6.5f);
        seed(root, "row:alpha:time-text", 79.5f, 23, 12, 8);
        seed(root, "row:gaugebar:clip", 0, 32.6f, 100, 11);
        seed(root, "row:gaugebar:name:0", 8, 33, 20, 8);
        seed(root, "row:gaugebar:meter:track", 52, 36, 38, 3);
        seed(root, "row:gaugebar:meter:fill", 52, 36, 15, 3);
        seed(root, "row:gaugebar:meter:threshold", 68, 35, 0.7f, 5);
        seed(root, "row:gaugebar:right", 86, 33, 10, 8);
        seed(root, "row:gaugeSeg:clip", 0, 43.6f, 100, 11);
        seed(root, "row:gaugeSeg:name:0", 8, 44, 20, 8);
        seed(root, "row:gaugeSeg:meter:track", 52, 47, 38, 3);
        float gap = .65f;
        float segmentW = Math.max(.4f, (38f - 9f * gap) / 10f);
        for (int i = 0; i < 10; i++) {
            seed(root, "row:gaugeSeg:meter:segment:" + i, 52 + i * (segmentW + gap), 47, segmentW, 3);
        }
        seed(root, "row:gaugeSeg:meter:threshold", 68, 46, 0.7f, 5);
        seed(root, "row:gaugeSeg:right", 86, 44, 10, 8);
        return root;
    }

    private static void seed(UiNode root, String key, float x, float y, float width, float height) {
        UiNode node = findNode(root, key);
        assertNotNull(node, key);
        node.setBounds(new UiBounds(x, y, width, height));
    }

    private static float logical(ScriptedListHudPanel.Panel panel, float value) {
        float scale = Math.max(0.0001f, panel.renderScale());
        return Math.round(value / scale * 1024.0f) / 1024.0f;
    }

    private static List<LinkedHashMap<String, Object>> boundsRows(float progressAlpha,
                                                                  float alpha,
                                                                  float meterBar,
                                                                  float thresholdBar,
                                                                  float meterSeg,
                                                                  float thresholdSeg,
                                                                  String segStyle) {
        List<LinkedHashMap<String, Object>> rows = new ArrayList<>();
        rows.add(timePillRow("alpha", progressAlpha, alpha, "12s"));
        rows.add(gaugeRow("gaugebar", "Bar", meterBar, thresholdBar, true, 1f));
        rows.add(gaugeRow("gaugeSeg", segStyle, meterSeg, thresholdSeg, true, 1f));
        return rows;
    }

    private static void legacyPatchAnimatedBounds(ScriptedListHudPanel.Panel panel, UiNode root) {
        if (root == null) return;
        ScriptedListHudPanel.Variant variant = panel.variant();
        Map<String, UiBounds> clips = new LinkedHashMap<>();
        float cursor = 18.5f + 6.5f;
        for (Map<String, Object> row : panel.rows()) {
            float progress = Math.max(0, Math.min(1, floatValue(row.getOrDefault("layoutProgress", row.getOrDefault("alpha", 1.0f)))));
            float clipHeight = 11.0f * progress;
            String clipKey = "row:" + string(row.get("key")) + ":clip";
            clips.put(clipKey, new UiBounds(0, cursor + variant.rowCenterOffset() - clipHeight * 0.5f,
                    logical(panel, panel.width()), clipHeight));
            UiNode clip = findNode(root, clipKey);
            if (clip != null) clip.patchFloatProp("runtimeOpacity",
                    Math.max(0f, Math.min(1f, floatValue(row.getOrDefault("alpha", 1f)))));
            cursor += clipHeight;
        }
        legacyPatchAnimatedNode(panel, root, clips, logical(panel, panel.width()) - root.bounds().width());
        for (Map<String, Object> row : panel.rows()) {
            if (!"gauge".equals(string(row.get("rightMode")))) continue;
            String prefix = "row:" + string(row.get("key")) + ":meter:";
            UiNode track = findNode(root, prefix + "track");
            UiNode fill = findNode(root, prefix + "fill");
            float level = Math.max(0f, Math.min(1f, floatValue(row.get("meterFill"))));
            if (track != null && fill != null) {
                UiBounds t = track.bounds();
                fill.setBounds(new UiBounds(t.x(), t.y(), Math.max(0.01f, t.width() * level), t.height()));
            }
            if (track != null && "Segments".equals(string(row.get("meterStyle")))) {
                UiBounds t = track.bounds();
                for (int segment = 0; segment < 10; segment++) {
                    UiNode part = findNode(root, prefix + "segment:" + segment);
                    if (part == null) continue;
                    float gap = .65f;
                    float segmentW = Math.max(.4f, (t.width() - 9f * gap) / 10f);
                    part.setBounds(new UiBounds(t.x() + segment * (segmentW + gap),
                            t.y(), segmentW, t.height()));
                }
            }
            UiNode target = findNode(root, prefix + "threshold");
            if (track != null && target != null) {
                UiBounds t = track.bounds();
                UiBounds b = target.bounds();
                float threshold = Math.max(0f, Math.min(1f, floatValue(row.get("meterThreshold"))));
                float offset = Math.max(b.width() * .5f,
                        Math.min(t.width() - b.width() * .5f, t.width() * threshold));
                target.setBounds(new UiBounds(t.x() + offset - b.width() * .5f,
                        b.y(), b.width(), b.height()));
            }
        }
    }

    private static void legacyPatchAnimatedNode(ScriptedListHudPanel.Panel panel,
                                                UiNode node,
                                                Map<String, UiBounds> clips,
                                                float widthDelta) {
        UiBounds rowClip = clips.get(node.key());
        if (rowClip != null) {
            UiBounds before = node.bounds();
            float dy = rowClip.y() + rowClip.height() * 0.5f - before.y() - before.height() * 0.5f;
            node.setBounds(rowClip);
            for (UiNode child : node.children()) legacyTranslateRow(child, dy, widthDelta);
            return;
        }
        float w = logical(panel, panel.width());
        float h = logical(panel, panel.height());
        float bodyHeight = Math.max(0, h - 18.5f);
        switch (node.key()) {
            case "header", "blur:header" -> node.setBounds(new UiBounds(0, 0, w, 15.5f));
            case "header:top-glint" -> node.setBounds(new UiBounds(1, 1, Math.max(0, w - 2), 15.5f * 0.42f));
            case "header:count-label", "header:count-value" -> {
                UiBounds b = node.bounds();
                node.setBounds(new UiBounds(b.x() + widthDelta, b.y(), b.width(), b.height()));
            }
            case "header:title" -> {
                UiBounds b = node.bounds();
                float titleWidth = b.width() + widthDelta;
                if (node.parent() != null) {
                    for (UiNode sibling : node.parent().children()) {
                        if (sibling.key().equals("header:count-label")) {
                            titleWidth = sibling.bounds().x() - b.x() - 4;
                            break;
                        }
                    }
                }
                node.setBounds(new UiBounds(b.x(), b.y(), Math.max(0, titleWidth), b.height()));
            }
            case "header:separator" -> {
                node.setBounds(new UiBounds(6, 16.9f, Math.max(1, w - 12), 1));
                node.patchFloatProp("x2", Math.max(1, w - 12));
            }
            case "plate", "blur:plate" -> node.setBounds(new UiBounds(0, 0, w, h));
            case "body", "blur:body", "rows:clip" -> node.setBounds(new UiBounds(0, 18.5f, w, bodyHeight));
            case "body:top-glint" -> node.setBounds(new UiBounds(1, 19.5f, Math.max(0, w - 2),
                    bodyHeight > 0 ? Math.max(1, bodyHeight * 0.18f) : 0));
            case "plate:top-glint" -> node.setBounds(new UiBounds(1, 1, Math.max(0, w - 2),
                    Math.max(1, Math.min(h * 0.34f, 15.5f * 0.52f))));
            default -> {
                if (node.key().equals("panel:" + panel.variant().id())) {
                    node.setBounds(new UiBounds(0, 0, w, h));
                }
            }
        }
        for (UiNode child : node.children()) legacyPatchAnimatedNode(panel, child, clips, widthDelta);
    }

    private static void legacyTranslateRow(UiNode node, float dy, float widthDelta) {
        UiBounds b = node.bounds();
        boolean rightAligned = node.key().endsWith(":right") || node.key().contains(":time-")
                || node.key().contains(":meter:");
        node.setBounds(new UiBounds(b.x() + (rightAligned ? widthDelta : 0), b.y() + dy,
                b.width(), b.height()));
        for (UiNode child : node.children()) legacyTranslateRow(child, dy, widthDelta);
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

    private static Map<String, UiBounds> snapshotBounds(UiNode node, Map<String, UiBounds> out) {
        out.put(node.key(), node.bounds());
        for (UiNode child : node.children()) snapshotBounds(child, out);
        return out;
    }

    private static void assertBoundsParity(ScriptedListHudPanel.Panel legacyPanel,
                                           UiNode legacyRoot,
                                           ScriptedListHudPanel.Panel newPanel,
                                           UiNode newRoot,
                                           ScriptedListHudPanel.BoundsCache cache) {
        legacyPatchAnimatedBounds(legacyPanel, legacyRoot);
        newPanel.patchAnimatedBounds(newRoot, cache);
        Map<String, UiBounds> legacyBounds = snapshotBounds(legacyRoot, new LinkedHashMap<>());
        Map<String, UiBounds> newBounds = snapshotBounds(newRoot, new LinkedHashMap<>());
        assertEquals(legacyBounds, newBounds);
        UiNode legacySeparator = findNode(legacyRoot, "header:separator");
        UiNode newSeparator = findNode(newRoot, "header:separator");
        assertEquals(legacySeparator.props().get("x2"), newSeparator.props().get("x2"));
        for (String clipKey : List.of("row:alpha:clip", "row:gaugebar:clip", "row:gaugeSeg:clip")) {
            assertEquals(findNode(legacyRoot, clipKey).props().get("runtimeOpacity"),
                    findNode(newRoot, clipKey).props().get("runtimeOpacity"), clipKey);
        }
    }

    @Test
    void boundsPatchMatchesLegacyReferenceAcrossAnimationWidthAndGaugeChanges() {
        UiNode legacyRoot = boundsTree();
        UiNode newRoot = boundsTree();
        var cache = ScriptedListHudPanel.BoundsCache.forRoot(newRoot, "potions");
        float[][] states = {
                {100, 45, 1f, 1f, 0.42f, 0.7f, 0.63f, 0.2f},
                {140, 60, 0.25f, 0.5f, 0.8f, 0.3f, 0.2f, 0.9f},
                {50, 30, 0f, 0.25f, 0f, 1f, 1f, 0f},
                {100, 45, 1f, 1f, 0.42f, 0.7f, 0.63f, 0.2f},
                {100, 45, 0.6f, 0.8f, 0.42f, 0.7f, 0.63f, 0.2f},
                {100, 45, 0.6f, 0.8f, 0.42f, 0.7f, 0.63f, 0.2f}
        };
        for (int i = 0; i < states.length; i++) {
            float[] s = states[i];
            String segStyle = i == 3 ? "Bar" : "Segments";
            var rows = boundsRows(s[2], s[3], s[4], s[5], s[6], s[7], segStyle);
            var legacyPanel = panel(ScriptedListHudPanel.POTIONS, s[0], s[1], 3, rows);
            var newPanel = panel(ScriptedListHudPanel.POTIONS, s[0], s[1], 3, rows);
            assertBoundsParity(legacyPanel, legacyRoot, newPanel, newRoot, cache);
        }
    }

    @Test
    void unchangedBoundsReuseExistingInstances() {
        var rows = boundsRows(1f, 1f, 0.42f, 0.7f, 0.63f, 0.2f, "Segments");
        var p = panel(ScriptedListHudPanel.POTIONS, 100, 45, 3, rows);
        UiNode root = boundsTree();
        var cache = ScriptedListHudPanel.BoundsCache.forRoot(root, "potions");
        p.patchAnimatedBounds(root, cache);
        UiBounds clip = findNode(root, "row:alpha:clip").bounds();
        UiBounds header = findNode(root, "header").bounds();
        UiBounds fill = findNode(root, "row:gaugebar:meter:fill").bounds();
        UiBounds segment = findNode(root, "row:gaugeSeg:meter:segment:3").bounds();
        UiBounds threshold = findNode(root, "row:gaugeSeg:meter:threshold").bounds();
        p.patchAnimatedBounds(root, cache);
        assertSame(clip, findNode(root, "row:alpha:clip").bounds());
        assertSame(header, findNode(root, "header").bounds());
        assertSame(fill, findNode(root, "row:gaugebar:meter:fill").bounds());
        assertSame(segment, findNode(root, "row:gaugeSeg:meter:segment:3").bounds());
        assertSame(threshold, findNode(root, "row:gaugeSeg:meter:threshold").bounds());
    }

    @Test
    void boundsCacheInvalidatesOnTreeRevisionOrVariantChange() {
        var runtime = new UiRuntime();
        try {
            runtime.setTree(new UiNodeSpec("panel:potions", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT, "",
                    List.of(nodeSpec("header"))));
            String variantId = ScriptedListHudPanel.POTIONS.id();
            var first = ScriptedListHudPanel.boundsCacheFor(null, runtime, variantId);
            assertNotNull(first);
            assertSame(runtime.root(), first.root);
            assertEquals(runtime.treeRevision(), first.revision);
            assertSame(first, ScriptedListHudPanel.boundsCacheFor(first, runtime, variantId));
            assertNotSame(first, ScriptedListHudPanel.boundsCacheFor(first, runtime, "other"));

            long revisionBefore = runtime.treeRevision();
            runtime.setTree(new UiNodeSpec("panel:potions", UiNodeType.ROOT, UiProps.EMPTY, UiStyle.DEFAULT, "",
                    List.of(nodeSpec("header"), nodeSpec("body"))));
            assertTrue(runtime.treeRevision() != revisionBefore);
            var second = ScriptedListHudPanel.boundsCacheFor(first, runtime, variantId);
            assertNotSame(first, second);
            assertSame(runtime.root(), second.root);
            assertEquals(runtime.treeRevision(), second.revision);
        } finally {
            runtime.releaseDocument();
        }
    }

    @Test
    void treeSignatureUsesDigitCountForActiveCount() {
        var rows = List.of(timePillRow("alpha", 1f, 1f, "12s"));
        long oneDigit = panel(ScriptedListHudPanel.POTIONS, 100, 45, 0, rows).treeSignature();
        assertEquals(oneDigit, panel(ScriptedListHudPanel.POTIONS, 100, 45, 9, rows).treeSignature());
        long twoDigits = panel(ScriptedListHudPanel.POTIONS, 100, 45, 10, rows).treeSignature();
        assertNotEquals(oneDigit, twoDigits);
        assertEquals(twoDigits, panel(ScriptedListHudPanel.POTIONS, 100, 45, 99, rows).treeSignature());
        assertNotEquals(twoDigits, panel(ScriptedListHudPanel.POTIONS, 100, 45, 100, rows).treeSignature());
        assertNotEquals(panel(ScriptedListHudPanel.POTIONS, 100, 45, 100, rows).treeSignature(),
                panel(ScriptedListHudPanel.POTIONS, 100, 45, 1000, rows).treeSignature());
    }
}
