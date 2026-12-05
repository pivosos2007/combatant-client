/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import combatant.client.util.resources.asset.FontAsset;
import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class MontserratFontCoverageTest {
    private static final String PRIMARY_SAMPLE =
            "Deutsch ÄÖÜß · Latviešu āčēģīķļņšūž · Čeština řů · Polski Łą · Română șț · Кириллица";
    private static final String EXTENDED_SAMPLE = PRIMARY_SAMPLE +
            " · Türkçe Ğİı · Tiếng Việt Ạệơư · Ελληνικά · a\u0304";

    @Test
    void betterChatMontserratFacesAndBundledFallbackCoverEuropeanText() throws Exception {
        Font fallback = readFont("unicode/noto_sans.ttf");
        for (BuiltinFontCatalog face : List.of(BuiltinFontCatalog.MONTSERRAT_MEDIUM,
                BuiltinFontCatalog.MONTSERRAT_MEDIUM_ITALIC, BuiltinFontCatalog.MONTSERRAT_BOLD,
                BuiltinFontCatalog.MONTSERRAT_BOLD_ITALIC)) {
            FontAsset asset = BuiltinFontCatalog.class.getField(face.name()).getAnnotation(FontAsset.class);
            assertNotNull(asset, face.name());
            Font font = readFont(asset.value());
            assertEquals(-1, font.canDisplayUpTo(PRIMARY_SAMPLE), face.name() + " primary glyph coverage");
            EXTENDED_SAMPLE.codePoints().forEach(cp -> assertTrue(font.canDisplay(cp) || fallback.canDisplay(cp),
                    () -> face.name() + " and bundled fallback lack U+" + Integer.toHexString(cp)));
        }
    }

    private Font readFont(String name) throws Exception {
        String resource = "/assets/combatant/font/" + name;
        try (InputStream stream = getClass().getResourceAsStream(resource)) {
            assertNotNull(stream, "Missing bundled font " + resource);
            return Font.createFont(Font.TRUETYPE_FONT, stream);
        }
    }
}
