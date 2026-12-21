/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import java.util.List;

/**
 * Immutable source rectangles indexed by mip relative to the borrowed view. Each rectangle
 * maps to an entire destination mip starting at (0, 0), with no scaling. The plan checks
 * destination extents, not source bounds, initialization, format compatibility or device support.
 * @param levels nonempty immutable sequence of consecutive source mip regions, starting at view level zero
 */
public record RhiTextureCopyPlan(List<Region> levels) {
    /**
     * A source rectangle in texels within one mip level, independent of any texture allocation.
     * @param x nonnegative horizontal offset
     * @param y nonnegative vertical offset
     * @param width positive horizontal extent
     * @param height positive vertical extent
     */
    public record Region(int x, int y, int width, int height) {
        /** @throws IllegalArgumentException if an offset is negative or an extent is nonpositive */
        public Region {
            if (x < 0 || y < 0 || width < 1 || height < 1)
                throw new IllegalArgumentException("Invalid texture region");
        }

        /**
         * Checks the full rectangle using subtraction to avoid overflow at the exclusive end.
         * @param sourceWidth width of the selected source mip in texels
         * @param sourceHeight height of the selected source mip in texels
         * @return whether the rectangle is contained in the supplied extent
         */
        public boolean fits(int sourceWidth, int sourceHeight) {
            return sourceWidth >= width && sourceHeight >= height
                    && x <= sourceWidth - width && y <= sourceHeight - height;
        }
    }

    /**
     * Snapshots the regions and checks that their extents halve per mip, clamped to one,
     * without requiring a complete pyramid down to 1x1.
     * @throws NullPointerException if the list or an element is null
     * @throws IllegalArgumentException if empty, too long or inconsistent with the destination pyramid
     */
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

    /**
     * Selects just the first source-view mip; this does not request mip generation.
     * @param region source rectangle at relative mip zero
     * @return a one-level copy plan
     * @throws NullPointerException if the region is null
     */
    public static RhiTextureCopyPlan baseOnly(Region region) {
        return new RhiTextureCopyPlan(List.of(region));
    }

    /** @return destination base width in texels */
    public int width() { return levels.getFirst().width(); }
    /** @return destination base height in texels */
    public int height() { return levels.getFirst().height(); }
    /** @return number of explicitly supplied source levels, including level zero */
    public int mipLevels() { return levels.size(); }
}
