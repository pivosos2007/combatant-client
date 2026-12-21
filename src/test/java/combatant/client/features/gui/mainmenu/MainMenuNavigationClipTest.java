/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.mainmenu;

import combatant.client.render.engine.renderer.ui.clip.UiClipRecords;
import combatant.client.render.engine.renderer.ui.clip.UiClipStack;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;

class MainMenuNavigationClipTest {
    @Test
    void leftStripKeepsItsOwnFullHeightRecordAfterRimHoverAndRelease() {
        var stack = new UiClipStack();
        var records = ByteBuffer.allocate(2 * UiClipRecords.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (float width : new float[]{1024, 1920, 2560}) {
            var layout = MainMenuShowroomLayout.of(width, 1080, 7);
            for (int row = 0; row < 7; row++) {
                for (float hover : new float[]{0, .5f, 1, 1, .5f, 0}) {
                    var g = MainMenuNavigationGeometry.of(layout, row, hover);
                    records.clear();
                    if (g.faceDrop() > .01f) {
                        var rim = stack.push(g.openingHighlightClip());
                        stack.pop();
                        UiClipRecords.write(rim.primitives(), records);
                        assertEquals(g.opening().bounds().width(), UiClipRecords.get(records, 0, UiClipRecords.BOUNDS + 2));
                        assertTrue(UiClipRecords.get(records, 0, UiClipRecords.BOUNDS + 3) < layout.rowHeight() / 2);
                    }
                    var strip = stack.push(g.accentStripClip());
                    stack.pop();
                    int index = records.position() / UiClipRecords.BYTES;
                    UiClipRecords.write(strip.primitives(), records);
                    assertEquals((index + 1) * UiClipRecords.BYTES, records.position());
                    float x = UiClipRecords.get(records, index, UiClipRecords.BOUNDS);
                    float y = UiClipRecords.get(records, index, UiClipRecords.BOUNDS + 1);
                    float w = UiClipRecords.get(records, index, UiClipRecords.BOUNDS + 2);
                    float h = UiClipRecords.get(records, index, UiClipRecords.BOUNDS + 3);
                    assertEquals(layout.navX() + (3f + 1.4f * hover) * layout.unit(), x + w, .001f);
                    assertTrue(x <= layout.navX() && y < layout.rowY(row));
                    assertTrue(y + h > layout.rowY(row) + layout.rowHeight());
                }
            }
        }
    }
}
