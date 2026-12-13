/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.script;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UiScriptSnapshotTest {
    @Test
    void detachesMutableNestedPropsBeforeWorkerReadsThem() {
        ArrayList<Integer> rows = new ArrayList<>(List.of(1, 2));
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("rows", rows);
        Map<String, Object> originals = new LinkedHashMap<>();
        originals.put("content", nested);
        originals.put("color", "#FFFFFFFF");

        Map<String, Object> snapshot = UiScriptSnapshot.capture(originals);
        rows.set(0, 999);
        nested.put("late", 100);
        originals.clear();

        @SuppressWarnings("unchecked")
        Map<String, Object> copied = (Map<String, Object>) snapshot.get("content");
        assertEquals(List.of(1, 2), copied.get("rows"));
        assertFalse(copied.containsKey("late"));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.put("bad", true));
        assertThrows(UnsupportedOperationException.class, () -> copied.put("bad", true));
    }

    @Test
    void rejectsLiveMutableJavaObjectsAndCycles() {
        assertThrows(IllegalArgumentException.class,
                () -> UiScriptSnapshot.capture(Map.of("live", new StringBuilder("mutable"))));
        Map<String, Object> cyclic = new LinkedHashMap<>();
        cyclic.put("self", cyclic);
        assertThrows(IllegalArgumentException.class, () -> UiScriptSnapshot.capture(cyclic));
    }

    @Test
    void normalizesLongsToJavaScriptNumbersAndAvoidsSecondCopy() {
        Map<String, Object> snapshot = UiScriptSnapshot.capture(Map.of(
                "small", 17L, "large", 9007199254740000L,
                "rows", List.of(Map.of("tick", 42L))));
        assertInstanceOf(Integer.class, snapshot.get("small"));
        assertInstanceOf(Double.class, snapshot.get("large"));
        @SuppressWarnings("unchecked")
        Map<String, Object> first = (Map<String, Object>) ((List<?>) snapshot.get("rows")).get(0);
        assertInstanceOf(Integer.class, first.get("tick"));
        var props = combatant.client.render.engine.renderer.ui.runtime.core.UiProps.fromDetachedSnapshot(snapshot);
        assertSame(snapshot, props.values());
        assertTrue(props.isDetachedSnapshot());
    }

    @Test
    void representsEmptyMinecraftItemAsDetachedData() {
        // Even a shared ItemStack.EMPTY must not be exposed to the V8 worker.
        Map<String, Object> snapshot = UiScriptSnapshot.capture(
                Map.of("stack", net.minecraft.world.item.ItemStack.EMPTY));
        assertEquals(Map.of("empty", true), snapshot.get("stack"));
        assertFalse(snapshot.get("stack") instanceof net.minecraft.world.item.ItemStack);
    }

    @Test
    void detachesPrimitiveArrays() {
        int[] positions = {1, 2, 3};
        Map<String, Object> copy = UiScriptSnapshot.capture(Map.of("positions", positions));
        positions[1] = 500;
        assertEquals(List.of(1, 2, 3), copy.get("positions"));
    }

    @Test
    void plainValueNormalizesContainersAndRejectsCycles() {
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("count", 42L);
        nested.put("items", List.of(10L, 9007199254740000L));
        nested.put("pair", new Object[]{"a", 7L});

        Object converted = JavetUiEngine.plainValue(nested);
        assertInstanceOf(Map.class, converted);
        @SuppressWarnings("unchecked")
        Map<String, Object> convertedMap = (Map<String, Object>) converted;
        assertEquals(42, convertedMap.get("count"));
        assertEquals(List.of(10, 9007199254740000.0), convertedMap.get("items"));
        assertEquals(List.of("a", 7), convertedMap.get("pair"));

        Map<String, Object> cyclicMap = new LinkedHashMap<>();
        cyclicMap.put("self", cyclicMap);
        assertThrows(IllegalArgumentException.class, () -> JavetUiEngine.plainValue(cyclicMap));

        List<Object> cyclicList = new ArrayList<>();
        cyclicList.add(cyclicList);
        assertThrows(IllegalArgumentException.class, () -> JavetUiEngine.plainValue(cyclicList));
    }
}
