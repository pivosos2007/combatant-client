/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.draggable.impl;
import combatant.client.config.CommonSetting;

import combatant.client.render.engine.hud.HudRenderSpace;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.config.values.*;
import combatant.client.events.impl.RenderPrewarmCollectEvent;
import combatant.client.features.gui.hud.HudElementRegister;
import combatant.client.features.gui.hud.HudGlobalConfig;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.gui.hud.HudTextEffects;
import combatant.client.features.gui.hud.draggable.DraggableHudElement;
import combatant.client.features.gui.hud.draggable.DraggableHudElementRegistry;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.features.module.Modules;
import combatant.client.features.module.modules.misc.NameProtect;
import combatant.client.features.module.modules.visuals.NoRender;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBlurComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiGlowComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.TextGlyphFallback;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.VanillaTextRenderer;
import combatant.client.util.logging.ServerDumpUtil;
import combatant.client.util.screen.ClientScreen;
import combatant.client.util.text.LegacyTextUtil;
import combatant.client.util.text.TextRenderUtil;
import combatant.client.util.text.TextRenderUtil.Part;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.numbers.NumberFormat;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;

import static combatant.client.features.theme.Theme.theme;

@HudElementRegister(order = 110)
@HudPlacement(value = HudAnchor.BEFORE_CHAT, space = HudRenderSpace.UNSCALED_LOGICAL)
public final class Scoreboard extends DraggableHudElement {

    {
        defaultLayout(1721.69f, 158.0f);
    }


    private static final Comparator<PlayerScoreEntry> ENTRY_COMPARATOR = Comparator.comparingInt(PlayerScoreEntry::value)
            .reversed()
            .thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER);

    private static final float BASE_PAD_X = 6.0f;
    private static final float BASE_PAD_Y = 4.0f;
    private static final float BASE_ROW_GAP = 1.25f;
    private static final float BASE_SCORE_GAP = 5.0f;
    private static final float BASE_FOOTER_GAP = 5.0f;
    private static final float BASE_RADIUS = 4.0f;
    private static final float BASE_SOFTNESS = 0.7f;
    private static final float BASE_STROKE = 0.45f;
    private static final float CUSTOM_TITLE_SCALE = 0.78f;
    private static final float CUSTOM_TEXT_SCALE = 0.68f;
    private static final float BASE_TITLE_LINE_GAP = 1.0f;
    private static final float VISIBILITY_DURATION_SECONDS = 0.24f;
    private static final int MAX_ENTRIES = 15;
    private static final String COLOR_THEME = "Theme";
    private static final String COLOR_CUSTOM = "Custom";
    private static final String EFFECT_NONE = "None";
    private static final String EFFECT_BLUR = "Blur";
    private static final String PANEL_CHROME = "Chrome";
    private static final String FONT_VANILLA = "Vanilla";
    private static final String FONT_CUSTOM = "Custom";

    private final Minecraft mc = Minecraft.getInstance();
    private final HudGlobalConfig hud = HudGlobalConfig.get();

    @CommonSetting("hud_surface_material") private final ModeValue surfaceMaterial =
            mode("scoreboard_surface_material", HudMaterialChoice.DEFAULT, HudMaterialChoice.OPTIONS);
    private final ActionBind toggleBind =
            bind("toggle_bind", "Э", BindMode.PRESS);
    private final NumberValue<Double> scale =
            num("scoreboard_scale", 1.93, 0.5, 5.0);
    private final ModeValue fontMode =
            mode("scoreboard_font_mode", FONT_CUSTOM, new String[]{FONT_VANILLA, FONT_CUSTOM});
    private final ModeValue colorMode =
            mode("scoreboard_color_mode", "Theme", new String[]{COLOR_THEME, COLOR_CUSTOM});
    private final ModeValue panelStyle =
            visibleWhen(mode("scoreboard_panel_style", PANEL_CHROME, new String[]{PANEL_CHROME, HudRenderUtil.PANEL_STYLE_GRADIENT}), this::isThemeMode);
    private final NumberValue<Integer> themeGradientStrength =
            visibleWhen(num("scoreboard_theme_gradient_strength", 72, 0, 100), this::isGradientPanelStyle);
    private final ModeValue bgEffect =
            mode("scoreboard_bg_effect", "Blur", new String[]{EFFECT_NONE, EFFECT_BLUR});
    private final NumberValue<Integer> bgAlpha =
            visibleWhen(num("scoreboard_bg_alpha", 200, 0, 255), this::isThemeMode);
    private final NumberValue<Integer> blurAlpha =
            visibleWhen(num("scoreboard_blur_alpha", 159, 0, 255), this::hasEffect);
    private final RGBAColorValue bg =
            visibleWhen(color("scoreboard_bg", "#820A0A0A"), this::isCustomMode);
    private final RGBAColorValue bg2 =
            visibleWhen(color("scoreboard_bg_secondary", "#B8141414"), this::isCustomMode);
    private final BooleanValue strokeEnabled =
            bool("scoreboard_stroke_enabled", false);
    private final RGBColorValue stroke =
            visibleWhen(colorNoAlpha("scoreboard_stroke", "#4A4A4A"), () -> this.strokeEnabled.get() && isCustomMode());
    private final NumberValue<Integer> strokeAlpha =
            visibleWhen(num("scoreboard_stroke_alpha", 160, 0, 255), () -> this.strokeEnabled.get());
    private final BooleanValue strokeGradient =
            visibleWhen(bool("scoreboard_stroke_gradient", true), () -> this.strokeEnabled.get() && isThemeMode());
    private final BooleanValue shadowEnabled =
            bool("scoreboard_shadow_enabled", true);
    private final ModeValue shadowMode =
            visibleWhen(mode("scoreboard_shadow_mode", HudRenderUtil.SHADOW_MODE_BLACK, new String[]{HudRenderUtil.SHADOW_MODE_BLACK, HudRenderUtil.SHADOW_MODE_THEME}), () -> this.shadowEnabled.get() && isThemeMode());
    private final NumberValue<Integer> themeShadowStrength =
            visibleWhen(num("scoreboard_theme_shadow_strength", 100, 0, 100), this::isThemeShadow);
    private final NumberValue<Integer> shadowAlpha =
            visibleWhen(num("scoreboard_shadow_alpha", 38, 0, 255), () -> this.shadowEnabled.get());
    private final RGBColorValue titleColor =
            visibleWhen(colorNoAlpha("scoreboard_title_color", "#FFCC00"), this::isCustomMode);
    private final RGBColorValue labelColor =
            visibleWhen(colorNoAlpha("scoreboard_label_color", "#FFFFFF"), this::isCustomMode);
    private final RGBColorValue valueColor =
            visibleWhen(colorNoAlpha("scoreboard_value_color", "#FF4A4A"), this::isCustomMode);
    private final RGBColorValue footerColor =
            visibleWhen(colorNoAlpha("scoreboard_footer_color", "#FFD44A"), this::isCustomMode);
    private final BooleanValue redNumbers =
            bool("scoreboard_red_numbers", false);

    private final List<SidebarLine> previewLinesSample = List.of(
            new SidebarLine(Component.literal("Entry One"), Component.literal("12"), false),
            new SidebarLine(Component.literal("Entry Two"), Component.literal("34"), false),
            new SidebarLine(Component.literal("Entry Three"), Component.literal("56"), false),
            new SidebarLine(Component.literal("Entry Four"), Component.literal("78"), false),
            new SidebarLine(Component.literal("Entry Five"), Component.literal("90"), false),
            new SidebarLine(Component.literal("Entry Six"), Component.literal("12%"), false),
            new SidebarLine(Component.literal("Entry Seven"), Component.literal("3"), false),
            new SidebarLine(Component.literal("Footer Text"), Component.empty(), true)
    );

    private final List<VanillaTextTask> vanillaTextTasks = new ArrayList<>();

    private boolean toggleArmed = true;
    private boolean toggleInit = false;
    private int uiBgPrimary;
    private int uiBgSecondary;
    private int uiHeaderBg;
    private int uiStroke;
    private int uiTitleColor;
    private int uiLabelColor;
    private int uiValueColor;
    private int uiFooterColor;
    private float displayContentWidth = -1.0f;
    private float visibilityProgress;
    private Component cachedTitle = Component.literal("Scoreboard");
    private List<SidebarLine> cachedLines = List.of();
    private final TickSidebar sidebar = new TickSidebar();

    public Scoreboard() {
        super("scoreboard", "Scoreboard", "hud.draggable.scoreboard.description", false);
    }

    public static boolean shouldReplaceVanilla() {
        Scoreboard widget = DraggableHudElementRegistry.get(Scoreboard.class);
        return widget != null
                && !isHiddenByNoRender()
                && (widget.isEnabled() || widget.shouldRenderWhenDisabled());
    }

    @Override
    public boolean shouldRenderWhenDisabled() {
        return visibilityProgress > 0.001f;
    }

    private static float smoothWidth(float current, float target) {
        if (current < 0.0f) return target;
        if (target >= current) return target;
        float next = ScalarInterpolation.stepByRateIeee(current, target, FastFps.frameTiming().frameDeltaSeconds(), 12.0f);
        return ScalarInterpolation.snapWithinIeee(next, target, 0.25f);
    }

    private float updateVisibility(boolean visible) {
        float direction = visible ? 1.0f : -1.0f;
        float step = Math.min(0.1f, Math.max(0.0f, FastFps.frameTiming().frameDeltaSeconds()))
                / VISIBILITY_DURATION_SECONDS;
        visibilityProgress = ScalarInterpolation.clampUnitIeee(visibilityProgress + direction * step);
        return Easing.IN_OUT_CUBIC.applyClampedIeee(visibilityProgress);
    }

    private static boolean isHiddenByNoRender() {
        NoRender noRender = Modules.get(NoRender.class);
        return noRender != null && noRender.hideScoreboard();
    }

    private void queueVanillaLine(ScoreboardLayout.Line line, float x, float y, float scale, float alpha) {
        for (Part part : line.parts()) {
            Component component = vanillaComponent(part);
            vanillaTextTasks.add(new VanillaTextTask(component, x, y, scale,
                    HudRenderUtil.scaleAlpha(part.color(), alpha)));
            x += mc.font.width(component) * scale;
        }
    }

    private static Component vanillaComponent(Part part) {
        if (part == null) return Component.empty();
        return Component.literal(part.text()).withStyle(style -> style
                .withBold(part.bold())
                .withItalic(part.italic())
                .withUnderlined(part.underline())
                .withStrikethrough(part.strikethrough())
                .withObfuscated(part.obfuscated()));
    }

    private static List<List<Part>> splitStyledLines(Component text, int defaultColor) {
        List<List<Part>> lines = new ArrayList<>();
        List<Part> current = new ArrayList<>();
        lines.add(current);
        for (Part part : TextRenderUtil.flattenStyled(text, defaultColor)) {
            String value = part.text();
            int start = 0;
            while (true) {
                int newline = value.indexOf('\n', start);
                String segment = newline >= 0 ? value.substring(start, newline) : value.substring(start);
                if (!segment.isEmpty()) {
                    current.add(new Part(
                            segment,
                            part.color(),
                            part.bold(),
                            part.italic(),
                            part.underline(),
                            part.strikethrough(),
                            part.obfuscated()
                    ));
                }
                if (newline < 0) {
                    break;
                }
                current = new ArrayList<>();
                lines.add(current);
                start = newline + 1;
            }
        }
        return lines;
    }

    private static Component normalizeHeaderTitle(Component text) {
        if (text == null) {
            return Component.empty();
        }
        MutableComponent out = Component.empty();
        text.visitWithoutResult((style, value) -> {
            if (value != null && !value.isEmpty()) {
                out.append(Component.literal(normalizeHeaderGlyphs(value)).setStyle(style));
            }
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        return out;
    }

    private static String normalizeHeaderGlyphs(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            out.append(switch (ch) {
                case 'ᴀ' -> 'a';
                case 'ʙ' -> 'b';
                case 'ᴄ' -> 'c';
                case 'ᴅ' -> 'd';
                case 'ᴇ' -> 'e';
                case 'ꜰ' -> 'f';
                case 'ɢ' -> 'g';
                case 'ʜ' -> 'h';
                case 'ɪ' -> 'i';
                case 'ᴊ' -> 'j';
                case 'ᴋ' -> 'k';
                case 'ʟ' -> 'l';
                case 'ᴍ' -> 'm';
                case 'ɴ' -> 'n';
                case 'ᴏ' -> 'o';
                case 'ᴘ' -> 'p';
                case 'ǫ' -> 'q';
                case 'ʀ' -> 'r';
                case 'ꜱ' -> 's';
                case 'ᴛ' -> 't';
                case 'ᴜ' -> 'u';
                case 'ᴠ' -> 'v';
                case 'ᴡ' -> 'w';
                case 'x' -> 'x';
                case 'ʏ' -> 'y';
                case 'ᴢ' -> 'z';
                default -> ch;
            });
        }
        return out.toString();
    }

    private void drawLine(UiDrawContext renderer,
                          TextRenderer font,
                          ScoreboardLayout.Line line,
                          float x,
                          float y,
                          float scale,
                          float lineHeight,
                          float alpha,
                          boolean customFont) {
        if (!customFont) {
            queueVanillaLine(line, x, y, scale, alpha);
            return;
        }

        int index = 0;
        for (Part part : line.parts()) {
            TextRenderer partFont = styledRenderer(font, part);
            String text = part.obfuscated() ? obfuscate(part.text(), 0.0f, index) : part.text();
            float advance = renderTextRuns(renderer, partFont, scale, x, y, text, part.color(),
                    false, HudTextEffects.Effect.NONE, 1, 0.0f);
            renderDecorations(renderer, x, y, advance, lineHeight, part);
            x += advance;
            index++;
        }
    }

    private static List<Part> protectedParts(List<Part> parts) {
        return parts.stream()
                .map(part -> {
                    String text = NameProtect.applyDisplay(part.text());
                    return text.equals(part.text()) ? part : new Part(text, part.color(), part.bold(), part.italic(),
                            part.underline(), part.strikethrough(), part.obfuscated());
                })
                .toList();
    }

    private ScoreboardLayout.PartWidth textMeasure(TextRenderer renderer, float scale, boolean customFont) {
        return customFont
                ? (part, index) -> partWidth(renderer, part, scale, 0.0f, index)
                : (part, index) -> mc.font.width(vanillaComponent(part)) * scale;
    }

    private static TextRenderer styledRenderer(TextRenderer fallback, Part part) {
        if (fallback == null || fallback instanceof VanillaTextRenderer || part == null) {
            return fallback;
        }
        BuiltinFontCatalog face = part.bold()
                ? (part.italic() ? BuiltinFontCatalog.MONTSERRAT_BOLD_ITALIC : BuiltinFontCatalog.MONTSERRAT_BOLD)
                : (part.italic() ? BuiltinFontCatalog.MONTSERRAT_MEDIUM_ITALIC : BuiltinFontCatalog.MONTSERRAT_MEDIUM);
        TextRenderer renderer = face.renderer(fallback);
        return renderer != null ? renderer : fallback;
    }

    private static TextRenderer rendererForGlyph(TextRenderer preferred, int codePoint) {
        return TextGlyphFallback.rendererForGlyph(preferred, codePoint);
    }

    private static float rendererHeight(TextRenderer renderer, float scale) {
        if (renderer == null) return 0.0f;
        renderer.begin(scale, false, false);
        float height = (float) renderer.getHeight(false);
        renderer.end();
        return height;
    }

    private static float partWidth(TextRenderer fallback, Part part, float scale, float timeSec, int salt) {
        if (fallback == null || part == null || part.text().isEmpty()) return 0.0f;
        TextRenderer renderer = styledRenderer(fallback, part);
        String text = part.obfuscated() ? obfuscate(part.text(), timeSec, salt) : part.text();
        return measureTextRuns(renderer, scale, text);
    }

    private static float measureTextRuns(TextRenderer preferred, float scale, String text) {
        if (preferred == null || text == null || text.isEmpty()) return 0.0f;
        TextRenderer current = null;
        int runStart = 0;
        float width = 0.0f;
        float svgAdvance = svgGlyphSize(preferred, scale);
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            boolean svg = TextGlyphFallback.shouldUseVanillaSvg(preferred, cp);
            TextRenderer next = svg ? null : rendererForGlyph(preferred, cp);
            if (next != current) {
                if (current != null) width += measureRun(current, text.substring(runStart, i), scale);
                current = next;
                runStart = i;
            }
            if (svg) width += svgAdvance;
            i += Character.charCount(cp);
        }
        return current == null ? width : width + measureRun(current, text.substring(runStart), scale);
    }

    private static float measureRun(TextRenderer renderer, String text, float scale) {
        renderer.begin(scale, false, false);
        try {
            return (float) renderer.getWidth(text, false);
        } finally {
            renderer.end();
        }
    }

    private static float renderTextRuns(UiDrawContext shapeRenderer,
                                        TextRenderer preferred,
                                        float scale,
                                        float x,
                                        float y,
                                        String text,
                                        int color,
                                        boolean animated,
                                        HudTextEffects.Effect effect,
                                        int effectSpeed,
                                        float timeSec) {
        if (preferred == null || text == null || text.isEmpty()) return 0.0f;
        TextRenderer current = null;
        StringBuilder run = new StringBuilder();
        float cursorX = x;
        float runX = x;
        int glyphIndex = 0;
        float svgSize = svgGlyphSize(preferred, scale);
        float svgY = y + (rendererHeight(preferred, scale) - svgSize) * 0.5f;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (TextGlyphFallback.shouldUseVanillaSvg(preferred, cp)) {
                if (current != null && !run.isEmpty()) {
                    cursorX = flushTextRun(current, run.toString(), scale, runX, y, color, animated,
                            effect, effectSpeed, timeSec + glyphIndex * 0.12f);
                    run.setLength(0);
                }
                current = null;
                String svgName = TextGlyphFallback.vanillaSvgName(cp);
                if (shapeRenderer != null && svgName != null) {
                    CombatantRenderSystem.ui().drawContext().submit(UiSvgComponent.of(svgName, cursorX, svgY, svgSize, svgSize,
                            SvgRenderOptions.fromFile().withAlpha(((color >>> 24) & 0xFF) / 255.0f)));
                }
                cursorX += svgSize;
                runX = cursorX;
                i += Character.charCount(cp);
                glyphIndex++;
                continue;
            }
            TextRenderer next = rendererForGlyph(preferred, cp);
            if (current != null && next != current) {
                cursorX = flushTextRun(current, run.toString(), scale, runX, y, color, animated,
                        effect, effectSpeed, timeSec + glyphIndex * 0.12f);
                run.setLength(0);
                runX = cursorX;
            }
            if (next != current) {
                current = next;
            }
            run.appendCodePoint(cp);
            i += Character.charCount(cp);
            glyphIndex++;
        }
        if (current != null && !run.isEmpty()) {
            cursorX = flushTextRun(current, run.toString(), scale, runX, y, color, animated,
                    effect, effectSpeed, timeSec + glyphIndex * 0.12f);
        }
        return cursorX - x;
    }

    private static float svgGlyphSize(TextRenderer renderer, float scale) {
        return Math.max(1.0f, rendererHeight(renderer, scale)) * 0.92f;
    }

    private static float flushTextRun(TextRenderer renderer,
                                      String text,
                                      float scale,
                                      float x,
                                      float y,
                                      int color,
                                      boolean animated,
                                      HudTextEffects.Effect effect,
                                      int effectSpeed,
                                      float timeSec) {
        if (renderer == null || text == null || text.isEmpty()) return x;
        renderer.begin(scale, false, false);
        boolean rendered = animated && HudTextEffects.render(
                renderer,
                text,
                x,
                y,
                color,
                effect,
                effectSpeed,
                timeSec,
                true
        );
        if (!rendered) {
            renderer.render(text, x, y, new RenderColor(color), true);
        }
        float width = (float) renderer.getWidth(text, false);
        renderer.end();
        return x + width;
    }

    private static void renderDecorations(UiDrawContext renderer,
                                          float x,
                                          float y,
                                          float w,
                                          float lineHeight,
                                          Part part) {
        if (renderer == null || part == null || w <= 0.0f) return;
        if (!part.underline() && !part.strikethrough()) return;
        int color = part.color();
        float h = Math.max(0.65f, lineHeight * 0.055f);
        if (part.underline()) {
            CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(x, y + lineHeight * 0.88f, w, h, color));
        }
        if (part.strikethrough()) {
            CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(x, y + lineHeight * 0.54f, w, h, color));
        }
    }

    private static String obfuscate(String text, float timeSec, int salt) {
        if (text == null || text.isEmpty()) return "";
        final String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        int seed = Math.abs((int) (timeSec * 18.0f) * 31 + salt * 131);
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (Character.isWhitespace(ch)) {
                out.append(ch);
            } else {
                out.append(alphabet.charAt(Math.floorMod(seed + i * 17 + ch, alphabet.length())));
            }
        }
        return out.toString();
    }

    private static boolean isBlankText(Component text) {
        return text == null || text.getString().isBlank();
    }

    @Override
    public void collectRenderPrewarm(RenderPrewarmCollectEvent event) {
        super.collectRenderPrewarm(event);
        HudMaterialChoice.collectPrewarm(event, surfaceMaterial.get());
    }


    @Override
    public void applyDefaultPosition(int screenW, int screenH) {
        this.x = 16.0f;
        this.y = screenH * 0.5f - 96.0f;
    }

    @Override
    public boolean usesEngineRenderer() {
        return true;
    }

    @Override
    public void onTick() {
        sidebar.invalidate();
        if (!toggleInit) {
            if (mc == null || mc.getWindow() == null) {
                return;
            }
            initToggleState();
            toggleInit = true;
        }

        if (mc == null || mc.getWindow() == null) {
            return;
        }

        boolean pressed = ClientScreen.current() == null && toggleBind.isHeldAllowScreen();
        if (!pressed) {
            toggleArmed = true;
            return;
        }
        if (toggleArmed) {
            toggleNoRenderHidden();
            toggleArmed = false;
        }
    }

    @Override
    public void renderEngine(UiDrawContext renderer,
                             TextRenderer textRenderer,
                             GuiGraphicsExtractor ctx,
                             float tickDelta,
                             int screenW,
                             int screenH) {
        vanillaTextTasks.clear();
        boolean preview = DraggableHudElementRegistry.isForceVisible();
        if (mc == null) {
            width = 0.0f;
            height = 0.0f;
            return;
        }
        boolean allowed = preview || (isEnabled() && !isHiddenByNoRender());
        Objective objective = allowed ? resolveObjective() : null;
        List<SidebarLine> nextLines = sidebar.lines(objective);
        if (preview && nextLines.isEmpty()) nextLines = previewLinesSample;
        boolean targetVisible = !nextLines.isEmpty();
        float visibility = updateVisibility(targetVisible);

        if (targetVisible) {
            cachedTitle = resolveTitle(objective, preview);
            cachedLines = nextLines;
        }
        if (visibility <= 0.001f || cachedLines.isEmpty()) {
            width = 0.0f;
            height = 0.0f;
            return;
        }

        updatePalette();

        float baseScale = HudScale.scale(screenW, screenH) * scale.get().floatValue();
        float maxPanelWidth = Math.min(216.0f * baseScale, screenW * 0.4f);
        float padX = Math.min(BASE_PAD_X * baseScale, maxPanelWidth * 0.1f);
        float padY = BASE_PAD_Y * baseScale;
        float rowGap = BASE_ROW_GAP * baseScale;
        float footerGap = BASE_FOOTER_GAP * baseScale;
        float radius = BASE_RADIUS * baseScale;
        float contentLimit = maxPanelWidth - 2.0f * padX;
        float scoreGap = Math.min(BASE_SCORE_GAP * baseScale, contentLimit * 0.08f);
        boolean customFont = FONT_CUSTOM.equals(fontMode.get()) || mc.font == null;
        float titleScale = CUSTOM_TITLE_SCALE * baseScale;
        float textScale = CUSTOM_TEXT_SCALE * baseScale;
        TextRenderer fallback = textRenderer != null ? textRenderer : TextRenderer.get();
        TextRenderer titleRenderer = BuiltinFontCatalog.MONTSERRAT_BOLD_ITALIC.renderer(fallback);
        TextRenderer bodyRenderer = BuiltinFontCatalog.MONTSERRAT_MEDIUM.renderer(titleRenderer);
        if (titleRenderer == null || bodyRenderer == null) {
            width = 0.0f;
            height = 0.0f;
            return;
        }

        float titleH = rendererHeight(titleRenderer, titleScale);
        float textH = rendererHeight(bodyRenderer, textScale);
        if (!customFont) {
            titleScale = titleH / Math.max(1.0f, mc.font.lineHeight);
            textScale = textH / Math.max(1.0f, mc.font.lineHeight);
        }
        ScoreboardLayout.PartWidth measureTitle = textMeasure(titleRenderer, titleScale, customFont);
        ScoreboardLayout.PartWidth measureBody = textMeasure(bodyRenderer, textScale, customFont);
        Component title = customFont ? normalizeHeaderTitle(cachedTitle) : cachedTitle;
        float widestTitle = 0.0f;
        var titleLines = new ArrayList<ScoreboardLayout.Line>();
        for (List<Part> parts : splitStyledLines(title, uiTitleColor)) {
            ScoreboardLayout.Line line = ScoreboardLayout.fit(protectedParts(parts), contentLimit, measureTitle);
            titleLines.add(line);
            widestTitle = Math.max(widestTitle, line.width());
        }

        int footerStart = ScoreboardLayout.footerStart(cachedLines, SidebarLine::blankScore);
        boolean showValues = redNumbers.get();
        var values = new ArrayList<ScoreboardLayout.Line>(cachedLines.size());
        float widestValue = 0.0f;
        for (SidebarLine line : cachedLines) {
            List<Part> parts = showValues && !line.blankScore()
                    ? protectedParts(TextRenderUtil.flattenStyled(line.value(), uiValueColor))
                    : List.of();
            ScoreboardLayout.Line value = ScoreboardLayout.fit(parts, contentLimit * 0.3f, measureBody);
            values.add(value);
            widestValue = Math.max(widestValue, value.width());
        }
        float valueColumn = widestValue > 0.0f ? widestValue + scoreGap : 0.0f;

        float widest = widestTitle;
        var labels = new ArrayList<ScoreboardLayout.Line>(cachedLines.size());
        for (int i = 0; i < cachedLines.size(); i++) {
            boolean footer = i >= footerStart;
            int color = footer ? uiFooterColor : uiLabelColor;
            List<Part> parts = protectedParts(TextRenderUtil.flattenStyled(cachedLines.get(i).label(), color));
            float reserved = footer ? 0.0f : valueColumn;
            ScoreboardLayout.Line label = ScoreboardLayout.fit(parts, Math.max(0.0f, contentLimit - reserved), measureBody);
            labels.add(label);
            widest = Math.max(widest, label.width() + reserved);
        }

        displayContentWidth = Math.min(contentLimit, smoothWidth(displayContentWidth, widest));
        width = 2.0f * padX + displayContentWidth;
        float titleLineGap = BASE_TITLE_LINE_GAP * baseScale;
        float headerHeight = 2.0f * padY + titleLines.size() * titleH + (titleLines.size() - 1) * titleLineGap;
        float rowPitch = textH + rowGap;
        boolean hasFooter = footerStart < labels.size();
        height = headerHeight + 2.0f * padY + labels.size() * rowPitch - rowGap
                + (hasFooter ? footerGap : 0.0f);
        float drawY = y + (1.0f - visibility) * 5.0f * baseScale;
        double previousRendererAlpha = renderer.colorOpacity();
        renderer.colorOpacity(previousRendererAlpha * visibility);
        if (customFont) {
            titleRenderer.setAlpha(visibility);
            if (bodyRenderer != titleRenderer) bodyRenderer.setAlpha(visibility);
        }

        try {
            if (shadowEnabled.get()) {
                HudRenderUtil.drawHudShadow(renderer, x, drawY, width, height, radius, baseScale,
                        isThemeShadow(), shadowAlpha.get(), 1.0f, themeShadowStrength.get() / 100.0f);
            }

            if (isBlurEffect()) {
                drawBlur(x, drawY, width, height, radius, visibility);
            }
            drawBackground(renderer, x, drawY, width, height, radius, baseScale);
            drawHeader(renderer, x, drawY, width, headerHeight, radius);

            float contentX = x + padX;
            int accent = isThemeMode() ? theme().accent() : uiTitleColor;
            float accentWidth = width * 0.42f;
            float hairline = Math.max(0.5f, 0.65f * baseScale);
            renderer.submit(UiBoxComponent.roundedRect(x + (width - accentWidth) * 0.5f,
                    drawY, accentWidth, hairline, hairline * 0.5f, HudRenderUtil.setAlpha(accent, 190)));

            float titleY = drawY + padY;
            for (ScoreboardLayout.Line line : titleLines) {
                drawLine(renderer, titleRenderer, line, x + (width - line.width()) * 0.5f,
                        titleY, titleScale, titleH, visibility, customFont);
                titleY += titleH + titleLineGap;
            }

            float cursorY = drawY + headerHeight + padY;
            for (int i = 0; i < labels.size(); i++) {
                if (hasFooter && i == footerStart) {
                    float separatorY = cursorY + (footerGap - rowGap - hairline) * 0.5f;
                    renderer.submit(UiRectComponent.fill(contentX, separatorY, displayContentWidth,
                            hairline, HudRenderUtil.setAlpha(accent, 78)));
                    cursorY += footerGap;
                } else if (i < footerStart && i % 2 == 1) {
                    renderer.submit(UiBoxComponent.roundedRect(
                            x + padX * 0.5f, cursorY - rowGap * 0.5f, width - padX, rowPitch,
                            1.5f * baseScale, HudRenderUtil.setAlpha(uiTitleColor, 13)));
                }

                drawLine(renderer, bodyRenderer, labels.get(i), contentX,
                        cursorY, textScale, textH, visibility, customFont);
                ScoreboardLayout.Line value = values.get(i);
                drawLine(renderer, bodyRenderer, value, x + width - padX - value.width(),
                        cursorY, textScale, textH, visibility, customFont);
                cursorY += rowPitch;
            }
        } finally {
            if (customFont) {
                titleRenderer.setAlpha(1.0);
                if (bodyRenderer != titleRenderer) bodyRenderer.setAlpha(1.0);
            }
            renderer.colorOpacity(previousRendererAlpha);
        }
    }

    @Override
    public void renderNativeHudOverlay(GuiGraphicsExtractor ctx,
                                       int screenW,
                                       int screenH) {
        if (ctx == null || mc == null || mc.font == null || vanillaTextTasks.isEmpty()) return;
        float logicalToGui = ctx.guiWidth() / (float) Math.max(1, screenW);
        var pose = ctx.pose();
        try {
            for (VanillaTextTask task : vanillaTextTasks) {
                pose.pushMatrix();
                try {
                    pose.translate(task.x() * logicalToGui, task.y() * logicalToGui);
                    float taskScale = logicalToGui * task.scale();
                    pose.scale(taskScale, taskScale);
                    ctx.text(mc.font, task.component(), 0, 0, task.color(), true);
                } finally {
                    pose.popMatrix();
                }
            }
        } finally {
            vanillaTextTasks.clear();
        }
    }

    @Override
    public boolean supportsWidgetAnchoring() {
        return true;
    }

    private Objective resolveObjective() {
        if (mc == null || mc.level == null || mc.player == null) {
            return null;
        }

        net.minecraft.world.scores.Scoreboard scoreboard = mc.level.getScoreboard();
        Objective objective = null;
        PlayerTeam team = scoreboard.getPlayersTeam(mc.player.getScoreboardName());
        if (team != null) {
            DisplaySlot slot = team.getColor().map(net.minecraft.world.scores.TeamColor::displaySlot).orElse(null);
            if (slot != null) {
                objective = scoreboard.getDisplayObjective(slot);
            }
        }
        return objective != null ? objective : scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
    }

    private Component resolveTitle(Objective objective, boolean preview) {
        if (objective == null) {
            return preview ? Component.literal("Scoreboard") : Component.empty();
        }
        Component title = LegacyTextUtil.convertLegacyCodes(objective.getDisplayName());
        return isBlankText(title) ? Component.literal("Scoreboard") : title;
    }

    /** Server data is formatted once per client tick. Theme, fonts and animation remain per-frame. */
    static final class TickSidebar {
        private Objective source;
        private List<SidebarLine> lines = List.of();

        void invalidate() {
            source = null;
            lines = List.of();
        }

        List<SidebarLine> lines(Objective objective) {
            if (objective != source) {
                lines = objective == null ? List.of() : resolveLines(objective);
                source = objective;
            }
            return lines;
        }
    }

    private static List<SidebarLine> resolveLines(Objective objective) {
        net.minecraft.world.scores.Scoreboard scoreboard = objective.getScoreboard();
        NumberFormat numberFormat = objective.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT);
        List<SidebarLine> resolved = new ArrayList<>();
        List<PlayerScoreEntry> visibleEntries = scoreboard.listPlayerScores(objective)
                .stream()
                .filter(entry -> !entry.isHidden())
                .sorted(ENTRY_COMPARATOR)
                .limit(MAX_ENTRIES)
                .toList();

        visibleEntries.forEach(entry -> {
            PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
            Component label = LegacyTextUtil.convertLegacyCodes(PlayerTeam.formatNameForTeam(team, entry.ownerName()));
            Component value = LegacyTextUtil.convertLegacyCodes(entry.formatValue(numberFormat));
            if (isBlankText(label) && isBlankText(value)) {
                return;
            }
            resolved.add(new SidebarLine(label, value, isBlankText(value)));
        });

        if (combatant.client.util.logging.DebugLog.serverOnly()) {
            ServerDumpUtil.dumpScoreboardSidebar(
                    objective,
                    visibleEntries,
                    resolved.stream().map(line -> line.label().getString()).toList(),
                    resolved.stream().map(line -> line.value().getString()).toList()
            );
        }

        return resolved;
    }

    private void toggleNoRenderHidden() {
        NoRender noRender = Modules.get(NoRender.class);
        if (noRender == null) return;
        noRender.setHideScoreboardRaw(!noRender.hideScoreboardRaw());
    }

    private void initToggleState() {
        toggleArmed = true;
        if (mc != null && ClientScreen.current() == null && toggleBind.isHeldAllowScreen()) {
            toggleArmed = false;
        }
    }

    private void drawBlur(float x, float y, float w, float h, float radius, float visibility) {
        if (!hasEffect()) return;
        float quality = hud.getBlurRadius();
        float brightness = 1.0f;
        float alpha = blurAlpha.get() / 255f * ScalarInterpolation.clampUnitIeee(visibility);
        CombatantRenderSystem.ui().drawContext().submit(UiBlurComponent.blurRect(x, y, w, h, radius, quality, brightness, alpha, 0xFFFFFF));
    }

    private void updatePalette() {
        if (isThemeMode()) {
            int panelAlpha = bgAlpha.get();
            uiBgPrimary = HudRenderUtil.setAlpha(theme().windowBg(), panelAlpha);
            uiBgSecondary = HudRenderUtil.setAlpha(
                    HudRenderUtil.mixColor(theme().surface(), theme().windowHeader(), 0.35f),
                    panelAlpha
            );
            uiHeaderBg = HudRenderUtil.setAlpha(theme().windowHeader(), panelAlpha);
            if (isGradientPanelStyle()) {
                float strength = themeGradientStrength.get() / 100.0f;
                HudRenderUtil.ThemeGradient gradient = HudRenderUtil.themePanelGradient(255);
                uiBgPrimary = HudRenderUtil.gradientSurface(uiBgPrimary, gradient.start(), strength);
                uiBgSecondary = HudRenderUtil.gradientSurface(uiBgSecondary, gradient.end(), strength);
                uiHeaderBg = HudRenderUtil.gradientSurface(uiHeaderBg, gradient.start(), strength);
            }
            uiStroke = HudRenderUtil.setAlpha(
                    HudRenderUtil.mixColor(theme().windowStroke(), theme().strokeSoft(), 0.4f),
                    Math.min(panelAlpha, 190)
            );
            uiTitleColor = theme().textPrimary();
            uiLabelColor = HudRenderUtil.mixColor(theme().textPrimary(), theme().textMuted(), 0.25f);
            uiValueColor = theme().textPrimary();
            uiFooterColor = HudRenderUtil.mixColor(theme().accent(), theme().textPrimary(), 0.35f);
            return;
        }

        uiBgPrimary = bg.getArgb();
        uiBgSecondary = bg2.getArgb();
        uiHeaderBg = HudRenderUtil.mixColor(bg2.getArgb(), bg.getArgb(), 0.2f);
        uiStroke = stroke.getArgb();
        uiTitleColor = titleColor.getArgb();
        uiLabelColor = labelColor.getArgb();
        uiValueColor = valueColor.getArgb();
        uiFooterColor = footerColor.getArgb();
    }

    private void drawBackground(UiDrawContext renderer,
                                float x,
                                float y,
                                float width,
                                float height,
                                float radius,
                                float drawScale) {
        if (HudMaterialChoice.draw(renderer, surfaceMaterial.get(), x, y, width, height,
                radius, uiBgPrimary, uiBgSecondary)) {
            // Existing stroke remains a separate pass.
        } else if (isGradientPanelStyle()) {
            renderer.submit(UiBoxComponent.roundedRectGradient(x, y, width, height, radius, BASE_SOFTNESS,
                    uiBgPrimary, uiBgSecondary, 90.0f));
        } else if (isThemeMode()) {
            HudRenderUtil.drawHudBackground(renderer, x, y, width, height, radius, BASE_SOFTNESS, uiBgPrimary, false);
        } else {
            renderer.submit(UiBoxComponent.roundedRectGradientQuad(x, y, width, height, radius, BASE_SOFTNESS,
                    uiBgPrimary, uiBgSecondary, uiBgPrimary, uiBgSecondary));
        }

        HudMaterialChoice.drawDefaultClimate(renderer, surfaceMaterial.get(),
                x, y, width, height, radius);

        if (strokeEnabled.get()) {
            HudRenderUtil.drawHudStroke(
                    renderer, x, y, width, height, radius, BASE_SOFTNESS,
                    Math.max(0.5f, BASE_STROKE * drawScale),
                    uiStroke, isThemeMode() && strokeGradient.get(),
                    strokeAlpha.get(), 1.0f
            );
        }
    }

    private void drawHeader(UiDrawContext renderer,
                            float x,
                            float y,
                            float width,
                            float headerHeight,
                            float radius) {
        renderer.submit(UiGlowComponent.roundedRectSoftShadow(
                x + 1.0f,
                y + 1.0f,
                Math.max(0.0f, width - 2.0f),
                headerHeight,
                radius,
                4.0f,
                0.16f,
                HudRenderUtil.scaleAlpha(0xFF000000, 0.26f)
        ));
        if (isGradientPanelStyle()) {
            renderer.submit(UiBoxComponent.roundedRectGradient(x, y, width, headerHeight, radius, BASE_SOFTNESS,
                    uiHeaderBg, uiBgSecondary, 0.0f));
        } else {
            renderer.submit(UiBoxComponent.roundedRectGradient(x, y, width, headerHeight, radius, BASE_SOFTNESS,
                    HudRenderUtil.mixColor(uiHeaderBg, 0xFFFFFFFF, 0.08f),
                    HudRenderUtil.mixColor(uiHeaderBg, uiBgPrimary, 0.34f),
                    90.0f));
        }
    }

    private boolean isThemeMode() {
        return COLOR_THEME.equals(colorMode.get());
    }

    private boolean isGradientPanelStyle() {
        return isThemeMode() && HudRenderUtil.PANEL_STYLE_GRADIENT.equals(panelStyle.get());
    }

    private boolean isThemeShadow() {
        return shadowEnabled.get() && isThemeMode()
                && HudRenderUtil.SHADOW_MODE_THEME.equals(shadowMode.get());
    }

    private boolean isCustomMode() {
        return COLOR_CUSTOM.equals(colorMode.get());
    }

    private boolean isBlurEffect() {
        return EFFECT_BLUR.equals(bgEffect.get());
    }

    private boolean hasEffect() {
        return !EFFECT_NONE.equals(bgEffect.get());
    }

    record SidebarLine(Component label, Component value, boolean blankScore) {
    }

    private record VanillaTextTask(Component component, float x, float y, float scale, int color) {
    }
}
