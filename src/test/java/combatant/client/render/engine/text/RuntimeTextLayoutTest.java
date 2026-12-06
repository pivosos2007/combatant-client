/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import combatant.client.render.engine.color.RenderColor;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class RuntimeTextLayoutTest {
    @Test
    void keepsVisibleSeparatorsButFlattensUnsafeSingleLineControls() {
        assertEquals("| prefix suffix end", RuntimeTextLayout.singleLine("| prefix\nsuffix\tend\u202E"));
    }

    @Test
    void preservesComponentTextWhileFlatteningLineBreaks() {
        Component input = Component.literal("| prefix").append(Component.literal("\nsuffix"));
        assertEquals("| prefix suffix", RuntimeTextLayout.singleLine(input).getString());
    }

    @Test
    void measuresWithTheRequestedRenderScaleAndSanitizedText() {
        FakeRenderer renderer = new FakeRenderer();
        RuntimeTextLayout.Metrics metrics = RuntimeTextLayout.measure(renderer, "A\nB", 0.75, true);

        assertEquals("A B", metrics.text());
        assertEquals(3.25, metrics.width());
        assertEquals(8.5, metrics.height());
        assertEquals(0.75, renderer.lastScale);
        assertFalse(renderer.isBuilding());
    }

    @Test
    void caretBoundariesDoNotSplitCombiningSequencesOrSupplementaryCharacters() {
        String text = "a\u0301\ud83d\ude00b";
        assertEquals(0, RuntimeTextLayout.safeUtf16End(text, 1));
        assertEquals(2, RuntimeTextLayout.ceilClusterEnd(text, 1));
        assertEquals(2, RuntimeTextLayout.previousClusterStart(text, 4));
        assertEquals(4, RuntimeTextLayout.nextClusterEnd(text, 2));
        assertEquals(4, RuntimeTextLayout.ceilClusterEnd(text, 3));
    }

    @Test
    void joinsFallbackGeometryWithoutReshapingPrefixes() {
        var builder = new RuntimeTextLayout.CaretBuilder("ab\ud83d\ude00");
        builder.append(RuntimeTextLayout.prefixCarets("ab", end -> end * 2.0), 0);
        builder.append(RuntimeTextLayout.prefixCarets("\ud83d\ude00", end -> 5.0), 2);
        var layout = builder.build();
        assertEquals(9f, layout.width());
        assertEquals(4f, layout.position(3));
        assertEquals(4, layout.hit(8).offset());
    }

    @Test
    void linearGeometryOnlyRecordsCompleteGraphemes() {
        var carets = new RuntimeTextLayout.LinearCarets("a\u0301b", 2.0);
        carets.advance(1, 4);
        carets.advance(2, 4);
        carets.advance(3, 7);
        var layout = carets.build();
        assertEquals(0f, layout.position(1));
        assertEquals(8f, layout.position(2));
        assertEquals(14f, layout.width());
        java.util.List<Float> bounds = new java.util.ArrayList<>();
        layout.selection(0, 3, (left, right) -> { bounds.add(left); bounds.add(right); });
        assertEquals(java.util.List.of(0f, 14f), bounds);
    }

    @Test
    void inlineGlyphUsesTheSameGeometryForWrappingAndHitTesting() {
        var builder = new RuntimeTextLayout.CaretBuilder("a\ud83d\udd25b");
        builder.append(RuntimeTextLayout.prefixCarets("a", end -> 3), 0);
        builder.appendInline(1, 3, 10f);
        builder.append(RuntimeTextLayout.prefixCarets("b", end -> 4), 3);
        var layout = builder.build();
        assertEquals(17f, layout.width());
        assertEquals(10f, layout.advanceBetween(1, 3));
        assertEquals(14f, layout.advanceBetween(1, 4));
        assertEquals(3f, layout.position(2));
        assertEquals(3, layout.hit(12).offset());
    }

    private static final class FakeRenderer implements TextRenderer {
        private boolean building;
        private double lastScale;

        @Override
        public void setAlpha(double a) {
        }

        @Override
        public void begin(double scale, boolean scaleOnly, boolean big) {
            building = true;
            lastScale = scale;
        }

        @Override
        public double getWidth(String text, int length, boolean shadow) {
            return length * lastScale + (shadow ? 1.0 : 0.0);
        }

        @Override
        public double getHeight(boolean shadow) {
            return 10.0 * lastScale + (shadow ? 1.0 : 0.0);
        }

        @Override
        public double render(String text, double x, double y, RenderColor color, boolean shadow) {
            return x + getWidth(text, text.length(), shadow);
        }

        @Override
        public boolean isBuilding() {
            return building;
        }

        @Override
        public void end() {
            building = false;
        }
    }
}
