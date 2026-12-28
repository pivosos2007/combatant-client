/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.postprocess;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class PostProcessManagerProjectionTest {
    @Test
    void projectionSaveStackReusesSlotsByDepth() {
        var save = new PostProcessManager.ProjectionSave();
        assertThrows(IllegalStateException.class, save::top);

        Matrix4f outer = save.push();
        assertSame(outer, save.top());
        outer.translation(1.0f, 2.0f, 3.0f);
        assertEquals(1.0f, outer.m30());
        assertEquals(2.0f, outer.m31());
        assertEquals(3.0f, outer.m32());

        Matrix4f inner = save.push();
        assertNotSame(outer, inner);
        assertSame(inner, save.top());
        save.pop();
        assertSame(outer, save.top());
        Matrix4f reused = save.push();
        assertSame(inner, reused);
        save.pop();
        save.pop();
        save.pop();
        assertThrows(IllegalStateException.class, save::top);
    }
}
