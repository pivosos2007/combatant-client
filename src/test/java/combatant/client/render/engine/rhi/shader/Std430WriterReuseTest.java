/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.*;

final class Std430WriterReuseTest {
    @Test
    void readViewReusesWrapperAndMatchesFreshBuffer() {
        Std430StructLayout layout = Std430StructLayout.builder()
                .member("m", Std430Type.MAT4)
                .member("v", Std430Type.VEC4)
                .build();
        Std430Writer writer = new Std430Writer(layout, 1);

        writer.putMat4(0, "m", new Matrix4f().identity());
        writer.putVec4(0, "v", 1f, 2f, 3f, 4f);
        ByteBuffer first = writer.readView();
        assertTrue(first.isReadOnly());
        assertEquals(0, first.position());
        assertEquals(writer.byteSize(), first.limit());
        assertEquals(0, first.compareTo(writer.buffer()));

        // Advance cursor as a synchronous consumer would, then rewrite and confirm reset.
        first.getFloat();
        writer.putMat4(0, "m", new Matrix4f().translation(5f, 6f, 7f));
        writer.putVec4(0, "v", 9f, 8f, 7f, 6f);
        ByteBuffer second = writer.readView();
        assertSame(first, second);
        assertEquals(0, second.position());
        assertEquals(writer.byteSize(), second.limit());
        assertEquals(0, second.compareTo(writer.buffer()));
    }
}
