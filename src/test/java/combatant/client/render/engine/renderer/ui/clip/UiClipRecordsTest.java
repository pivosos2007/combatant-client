/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.clip;

import combatant.client.render.engine.ui.geometry.UiShape;
import combatant.client.render.engine.ui.geometry.impl.UiBoxShape;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static combatant.client.render.engine.renderer.ui.clip.UiClipRecords.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiClipRecordsTest {
    private static ByteBuffer buffer(int count) {
        return ByteBuffer.allocateDirect(byteSize(count)).order(ByteOrder.LITTLE_ENDIAN);
    }

    @Test
    void encodesDeepIntersectionInOuterToInnerOrder() {
        List<UiShape> shapes = new ArrayList<>();
        for (int i = 0; i < 513; i++) shapes.add(UiShape.rect(i, -i, 1024, 1024));
        ByteBuffer data = buffer(shapes.size());
        write(shapes, data);
        assertEquals(513 * 84, data.position());
        for (int i = 0; i < shapes.size(); i++) {
            assertEquals(0f, get(data, i, KIND));
            assertEquals((float) i, get(data, i, BOUNDS));
            assertEquals((float) -i, get(data, i, BOUNDS + 1), 0f);
            assertEquals(1024f, get(data, i, BOUNDS + 2));
            assertEquals(0f, get(data, i, PARAMS3 + 3));
        }
    }

    @Test
    void shapeParametersShareOneRecordLayout() {
        UiShape polygon = UiShape.polyline(new double[]{10, 20, 90, 20, 90, 90, 52, 48, 10, 90}, 5, true);
        List<UiShape> shapes = List.of(UiShape.roundedRect(1, 2, 100, 100, 3, 4, 5, 6),
                UiShape.chamferedRectAxes(1, 2, 100, 100, 2, 3, 4, 5, 6, 7, 8, 9),
                UiShape.circle(50, 50, 20), UiBoxShape.squircle(0, 0, 100, 50, 5), polygon);
        ByteBuffer data = buffer(shapes.size());
        write(shapes, data);
        assertEquals(1f, get(data, 0, KIND));
        assertEquals(3f, get(data, 0, PARAMS0));
        assertEquals(6f, get(data, 0, PARAMS0 + 3));
        assertEquals(2f, get(data, 1, KIND));
        assertEquals(8f, get(data, 1, PARAMS0 + 3));
        assertEquals(9f, get(data, 1, PARAMS1 + 3));
        assertEquals(3f, get(data, 2, KIND));
        assertEquals(30f, get(data, 2, BOUNDS));
        assertEquals(5f, get(data, 3, KIND));
        assertEquals(5f, get(data, 3, PARAMS0));
        assertEquals(13f, get(data, 4, KIND));
        assertEquals(0f, get(data, 4, PARAMS2));
        assertEquals(70f, get(data, 4, PARAMS3));
    }

    @Test
    void scratchReuseClearsInactiveWordsAndPreservesNeighborRanges() {
        ByteBuffer data = buffer(3);
        for (int i = 0; i < data.capacity(); i++) data.put(i, (byte) 0x7f);
        data.position(BYTES).limit(BYTES * 2);
        write(List.of(UiShape.circle(10, 10, 5)), data);
        assertEquals(BYTES * 2, data.position());
        for (int i = PARAMS0; i < WORDS; i++) assertEquals(0f, get(data, 1, i));
        data.clear();
        assertEquals((byte) 0x7f, data.get(BYTES - 1));
        assertEquals((byte) 0x7f, data.get(BYTES * 2));
    }

    @Test
    void rejectsUnsupportedOrOversizedInputWithoutPublishingCursor() {
        ByteBuffer data = buffer(1);
        List<UiShape> two = List.of(UiShape.rect(0, 0, 1, 1), UiShape.circle(0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> write(two, data));
        assertEquals(0, data.position());
        assertThrows(IllegalArgumentException.class, () -> write(List.of(UiShape.arc(0, 0, 1, 0, 90)), data));
        assertEquals(0, data.position());
        assertThrows(IllegalArgumentException.class, () -> write(two, data.order(ByteOrder.BIG_ENDIAN)));
        assertThrows(ArithmeticException.class, () -> byteSize(Integer.MAX_VALUE));
    }
}
