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

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import combatant.client.render.engine.color.RenderColor;
import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.pipeline.ui.UiTextPipelines;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.blend.UiBackdropBlendSpec;
import combatant.client.render.engine.renderer.ui.draw.UiBackdropRequest;
import combatant.client.render.engine.text.backend.TextPlacementMode;
import combatant.client.render.engine.uniform.MeshBuilder;
import combatant.client.render.helpers.ScissorFunction;
import combatant.client.util.logging.DebugLog;
import java.io.InputStream;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

public class CustomTextRenderer implements TextRenderer {
    public static final RenderColor SHADOW_COLOR = new RenderColor(0, 0, 0, 255);
    public final FontFace fontFace;
    private final MeshBuilder mesh = new MeshBuilder(UiTextPipelines.UI_TEXT);
    private final MeshBuilder outlineMesh = new MeshBuilder(UiTextPipelines.UI_TEXT_OUTLINE_FAST);
    private boolean outlineStarted;
    private final MeshBuilder liquidGlassMesh = new MeshBuilder(UiTextPipelines.UI_TEXT_MSDF_GLASS_FAST);
    private GlyphFont[] fonts;
    private int failedRasterSlots;
    private GlyphFont font;
    /** Source selected by scale/preference before per-run glyph coverage. */
    private GlyphFont baseFont;
    private int fontIndex;
    private GlyphMaskFont smallBitmapFont;
    private boolean smallBitmapUnavailable;
    private GlyphFont outlineFallbackFont;
    private boolean outlineFallbackUnavailable;
    private long fontsEpoch;
    private double requestedScale = 1.0;
    private TextBackendPreference backendPreference = TextBackendPreference.AUTO;

    private GlyphMeshSink glyphSink;
    private boolean building;
    private boolean scaleOnly;
    private boolean meshStarted;
    private boolean fastUiText;
    private double fontScale = 1;
    private double scale = 1;

    public CustomTextRenderer(FontFace fontFace) {
        this.fontFace = fontFace;

        this.fonts = createFonts();
    }

    private static double fadeAlphaAt(double x,
                                      double clipLeft,
                                      double clipRight,
                                      double fadeLeft,
                                      double fadeRight) {
        if (clipRight <= clipLeft) return 1.0;
        if (x <= clipLeft || x >= clipRight) return 0.0;

        double alpha = 1.0;
        if (fadeLeft > 0.0 && x < clipLeft + fadeLeft) {
            alpha = Math.min(alpha, (x - clipLeft) / fadeLeft);
        }
        if (fadeRight > 0.0 && x > clipRight - fadeRight) {
            alpha = Math.min(alpha, (clipRight - x) / fadeRight);
        }
        return clamp01(alpha);
    }

    private static int scaleArgbAlpha(int argb, double factor) {
        int a = (argb >>> 24) & 0xFF;
        int scaled = (int) Math.round(a * clamp01(factor));
        return (argb & 0x00FFFFFF) | ((scaled & 0xFF) << 24);
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }

    private GlyphFont[] createFonts() {
        boolean msdfEligible = fontFace.isAtlasOnly() || FontUtils.msdfResource(fontFace, "json") != null;
        if (msdfEligible) {
            FontDebugStats.noteMsdfAttempt(fontFace.info);
            GlyphFont[] msdf = MsdfFont.tryCreate(fontFace);
            if (msdf != null) {
                FontDebugStats.noteMsdfSuccess(fontFace.info);
                failedRasterSlots = 0;
                return msdf;
            }
            FontDebugStats.noteMsdfFallback(fontFace.info, MsdfFont.getLastError());
            if (fontFace.isAtlasOnly()) {
                throw new IllegalStateException(
                        "Atlas-only font has no usable MSDF atlas: " + fontFace.info
                                + " (" + MsdfFont.getLastError() + ")"
                );
            }
        }

        byte[] bytes;
        try (InputStream source = fontFace.toStream()) {
            bytes = FontUtils.readBytes(source);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not read font " + fontFace.info, exception);
        }
        GlyphFont[] result = new GlyphFont[FontRasterSelection.ATLAS_COUNT];
        result[0] = createBitmapFont(bytes, FontRasterSelection.atlasHeight(0));
        failedRasterSlots = 0;
        return result;
    }

    private static Font createBitmapFont(byte[] bytes, int height) {
        ByteBuffer buffer = MemoryUtil.memAlloc(bytes.length);
        try {
            buffer.put(bytes).flip();
            return new Font(buffer, height);
        } finally {
            MemoryUtil.memFree(buffer);
        }
    }

    private GlyphFont atlasFont(int index) {
        GlyphFont existing = fonts[index];
        if (existing != null) return existing;
        if (RenderSystem.isOnRenderThread() && fonts[0] instanceof Font bitmap && bitmap.isReady()
                && (failedRasterSlots & (1 << index)) == 0) {
            try {
                existing = bitmap.createRaster(FontRasterSelection.atlasHeight(index));
                fonts[index] = existing;
                fontsEpoch++;
                return existing;
            } catch (RuntimeException failure) {
                failedRasterSlots |= 1 << index;
                DebugLog.warnOnce("font-raster:" + fontFace.source() + ":" + index,
                        "Failed to create raster size %s for %s", FontRasterSelection.atlasHeight(index), fontFace, failure);
            }
        }
        // Measurement outside the render owner must not allocate a GPU texture.
        for (int distance = 1; distance < fonts.length; distance++) {
            int lower = index - distance;
            int upper = index + distance;
            if (lower >= 0 && fonts[lower] != null && fonts[lower].isReady()) return fonts[lower];
            if (upper < fonts.length && fonts[upper] != null && fonts[upper].isReady()) return fonts[upper];
        }
        return fonts[0];
    }

    private boolean rebuildFonts() {
        GlyphFont[] old = this.fonts;
        GlyphFont[] fresh;
        try {
            fresh = createFonts();
        } catch (Exception e) {
            return false;
        }

        this.fonts = fresh;
        fontsEpoch++;
        GlyphFont oldSmall = smallBitmapFont;
        smallBitmapFont = null;
        smallBitmapUnavailable = false;
        if (oldSmall != null) oldSmall.close();
        closeOutlineFallback();
        int index = Math.max(0, Math.min(fontIndex, fresh.length - 1));
        this.font = fresh[index] != null ? fresh[index] : fresh[0];
        this.baseFont = this.font;

        if (old != null) {
            for (GlyphFont f : old) {
                if (f != null) f.close();
            }
        }
        return true;
    }

    @Override
    public void setAlpha(double a) {
        mesh.alpha = a;
        outlineMesh.alpha = a;
    }

    @Override
    public void begin(double scale, boolean scaleOnly, boolean big) {
        begin(scale, scaleOnly, big, TextBackendPreference.AUTO);
    }

    @Override
    public void begin(double scale, boolean scaleOnly, boolean big, TextBackendPreference preference) {
        if (building) throw new RuntimeException("CustomTextRenderer.begin() called twice");
        this.scaleOnly = scaleOnly;
        this.meshStarted = false;
        this.backendPreference = preference != null ? preference : TextBackendPreference.AUTO;
        selectGlyphFont(scale, big);
        this.building = true;
    }

    @Override
    public void beginGlyphs(double scale, boolean scaleOnly, boolean big,
                            TextBackendPreference preference, GlyphMeshSink sink) {
        java.util.Objects.requireNonNull(sink, "sink");
        begin(scale, scaleOnly, big, preference);
        glyphSink = sink;
    }

    private void submitOrdinaryGlyphs(String label, GlyphFont source, MeshBuilder geometry,
                                      RenderPipeline pipeline, TextPlacementMode placement) {
        if (glyphSink != null) glyphSink.append(label, source, geometry, pipeline, placement);
        else TextRenderSystem.submitGlyphMesh(label, source, geometry, pipeline, placement);
    }

    GlyphSelection selectGlyphFont(double requestedScale, boolean big) {
        if (!building && RenderSystem.isOnRenderThread() && !fonts[0].isReady()) rebuildFonts();
        this.requestedScale = requestedScale;
        this.fontIndex = resolveFontIndex(requestedScale, big, true);
        this.font = null;
        if (RenderSystem.isOnRenderThread() && !fontFace.isAtlasOnly() && FontRasterSelection.supportsPixelMasks() && !RenderWarpStack.active()
                && backendPreference != TextBackendPreference.MSDF
                && (backendPreference == TextBackendPreference.BITMAP_ATLAS
                    || FontRasterSelection.preferSmallBitmap(requestedScale,
                        FontRasterSelection.activePixelDensity(), big, RenderWarpStack.active()))) {
            GlyphFont bitmap = smallBitmapFont();
            if (bitmap != null && bitmap.isReady()) this.font = bitmap;
        }
        if (font == null) font = atlasFont(fontIndex);
        baseFont = font;
        this.fontScale = font.height() / 27.0;
        this.scale = 1 + (requestedScale - fontScale) / fontScale;
        double glyphScale = this.scale / 1.5;
        return new GlyphSelection(font, glyphScale, fontScale * glyphScale);
    }

    /**
     * One font per draw run; a missing MSDF glyph ID is rendered through the
     * same face's glyph-ID bitmap rasterizer when outlines exist. Physical-pixel
     * masks cannot be used for transformed geometry or world billboards.
     */
    private GlyphFont sourceFor(String text) {
        GlyphFont selected = building && baseFont != null ? baseFont : fonts[0];
        if (text == null || text.isEmpty()) return selected;
        if (selected instanceof GlyphMaskFont) {
            if (RenderSystem.isOnRenderThread() && FontRasterSelection.supportsPixelMasks()
                    && !RenderWarpStack.active() && selected.canShape(text)) {
                return selected;
            }
            return atlasSourceFor(atlasFont(building ? fontIndex : 0), text, false);
        }
        return atlasSourceFor(selected, text, FontRasterSelection.supportsPixelMasks() && !RenderWarpStack.active());
    }

    private GlyphFont atlasSourceFor(GlyphFont selected, String text, boolean allowMasks) {
        if (!selected.isMsdf() || covers(selected, text) || fontFace.isAtlasOnly()
                || !RenderSystem.isOnRenderThread()) return selected;
        if (allowMasks) {
            GlyphFont bitmap = smallBitmapFont();
            if (bitmap != null && bitmap.canShape(text)) return bitmap;
        }
        GlyphFont outlines = outlineFallback(text);
        return covers(outlines, text) ? outlines : selected;
    }

    private GlyphFont outlineFallback(String text) {
        if (outlineFallbackFont != null) return outlineFallbackFont;
        if (outlineFallbackUnavailable || !Fonts.outlinesMayCover(fontFace, text)) return null;
        try (InputStream stream = fontFace.toStream()) {
            if (stream == null) {
                outlineFallbackUnavailable = true;
                return null;
            }
            byte[] bytes = FontUtils.readBytes(stream);
            ByteBuffer buffer = MemoryUtil.memAlloc(bytes.length);
            try {
                buffer.put(bytes).flip();
                OpenTypeShaper shared = fonts[0] instanceof MsdfFont msdf ? msdf.outlineShaper() : null;
                outlineFallbackFont = new Font(buffer, 54, shared);
                return outlineFallbackFont;
            } finally {
                MemoryUtil.memFree(buffer);
            }
        } catch (Exception failure) {
            outlineFallbackUnavailable = true;
            return null;
        }
    }

    private void closeOutlineFallback() {
        if (outlineFallbackFont != null) outlineFallbackFont.close();
        outlineFallbackFont = null;
        outlineFallbackUnavailable = false;
    }

    boolean canRenderText(String text) {
        if (fonts == null || text == null) return false;
        GlyphFont source = preparedSourceFor(text, 0, 0, false);
        return source instanceof GlyphMaskFont || covers(source, text);
    }

    static boolean covers(GlyphFont source, String text) {
        if (source == null || !source.isReady()) return false;
        if (source.canShape(text)) return true;
        if (VanillaTextRenderer.containsRightToLeftCodePoint(text)
                || RuntimeTextLayout.mayContainMultiCodepointGraphemes(text, text.length())) return false;
        for (int offset = 0; offset < text.length(); ) {
            int cp = text.codePointAt(offset);
            if (!source.hasGlyph(cp)) return false;
            offset += Character.charCount(cp);
        }
        return true;
    }

    private GlyphFont preparedSourceFor(String text, double x, double y, boolean shadow) {
        GlyphFont selected = sourceFor(text);
        if (selected instanceof GlyphMaskFont mask) {
            double glyphScale = (building ? requestedScale : 1.0) / 1.5;
            if (!RenderSystem.isOnRenderThread()
                    || !mask.prepare(text, x, y, glyphScale, shadow, glyphScale)) {
                return atlasSourceFor(atlasFont(building ? fontIndex : 0), text, false);
            }
        }
        return selected;
    }

    private void prepareTextSource(String text, double x, double y, boolean shadow) {
        GlyphFont next = preparedSourceFor(text, x, y, shadow);
        if (next == font) return;
        flushActiveMesh();
        font = next;
        fontScale = font.height() / 27.0;
        scale = requestedScale / fontScale;
    }

    private GlyphMaskFont smallBitmapFont() {
        if (smallBitmapFont != null) return smallBitmapFont;
        if (smallBitmapUnavailable) return null;
        if (fontFace.isAtlasOnly()) {
            smallBitmapUnavailable = true;
            return null;
        }
        try {
            GlyphFont reference = fonts[0];
            OpenTypeShaper shaper = reference instanceof Font bitmap ? bitmap.outlineShaper()
                    : reference instanceof MsdfFont msdf ? msdf.outlineShaper() : null;
            if (shaper == null) {
                smallBitmapUnavailable = true;
                return null;
            }
            smallBitmapFont = new GlyphMaskFont(shaper, reference);
            return smallBitmapFont;
        } catch (Exception exception) {
            smallBitmapUnavailable = true;
            return null; // Atlas-only/missing TrueType must never disable MSDF.
        }
    }

    /**
     * Glass glyphs must use the RGB distance-field atlas, even while an active UI
     * run is using its smaller R8 bitmap. Never change {@link #font} here: the
     * ordinary mesh may already contain vertices from that bitmap atlas, and
     * later plain text in the same begin/end block still needs the same source.
     */
    private GlyphFont liquidGlassFont() {
        GlyphFont atlasFont = fonts[fontIndex];
        return atlasFont != null && atlasFont.isMsdf() && atlasFont.isReady() && !RenderWarpStack.active()
                ? atlasFont : null;
    }

    private double liquidGlassGlyphScale(GlyphFont atlasFont) {
        // Compute the geometry scale from the actual MSDF nominal size, not
        // from the selected bitmap's nominal size.
        return requestedScale / (atlasFont.height() / 27.0) / 1.5;
    }

    /**
     * Resolve metrics/font for direct world text without mutating the renderer's active UI scale.
     * WorldTextRenderer uses this outside begin()/end(); leaking its requested scale into the
     * shared renderer made later HUD getWidth()/getHeight() calls depend on 3D render order.
     */
    GlyphSelection prepareGlyphFont(double requestedScale, boolean big) {
        int index = resolveFontIndex(requestedScale, big, false);
        GlyphFont selected = atlasFont(index);
        if (!selected.isReady() && !building && RenderSystem.isOnRenderThread() && rebuildFonts()) {
            index = resolveFontIndex(requestedScale, big, false);
            selected = atlasFont(index);
        }

        return glyphSelection(selected, requestedScale);
    }

    GlyphSelection worldGlyphSelection(GlyphSelection base, String text, double requestedScale) {
        GlyphFont selected = atlasSourceFor(base.font(), text, false);
        return selected == base.font() ? base : glyphSelection(selected, requestedScale);
    }

    private static GlyphSelection glyphSelection(GlyphFont selected, double requestedScale) {
        double selectedFontScale = selected.height() / 27.0;
        double glyphScale = requestedScale / selectedFontScale / 1.5;
        return new GlyphSelection(selected, glyphScale, selectedFontScale * glyphScale);
    }

    private int resolveFontIndex(double requestedScale, boolean big, boolean screenSpace) {
        // A logical HUD pixel is not necessarily a framebuffer pixel. Select the source
        // raster using the actual projection density, but keep metrics and geometry in
        // logical units. World billboards use their own scale and never inherit UI DPI.
        if (!screenSpace) {
            if (big) return fonts.length - 1;
            double scaleA = Math.floor(requestedScale * 10) / 10;
            int index = scaleA >= 3.0 ? 4 : scaleA >= 2.5 ? 3
                    : scaleA >= 2.0 ? 2 : scaleA >= 1.5 ? 1 : 0;
            return Math.min(index, fonts.length - 1);
        }
        return FontRasterSelection.selectAtlas(requestedScale,
                FontRasterSelection.activePixelDensity(), big);
    }

    @Override
    public double getWidth(String text, int length, boolean shadow) {
        if (text == null || text.isEmpty()) return 0;
        int end = RuntimeTextLayout.safeUtf16End(text, length);
        if (end == 0) return 0;
        String prefix = text.substring(0, end);
        GlyphFont activeFont = preparedSourceFor(prefix, 0, 0, shadow);
        double nominalScale = activeFont.height() / 27.0;
        double glyphScale = (building ? requestedScale : 1.0) / nominalScale / 1.5;
        return activeFont.getWidth(prefix, prefix.length()) * glyphScale
                + (shadow ? (building ? requestedScale : 1.0) / 1.5 : 0.0);
    }

    @Override
    public RuntimeTextLayout.CaretLayout caretLayout(String text) {
        if (text.isEmpty()) return TextRenderer.super.caretLayout(text);
        GlyphFont source = preparedSourceFor(text, 0, 0, false);
        double glyphScale = (building ? requestedScale : 1.0) / (source.height() / 27.0) / 1.5;
        return source.caretLayout(text, glyphScale);
    }

    @Override
    public double getHeight(boolean shadow) {
        return (28 + (shadow ? 1 : 0)) * (building ? requestedScale : 1.0) / 1.5;
    }

    @Override
    public boolean hasGlyph(int codePoint) {
        if (!Character.isValidCodePoint(codePoint)) return false;
        return fonts != null && canRenderText(new String(Character.toChars(codePoint)));
    }

    @Override
    public double render(String text, double x, double y, RenderColor color, boolean shadow) {
        if (shadow) {
            return renderGlyphEffectQuadGradient(text, x, y,
                    (index, cp, x0, y0, x1, y1, colors) -> java.util.Arrays.fill(colors, color.argb()),
                    -1.0f, -(SHADOW_COLOR.a / 255.0f));
        }
        boolean wasBuilding = building;
        if (!wasBuilding) begin();
        prepareTextSource(text, x, y, false);
        ensureMeshStarted();
        double width = font.render(mesh, text, x, y, color, scale / 1.5);
        if (!wasBuilding) end();
        return width;
    }

    /**
     * Synchronous owner-local single-face editor draw. Selects a stable atlas source once,
     * then uses the same source and private shaping session for carets and foreground glyphs.
     * Carets and line height are logical units; the one-shot glyph callback accepts render-space
     * coordinates. False denotes a declined or unsupported run, never an approximate fallback.
     */
    public boolean paintEditorLine(String text, float logicalFontSize, float renderScale, EditorLinePainter painter) {
        java.util.Objects.requireNonNull(text);
        java.util.Objects.requireNonNull(painter);
        float renderedSize = logicalFontSize * renderScale;
        if (!RenderSystem.isOnRenderThread() || building || RenderWarpStack.active()
                || !Float.isFinite(renderScale) || renderScale <= 0f
                || !Float.isFinite(renderedSize) || renderedSize <= 0f) return false;
        return TextCacheScope.withoutSharedCaches(() -> {
            // The first native editor path cannot map rewritten display text or split font runs.
            if (!text.equals(RuntimeTextLayout.singleLine(text)) || text.indexOf('\u200d') >= 0
                    || !text.equals(combatant.client.features.module.modules.misc.NameProtect.applyMeasure(text))
                    || !text.equals(combatant.client.features.module.modules.misc.NameProtect.applyDisplay(text))) return false;
            double previousAlpha = mesh.alpha;
            double previousOutlineAlpha = outlineMesh.alpha;
            // Phase-dependent mask preparation at a second origin cannot guarantee source parity.
            // MSDF preference keeps the stable atlas route, including the physical bitmap fallback.
            begin(TextSizing.scaleForSize(renderedSize), false, false, TextBackendPreference.MSDF);
            try {
                GlyphFont source = atlasSourceFor(baseFont, text, false);
                if (!(source instanceof Font || source instanceof MsdfFont) || !source.isReady()
                        || source.atlasPage() == null || !source.atlasPage().isLive()
                        || (!text.isEmpty() && !source.canShape(text))) return false;
                font = source;
                fontScale = source.height() / 27.0;
                scale = requestedScale / fontScale;
                double paintScale = scale / 1.5;
                var carets = text.isEmpty() ? new RuntimeTextLayout.CaretBuilder(text).build()
                        : source.caretLayout(text, paintScale / renderScale);
                float glyphHeight = (float) (getHeight(false) / renderScale);
                if (!Float.isFinite(carets.width()) || carets.width() < 0f
                        || !Float.isFinite(glyphHeight) || glyphHeight <= 0f) return false;

                mesh.alpha = 1.0;
                outlineMesh.alpha = 1.0;
                Thread owner = Thread.currentThread();
                long generation = Fonts.generation();
                boolean[] gate = {true, false}; // open, consumed
                boolean painted;
                try {
                    painted = painter.paint(carets, glyphHeight, (x, y, color) -> {
                        if (Thread.currentThread() != owner || !gate[0] || gate[1])
                            throw new IllegalStateException("Editor glyph draw is not an active one-shot callback");
                        if (Fonts.generation() != generation || font != source || !source.isReady()
                                || source.atlasPage() == null || !source.atlasPage().isLive())
                            throw new IllegalStateException("Editor glyph source changed during layout");
                        if (!Float.isFinite(x) || !Float.isFinite(y))
                            throw new IllegalArgumentException("Invalid editor glyph origin");
                        gate[1] = true;
                        if (text.isEmpty() || (color >>> 24) == 0) return;
                        ensureMeshStarted();
                        try {
                            source.render(mesh, text, x, y, new RenderColor(color), paintScale);
                        } catch (RuntimeException | Error failure) {
                            // Do not submit a partly written glyph mesh from end() after a failed producer.
                            if (mesh.isBuilding()) mesh.close();
                            meshStarted = false;
                            throw failure;
                        }
                        flushActiveMesh(); // Foreground must precede composition underline and caret.
                    });
                } finally {
                    gate[0] = false;
                }
                if (painted != gate[1]) throw new IllegalStateException("Editor painter did not honor draw admission");
                return painted;
            } finally {
                try { end(); }
                finally {
                    mesh.alpha = previousAlpha;
                    outlineMesh.alpha = previousOutlineAlpha;
                }
            }
        });
    }

    /** The caller publishes the exact caret layout, submits decorations and consumes draw once. */
    @FunctionalInterface
    public interface EditorLinePainter {
        boolean paint(RuntimeTextLayout.CaretLayout carets, float logicalGlyphHeight, EditorGlyphDraw draw);
    }

    @FunctionalInterface
    public interface EditorGlyphDraw {
        void paint(float renderX, float renderY, int argb);
    }

    @Override
    public double renderGlow(String text, double x, double y, RenderColor color, float radius, float strength) {
        if (text == null || text.isEmpty()) return x;
        if (!Float.isFinite(radius) || radius <= 0.0f || !Float.isFinite(strength)
                || strength <= 0.001f || color.a <= 0) return x + getWidth(text, false);
        if (RenderWarpStack.active() || !supportsFastGlyphEffects()) {
            return TextRenderer.super.renderGlow(text, x, y, color, radius, strength);
        }
        return renderGlyphEffectQuadGradient(text, x, y,
                (index, cp, x0, y0, x1, y1, colors) -> java.util.Arrays.fill(colors, color.argb()),
                radius, Math.min(1.0f, strength), true);
    }

    private static boolean supportsFastGlyphEffects() {
        ViewportContext.ProjectionMode projection = ViewportContext.activeMode();
        return projection == ViewportContext.ProjectionMode.LOGICAL
                || projection == ViewportContext.ProjectionMode.SCALED;
    }

    @Override
    public double renderOutlined(String text, double x, double y, RenderColor color, float radius, float opacity) {
        return renderOutlinedQuadGradient(text, x, y,
                (index, cp, x0, y0, x1, y1, colors) -> java.util.Arrays.fill(colors, color.argb()), radius, opacity);
    }

    @Override
    public double renderOutlinedQuadGradient(String text, double x, double y, Font.GlyphQuadGradient gradient,
                                             float radius, float opacity) {
        if (!Float.isFinite(radius) || radius <= 0.0f || !Float.isFinite(opacity) || opacity <= 0.0f) {
            return renderQuadGradient(text, x, y, gradient, false);
        }
        return renderGlyphEffectQuadGradient(text, x, y, gradient, radius, Math.min(1.0f, opacity));
    }

    private double renderGlyphEffectQuadGradient(String text, double x, double y,
                                                  Font.GlyphQuadGradient gradient,
                                                  float radius, float signedOpacity) {
        return renderGlyphEffectQuadGradient(text, x, y, gradient, radius, signedOpacity, false);
    }

    private double renderGlyphEffectQuadGradient(String text, double x, double y,
                                                  Font.GlyphQuadGradient gradient,
                                                  float radius, float signedOpacity, boolean glow) {
        if (text == null || text.isEmpty() || gradient == null) return x;
        if (!supportsFastGlyphEffects()) {
            // The effect pipeline accepts only logical or scaled UI coordinates.
            boolean implicitBegin = !building;
            if (implicitBegin) begin();
            prepareTextSource(text, x, y, signedOpacity < 0.0f);
            ensureMeshStarted();
            if (signedOpacity < 0.0f) {
                int originalAlpha = SHADOW_COLOR.a;
                SHADOW_COLOR.a = (int) (originalAlpha * mesh.alpha);
                double offset = fontScale * scale / 1.5;
                font.render(mesh, text, x + offset, y + offset, SHADOW_COLOR, scale / 1.5);
                SHADOW_COLOR.a = originalAlpha;
            }
            double width = font.renderQuadGradient(mesh, text, x, y, scale / 1.5, gradient);
            if (implicitBegin) end();
            return width;
        }
        boolean implicitBegin = !building;
        if (implicitBegin) begin();
        try {
            prepareTextSource(text, x, y, false);
            if (meshStarted) flushActiveMesh();
            if (!outlineStarted) {
                outlineMesh.begin();
                outlineStarted = true;
            }
            float effectRadius = radius < 0.0f ? (float) (fontScale * scale / 1.5)
                    : Float.isFinite(radius) ? Math.max(0.0f, radius) : 0.0f;
            // The existing effect vertex layout reserves z > 1 for glow-only coverage.
            float effectOpacity = glow ? 1.0f + signedOpacity : Float.isFinite(signedOpacity)
                    ? Math.copySign(Math.min(1.0f, Math.abs(signedOpacity)), signedOpacity) : 0.0f;
            float mode = font instanceof GlyphMaskFont ? -1 : font.isMsdf() ? font.getPxRange() : 0;
            int[] colors = new int[4];
            return font.emitGlyphs(text, x, y, scale / 1.5, new GlyphFont.GlyphConsumer() {
                @Override
                public void accept(double x0, double y0, double x1, double y1, float u0, float v0, float u1, float v1) {
                    accept(0, 0, x0, y0, x1, y1, u0, v0, u1, v1);
                }

                @Override
                public void accept(int index, int codePoint, double x0, double y0, double x1, double y1,
                                   float u0, float v0, float u1, float v1) {
                    if (x1 <= x0 || y1 <= y0) return;
                    gradient.colors(index, codePoint, x0, y0, x1, y1, colors);
                    float du = (float) ((u1 - u0) / (x1 - x0));
                    float dv = (float) ((v1 - v0) / (y1 - y0));
                    double padding = effectRadius + 1.0 / Math.max(1.0, FontRasterSelection.activePixelDensity());
                    outlineMesh.ensureCapacity(4, 6);
                    int a = outlineVertex(x0 - padding, y0 - padding, u0 - du * padding, v0 - dv * padding,
                            colors[0], u0, v0, u1, v1, du * effectRadius, dv * effectRadius, effectOpacity, mode);
                    int b = outlineVertex(x0 - padding, y1 + padding, u0 - du * padding, v1 + dv * padding,
                            colors[1], u0, v0, u1, v1, du * effectRadius, dv * effectRadius, effectOpacity, mode);
                    int c = outlineVertex(x1 + padding, y1 + padding, u1 + du * padding, v1 + dv * padding,
                            colors[2], u0, v0, u1, v1, du * effectRadius, dv * effectRadius, effectOpacity, mode);
                    int d = outlineVertex(x1 + padding, y0 - padding, u1 + du * padding, v0 - dv * padding,
                            colors[3], u0, v0, u1, v1, du * effectRadius, dv * effectRadius, effectOpacity, mode);
                    outlineMesh.quad(a, b, c, d);
                }
            });
        } finally {
            if (implicitBegin) end();
        }
    }

    private int outlineVertex(double x, double y, double u, double v, int color,
                              float u0, float v0, float u1, float v1,
                              float radiusU, float radiusV, float opacity, float mode) {
        return outlineMesh.vec2(x, y).raw2(u, v)
                .color((color >>> 16) & 255, (color >>> 8) & 255, color & 255, (color >>> 24) & 255)
                .vec4(Math.min(u0, u1), Math.min(v0, v1), Math.max(u0, u1), Math.max(v0, v1))
                .vec4(radiusU, radiusV, opacity, mode).next();
    }

    public double renderGradient(String text, double x, double y, Font.GlyphGradient gradient, boolean shadow) {
        if (shadow) {
            int[] pair = new int[2];
            return renderGlyphEffectQuadGradient(text, x, y, (index, cp, x0, y0, x1, y1, colors) -> {
                gradient.colors(index, cp, x0, pair);
                colors[0] = colors[1] = pair[0];
                colors[2] = colors[3] = pair[1];
            }, -1.0f, -(SHADOW_COLOR.a / 255.0f));
        }
        boolean wasBuilding = building;
        if (!wasBuilding) begin();
        prepareTextSource(text, x, y, false);
        ensureMeshStarted();
        double width = font.renderGradient(mesh, text, x, y, scale / 1.5, gradient);
        if (!wasBuilding) end();
        return width;
    }

    @Override
    public double renderQuadGradient(String text, double x, double y, Font.GlyphQuadGradient gradient, boolean shadow) {
        if (shadow) {
            return renderGlyphEffectQuadGradient(text, x, y, gradient,
                    -1.0f, -(SHADOW_COLOR.a / 255.0f));
        }
        boolean wasBuilding = building;
        if (!wasBuilding) begin();
        prepareTextSource(text, x, y, false);
        ensureMeshStarted();
        double width = font.renderQuadGradient(mesh, text, x, y, scale / 1.5, gradient);
        if (!wasBuilding) end();
        return width;
    }

    @Override
    public double renderLiquidGlassQuadGradient(String text,
                                                 double x,
                                                 double y,
                                                 Font.GlyphQuadGradient gradient,
                                                 double boundsX,
                                                 double boundsY,
                                                 double boundsWidth,
                                                 double boundsHeight) {
        return renderLiquidGlassQuadGradient(text, x, y, gradient, boundsX, boundsY, boundsWidth, boundsHeight, null);
    }

    @Override
    public double renderLiquidGlassQuadGradient(String text,
                                                 double x,
                                                 double y,
                                                 Font.GlyphQuadGradient gradient,
                                                 double boundsX,
                                                 double boundsY,
                                                 double boundsWidth,
                                                 double boundsHeight,
                                                 RenderPipeline pipelineOverride) {
        return renderLiquidGlassQuadGradient(text, x, y, gradient, boundsX, boundsY,
                boundsWidth, boundsHeight, pipelineOverride, null);
    }

    @Override
    public double renderLiquidGlassQuadGradient(String text,
                                                 double x,
                                                 double y,
                                                 Font.GlyphQuadGradient gradient,
                                                 double boundsX,
                                                 double boundsY,
                                                 double boundsWidth,
                                                 double boundsHeight,
                                                 RenderPipeline pipelineOverride,
                                                 UiBackdropRequest backdrop) {
        if (text == null || text.isEmpty() || gradient == null) return x;
        if (glyphSink != null) throw new UnsupportedOperationException("Prepared glyph session cannot capture backdrop text");
        boolean wasBuilding = building;
        if (!wasBuilding) begin();
        try {
            GlyphFont glassFont = liquidGlassFont();
            if (glassFont == null || !covers(glassFont, text)) {
                return renderQuadGradient(text, x, y, gradient, false);
            }

            // Preserve draw order: submit preceding ordinary glyphs before a
            // separately composited Liquid Glass draw, without changing their atlas.
            flushActiveMesh();
            if (liquidGlassMesh.isBuilding()) liquidGlassMesh.end();
            liquidGlassMesh.begin();
            double width = glassFont.renderQuadGradient(
                    liquidGlassMesh, text, x, y, liquidGlassGlyphScale(glassFont), gradient);
            liquidGlassMesh.end();

            TextRenderSystem.submitLiquidGlassGlyphMesh(
                    "Combatant UI Liquid Glass Text",
                    glassFont,
                    liquidGlassMesh,
                    pipelineOverride != null ? pipelineOverride : UiTextPipelines.UI_TEXT_MSDF_GLASS_FAST,
                    TextPlacementMode.UI,
                    boundsX,
                    boundsY,
                    boundsWidth,
                    boundsHeight,
                    backdrop
            );
            return width;
        } finally {
            if (!wasBuilding) end();
        }
    }

    @Override
    public double renderLiquidGlassBlendQuadGradient(String text,
                                                      double x,
                                                      double y,
                                                      Font.GlyphQuadGradient gradient,
                                                      double boundsX,
                                                      double boundsY,
                                                      double boundsWidth,
                                                      double boundsHeight,
                                                      UiBackdropBlendSpec blend,
                                                      UiBackdropRequest backdrop) {
        if (text == null || text.isEmpty() || gradient == null) return x;
        if (glyphSink != null) throw new UnsupportedOperationException("Prepared glyph session cannot capture backdrop text");
        boolean wasBuilding = building;
        if (!wasBuilding) begin();
        try {
            GlyphFont glassFont = liquidGlassFont();
            if (glassFont == null || !covers(glassFont, text)) {
                return renderQuadGradient(text, x, y, gradient, false);
            }

            flushActiveMesh();
            if (liquidGlassMesh.isBuilding()) liquidGlassMesh.end();
            liquidGlassMesh.begin();
            double width = glassFont.renderQuadGradient(
                    liquidGlassMesh, text, x, y, liquidGlassGlyphScale(glassFont), gradient);
            liquidGlassMesh.end();

            TextRenderSystem.submitLiquidGlassBlendGlyphMesh(
                    "Combatant UI Backdrop Blend Text",
                    glassFont,
                    liquidGlassMesh,
                    TextPlacementMode.UI,
                    boundsX,
                    boundsY,
                    boundsWidth,
                    boundsHeight,
                    blend,
                    backdrop
            );
            return width;
        } finally {
            if (!wasBuilding) end();
        }
    }

    public double renderHorizontalFade(String text,
                                       double x,
                                       double y,
                                       RenderColor color,
                                       double clipLeft,
                                       double clipRight,
                                       double fadeLeft,
                                       double fadeRight,
                                       boolean shadow) {
        boolean wasBuilding = building;
        if (!wasBuilding) begin();
        try {
            prepareTextSource(text, x, y, false);
            double glyphScale = scale / 1.5;
            Font.GlyphGradient gradient = horizontalFadeGradient(
                    color, clipLeft, clipRight, fadeLeft, fadeRight, glyphScale);
            if (shadow) {
                int[] pair = new int[2];
                return renderGlyphEffectQuadGradient(text, x, y,
                        (index, cp, x0, y0, x1, y1, colors) -> {
                            gradient.colors(index, cp, x0, pair);
                            colors[0] = colors[1] = pair[0];
                            colors[2] = colors[3] = pair[1];
                        }, -1.0f, -(SHADOW_COLOR.a / 255.0f));
            }
            ensureMeshStarted();
            return font.renderGradient(mesh, text, x, y, glyphScale, gradient);
        } finally {
            if (!wasBuilding) end();
        }
    }

    public double renderHorizontalFadeClipped(String text,
                                              double x,
                                              double y,
                                              RenderColor color,
                                              double clipLeft,
                                              double clipRight,
                                              double fadeLeft,
                                              double fadeRight,
                                              boolean shadow) {
        boolean wasBuilding = building;
        if (!wasBuilding) begin();

        boolean clipped = false;
        double width;
        try {
            double clipWidth = Math.max(0.0, clipRight - clipLeft);
            double clipHeight = Math.max(0.0, getHeight(shadow));
            clipped = ScissorFunction.pushRaw(
                    (float) clipLeft,
                    (float) y,
                    (float) clipWidth,
                    (float) clipHeight
            );
            width = renderHorizontalFade(text, x, y, color, clipLeft, clipRight, fadeLeft, fadeRight, shadow);
        } finally {
            if (clipped) {
                ScissorFunction.pop();
            }
            if (!wasBuilding) {
                end();
            }
        }
        return width;
    }

    private Font.GlyphGradient horizontalFadeGradient(RenderColor color,
                                                      double clipLeft,
                                                      double clipRight,
                                                      double fadeLeft,
                                                      double fadeRight,
                                                      double glyphScale) {
        int argb = ((color.a & 0xFF) << 24)
                | ((color.r & 0xFF) << 16)
                | ((color.g & 0xFF) << 8)
                | (color.b & 0xFF);
        double leftFade = Math.max(0.0, fadeLeft);
        double rightFade = Math.max(0.0, fadeRight);

        return (index, cp, glyphX, out) -> {
            double glyphAdvance = glyphAdvance(cp) * glyphScale;
            double leftAlpha = fadeAlphaAt(glyphX, clipLeft, clipRight, leftFade, rightFade);
            double rightAlpha = fadeAlphaAt(glyphX + glyphAdvance, clipLeft, clipRight, leftFade, rightFade);
            out[0] = scaleArgbAlpha(argb, leftAlpha);
            out[1] = scaleArgbAlpha(argb, rightAlpha);
        };
    }

    private double glyphAdvance(int codePoint) {
        String glyph = new String(Character.toChars(codePoint));
        return font.getWidth(glyph, glyph.length());
    }

    @Override
    public boolean isBuilding() {
        return building;
    }

    @Override
    public void end() {
        if (!building) throw new RuntimeException("CustomTextRenderer.end() called without calling begin()");

        try {
            flushActiveMesh();
        } finally {
            // A failed producer/consumer cannot leave an unfinished CPU mesh in the next session.
            if (mesh.isBuilding()) mesh.close();
            if (outlineMesh.isBuilding()) outlineMesh.close();
            glyphSink = null;
            building = false;
            scaleOnly = false;
            meshStarted = false;
            outlineStarted = false;
            fastUiText = false;
            backendPreference = TextBackendPreference.AUTO;
            scale = 1;
        }
    }

    /**
     * Finish only the current ordinary glyph run. A glass pass may appear
     * between two ordinary runs inside one begin/end pair; both ordinary runs
     * must retain their original font, texture and pipeline.
     */
    private void flushActiveMesh() {
        flushOutlineMesh();
        if (!meshStarted) return;
        mesh.end();
        meshStarted = false;
        GlyphFont drawnFont = font;
        if (drawnFont.isReady()) {
            submitOrdinaryGlyphs(
                    "Combatant UI Text",
                    drawnFont,
                    mesh,
                    drawnFont instanceof GlyphMaskFont
                            ? (fastUiText ? UiTextPipelines.UI_TEXT_MASK_FAST : UiTextPipelines.UI_TEXT_MASK)
                            : (fastUiText
                                ? (drawnFont.isMsdf() ? UiTextPipelines.UI_TEXT_MSDF_FAST : UiTextPipelines.UI_TEXT_FAST)
                                : (drawnFont.isMsdf() ? UiTextPipelines.UI_TEXT_MSDF : UiTextPipelines.UI_TEXT)),
                    TextPlacementMode.UI
            );
        } else {
            // Do not submit old UVs against a newly created texture when a
            // resource reload invalidated the atlas midway through a frame.
            if (glyphSink != null) throw new IllegalStateException("Prepared glyph atlas became unavailable");
            rebuildFonts();
        }
        meshStarted = false;
        fastUiText = false;
    }

    private void flushOutlineMesh() {
        if (!outlineStarted) return;
        outlineMesh.end();
        outlineStarted = false;
        if (font.isReady()) {
            submitOrdinaryGlyphs("Combatant UI Text Outline", font, outlineMesh,
                    UiTextPipelines.UI_TEXT_OUTLINE_FAST, TextPlacementMode.UI);
        } else if (glyphSink != null) {
            throw new IllegalStateException("Prepared outline atlas became unavailable");
        }
    }

    /** Preallocates the text mesh so the first glyph draw does not allocate native buffers. */
    public void prewarmBuffers() {
        mesh.prewarmDefaultCapacity();
        liquidGlassMesh.reserve(256, 384);
    }

    private void ensureMeshStarted() {
        flushOutlineMesh();
        if (meshStarted) {
            return;
        }
        // Do not flush UI renderer here. UI text is enqueued as an ordered UI renderer batch entry
        // by TextRenderSystem.submitGlyphMesh(...). Only adjacent compatible text runs may merge;
        // text order relative to shapes/items is preserved. Non-UI/world text still submits immediately.
        if (!mesh.isBuilding()) {
            mesh.begin();
        }
        ViewportContext.ProjectionMode projection = ViewportContext.activeMode();
        fastUiText = !RenderWarpStack.active()
                && (projection == ViewportContext.ProjectionMode.LOGICAL
                || projection == ViewportContext.ProjectionMode.SCALED);
        meshStarted = true;
        scaleOnly = false;
    }

    public void destroy() {
        mesh.close();
        outlineMesh.close();
        liquidGlassMesh.close();
        GlyphFont[] current = this.fonts;
        this.fonts = null;
        if (current != null) {
            for (GlyphFont f : current) {
                if (f != null) f.close();
            }
        }
        if (smallBitmapFont != null) {
            smallBitmapFont.close();
            smallBitmapFont = null;
        }
        closeOutlineFallback();
    }

    /**
     * Identifies every font-resource input of width measurement: the font set (rebuild epoch),
     * per-atlas readiness and the lazily created small bitmap atlas. Equal tokens mean the same
     * fonts in the same readiness state, so cached widths stay valid.
     */
    long measureStateToken() {
        long bits = smallBitmapFont == null ? (smallBitmapUnavailable ? 1 : 0)
                : (smallBitmapFont.isReady() && !smallBitmapFont.isSaturated() ? 3 : 2);
        GlyphFont[] current = fonts;
        if (current != null) {
            for (GlyphFont f : current) bits = (bits << 1) | (f != null && f.isReady() ? 1L : 0L);
        }
        bits = (bits << 2) | (outlineFallbackFont == null ? (outlineFallbackUnavailable ? 1 : 0)
                : outlineFallbackFont.isReady() ? 3 : 2);
        return (fontsEpoch << 24) | (bits & 0xFFFFFFL);
    }
    record GlyphSelection(GlyphFont font, double glyphScale, double shadowOffset) {
    }
}
