/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on, adapted from, or implemented
 * with reference to Meteor Client
 * (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 *
 * Licensed under the GNU General Public License v3.0.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.render.engine.text;

import com.mojang.blaze3d.vertex.PoseStack;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.renderer.FeatureTargetRenderer;
import combatant.client.render.engine.renderer.RenderWarp;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.UiDeferredScheduler;
import combatant.client.render.engine.renderer.ui.UiRenderDispatcher;
import combatant.client.render.engine.renderer.ui.context.UiFlushReason;
import combatant.client.render.helpers.ScissorFunction;
import net.minecraft.client.gui.Font.DisplayMode;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

import static net.minecraft.client.Minecraft.getInstance;

public class VanillaTextRenderer implements TextRenderer {
    public static final VanillaTextRenderer INSTANCE = new VanillaTextRenderer();
    private static final Style UNICODE_FALLBACK_STYLE = Style.EMPTY.withFont(new FontDescription.Resource(
            Identifier.fromNamespaceAndPath("combatant", "unicode_fallback")
    ));

    private final PoseStack matrices = new PoseStack();
    public double scale = 2;
    public boolean scaleIndividually;
    private SubmitNodeStorage textSubmits = new SubmitNodeStorage();
    private FeatureRenderDispatcher featureDispatcher;
    private boolean building;
    private boolean drawing;
    private FeatureGlyphSink featureSink;
    private double alpha = 1;

    private VanillaTextRenderer() {
    }

    private static double fadeAlphaAt(double x,
                                      double clipLeft,
                                      double clipRight,
                                      double fadeLeft,
                                      double fadeRight) {
        if (clipRight <= clipLeft) return 1.0;
        if (x <= clipLeft || x >= clipRight) return 0.0;

        double alpha = 1.0;
        double leftFade = Math.max(0.0, fadeLeft);
        double rightFade = Math.max(0.0, fadeRight);
        if (leftFade > 0.0 && x < clipLeft + leftFade) {
            alpha = Math.min(alpha, (x - clipLeft) / leftFade);
        }
        if (rightFade > 0.0 && x > clipRight - rightFade) {
            alpha = Math.min(alpha, (clipRight - x) / rightFade);
        }
        return Math.max(0.0, Math.min(1.0, alpha));
    }

    private static int scaleArgbAlpha(int argb, double factor) {
        int a = (argb >>> 24) & 0xFF;
        int scaled = (int) Math.round(a * Math.max(0.0, Math.min(1.0, factor)));
        return (argb & 0x00FFFFFF) | ((scaled & 0xFF) << 24);
    }

    private static void applyArgb(RenderColor color, int argb) {
        color.a = (argb >>> 24) & 0xFF;
        color.r = (argb >>> 16) & 0xFF;
        color.g = (argb >>> 8) & 0xFF;
        color.b = argb & 0xFF;
    }

    @Override
    public void setAlpha(double a) {
        alpha = a;
    }

    @Override
    public double getWidth(String text, int length, boolean shadow) {
        if (text.isEmpty()) return 0;
        int end = RuntimeTextLayout.safeUtf16End(text, length);
        if (end == 0) return 0.0;
        if (end != text.length()) text = text.substring(0, end);
        return (getInstance().font.width(unicodeSequence(text)) + (shadow ? 1 : 0)) * scale;
    }

    @Override
    public double getHeight(boolean shadow) {
        return (getInstance().font.lineHeight + (shadow ? 1 : 0)) * scale;
    }

    @Override
    public boolean hasGlyph(int codePoint) {
        return true;
    }

    @Override
    public void begin(double scale, boolean scaleOnly, boolean big) {
        if (building) throw new RuntimeException("VanillaTextRenderer.begin() called twice");
        this.scale = scale * 2;
        this.building = true;
        this.drawing = false;
    }

    @Override
    public void beginGlyphs(double scale, boolean scaleOnly, boolean big,
                            TextBackendPreference preference, GlyphMeshSink sink) {
        if (!(sink instanceof FeatureGlyphSink features))
            throw new UnsupportedOperationException("Text sink cannot accept vanilla feature glyphs");
        begin(scale, scaleOnly, big);
        featureSink = features;
    }

    @Override
    public double render(String text, double x, double y, RenderColor color, boolean shadow) {
        boolean wasBuilding = building;
        if (!wasBuilding) begin();
        try {
            ensureDrawingStarted();

            double startX = x;
            x += 0.5 * scale;
            y += 0.5 * scale;

            int packed = ((int) (((double) color.a / 255 * alpha) * 255) << 24)
                    | (color.r << 16) | (color.g << 8) | color.b;
            matrices.pushPose();
            double endX;
            try {
                RenderWarp warp = RenderWarpStack.current();
                if (warp.active()) {
                    double[] origin = new double[2];
                    double[] right = new double[2];
                    double[] bottom = new double[2];
                    warp.map(x, y, origin);
                    warp.map(x + scale, y, right);
                    warp.map(x, y + scale, bottom);
                    Matrix4f pose = matrices.last().pose();
                    pose.translate((float) origin[0], (float) origin[1], 0f);
                    pose.mul(new Matrix4f().m00((float) (right[0] - origin[0])).m01((float) (right[1] - origin[1]))
                            .m10((float) (bottom[0] - origin[0])).m11((float) (bottom[1] - origin[1])));
                    x = y = 0;
                } else {
                    matrices.scale((float) scale, (float) scale, 1.0f);
                }
                FormattedCharSequence sequence = unicodeSequence(text);
                endX = startX + getInstance().font.width(sequence) * scale;
                textSubmits.submitText(
                        matrices,
                        (float) (x / scale),
                        (float) (y / scale),
                        sequence,
                        shadow,
                        DisplayMode.NORMAL,
                        0x00F000F0,
                        packed,
                        0,
                        0
                );
            } finally {
                matrices.popPose();
            }

            if (!wasBuilding) end();
            return endX;
        } catch (RuntimeException | Error failure) {
            discardDrawing();
            if (!wasBuilding) resetSession();
            throw failure;
        }
    }

    @Override
    public double renderGradient(String text, double x, double y, Font.GlyphGradient gradient, boolean shadow) {
        if (text == null || text.isEmpty() || gradient == null) return x;
        boolean wasBuilding = building;
        if (!wasBuilding) begin();

        double cursorX = x;
        int glyphIndex = 0;
        int[] colors = new int[2];
        RenderColor color = new RenderColor(0xFFFFFFFF);
        try {
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                String glyph = new String(Character.toChars(cp));
                gradient.colors(glyphIndex, cp, cursorX, colors);
                applyArgb(color, colors[0]);
                render(glyph, cursorX, y, color, shadow);
                // Shadows extend the painted bounds, not the next glyph's advance.
                cursorX += getWidth(glyph, false);
                i += Character.charCount(cp);
                glyphIndex++;
            }
            return cursorX;
        } finally {
            if (!wasBuilding) end();
        }
    }

    @Override
    public double renderHorizontalFadeClipped(String text,
                                              double x,
                                              double y,
                                              RenderColor color,
                                              double clipLeft,
                                              double clipRight,
                                              double fadeLeft,
                                              double fadeRight,
                                              boolean shadow) {
        if (text == null || text.isEmpty() || color == null) return x;
        if (featureSink != null)
            throw new UnsupportedOperationException("Prepared feature glyphs require caller-owned clipping");
        boolean wasBuilding = building;
        if (!wasBuilding) begin();

        boolean clipped = false;
        try {
            clipped = ScissorFunction.pushRaw(
                    (float) clipLeft,
                    (float) y,
                    (float) Math.max(0.0, clipRight - clipLeft),
                    (float) Math.max(0.0, getHeight(shadow))
            );
            int argb = color.argb();
            double endX = renderGradient(text, x, y, (idx, cp, glyphX, out) -> {
                String glyph = new String(Character.toChars(cp));
                double glyphAdvance = getWidth(glyph, false);
                double leftAlpha = fadeAlphaAt(glyphX, clipLeft, clipRight, fadeLeft, fadeRight);
                double rightAlpha = fadeAlphaAt(glyphX + glyphAdvance, clipLeft, clipRight, fadeLeft, fadeRight);
                out[0] = scaleArgbAlpha(argb, leftAlpha);
                out[1] = scaleArgbAlpha(argb, rightAlpha);
            }, shadow);
            flushDrawing();
            return endX;
        } finally {
            if (clipped) {
                ScissorFunction.pop();
            }
            if (!wasBuilding) {
                end();
            }
        }
    }

    @Override
    public boolean isBuilding() {
        return building;
    }

    @Override
    public void end() {
        if (!building) throw new RuntimeException("VanillaTextRenderer.end() called without calling begin()");

        try {
            flushDrawing();
        } finally {
            resetSession();
        }
    }

    private void resetSession() {
        scale = 2;
        building = false;
        drawing = false;
        featureSink = null;
    }

    private void discardDrawing() {
        if (drawing) textSubmits = new SubmitNodeStorage();
        drawing = false;
    }

    private void ensureDrawingStarted() {
        if (drawing) {
            return;
        }
        if (featureSink == null && !UiRenderDispatcher.isFlushingBatch()) {
            UiRenderDispatcher.flushBatch(
                    UiFlushReason.VANILLA_TEXT
            );
        }
        drawing = true;
    }

    private void flushDrawing() {
        if (!drawing) {
            return;
        }
        drawing = false;
        if (textSubmits.getSubmitsPerOrder().isEmpty()) return;
        SubmitNodeStorage submitted = textSubmits;
        textSubmits = new SubmitNodeStorage();
        if (featureSink != null) {
            var run = new VanillaFeatureGlyphRun(submitted, this::getFeatureDispatcher);
            try {
                featureSink.appendFeature(run);
            } catch (RuntimeException | Error failure) {
                run.close();
                throw failure;
            }
            return;
        }

        Runnable draw = () -> {
            var target = getInstance().gameRenderer.mainRenderTarget();
            FeatureTargetRenderer.render("combatant:vanilla-text", getFeatureDispatcher(), submitted,
                    target.getColorTextureView(), target.getDepthTextureView(), FeatureTargetRenderer.Selection.ALL);
        };
        if (RenderWarpStack.active() && UiDeferredScheduler.shouldDefer()) UiDeferredScheduler.deferAction(draw);
        else draw.run();
    }

    private FeatureRenderDispatcher getFeatureDispatcher() {
        if (featureDispatcher == null) {
            var mc = getInstance();
            featureDispatcher = new FeatureRenderDispatcher(
                    mc.gameRenderer.renderBuffers(),
                    mc.getModelManager(),
                    mc.getAtlasManager(),
                    mc.font,
                    mc.gameRenderer.gameRenderState()
            );
        }
        return featureDispatcher;
    }

    private static FormattedCharSequence unicodeSequence(String text) {
        String visual = needsBidirectionalLayout(text)
                ? getInstance().font.bidirectionalShaping(text)
                : text;
        return FormattedCharSequence.forward(visual, UNICODE_FALLBACK_STYLE);
    }

    static boolean needsBidirectionalLayout(String text) {
        if (text == null || text.isEmpty()) return false;
        if (getInstance().font.isBidirectional()) return true;
        return containsRightToLeftCodePoint(text);
    }

    static boolean containsRightToLeftCodePoint(String text) {
        if (text == null || text.isEmpty()) return false;
        for (int offset = 0; offset < text.length(); ) {
            int codePoint = text.codePointAt(offset);
            byte directionality = Character.getDirectionality(codePoint);
            if (directionality == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                    || directionality == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
                    || directionality == Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING
                    || directionality == Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE) {
                return true;
            }
            offset += Character.charCount(codePoint);
        }
        return false;
    }
}
