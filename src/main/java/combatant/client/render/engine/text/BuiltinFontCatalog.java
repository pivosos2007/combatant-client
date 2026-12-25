/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import combatant.client.util.resources.asset.FontAsset;
import combatant.client.util.resources.asset.FontCatalog;

@FontCatalog(namespace = "combatant", root = "font")
public enum BuiltinFontCatalog {
    @FontAsset(value = "comfortaa.ttf", family = "Comfortaa", primary = true, prewarm = true, order = 0)
    COMFORTAA,
    @FontAsset(value = "comfortaa_semibold.ttf", family = "Comfortaa", prewarm = true, order = 1, weight = 600)
    COMFORTAA_SEMIBOLD,
    @FontAsset(value = "inter_regular.ttf", family = "Inter", prewarm = true, order = 10)
    INTER_REGULAR,
    @FontAsset(value = "inter_bold.ttf", family = "Inter", prewarm = true, order = 11, weight = 700)
    INTER_BOLD,
    @FontAsset(value = "inter_medium.ttf", family = "Inter", prewarm = true, order = 20, weight = 500)
    INTER_MEDIUM,
    @FontAsset(value = "onest_regular.ttf", family = "Onest", prewarm = true, order = 30)
    ONEST_REGULAR,
    @FontAsset(value = "onest_medium.ttf", family = "Onest", prewarm = true, order = 40, weight = 500)
    ONEST_MEDIUM,
    @FontAsset(value = "onest_bold.ttf", family = "Onest", prewarm = true, order = 50, weight = 700)
    ONEST_BOLD,
    @FontAsset(value = "onest_light.ttf", family = "Onest", prewarm = true, order = 60, weight = 300)
    ONEST_LIGHT,
    @FontAsset(value = "matrix_sans_print.ttf", family = "MatrixSansPrint", prewarm = true, order = 65)
    MATRIX_SANS_PRINT,
    @FontAsset(value = "montserrat_regular.ttf", family = "Montserrat", order = 70)
    MONTSERRAT_REGULAR,
    @FontAsset(value = "montserrat_regular_italic.ttf", family = "Montserrat", order = 71, style = FontInfo.Style.ITALIC)
    MONTSERRAT_ITALIC,
    @FontAsset(value = "montserrat_medium.ttf", family = "Montserrat", prewarm = true, order = 72, weight = 500)
    MONTSERRAT_MEDIUM,
    @FontAsset(value = "montserrat_medium_italic.ttf", family = "Montserrat", order = 73, weight = 500, style = FontInfo.Style.ITALIC)
    MONTSERRAT_MEDIUM_ITALIC,
    @FontAsset(value = "montserrat_semibold.ttf", family = "Montserrat", prewarm = true, order = 74, weight = 600)
    MONTSERRAT_SEMI_BOLD,
    @FontAsset(value = "montserrat_semibold_italic.ttf", family = "Montserrat", order = 75, weight = 600, style = FontInfo.Style.ITALIC)
    MONTSERRAT_SEMI_BOLD_ITALIC,
    @FontAsset(value = "montserrat_bold.ttf", family = "Montserrat", order = 76, weight = 700)
    MONTSERRAT_BOLD,
    @FontAsset(value = "montserrat_bold_italic.ttf", family = "Montserrat", order = 77, weight = 700, style = FontInfo.Style.ITALIC)
    MONTSERRAT_BOLD_ITALIC,
    @FontAsset(value = "montserrat_extrabold.ttf", family = "Montserrat", order = 78, weight = 800)
    MONTSERRAT_EXTRA_BOLD,
    @FontAsset(value = "montserrat_extrabold_italic.ttf", family = "Montserrat", order = 79, weight = 800, style = FontInfo.Style.ITALIC)
    MONTSERRAT_EXTRA_BOLD_ITALIC,
    @FontAsset(value = "profont.ttf", family = "ProFont", order = 90)
    PROFONT,
    @FontAsset(value = "mainmenuicons.ttf", family = "MainMenuIcons", prewarm = true, order = 100, purpose = FontFace.Purpose.SYMBOL)
    MAIN_MENU_ICONS,
    @FontAsset(value = "guiicons.ttf", family = "GuiIcons", prewarm = true, order = 110, purpose = FontFace.Purpose.SYMBOL)
    GUI_ICONS,
    @FontAsset(value = "richicons.ttf", family = "RichIcons", prewarm = true, order = 120, purpose = FontFace.Purpose.SYMBOL)
    RICH_ICONS,
    @FontAsset(value = "iconsnur.ttf", family = "IconsNur", prewarm = true, order = 130, purpose = FontFace.Purpose.SYMBOL)
    ICONS_NUR,
    @FontAsset(value = "icons.ttf", family = "Icons", prewarm = true, order = 140, purpose = FontFace.Purpose.SYMBOL)
    ICONS,
    @FontAsset(value = "weather_icons.ttf", family = "WeatherIcons", prewarm = true, order = 150, purpose = FontFace.Purpose.SYMBOL)
    WEATHER_ICONS,
    @FontAsset(value = "mediaplayer.ttf", family = "MediaPlayer", prewarm = true, order = 160, purpose = FontFace.Purpose.SYMBOL)
    MEDIA_PLAYER,
    @FontAsset(value = "vanilla_symbols.ttf", family = "VanillaSymbols", prewarm = true, order = 170, purpose = FontFace.Purpose.SYMBOL)
    VANILLA_SYMBOLS;

    public TextRenderer renderer() {
        return renderer(TextRenderer.get());
    }

    public TextRenderer renderer(TextRenderer fallback) {
        return Fonts.renderer(this, fallback);
    }

    public TextRenderer renderer(TextRole role, TextRenderer fallback) {
        return Fonts.renderer(role, this, fallback);
    }
}
