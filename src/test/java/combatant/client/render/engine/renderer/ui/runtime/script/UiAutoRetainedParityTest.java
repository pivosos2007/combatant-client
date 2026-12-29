/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import combatant.client.render.engine.renderer.ui.runtime.core.UiNodeSpec;
import combatant.client.render.engine.renderer.ui.runtime.core.UiProps;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

final class UiAutoRetainedParityTest {
    private static UiScriptModuleLoader.SourceSet sources() throws Exception {
        Path root = Path.of("src/main/resources/assets/combatant/ui");
        Map<UiScriptModuleId, String> sources = new LinkedHashMap<>();
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".js")).toList()) {
                String rel = root.relativize(file).toString().replace('\\', '/');
                sources.put(UiScriptModuleId.of("combatant:" + rel), Files.readString(file));
            }
        }
        return new UiScriptModuleLoader.SourceSet(sources);
    }

    private static Object normalize(Object value) {
        if (value instanceof Number n) return n.doubleValue();
        if (value instanceof Map<?, ?> map) {
            TreeMap<String, Object> out = new TreeMap<>();
            for (var entry : map.entrySet()) out.put(String.valueOf(entry.getKey()), normalize(entry.getValue()));
            return out;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> out = new ArrayList<>();
            for (Object item : iterable) out.add(normalize(item));
            return out;
        }
        if (value instanceof Object[] array) {
            List<Object> out = new ArrayList<>();
            for (Object item : array) out.add(normalize(item));
            return out;
        }
        return value;
    }

    private static Object snapshot(UiNodeSpec spec) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("key", spec.key());
        out.put("type", spec.type().name());
        out.put("class", spec.styleClass());
        out.put("props", normalize(spec.props().values()));
        out.put("style", normalize(spec.inlineStyle().values()));
        out.put("events", normalize(spec.events()));
        out.put("meta", normalize(spec.metadata()));
        List<Object> children = new ArrayList<>();
        for (UiNodeSpec child : spec.children()) children.add(snapshot(child));
        out.put("children", children);
        return out;
    }

    private static void assertParity(String path, Map<String, Object> props) throws Exception {
        UiScriptModuleLoader.SourceSet sources = sources();
        UiScriptModuleId id = UiScriptModuleId.of("combatant:" + path);
        UiScriptModule module = UiScriptModuleLoader.load(sources, id);
        UiScriptRenderContext context = new UiScriptRenderContext(1, 0.25, 0.016, 500, 900, new UiProps(props));
        UiScriptRenderResult expected;
        try (var engine = new JavetUiEngine(); var instance = engine.openInstance()) {
            expected = instance.render(module, context);
            assertTrue(expected.success(), () -> path + " V8: " + expected.error());
        }
        UiScriptRenderResult actual;
        try (var engine = new CompiledUiScriptEngine(); var instance = engine.openInstance()) {
            actual = instance.render(module, context);
            assertTrue(actual.success(), () -> path + " compiled: " + actual.error());
            assertTrue(engine.usesRetainedProgram(instance), path + " should use automatic retained program");
        }
        String difference = difference(snapshot(expected.root()), snapshot(actual.root()), "$");
        assertNull(difference, () -> path + " differs at " + difference);
    }

    @SuppressWarnings("unchecked")
    private static String difference(Object expected, Object actual, String path) {
        if (expected instanceof Map<?, ?> expectedMap && actual instanceof Map<?, ?> actualMap) {
            for (Object key : expectedMap.keySet()) {
                if (!actualMap.containsKey(key)) return path + "." + key + " missing in actual";
                String diff = difference(expectedMap.get(key), actualMap.get(key), path + "." + key);
                if (diff != null) return diff;
            }
            for (Object key : actualMap.keySet()) {
                if (!expectedMap.containsKey(key)) return path + "." + key + " extra in actual=" + actualMap.get(key);
            }
            return null;
        }
        if (expected instanceof List<?> expectedList && actual instanceof List<?> actualList) {
            int size = Math.min(expectedList.size(), actualList.size());
            for (int i = 0; i < size; i++) {
                String diff = difference(expectedList.get(i), actualList.get(i), path + "[" + i + "]");
                if (diff != null) return diff;
            }
            if (expectedList.size() != actualList.size()) {
                return path + ".size expected=" + expectedList.size() + " actual=" + actualList.size();
            }
            return null;
        }
        if (java.util.Objects.equals(expected, actual)) return null;
        return path + " expected=" + expected + " actual=" + actual;
    }

    @Test
    void compactStatMatchesV8() throws Exception {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", "xyz");
        props.put("width", 148);
        props.put("height", 24);
        props.put("radius", 5);
        props.put("scale", 1);
        props.put("xText", "12");
        props.put("yText", "64");
        props.put("zText", "-9");
        props.put("netherText", "1 / 8");
        props.put("showNether", true);
        props.put("iconVisible", true);
        props.put("iconKind", "glyph");
        props.put("iconGlyph", "A");
        props.put("dividerVisible", true);
        props.put("valueVisible", true);
        props.put("valueText", "20.0");
        props.put("valueW", 40);
        props.put("unitVisible", true);
        props.put("unitText", "hp");
        props.put("unitW", 20);
        props.put("extraVisible", true);
        props.put("extraText", "x");
        props.put("extraW", 12);
        props.put("bgPrimary", "#E522242C");
        props.put("bgSecondary", "#E50E1015");
        props.put("stroke", "#665A5A5A");
        props.put("strokeControlled", true);
        props.put("strokeEnabled", true);
        props.put("strokeAlpha", 0.7);
        props.put("strokeGradient", true);
        props.put("strokeStartColor", "#FF112233");
        props.put("strokeEndColor", "#FF445566");
        props.put("materialMode", "voronoi");
        props.put("iconColor", "#FFABCDEF");
        props.put("dividerColor", "#44FFFFFF");
        props.put("valueColor", "#FFFFFFFF");
        props.put("unitColor", "#99FFFFFF");
        props.put("extraColor", "#77FFFFFF");
        props.put("labelColor", "#99FFFFFF");
        props.put("fontSize", 18);
        props.put("backgroundEffect", "Blur");
        props.put("blurAlpha", 0.45);
        props.put("digitAnimation", true);
        props.put("digitProgress", 0.4);
        props.put("digitOffset", 8);
        props.put("previousValue", "19.0");
        assertParity("modules/hud/draggable/compact_stat.js", props);
    }

    @Test
    void inventoryPanelMatchesV8() throws Exception {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", "inventory");
        props.put("title", "Inventory");
        props.put("width", 148);
        props.put("height", 44);
        props.put("activeCount", 3);
        props.put("cols", 9);
        props.put("rowsCount", 3);
        props.put("gridStartX", 4);
        props.put("gridStartY", 20);
        props.put("gridStep", 13);
        props.put("gridLineThickness", 0.5);
        props.put("gridLineLength", 9);
        props.put("gridLineOffsetX", 11);
        props.put("gridLineOffsetY", 10);
        props.put("itemRenderScale", 0.5);
        props.put("blur", false);
        props.put("strokeEnabled", true);
        props.put("strokeAlpha", 0.55);
        props.put("strokeGradient", false);
        props.put("materialMode", "voronoi");
        Map<String, Object> palette = new LinkedHashMap<>();
        palette.put("headerLeft", "#E522242C");
        palette.put("headerRight", "#E50E1015");
        palette.put("bodyLeft", "#E522242C");
        palette.put("bodyRight", "#E50E1015");
        palette.put("outline", "#665A5A5A");
        palette.put("divider", "#66FFFFFF");
        palette.put("text", "#FFFFFFFF");
        palette.put("counter", "#FFFFFFFF");
        palette.put("titleText", "#FFFFFFFF");
        palette.put("muted", "#FFA5A5A5");
        props.put("palette", palette);
        props.put("variant", new LinkedHashMap<String, Object>());
        List<Object> items = new ArrayList<>();
        Map<String, Object> itemA = new LinkedHashMap<>();
        itemA.put("slot", 0);
        itemA.put("item", "minecraft:stone");
        itemA.put("count", 64);
        itemA.put("damage", 0);
        itemA.put("maxDamage", 0);
        items.add(itemA);
        Map<String, Object> itemB = new LinkedHashMap<>();
        itemB.put("slot", 10);
        itemB.put("item", "minecraft:diamond_sword");
        itemB.put("count", 1);
        itemB.put("damage", 12);
        itemB.put("maxDamage", 1561);
        items.add(itemB);
        props.put("items", items);
        assertParity("modules/hud/draggable/inventory_panel.js", props);
    }

    private static Map<String, Object> panelProps() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("id", "stats");
        props.put("title", "Statistics");
        props.put("width", 148);
        props.put("height", 64);
        props.put("activeCount", 2);
        props.put("blur", false);
        props.put("strokeEnabled", true);
        props.put("strokeAlpha", 0.5);
        props.put("materialMode", "voronoi");
        props.put("rowTextHeight", 8);
        props.put("headerTextHeight", 8);
        props.put("headerIconHeight", 8);
        props.put("rowCenterOffset", 2);
        Map<String, Object> palette = new LinkedHashMap<>();
        palette.put("headerLeft", "#E522242C");
        palette.put("headerRight", "#E50E1015");
        palette.put("bodyLeft", "#E522242C");
        palette.put("bodyRight", "#E50E1015");
        palette.put("outline", "#665A5A5A");
        palette.put("divider", "#66FFFFFF");
        palette.put("text", "#FFFFFFFF");
        palette.put("counter", "#FFFFFFFF");
        palette.put("titleText", "#FFFFFFFF");
        palette.put("muted", "#FFA5A5A5");
        palette.put("danger", "#FFFF6A6A");
        props.put("palette", palette);
        props.put("variant", new LinkedHashMap<String, Object>());
        return props;
    }

    @Test
    void statisticsPanelMatchesV8() throws Exception {
        Map<String, Object> props = panelProps();
        props.put("mainHeight", 58);
        props.put("showPlayTime", true);
        props.put("playTime", "12:34");
        props.put("arcEndAngle", 20.0);
        props.put("arcHashTime", 0.3);
        props.put("showGraph", true);
        props.put("separateGraph", false);
        props.put("graphHeight", 54);
        props.put("graphDomainMax", 24);
        props.put("averageSpeed", "3.25 BPS");
        props.put("graphValues", new ArrayList<>(List.of(2.0, 5.0, 3.0, 8.0)));
        List<Object> rows = new ArrayList<>();
        Map<String, Object> rowA = new LinkedHashMap<>();
        rowA.put("key", "kills"); rowA.put("label", "Kills"); rowA.put("value", "7");
        rowA.put("animation", 0.7); rowA.put("valueColor", "#FFFFAA00");
        rows.add(rowA);
        Map<String, Object> rowB = new LinkedHashMap<>();
        rowB.put("key", "deaths"); rowB.put("label", "Deaths"); rowB.put("value", "2");
        rowB.put("animation", 1.0);
        rows.add(rowB);
        props.put("rows", rows);
        assertParity("modules/hud/draggable/statistics_panel.js", props);
    }

    @Test
    void triangulatorPanelMatchesV8() throws Exception {
        Map<String, Object> props = panelProps();
        props.put("clearVisible", true);
        props.put("copyVisible", true);
        props.put("clearIcon", "x");
        props.put("copyIcon", "clipboard");
        props.put("statusText", "Looking");
        props.put("statusColor", "#FF88FF88");
        props.put("primaryLine", "Target");
        props.put("secondaryLine", "Distance 12");
        props.put("confidenceText", "95%");
        List<Object> rows = new ArrayList<>();
        Map<String, Object> rowA = new LinkedHashMap<>();
        rowA.put("key", "a"); rowA.put("label", "Alpha"); rowA.put("value", "10");
        rowA.put("alpha", 0.8); rowA.put("markerColor", "#FFFF4444");
        rows.add(rowA);
        Map<String, Object> rowB = new LinkedHashMap<>();
        rowB.put("key", "b"); rowB.put("label", "Beta"); rowB.put("value", "20");
        rowB.put("alpha", 1.0);
        rows.add(rowB);
        props.put("rows", rows);
        assertParity("modules/hud/draggable/triangulator.js", props);
    }

    @Test
    void dynamicIslandMatchesV8() throws Exception {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("mode", "music");
        props.put("width", 338);
        props.put("height", 72);
        props.put("title", "Track one");
        props.put("titleWidthExpanded", 440);
        props.put("titleScrollTime", 12);
        props.put("artist", "Artist");
        props.put("artistWidthExpanded", 440);
        props.put("artworkTexture", "textures/test.png");
        props.put("progress", 0.25);
        props.put("progressHover", 0.2);
        props.put("progressPress", 0.1);
        props.put("showShuffle", true);
        props.put("showRepeat", true);
        props.put("expandedAlpha", 1);
        props.put("compactAlpha", 1);
        props.put("phosphor", "#FF7FE8FF");
        props.put("phosphorDim", "#FF3A7F8F");
        props.put("matrixOff", "#FF242424");
        props.put("textPrimary", "#FFFFFFFF");
        props.put("textSecondary", "#FFB0B0B0");
        props.put("displayBg", "#FF102020");
        props.put("displayBgStart", "#FF102020");
        props.put("displayBgEnd", "#FF081010");
        props.put("displayBgAngle", 90);
        props.put("mainX", 0);
        props.put("mainWidth", 338);
        props.put("prevX", 118);
        props.put("prevY", 34);
        props.put("playX", 155);
        props.put("playY", 34);
        props.put("nextX", 192);
        props.put("nextY", 34);
        props.put("shuffleX", 229);
        props.put("shuffleY", 34);
        props.put("repeatX", 266);
        props.put("repeatY", 34);
        props.put("iconPrev", "<");
        props.put("iconPlay", ">");
        props.put("iconNext", ">");
        props.put("repeatAsset", "repeat");
        props.put("contentAlpha", 0.75);
        props.put("progressX", 13);
        props.put("progressY", 52);
        props.put("progressW", 312);
        props.put("progressBaseH", 5);
        props.put("progressUnit", 1);
        props.put("supportsSeek", true);
        props.put("waveColors", List.of("#FFFF1122", "#FF22DD88", "#FF3366FF"));
        props.put("playing", true);
        assertParity("modules/hud/static/dynamic_island.js", props);

        Map<String, Object> clickGui = new LinkedHashMap<>(props);
        clickGui.put("mode", "clickgui");
        clickGui.put("width", 192);
        clickGui.put("height", 34);
        clickGui.put("mainWidth", 192);
        clickGui.put("clickGuiActiveX", 0);
        clickGui.put("clickGuiActiveWidth", 96);
        clickGui.put("clickGuiActiveHover", 0.6);
        clickGui.put("clickGuiTabs", List.of(
                Map.of("id", "modules", "label", "Modules", "x", 0, "width", 96,
                        "active", true, "hovered", true),
                Map.of("id", "settings", "label", "Settings", "x", 96, "width", 96,
                        "active", false, "hovered", false)));
        assertParity("modules/hud/static/dynamic_island.js", clickGui);
    }

    @Test
    void playerModelsMatchesV8() throws Exception {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("title", "Models");
        props.put("subtitle", "Collection");
        props.put("width", 408);
        props.put("height", 780);
        props.put("selected", "a");
        List<Object> items = new ArrayList<>();
        for (String id : List.of("a", "b")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", id);
            item.put("label", "Model " + id);
            item.put("detail", "detail-" + id);
            items.add(item);
        }
        props.put("items", items);
        Map<String, Object> palette = new LinkedHashMap<>();
        palette.put("background", "#FF1D1D1D");
        palette.put("raised", "#FF292929");
        palette.put("field", "#FF242424");
        palette.put("border", "#FF737373");
        palette.put("text", "#FFF4F4F4");
        palette.put("muted", "#FFB9B9B9");
        palette.put("accent", "#FF4069FD");
        palette.put("selected", "#FF394A79");
        palette.put("onAccent", "#FFFFFFFF");
        props.put("palette", palette);
        assertParity("modules/preview/player_models.js", props);
    }
}
