/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.mainmenu;

/** All bounds are in the unscaled logical HUD coordinate space. */
record MainMenuShowroomLayout(float navX, float navY, float navWidth, float rowPitch, float rowHeight,
                              float headerY, float warningY, float heroX, float heroY, float heroWidth,
                              float heroHeight, float unit) {
    static MainMenuShowroomLayout of(float width, float height, int rows) {
        float unit = Math.min(width / 1920f, height / 1080f);
        boolean stacked = width / height < 1.25f;
        float navWidth = Math.min(width * (stacked ? .80f : .30f), (stacked ? 680f : 550f) * unit);
        float navX = stacked ? (width - navWidth) * .5f : width * .085f;
        float navY = height * (stacked ? .53f : .34f);
        float rowPitch = Math.min(57f * unit, (height * (stacked ? .32f : .43f) - groupOffset(rows - 1, unit)) / rows);
        float heroX = width * (stacked ? .04f : .39f);
        float heroY = height * (stacked ? .07f : .17f);
        float heroWidth = width * (stacked ? .92f : .59f);
        float heroHeight = height * (stacked ? .31f : .68f);
        return new MainMenuShowroomLayout(navX, navY, navWidth, rowPitch, rowPitch - 5f * unit,
                navY - 96f * unit, navY + rows * rowPitch + groupOffset(rows - 1, unit) + 11f * unit,
                heroX, heroY, heroWidth, heroHeight, unit);
    }

    private static float groupOffset(int index, float unit) {
        if (index < 2) return 0f;
        return (index < 6 ? 13f : 26f) * unit;
    }

    float rowY(int index) { return navY + rowPitch * index + groupOffset(index, unit); }

    int hoveredRow(float x, float y, int rows) {
        if (x < navX || x >= navX + navWidth) return -1;
        for (int index = 0; index < rows; index++) {
            float top = rowY(index);
            if (y >= top && y < top + rowHeight) return index;
        }
        return -1;
    }

    boolean containsHero(float x, float y) {
        return x >= heroX && x < heroX + heroWidth && y >= heroY && y < heroY + heroHeight;
    }
}
