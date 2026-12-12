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
    void persistentSnapshotsSharePrefixesAndEncodeIdenticalBytes() {
        UiClipStack stack = new UiClipStack();
        var outer = stack.push(UiShape.rect(0, 0, 100, 100));
        double[] xy = new double[66];
        for (int i = 0; i < xy.length / 2; i++) {
            double theta = 2 * Math.PI * i / (xy.length / 2);
            xy[i * 2] = 50 + 40 * Math.cos(theta);
            xy[i * 2 + 1] = 50 + 40 * Math.sin(theta);
        }
        var polygon = stack.push(UiShape.polyline(xy, xy.length / 2, true));
        var inner = stack.push(UiShape.circle(50, 50, 20));
        var chain = (UiClipPrimitiveList) inner.primitives();
        assertSame(polygon.primitives(), chain.previous());
        assertSame(outer.primitives(), chain.previous().previous());
        var ordinary = List.copyOf(inner.primitives());
        assertEquals(ordinary, chain);
        assertEquals(ordinary.hashCode(), chain.hashCode());
        assertThrows(UnsupportedOperationException.class, () -> chain.add(UiShape.rect(0, 0, 1, 1)));
        assertThrows(IndexOutOfBoundsException.class, () -> chain.get(-1));
        assertEquals(ordinary.getLast(), chain.getLast());
        assertEquals(ordinary.get(1), chain.listIterator(2).previous());
        stack.pop();
        var sibling = stack.push(UiShape.rect(5, 5, 20, 20));
        assertSame(polygon.primitives(), ((UiClipPrimitiveList) sibling.primitives()).previous());
        stack.clear();
        assertEquals(ordinary, inner.primitives());

        int bytes = byteSize(ordinary);
        assertEquals(bytes, byteSize(chain));
        ByteBuffer expected = ByteBuffer.allocate(bytes + 8).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer actual = ByteBuffer.allocate(bytes + 8).order(ByteOrder.LITTLE_ENDIAN);
        expected.position(4);
        actual.position(4);
        write(ordinary, expected);
        write(chain, actual);
        assertArrayEquals(expected.array(), actual.array());
        assertEquals(4 + bytes, actual.position());
    }

    @Test
    void externallyConstructedSnapshotStillDefensivelyCopiesPrimitives() {
        List<UiShape> mutable = new ArrayList<>();
        mutable.add(UiShape.rect(0, 0, 100, 100));
        var snapshot = new UiClipSnapshot(1, mutable.getFirst().bounds(), mutable);
        mutable.clear();
        assertEquals(1, snapshot.primitives().size());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.primitives().clear());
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
    void longPolygonPayloadDoesNotConsumeFollowingHeader() {
        int vertices = 33;
        double[] xy = new double[vertices * 2];
        for (int i = 0; i < vertices; i++) {
            double theta = 2 * Math.PI * i / vertices;
            xy[i * 2] = 50 + 40 * Math.cos(theta);
            xy[i * 2 + 1] = 50 + 40 * Math.sin(theta);
        }
        UiShape polygon = UiShape.polyline(xy, vertices, true);
        List<UiShape> shapes = List.of(UiShape.rect(0, 0, 100, 100), polygon, UiShape.circle(50, 50, 20));
        int payloadRecords = (vertices * 2 + WORDS - 1) / WORDS;
        ByteBuffer data = buffer(3 + payloadRecords);
        assertEquals(data.capacity(), byteSize(shapes));
        write(shapes, data);
        assertEquals(data.capacity(), data.position());
        assertEquals(EXTENDED_POLYGON, get(data, 1, KIND));
        assertEquals(vertices, data.getInt(BYTES + PARAMS0 * 4));
        int payload = 2 * BYTES;
        for (int i = 0; i < vertices; i++) {
            assertEquals((float) (xy[i * 2] - polygon.bounds().x()), data.getFloat(payload + i * 8));
            assertEquals((float) (xy[i * 2 + 1] - polygon.bounds().y()), data.getFloat(payload + i * 8 + 4));
        }
        int next = 2 + payloadRecords;
        assertEquals(3f, get(data, next, KIND));
        assertEquals(30f, get(data, next, BOUNDS));
        ByteBuffer shortBuffer = buffer(3);
        assertThrows(IllegalArgumentException.class, () -> write(shapes, shortBuffer));
        assertEquals(0, shortBuffer.position());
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
