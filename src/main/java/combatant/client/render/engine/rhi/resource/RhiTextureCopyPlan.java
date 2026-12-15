/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import java.util.List;

/** Source rectangles relative to the borrowed view; destination levels start at mip zero and (0,0). */
public record RhiTextureCopyPlan(List<Region> levels) {
    public record Region(int x, int y, int width, int height) {
        public Region {
            if (x < 0 || y < 0 || width < 1 || height < 1)
                throw new IllegalArgumentException("Invalid texture region");
        }

        public boolean fits(int sourceWidth, int sourceHeight) {
            return sourceWidth >= width && sourceHeight >= height
                    && x <= sourceWidth - width && y <= sourceHeight - height;
        }
    }

    public RhiTextureCopyPlan {
        levels = List.copyOf(levels);
        if (levels.isEmpty()) throw new IllegalArgumentException("At least one texture level required");
        Region base = levels.getFirst();
        int width = base.width(), height = base.height();
        int maximum = Integer.SIZE - Integer.numberOfLeadingZeros(Math.max(width, height));
        if (levels.size() > maximum) throw new IllegalArgumentException("Too many destination mip levels");
        for (Region level : levels) {
            if (level.width() != width || level.height() != height)
                throw new IllegalArgumentException("Mip region extent differs from destination pyramid");
            width = Math.max(1, width >> 1);
            height = Math.max(1, height >> 1);
        }
    }

    public static RhiTextureCopyPlan baseOnly(Region region) {
        return new RhiTextureCopyPlan(List.of(region));
    }

    public int width() { return levels.getFirst().width(); }
    public int height() { return levels.getFirst().height(); }
    public int mipLevels() { return levels.size(); }
}
