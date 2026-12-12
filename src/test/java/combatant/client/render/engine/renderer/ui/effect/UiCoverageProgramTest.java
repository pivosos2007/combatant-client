/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.effect;

import combatant.client.render.engine.ui.effect.UiCoverageField;
import combatant.client.render.engine.ui.effect.UiCoverageProgram;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static combatant.client.render.engine.ui.effect.UiCoverageField.Curve.*;
import static combatant.client.render.engine.ui.effect.UiCoverageProgram.Combine.*;
import static org.junit.jupiter.api.Assertions.*;

final class UiCoverageProgramTest {
    @Test
    void sharedWaveHasTheSameCoverageAtTheSameLogicalPoint() {
        var field = UiCoverageField.radialWave(100, 50, 20, 10, SMOOTH);
        var program = UiCoverageProgram.of(field);
        assertEquals(1f, program.sample(100, 50));
        assertEquals(1f, program.sample(115, 50));
        assertEquals(0.5f, program.sample(120, 50), 1e-6f);
        assertEquals(0.5f, program.sample(100, 70), 1e-6f);
        assertEquals(0f, program.sample(125, 50));
    }

    @Test
    void linearAndAnisotropicFieldsUseTheSameInverseCoordinateContract() {
        var linear = UiCoverageField.linear(10, 20, 10, 60, 1, 0, LINEAR);
        assertEquals(0.5f, linear.sample(-200, 40), 1e-6f);
        assertEquals(0.5f, linear.sample(300, 40), 1e-6f);
        var ellipse = new UiCoverageField(UiCoverageField.Metric.RADIAL,
                new UiCoverageField.Transform(10, 20, 0.5f, 0, 0, 2), 0, 10, 1, 0, LINEAR);
        assertEquals(0.5f, ellipse.sample(20, 20), 1e-6f);
        assertEquals(0.5f, ellipse.sample(10, 22.5f), 1e-6f);
    }

    @Test
    void hardRampHasAnExplicitBoundaryAndInvalidInputsAreRejected() {
        var wave = UiCoverageField.radialWave(0, 0, 10, 0, LINEAR);
        assertEquals(1f, wave.sample(9, 0));
        assertEquals(0f, wave.sample(10, 0));
        assertThrows(IllegalArgumentException.class, () -> UiCoverageField.radialWave(0, 0, -1, 2, LINEAR));
        assertThrows(IllegalArgumentException.class, () -> UiCoverageField.linear(0, 0, 0, 0, 0, 1, LINEAR));
        assertThrows(IllegalArgumentException.class, () -> new UiCoverageField.Transform(0, 0, 1, 2, 2, 4));
        assertThrows(IllegalArgumentException.class, () -> UiCoverageField.linear(0, 0, 1, 1, Float.NaN, 1, LINEAR));
    }

    @Test
    void orderedFoldIsImmutableAndDoesNotFlattenDifferentOperationsIntoOne() {
        var a = UiCoverageField.linear(0, 0, 10, 0, 0, 1, LINEAR);
        var b = UiCoverageField.linear(0, 0, 10, 0, 1, 0, LINEAR);
        var base = UiCoverageProgram.of(a);
        var composed = base.then(UNION, b).then(MULTIPLY, a).then(DIFFERENCE, b);
        assertEquals(0.25f, composed.sample(5, 0), 1e-6f);
        assertEquals(0.5f, base.sample(5, 0), 1e-6f);
        var order1 = base.then(UNION, b).then(MULTIPLY, a);
        var order2 = base.then(MULTIPLY, a).then(UNION, b);
        assertNotEquals(order1.sample(5, 0), order2.sample(5, 0));
        var mutable = new ArrayList<>(base.terms());
        var snapshot = new UiCoverageProgram(mutable);
        mutable.clear();
        assertEquals(1, snapshot.terms().size());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.terms().clear());
        assertThrows(IllegalArgumentException.class, () -> new UiCoverageProgram(List.of()));
        assertThrows(IllegalArgumentException.class, () -> base.then(REPLACE, b));
    }

    @Test
    void deepFieldProgramUsesOneCanonicalRangeAndClearsReservedWords() {
        var field = UiCoverageField.radialWave(3, 4, 20, 6, SMOOTH);
        var terms = new ArrayList<UiCoverageProgram.Term>();
        terms.add(new UiCoverageProgram.Term(REPLACE, field));
        for (int i = 1; i < 513; i++) terms.add(new UiCoverageProgram.Term(INTERSECTION, field));
        var program = new UiCoverageProgram(terms);
        int bytes = UiCoverageRecords.byteSize(program);
        assertEquals(513 * 64, bytes);
        ByteBuffer data = ByteBuffer.allocate(bytes + 8).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < data.capacity(); i++) data.put(i, (byte) 0x7f);
        data.position(4).limit(4 + bytes);
        UiCoverageRecords.write(program, data);
        assertEquals(4 + bytes, data.position());
        for (int i = 0; i < 513; i++) {
            int p = 4 + i * UiCoverageRecords.BYTES;
            assertEquals(1, data.getInt(p));
            assertEquals(i == 0 ? 0 : 1, data.getInt(p + 4));
            assertEquals(1, data.getInt(p + 8));
            assertEquals(0, data.getInt(p + 12));
            assertEquals(3f, data.getFloat(p + 16));
            assertEquals(4f, data.getFloat(p + 20));
            assertEquals(17f, data.getFloat(p + 40));
            assertEquals(23f, data.getFloat(p + 44));
            assertEquals(1f, data.getFloat(p + 48));
            assertEquals(0f, data.getFloat(p + 52));
            assertEquals(0, data.getInt(p + 56));
            assertEquals(0, data.getInt(p + 60));
        }
        data.clear();
        assertEquals((byte) 0x7f, data.get(3));
        assertEquals((byte) 0x7f, data.get(4 + bytes));
        assertEquals(0.5f, program.sample(23, 4), 1e-6f);
        ByteBuffer shortBuffer = ByteBuffer.allocate(63).order(ByteOrder.LITTLE_ENDIAN);
        assertThrows(IllegalArgumentException.class, () -> UiCoverageRecords.write(program, shortBuffer));
        assertEquals(0, shortBuffer.position());
    }
}
