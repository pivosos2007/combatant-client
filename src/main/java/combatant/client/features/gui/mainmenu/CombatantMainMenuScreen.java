/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.mainmenu;

import combatant.client.render.engine.text.TextRole;
import combatant.client.config.MainConfig;
import combatant.client.features.account.AccountConfig;
import combatant.client.features.account.AccountEntry;
import combatant.client.features.account.SkinManager;
import combatant.client.features.gui.clickgui.ClickGuiRenderer;
import combatant.client.features.gui.hud.HudRenderUtil;
import combatant.client.features.theme.Theme;
import combatant.client.features.theme.Themes;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.math.HudScale;
import combatant.client.render.engine.logo.LogoRenderer;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiGeometryComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiPathMeshComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiSvgComponent;
import combatant.client.render.engine.svg.SvgRenderOptions;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.ui.geometry.impl.UiPrimitive;
import combatant.client.render.engine.ui.material.UiPaint;
import combatant.client.render.engine.ui.material.UiStroke;
import combatant.client.render.helpers.PlayerHeadRenderer;
import combatant.client.runtime.CombatantBuild;
import combatant.client.runtime.RuntimeGate;
import combatant.client.util.logging.DebugLog;
import combatant.client.util.screen.ClientScreen;
import java.time.LocalDate;
import java.text.BreakIterator;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

public final class CombatantMainMenuScreen extends Screen {
    private UiGeometryComponent<UiPrimitive, UiPaint> polygonComponent;
    private final UiDrawContext commands = CombatantRenderSystem.ui().drawContext();

    private static final float MENU_SCALE = MainMenuBackdrop.MENU_SCALE;
    private static final long MENU_APPEAR_DURATION_MS = 520L;
    private static final String[] BUTTON_ICONS = {"a", "b", "x", "", "", "s", "i"};
    private static final String[] BUTTON_SVGS = {null, null, null, "folder-pen", "layout-dashboard", null, null};
    private static final String[] BUTTON_LABEL_KEYS = {
            "menu.singleplayer",
            "menu.multiplayer",
            "screen.combatant.alt_manager.title",
            "screen.combatant.addon_manager.title",
            "screen.combatant.main_menu.clickgui",
            "menu.options",
            "menu.quit"
    };

    private static final DateTimeFormatter CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter CLOCK_SECONDS_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private static final float TITLE_FONT = 2.68f * MENU_SCALE;
    private static final float TIME_FONT = 1.02f * MENU_SCALE;
    private static final float DATE_FONT = 0.84f * MENU_SCALE;
    private static final float ICON_FONT = 1.50f * MENU_SCALE;
    private static final float FOOTER_FONT = 0.68f * MENU_SCALE;
    private static final float FOOTER_ICON = 7.4f * MENU_SCALE;
    private static final float FOOTER_GAP = 3.3f * MENU_SCALE;
    private static final float FOOTER_MARGIN = 8.0f * MENU_SCALE;
    private static final float AUTH_WARNING_W = 252f * MENU_SCALE;
    private static final float AUTH_WARNING_H = 39f * MENU_SCALE;
    private static final float AUTH_WARNING_HEAD = 25f * MENU_SCALE;
    private static volatile boolean forceVanillaTitleScreen;

    private final float[] buttonHoverProgress = new float[BUTTON_ICONS.length];
    private final MainMenuNavigationGeometry[] navigationGeometry = new MainMenuNavigationGeometry[BUTTON_ICONS.length];
    private final String[] cachedButtonLabels = new String[BUTTON_ICONS.length];
    private final float[] cachedButtonIconWidths = new float[BUTTON_ICONS.length];
    private final RenderColor scratchColor = new RenderColor(0xFFFFFFFF);
    private boolean initialized;
    private long openTime;
    private long lastRenderTime;
    private int hoveredButton = -1;
    private int focusedButton = -1;
    private float lastPointerX = Float.NaN;
    private float lastPointerY = Float.NaN;
    private boolean authWarningHovered;
    private float authWarningHoverProgress;
    private float fixedWidth;
    private float fixedHeight;
    private float cachedGridWidth = -1f;
    private float cachedGridHeight = -1f;
    private MainMenuBackdrop.GridLayout gridLayout;
    private MainMenuShowroomLayout showroom;
    private MainMenuShowroomScene showroomScene;
    private final LogoRenderer logo = new LogoRenderer("main-menu");
    private final MainMenuVisualPanel visualPanel = new MainMenuVisualPanel();
    private boolean fluidPointerDown;
    private String textCacheLanguageToken = "";
    private long textCacheFontGeneration = Long.MIN_VALUE;
    private String cachedTitle = "";
    private float cachedTitleUnit = -1f;
    private float cachedPlayLabelH = -1f;
    private float cachedRowLabelH = -1f;
    private float cachedIconGlyphH = -1f;
    private float cachedLabelMaxW = -1f;
    private float cachedDateH = -1f;
    private float cachedClockH = -1f;
    private long cachedClockKey = Long.MIN_VALUE;
    private String cachedClockText = "";
    private float cachedClockWidth = 0f;
    private LocalDate cachedDateDay;
    private String cachedDateRaw = "";
    private float cachedDateMaxW = -1f;
    private String cachedDateFitted = "";
    private String cachedFooterOpenSource = "";
    private String cachedFooterVersion = "";
    private float cachedFooterOpenSourceW = 0f;
    private float cachedFooterVersionW = 0f;
    private float cachedFooterTextH = -1f;
    private float cachedWarningX = Float.NaN;
    private float cachedWarningY = Float.NaN;
    private float cachedWarningW = Float.NaN;
    private float cachedWarningH = Float.NaN;
    private UiPrimitive cachedWarningPrimitive;
    private String cachedWarningTitle = "";
    private String cachedWarningAccountName = "";
    private String cachedWarningBodyFitted = "";
    private float cachedWarningBodyMaxW = -1f;
    private UiPaint cachedSolidPaint;
    private int cachedSolidArgb;
    private UiPaint cachedLinearPaint;
    private int cachedLinearStart;
    private int cachedLinearEnd;
    private float cachedLinearAngle;

    public CombatantMainMenuScreen() {
        super(Component.literal("Combatant"));
        logo.presentation(LogoRenderer.Presentation.SHOWROOM);
    }

    public static boolean shouldUseVanillaTitleScreen() {
        return forceVanillaTitleScreen;
    }

    private static float easeOutCubic(float value) {
        float x = Math.clamp(value, 0f, 1f);
        float inverse = 1f - x;
        return 1f - inverse * inverse * inverse;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (Math.clamp(alpha, 0, 255) << 24);
    }

    private static String tr(String key, Object... args) {
        return I18n.get(key, args);
    }

    private static String localizedDate(LocalDate date) {
        String weekday = tr("screen.combatant.main_menu.date.weekday."
                + date.getDayOfWeek().name().toLowerCase(Locale.ROOT));
        String month = tr("screen.combatant.main_menu.date.month."
                + date.getMonth().name().toLowerCase(Locale.ROOT));
        return tr("screen.combatant.main_menu.date.format", weekday, month, date.getDayOfMonth());
    }

    @Override
    public void removed() {
        fluidPointerDown = false;
        visualPanel.close();
        MainMenuBackdrop.release();
        logo.animation().seek(0);
        super.removed();
    }

    @Override
    protected void init() {
        initialized = false;
        fluidPointerDown = false;
        focusedButton = -1;
        lastPointerX = Float.NaN;
        lastPointerY = Float.NaN;
        cachedGridWidth = -1f;
        cachedGridHeight = -1f;
        invalidateTextCaches();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        float delta = context.deltaTracker().getGameTimeDeltaTicks();
        if (!RuntimeGate.canRunRender()) {
            // Keep the vanilla title screen available during boot, reload and panic.
            // Never replace a failed menu with null (an empty black screen).
            Minecraft mc = minecraft != null ? minecraft : Minecraft.getInstance();
            if (mc != null && !(ClientScreen.current() instanceof TitleScreen))
                ClientScreen.show(mc, new TitleScreen(false));
            return;
        }
        if (shouldUseVanillaTitleScreen()) {
            switchToVanillaTitleScreen(null);
            return;
        }

        long now = Util.getMillis();
        if (!initialized) {
            initialized = true;
            openTime = now;
            lastRenderTime = now;
        }

        float deltaTime = Math.clamp((now - lastRenderTime) / 1000f, 0f, 0.1f);
        lastRenderTime = now;
        updateUiMetrics();
        ensureGrid();

        float opacity = easeOutCubic(getMenuProgress(now));
        float fixedMouseX = toFixedX(mouseX);
        float fixedMouseY = toFixedY(mouseY);
        boolean pointerMoved = !Float.isFinite(lastPointerX)
                || Math.abs(fixedMouseX - lastPointerX) > 0.5f
                || Math.abs(fixedMouseY - lastPointerY) > 0.5f;
        lastPointerX = fixedMouseX;
        lastPointerY = fixedMouseY;
        hoveredButton = canInteract(opacity) && !visualPanel.open() ? getHoveredButton(fixedMouseX, fixedMouseY, opacity) : -1;
        if (pointerMoved && hoveredButton >= 0) focusedButton = -1;
        Bounds warningBounds = authWarningBounds();
        authWarningHovered = canInteract(opacity)
                && !visualPanel.open()
                && getAuthWarningAccount() != null
                && warningBounds.contains(fixedMouseX, fixedMouseY);
        updateAnimations(deltaTime);

        try {
            ViewportContext.beginUnscaledLogical(context);

            CombatantRenderSystem.ui().drawContext().beginLayer();
            MainMenuBackdrop.renderBase(fixedWidth, fixedHeight);
            if (opacity > 0.005f) {
                MainMenuBackdrop.renderCrystal(fixedWidth, fixedHeight, opacity * .18f, fixedMouseX, fixedMouseY, gridLayout, null);
                MainMenuBackdrop.renderSmoke(fixedWidth, fixedHeight, opacity * .13f, fixedMouseX, fixedMouseY, gridLayout, fluidPointerDown);
                renderHoneycombMatrix(opacity * .23f, fixedMouseX, fixedMouseY);
                renderShowroom(opacity, fixedMouseX, fixedMouseY, deltaTime);
                renderNavigationHeader(opacity);
                renderButtons(opacity);
                renderAuthWarning(context, opacity);
                renderFooter(opacity);
                visualPanel.render(fixedWidth, fixedHeight, opacity, fixedMouseX, fixedMouseY, gridLayout, deltaTime);
            }
            CombatantRenderSystem.ui().drawContext().endLayer();
        } catch (RuntimeException throwable) {
            switchToVanillaTitleScreen(throwable);
        } finally {
            try {
                ViewportContext.end(context);
            } catch (RuntimeException throwable) {
                switchToVanillaTitleScreen(throwable);
            }
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context) {
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() != combatant.client.input.InputKeys.MOUSE_LEFT) return true;
        updateUiMetrics();
        ensureGrid();
        float opacity = easeOutCubic(getMenuProgress(Util.getMillis()));
        float mx = toFixedX((float) click.x());
        float my = toFixedY((float) click.y());
        if (canInteract(opacity) && visualPanel.click(mx, my, click.button())) return true;

        AccountEntry warningAccount = getAuthWarningAccount();
        if (warningAccount != null && minecraft != null && canInteract(opacity)
                && authWarningBounds().contains(mx, my)) {
            ClientScreen.show(minecraft, new CombatantAltManagerScreen(this, true));
            return true;
        }

        int index = canInteract(opacity) ? getHoveredButton(mx, my, opacity) : -1;
        if (index >= 0) {
            handleButton(index);
            return true;
        }
        if (canInteract(opacity) && showroom.containsHero(mx, my)) {
            logo.animation().activate();
            return true;
        }
        fluidPointerDown = true;
        return true;
    }

    static int nextFocusIndex(int current, int delta, int count) {
        if (count <= 0) return -1;
        if (current < 0 || current >= count) return delta < 0 ? count - 1 : 0;
        int next = (current + delta) % count;
        return next < 0 ? next + count : next;
    }

    static int shortcutButtonIndex(int physicalKey, int count) {
        int index = switch (physicalKey) {
            case combatant.client.input.InputKeys.DIGIT_1 -> 0;
            case combatant.client.input.InputKeys.DIGIT_2 -> 1;
            case combatant.client.input.InputKeys.DIGIT_3 -> 2;
            case combatant.client.input.InputKeys.DIGIT_4 -> 3;
            case combatant.client.input.InputKeys.DIGIT_5 -> 4;
            case combatant.client.input.InputKeys.DIGIT_6 -> 5;
            case combatant.client.input.InputKeys.DIGIT_7 -> 6;
            default -> -1;
        };
        return index >= 0 && index < count ? index : -1;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        combatant.client.input.InputKey uiKey =
                combatant.client.input.minecraft.MinecraftInputAdapter.key(input);
        combatant.client.input.InputModifiers uiModifiers =
                combatant.client.input.minecraft.MinecraftInputAdapter.modifiers(input);
        int key = uiKey.physicalKey();
        // Emergency escape from a custom menu whose graphics are not usable.
        if (key == combatant.client.input.InputKeys.F8 || input.key() == combatant.client.input.InputKeys.F8) {
            switchToVanillaTitleScreen(null);
            return true;
        }
        if (visualPanel.key(key, uiKey.shortcutKey(), uiModifiers.mask())) return true;
        if (visualPanel.open()) return true;
        float opacity = easeOutCubic(getMenuProgress(Util.getMillis()));
        if (canInteract(opacity)) {
            int shortcut = shortcutButtonIndex(key, BUTTON_ICONS.length);
            if (shortcut >= 0 && !uiModifiers.control() && !uiModifiers.alt()) {
                focusedButton = shortcut;
                handleButton(shortcut);
                return true;
            }
            switch (key) {
                case combatant.client.input.InputKeys.UP, combatant.client.input.InputKeys.W -> {
                    focusedButton = nextFocusIndex(focusedButton, -1, BUTTON_ICONS.length);
                    return true;
                }
                case combatant.client.input.InputKeys.DOWN, combatant.client.input.InputKeys.S -> {
                    focusedButton = nextFocusIndex(focusedButton, 1, BUTTON_ICONS.length);
                    return true;
                }
                case combatant.client.input.InputKeys.TAB -> {
                    focusedButton = nextFocusIndex(focusedButton, uiModifiers.shift() ? -1 : 1, BUTTON_ICONS.length);
                    return true;
                }
                case combatant.client.input.InputKeys.HOME -> {
                    focusedButton = 0;
                    return true;
                }
                case combatant.client.input.InputKeys.END -> {
                    focusedButton = BUTTON_ICONS.length - 1;
                    return true;
                }
                case combatant.client.input.InputKeys.ENTER,
                        combatant.client.input.InputKeys.KP_ENTER,
                        combatant.client.input.InputKeys.SPACE -> {
                    if (focusedButton >= 0 && focusedButton < BUTTON_ICONS.length) {
                        handleButton(focusedButton);
                        return true;
                    }
                }
                case combatant.client.input.InputKeys.ESCAPE -> {
                    focusedButton = -1;
                    return true;
                }
                default -> {
                }
            }
        }
        return input.key() == combatant.client.input.InputKeys.ESCAPE || super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        int point = input.codepoint();
        if (Character.isBmpCodePoint(point) && visualPanel.character((char)point, 0)) return true;
        return super.charTyped(input);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (click.button() == combatant.client.input.InputKeys.MOUSE_LEFT) fluidPointerDown = false;
        updateUiMetrics();
        return visualPanel.release(toFixedX((float)click.x()), toFixedY((float)click.y()), click.button())
                || super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        updateUiMetrics();
        return visualPanel.scroll(toFixedX((float)x), toFixedY((float)y), vertical)
                || super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void renderHoneycombMatrix(float opacity, float mouseX, float mouseY) {
        MainMenuBackdrop.renderHoneycomb(fixedWidth, fixedHeight, opacity, mouseX, mouseY, gridLayout, null);
    }

    private void renderShowroom(float opacity, float mouseX, float mouseY, float dt) {
        float x = showroom.heroX(), y = showroom.heroY();
        float w = showroom.heroWidth(), h = showroom.heroHeight();
        boolean interactive = canInteract(opacity) && !visualPanel.open();
        var frame = logo.prepareFrame(x, y, w, h, mouseX, mouseY, dt, interactive);
        if (x > showroom.navX()) {
            commands.submit(UiRectComponent.fill(0, 0, fixedWidth * .62f, fixedHeight,
                    0xDA080B10, 0x00080B10, 0x00080B10, 0xDA080B10).opacity(opacity));
        }
        showroomScene.render(commands, opacity, Theme.theme().accent(), frame.emission() * frame.reveal());
        logo.render(x, y, w, h, mouseX, mouseY, dt, interactive);
    }

    private void renderButtons(float opacity) {
        TextRenderer font = BuiltinFontCatalog.ONEST_MEDIUM.renderer(TextRole.ACTION, TextRenderer.get());
        Themes.Theme theme = Theme.theme();
        for (int index = 0; index < BUTTON_ICONS.length; index++) {
            float delayed = Math.clamp((opacity - index * 0.035f) / 0.84f, 0f, 1f);
            if (delayed > 0.001f) renderNavigationRow(index, easeOutCubic(delayed) * opacity, font, theme);
        }
    }

    private void renderNavigationRow(int index, float opacity, TextRenderer font, Themes.Theme theme) {
        float hover = easeOutCubic(buttonHoverProgress[index]);
        boolean focused = focusedButton == index;
        MainMenuNavigationGeometry geometry = navigationGeometry[index];
        float x = showroom.navX(), w = showroom.navWidth(), unit = showroom.unit();
        boolean play = index < 2;
        boolean quit = index == BUTTON_ICONS.length - 1;
        int accent = quit ? HudRenderUtil.mixColor(theme.accent(), 0xFFFF6678, hover) : theme.accent();
        int base = HudRenderUtil.mixColor(0xFF10151D, theme.surface(), play ? .64f : .37f);
        int top = HudRenderUtil.mixColor(base, accent, (play ? .10f : .03f) + hover * .20f);
        int bottom = HudRenderUtil.mixColor(top, 0xFF080C12, .27f);
        fill(geometry.body(), linearPaint(withAlpha(top, Math.round(opacity * 250f)),
                withAlpha(bottom, Math.round(opacity * 250f)), 12f, 0f));
        int edge = HudRenderUtil.mixColor(theme.textMuted(), accent, focused ? Math.max(0.85f, hover) : hover);
        stroke(geometry.body(), solidPaint(withAlpha(edge, Math.round(opacity * (48f + 145f * hover + (focused ? 42f : 0f))))),
                focused ? unit * 1.4f : unit);
        if (focused) {
            float barH = showroom.rowHeight() * 0.56f;
            float barW = Math.max(2f, 2.5f * unit);
            commands.submit(UiRectComponent.fill(x + 2f * unit, geometry.centerY() - barH * 0.5f, barW, barH,
                    withAlpha(accent, Math.round(opacity * 245f))));
        }

        float centerX = geometry.centerX(), centerY = geometry.centerY();
        int socket = HudRenderUtil.mixColor(0xFF0C1119, accent, (play ? .30f : .14f) + hover * .26f);
        fill(geometry.iconPlate(), solidPaint(withAlpha(socket, Math.round(opacity * 252f))));
        int icon = HudRenderUtil.mixColor(theme.textPrimary(), accent, (play ? .20f : .05f) + hover * .25f);
        int iconColor = withAlpha(icon, Math.round(opacity * 250f));
        String svg = BUTTON_SVGS[index];
        if (svg != null) {
            float size = 20f * unit;
            commands.submit(UiSvgComponent.of(svg, centerX - size * .5f, centerY - size * .5f,
                    size, size, SvgRenderOptions.overrideColor(iconColor)));
        } else {
            TextRenderer icons = BuiltinFontCatalog.MAIN_MENU_ICONS.renderer(TextRenderer.get());
            float size = ICON_FONT * .81f * unit;
            String glyph = BUTTON_ICONS[index];
            drawText(icons, glyph, centerX - cachedButtonIconWidths[index] * .5f,
                    centerY - cachedIconGlyphH * .5f, size, iconColor);
        }

        float labelX = x + 62f * unit;
        float fontSize = (play ? 1.41f : 1.29f) * MENU_SCALE * unit;
        float labelH = play ? cachedPlayLabelH : cachedRowLabelH;
        String label = cachedButtonLabels[index];
        int labelColor = HudRenderUtil.mixColor(theme.textPrimary(), 0xFFFFFFFF, .21f + hover * .44f);
        drawText(font, label, labelX, centerY - labelH * .5f,
                fontSize, withAlpha(labelColor, Math.round(opacity * 250f)));

        if (play || hover > .01f) {
            float arrowX = x + w - (24f - hover * 3f) * unit;
            float arrowHalf = 4f * unit;
            int arrow = withAlpha(HudRenderUtil.mixColor(theme.textPrimary(), accent, hover * .70f),
                    Math.round(opacity * (play ? 142f + hover * 100f : hover * 242f)));
            commands.submit(UiPathMeshComponent.connector(arrowX - arrowHalf, centerY - arrowHalf,
                    arrowX, centerY, 1.5f * unit, arrow));
            commands.submit(UiPathMeshComponent.connector(arrowX, centerY,
                    arrowX - arrowHalf, centerY + arrowHalf, 1.5f * unit, arrow));
        }
    }

    private UiPaint solidPaint(int argb) {
        if (cachedSolidPaint == null || cachedSolidArgb != argb) {
            cachedSolidArgb = argb;
            cachedSolidPaint = UiPaint.solid(argb);
        }
        return cachedSolidPaint;
    }

    private UiPaint linearPaint(int start, int end, float angle, float softness) {
        if (cachedLinearPaint == null || cachedLinearStart != start || cachedLinearEnd != end
                || Float.floatToIntBits(cachedLinearAngle) != Float.floatToIntBits(angle)) {
            cachedLinearStart = start;
            cachedLinearEnd = end;
            cachedLinearAngle = angle;
            cachedLinearPaint = UiPaint.linear(start, end, angle, softness);
        }
        return cachedLinearPaint;
    }

    private void fill(UiPrimitive shape, UiPaint paint) {
        if (polygonComponent == null) polygonComponent = commands.component(UiPrimitive.class, UiPaint.class);
        commands.submit(polygonComponent.set(shape, paint).style(UiStroke.NONE, true));
    }

    private void stroke(UiPrimitive shape, UiPaint paint, float thickness) {
        if (polygonComponent == null) polygonComponent = commands.component(UiPrimitive.class, UiPaint.class);
        commands.submit(polygonComponent.set(shape, paint).style(UiStroke.of(thickness), false));
    }

    private void ensureTextCaches() {
        float unit = showroom.unit();
        float labelMaxW = showroom.navWidth() - 104f * unit;
        String token = minecraft.getLanguageManager().getSelected();
        long generation = Fonts.generation();
        boolean languageChanged = !token.equals(textCacheLanguageToken);
        boolean unitChanged = Math.abs(cachedTitleUnit - unit) > 0.0001f;
        boolean widthChanged = Math.abs(cachedLabelMaxW - labelMaxW) > 0.05f;
        if (!languageChanged && generation == textCacheFontGeneration && !unitChanged && !widthChanged) return;

        textCacheLanguageToken = token;
        textCacheFontGeneration = generation;
        cachedTitleUnit = unit;
        cachedLabelMaxW = labelMaxW;

        TextRenderer titleFont = BuiltinFontCatalog.ONEST_BOLD.renderer(TextRole.HEADING, TextRenderer.get());
        TextRenderer navFont = BuiltinFontCatalog.ONEST_MEDIUM.renderer(TextRole.ACTION, TextRenderer.get());
        TextRenderer dateFont = BuiltinFontCatalog.ONEST_MEDIUM.renderer(TextRole.LABEL, titleFont);
        TextRenderer clockFont = BuiltinFontCatalog.MATRIX_SANS_PRINT.renderer(TextRole.LABEL, titleFont);
        TextRenderer icons = BuiltinFontCatalog.MAIN_MENU_ICONS.renderer(TextRenderer.get());
        TextRenderer footerFont = BuiltinFontCatalog.ONEST_BOLD.renderer(TextRole.LABEL, TextRenderer.get());

        cachedTitle = ellipsize(titleFont, getTitle().getString(), TITLE_FONT * unit, showroom.navWidth());
        float playSize = 1.41f * MENU_SCALE * unit;
        float rowSize = 1.29f * MENU_SCALE * unit;
        float iconSize = ICON_FONT * .81f * unit;
        cachedPlayLabelH = measureHeight(navFont, playSize);
        cachedRowLabelH = measureHeight(navFont, rowSize);
        cachedIconGlyphH = measureHeight(icons, iconSize);
        for (int index = 0; index < BUTTON_ICONS.length; index++) {
            float fontSize = index < 2 ? playSize : rowSize;
            cachedButtonLabels[index] = ellipsize(navFont, tr(BUTTON_LABEL_KEYS[index]), fontSize, labelMaxW);
            cachedButtonIconWidths[index] = BUTTON_SVGS[index] != null
                    ? 0f : measureWidth(icons, BUTTON_ICONS[index], iconSize);
        }
        cachedDateH = measureHeight(dateFont, DATE_FONT * unit);
        cachedClockH = measureHeight(clockFont, TIME_FONT * unit);
        cachedClockKey = Long.MIN_VALUE;
        cachedDateDay = null;
        cachedDateMaxW = -1f;

        cachedFooterOpenSource = tr("screen.combatant.main_menu.open_source");
        cachedFooterVersion = "v" + CombatantBuild.displayVersion();
        cachedFooterOpenSourceW = measureWidth(footerFont, cachedFooterOpenSource, FOOTER_FONT);
        cachedFooterVersionW = measureWidth(footerFont, cachedFooterVersion, FOOTER_FONT);
        cachedFooterTextH = measureHeight(footerFont, FOOTER_FONT);
        cachedWarningAccountName = "";
    }

    private void invalidateTextCaches() {
        textCacheLanguageToken = "";
        cachedTitleUnit = -1f;
        cachedLabelMaxW = -1f;
        cachedClockKey = Long.MIN_VALUE;
        cachedDateDay = null;
        cachedDateMaxW = -1f;
        cachedWarningX = Float.NaN;
        cachedWarningPrimitive = null;
        cachedWarningAccountName = "";
        cachedSolidPaint = null;
        cachedLinearPaint = null;
    }

    private void renderNavigationHeader(float opacity) {
        ensureTextCaches();
        Themes.Theme theme = Theme.theme();
        TextRenderer titleFont = BuiltinFontCatalog.ONEST_BOLD.renderer(TextRole.HEADING, TextRenderer.get());
        TextRenderer dateFont = BuiltinFontCatalog.ONEST_MEDIUM.renderer(TextRole.LABEL, titleFont);
        TextRenderer clockFont = BuiltinFontCatalog.MATRIX_SANS_PRINT.renderer(TextRole.LABEL, titleFont);
        float unit = showroom.unit();
        float x = showroom.navX();
        float titleSize = TITLE_FONT * unit;
        float titleY = showroom.headerY();
        drawText(titleFont, cachedTitle, x, titleY, titleSize,
                withAlpha(HudRenderUtil.mixColor(theme.textPrimary(), 0xFFFFFFFF, .38f), Math.round(opacity * 255f)));

        MainConfig config = MainConfig.get();
        boolean seconds = config != null && config.isMenuClockShowSeconds();
        long epochSec = System.currentTimeMillis() / 1000L;
        long clockKey = (seconds ? 1L : 0L) | ((seconds ? epochSec : epochSec / 60L) << 1);
        float timeSize = TIME_FONT * unit;
        if (clockKey != cachedClockKey) {
            cachedClockKey = clockKey;
            LocalDateTime now = LocalDateTime.now();
            cachedClockText = now.format(seconds ? CLOCK_SECONDS_FORMAT : CLOCK_FORMAT);
            cachedClockWidth = measureWidth(clockFont, cachedClockText, timeSize);
            LocalDate today = now.toLocalDate();
            if (!today.equals(cachedDateDay)) {
                cachedDateDay = today;
                cachedDateRaw = localizedDate(today);
                cachedDateMaxW = -1f;
            }
        }
        float metaY = showroom.navY() - 27f * unit;
        float dateSize = DATE_FONT * unit;
        float dateMaxW = showroom.navWidth() - cachedClockWidth - 20f * unit;
        if (Math.abs(dateMaxW - cachedDateMaxW) > 0.25f) {
            cachedDateMaxW = dateMaxW;
            cachedDateFitted = ellipsize(dateFont, cachedDateRaw, dateSize, dateMaxW);
        }

        drawText(dateFont, cachedDateFitted, x, metaY - cachedDateH * .5f, dateSize,
                withAlpha(HudRenderUtil.mixColor(theme.textMuted(), theme.textPrimary(), .42f), Math.round(opacity * 235f)));
        drawText(clockFont, cachedClockText, x + showroom.navWidth() - cachedClockWidth,
                metaY - cachedClockH * .5f, timeSize,
                withAlpha(HudRenderUtil.mixColor(theme.accent(), 0xFFFFFFFF, .34f), Math.round(opacity * 244f)));
    }

    private void renderAuthWarning(GuiGraphicsExtractor context, float opacity) {
        AccountEntry entry = getAuthWarningAccount();
        if (entry == null || opacity <= 0.01f) return;

        Bounds bounds = authWarningBounds();
        float hover = easeOutCubic(authWarningHoverProgress);
        Themes.Theme theme = Theme.theme();
        int accent = theme.accent();
        if (cachedWarningPrimitive == null
                || cachedWarningX != bounds.x || cachedWarningY != bounds.y
                || cachedWarningW != bounds.w || cachedWarningH != bounds.h) {
            cachedWarningX = bounds.x;
            cachedWarningY = bounds.y;
            cachedWarningW = bounds.w;
            cachedWarningH = bounds.h;
            cachedWarningPrimitive = UiPrimitive.builder(bounds.x, bounds.y, bounds.w, bounds.h)
                    .preset(UiPrimitive.Preset.DIRECTIONAL_RIGHT)
                    .cut(10f * MENU_SCALE)
                    .rounding(1.2f * MENU_SCALE)
                    .build();
        }
        UiPrimitive panel = cachedWarningPrimitive;
        if (polygonComponent == null) polygonComponent = commands.component(UiPrimitive.class, UiPaint.class);
        commands.submit(polygonComponent.set(panel, linearPaint(
                        withAlpha(HudRenderUtil.mixColor(theme.windowBg(), 0xFF000000, 0.55f), Math.round(opacity * 208f)),
                        withAlpha(HudRenderUtil.mixColor(HudRenderUtil.mixColor(theme.windowBg(), theme.surface(), 0.5f), accent, 0.26f + hover * 0.10f),
                                Math.round(opacity * 224f)), 0f, 0f))
                .style(UiStroke.NONE, true));
        commands.submit(polygonComponent.set(panel, solidPaint(withAlpha(accent, Math.round(opacity * (116f + hover * 72f)))))
                .style(UiStroke.of(MENU_SCALE), false));

        float headX = bounds.x + 8f * MENU_SCALE;
        float headY = bounds.y + (bounds.h - AUTH_WARNING_HEAD) * 0.5f;
        PlayerHeadRenderer.drawRect(context, headX, headY, AUTH_WARNING_HEAD,
                SkinManager.getSkin(entry.getName()),
                withScratchColor(withAlpha(0xFFFFFFFF, Math.round(opacity * 255f))), true,
                new RenderColor(withAlpha(accent, Math.round(opacity * 150f))),
                0.8f * MENU_SCALE, false);

        TextRenderer titleFont = BuiltinFontCatalog.ONEST_BOLD.renderer(TextRole.HEADING, TextRenderer.get());
        TextRenderer bodyFont = BuiltinFontCatalog.ONEST_MEDIUM.renderer(TextRole.BODY, titleFont);
        float textX = headX + AUTH_WARNING_HEAD + 8f * MENU_SCALE;
        float bodyMaxW = bounds.x + bounds.w - textX - 15f * MENU_SCALE;
        if (!entry.getName().equals(cachedWarningAccountName) || Math.abs(bodyMaxW - cachedWarningBodyMaxW) > 0.25f) {
            cachedWarningAccountName = entry.getName();
            cachedWarningBodyMaxW = bodyMaxW;
            cachedWarningTitle = tr("screen.combatant.main_menu.auth_warning.title");
            cachedWarningBodyFitted = ellipsize(bodyFont,
                    tr("screen.combatant.main_menu.auth_warning.body", entry.getName()),
                    0.52f * MENU_SCALE, bodyMaxW);
        }
        drawText(titleFont, cachedWarningTitle, textX,
                bounds.y + 8.8f * MENU_SCALE, 0.68f * MENU_SCALE,
                withAlpha(Theme.theme().textPrimary(), Math.round(opacity * 246f)));
        drawText(bodyFont, cachedWarningBodyFitted,
                textX, bounds.y + 22f * MENU_SCALE, 0.52f * MENU_SCALE,
                withAlpha(HudRenderUtil.mixColor(Theme.theme().textMuted(), Theme.theme().textPrimary(), 0.7f), Math.round(opacity * 226f)));
    }

    private void renderFooter(float opacity) {
        ensureTextCaches();
        TextRenderer font = BuiltinFontCatalog.ONEST_BOLD.renderer(TextRole.LABEL, TextRenderer.get());
        int color = withAlpha(Theme.theme().textMuted(), Math.round(opacity * 205f));
        float textY = fixedHeight - FOOTER_MARGIN - cachedFooterTextH;
        float groupWidth = FOOTER_ICON + FOOTER_GAP + cachedFooterOpenSourceW;
        float groupX = (fixedWidth - groupWidth) * 0.5f;
        float iconY = textY + (cachedFooterTextH - FOOTER_ICON) * 0.5f;

        commands.submit(UiSvgComponent.of("copyleft", groupX, iconY, FOOTER_ICON, FOOTER_ICON,
                SvgRenderOptions.overrideColor(color)));
        drawText(font, cachedFooterOpenSource, groupX + FOOTER_ICON + FOOTER_GAP, textY, FOOTER_FONT, color);
        drawText(font, cachedFooterVersion, fixedWidth - FOOTER_MARGIN - cachedFooterVersionW, textY, FOOTER_FONT, color);
    }

    private void ensureGrid() {
        if (Math.abs(cachedGridWidth - fixedWidth) < 0.01f
                && Math.abs(cachedGridHeight - fixedHeight) < 0.01f
                && gridLayout != null) return;

        cachedGridWidth = fixedWidth;
        cachedGridHeight = fixedHeight;
        gridLayout = MainMenuBackdrop.layout(fixedWidth, fixedHeight);
        showroom = MainMenuShowroomLayout.of(fixedWidth, fixedHeight, BUTTON_ICONS.length);
        for (int index = 0; index < navigationGeometry.length; index++) {
            navigationGeometry[index] = MainMenuNavigationGeometry.of(showroom, index);
        }
        showroomScene = new MainMenuShowroomScene(showroom, fixedWidth, fixedHeight);
    }

    private int getHoveredButton(float mouseX, float mouseY, float opacity) {
        return canInteract(opacity) && showroom != null
                ? showroom.hoveredRow(mouseX, mouseY, BUTTON_ICONS.length) : -1;
    }

    private void updateAnimations(float deltaTime) {
        float buttonStep = 1f - (float) Math.exp(-deltaTime * 11f);
        for (int index = 0; index < buttonHoverProgress.length; index++) {
            float target = hoveredButton == index || focusedButton == index ? 1f : 0f;
            buttonHoverProgress[index] = Mth.lerp(buttonStep, buttonHoverProgress[index], target);
        }
        authWarningHoverProgress = Mth.lerp(Math.min(1f, deltaTime * 10f),
                authWarningHoverProgress, authWarningHovered ? 1f : 0f);
    }

    private boolean canInteract(float opacity) {
        return opacity > 0.82f;
    }

    private AccountEntry getAuthWarningAccount() {
        return AccountConfig.get().getMicrosoftAuthorizationRequiredAccount();
    }

    private Bounds authWarningBounds() {
        float y = Math.min(showroom.warningY(), fixedHeight - AUTH_WARNING_H - 60f * showroom.unit());
        return new Bounds(showroom.navX(), y, Math.min(AUTH_WARNING_W, showroom.navWidth()), AUTH_WARNING_H);
    }

    private void updateUiMetrics() {
        Minecraft mc = minecraft;
        if (mc == null) {
            fixedWidth = Math.max(1f, width);
            fixedHeight = Math.max(1f, height);
            return;
        }
        int framebufferWidth = mc.getWindow().getWidth();
        int framebufferHeight = mc.getWindow().getHeight();
        fixedWidth = Math.max(1f, HudScale.virtualWidth(framebufferWidth, framebufferHeight));
        fixedHeight = Math.max(1f, HudScale.virtualHeight(framebufferWidth, framebufferHeight));
    }

    private float toFixedX(float screenX) {
        Minecraft mc = minecraft;
        if (mc == null) return screenX;
        float hudScale = HudScale.scale(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        return hudScale > 0f ? screenX * mc.getWindow().getGuiScale() / hudScale : screenX;
    }

    private float toFixedY(float screenY) {
        Minecraft mc = minecraft;
        if (mc == null) return screenY;
        float hudScale = HudScale.scale(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        return hudScale > 0f ? screenY * mc.getWindow().getGuiScale() / hudScale : screenY;
    }

    private void handleButton(int index) {
        if (minecraft == null) return;
        switch (index) {
            case 0 -> ClientScreen.show(minecraft, new SelectWorldScreen(this));
            case 1 -> ClientScreen.show(minecraft, new JoinMultiplayerScreen(this));
            case 2 -> ClientScreen.show(minecraft, new CombatantAltManagerScreen(this));
            case 3 -> ClientScreen.show(minecraft, new CombatantAddonManagerScreen(this));
            case 4 -> ClickGuiRenderer.openFromMainMenu(this);
            case 5 -> ClientScreen.show(minecraft, new OptionsScreen(this, minecraft.options));
            case 6 -> minecraft.stop();
            default -> {
            }
        }
    }

    private float getMenuProgress(long now) {
        if (!initialized) return 0f;
        return Math.clamp((now - openTime) / (float) MENU_APPEAR_DURATION_MS, 0f, 1f);
    }

    private void switchToVanillaTitleScreen(Throwable throwable) {
        forceVanillaTitleScreen = true;
        if (throwable != null) {
            DebugLog.errorOnce("main_menu_vanilla_fallback", "Main menu failed, switching to vanilla title screen", throwable);
        }
        Minecraft mc = minecraft != null ? minecraft : Minecraft.getInstance();
        if (mc != null && !(ClientScreen.current() instanceof TitleScreen)) {
            ClientScreen.show(mc, new TitleScreen(false));
        }
    }

    private RenderColor withScratchColor(int argb) {
        scratchColor.a = (argb >>> 24) & 0xFF;
        scratchColor.r = (argb >>> 16) & 0xFF;
        scratchColor.g = (argb >>> 8) & 0xFF;
        scratchColor.b = argb & 0xFF;
        return scratchColor;
    }

    private void drawText(TextRenderer renderer, String text, float x, float y, float size, int argb) {
        if (renderer == null || text == null || text.isEmpty()) return;
        renderer.setAlpha(1.0);
        renderer.begin(size, false, false);
        renderer.render(text, x, y, withScratchColor(argb), false);
        renderer.end();
    }

    private float measureWidth(TextRenderer renderer, String text, float size) {
        if (renderer == null || text == null) return 0f;
        renderer.begin(size, true, false);
        float result = (float) renderer.getWidth(text, false);
        renderer.end();
        return result;
    }

    private float measureHeight(TextRenderer renderer, float size) {
        if (renderer == null) return 0f;
        renderer.begin(size, true, false);
        float result = (float) renderer.getHeight(false);
        renderer.end();
        return result;
    }

    private String ellipsize(TextRenderer renderer, String text, float size, float maxWidth) {
        if (renderer == null || text == null || text.isEmpty() || maxWidth <= 0f) return "";
        renderer.begin(size, true, false);
        try {
            if (renderer.getWidth(text, false) <= maxWidth) return text;
            String suffix = "...";
            if (renderer.getWidth(suffix, false) > maxWidth) return "";
            BreakIterator characters = BreakIterator.getCharacterInstance();
            characters.setText(text);
            for (int end = characters.preceding(text.length()); end > 0; end = characters.previous()) {
                String candidate = text.substring(0, end) + suffix;
                if (renderer.getWidth(candidate, false) <= maxWidth) return candidate;
            }
            return suffix;
        } finally {
            renderer.end();
        }
    }

    private record Bounds(float x, float y, float w, float h) {
        private boolean contains(float mouseX, float mouseY) {
            return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        }
    }
}
