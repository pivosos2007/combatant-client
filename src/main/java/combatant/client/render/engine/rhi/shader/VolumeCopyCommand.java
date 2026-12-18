/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Describes a copy of an equally sized texel box between two single-mip 3D
 * subresources of identical format. The command borrows both volumes; it does
 * not retain them, perform the copy, or establish GPU ordering. Backend support
 * and resource lifetime must still be ensured at execution time.
 *
 * @param label diagnostic label; null or blank selects the default
 * @param source live source mip with COPY_SRC usage
 * @param destination live destination mip with COPY_DST usage
 * @param sourceX source X offset in texels within the selected mip
 * @param sourceY source Y offset in texels within the selected mip
 * @param sourceZ source Z offset in texels within the selected mip
 * @param destinationX destination X offset in texels within the selected mip
 * @param destinationY destination Y offset in texels within the selected mip
 * @param destinationZ destination Z offset in texels within the selected mip
 * @param width positive copy width in texels
 * @param height positive copy height in texels
 * @param depth positive copy depth in texels
 */
public record VolumeCopyCommand(String label,
                                RhiVolumeSubresource source,
                                RhiVolumeSubresource destination,
                                int sourceX,
                                int sourceY,
                                int sourceZ,
                                int destinationX,
                                int destinationY,
                                int destinationZ,
                                int width,
                                int height,
                                int depth) {
    /**
     * Validates both subresources and the source and destination boxes. Copies
     * between overlapping boxes of the same volume mip are rejected.
     *
     * @throws IllegalArgumentException if either selector is null, either usage,
     *                                  format, mip count or copy box is invalid,
     *                                  or the boxes overlap within one volume mip
     * @throws IllegalStateException if either selector is no longer valid
     */
    public VolumeCopyCommand {
        label = label == null || label.isBlank() ? "combatant-volume-copy" : label;
        if (source == null || destination == null) throw new IllegalArgumentException("source/destination");
        source.requireValid();
        destination.requireValid();
        if (source.mipLevels() != 1 || destination.mipLevels() != 1) {
            throw new IllegalArgumentException("Volume copy requires single-mip source and destination subresources");
        }
        if (!source.volume().descriptor().copySource()) {
            throw new IllegalArgumentException("Volume copy source lacks COPY_SRC usage: " + source.volume().descriptor().label());
        }
        if (!destination.volume().descriptor().copyDestination()) {
            throw new IllegalArgumentException("Volume copy destination lacks COPY_DST usage: " + destination.volume().descriptor().label());
        }
        if (source.volume().descriptor().format() != destination.volume().descriptor().format()) {
            throw new IllegalArgumentException("Volume copy requires identical formats: source="
                    + source.volume().descriptor().format() + " destination=" + destination.volume().descriptor().format());
        }
        if (sourceX < 0 || sourceY < 0 || sourceZ < 0
                || destinationX < 0 || destinationY < 0 || destinationZ < 0
                || width <= 0 || height <= 0 || depth <= 0) {
            throw new IllegalArgumentException("Volume copy offsets must be non-negative and extent must be positive");
        }
        requireFits("source", sourceX, sourceY, sourceZ, width, height, depth, source);
        requireFits("destination", destinationX, destinationY, destinationZ, width, height, depth, destination);
        if (source.volume() == destination.volume()
                && source.baseMipLevel() == destination.baseMipLevel()
                && boxesOverlap(sourceX, sourceY, sourceZ, destinationX, destinationY, destinationZ,
                width, height, depth)) {
            throw new IllegalArgumentException("Overlapping copy regions within the same 3D volume mip are unsupported");
        }
    }

    /**
     * Copies the complete source mip into an equally sized destination mip.
     *
     * @param label diagnostic label
     * @param source live source selector
     * @param destination live destination selector
     * @throws IllegalArgumentException if a selector is null, the copy is invalid,
     *                                  or the mip extents differ
     * @throws IllegalStateException if either selector is no longer valid
     */
    public VolumeCopyCommand(String label, RhiVolumeSubresource source, RhiVolumeSubresource destination) {
        this(label, requireSubresource(source, "source"), requireSubresource(destination, "destination"),
                0, 0, 0, 0, 0, 0,
                source.width(), source.height(), source.depth());
        if (source.width() != destination.width()
                || source.height() != destination.height()
                || source.depth() != destination.depth()) {
            throw new IllegalArgumentException("Whole-subresource volume copy requires equal source/destination extents");
        }
    }

    /**
     * Converts single-mip shader views into transfer selectors. Shader view usage
     * does not replace the required copy usage on the backing volumes.
     *
     * @param label diagnostic label
     * @param source live single-mip source view
     * @param destination live single-mip destination view
     * @throws IllegalArgumentException if a view is null or spans multiple mips,
     *                                  or the whole-subresource copy is invalid
     * @throws IllegalStateException if either view is no longer valid
     */
    public VolumeCopyCommand(String label, RhiVolumeView source, RhiVolumeView destination) {
        this(label, subresource(source, "source"), subresource(destination, "destination"));
    }

    /** Rejects a missing selector before its dimensions are accessed. */
    private static RhiVolumeSubresource requireSubresource(RhiVolumeSubresource subresource, String role) {
        if (subresource == null) throw new IllegalArgumentException(role);
        return subresource;
    }

    /** Validates a view before reading its volume and creates a single-mip transfer selector. */
    private static RhiVolumeSubresource subresource(RhiVolumeView view, String role) {
        if (view == null) throw new IllegalArgumentException(role);
        view.requireValid();
        if (view.descriptor().mipLevels() != 1) {
            throw new IllegalArgumentException("Volume copy view convenience constructor requires a single-mip view");
        }
        return RhiVolumeSubresource.mip(view.volume(), view.descriptor().baseMipLevel());
    }

    /**
     * Tests intersection of equal-sized, already validated texel boxes. Their
     * exclusive ends fit within the selected mip dimensions, so addition is safe.
     */
    private static boolean boxesOverlap(int sourceX, int sourceY, int sourceZ,
                                        int destinationX, int destinationY, int destinationZ,
                                        int width, int height, int depth) {
        return sourceX < destinationX + width && destinationX < sourceX + width
                && sourceY < destinationY + height && destinationY < sourceY + height
                && sourceZ < destinationZ + depth && destinationZ < sourceZ + depth;
    }

    /** Checks a positive box at nonnegative offsets without overflowing its exclusive ends. */
    private static void requireFits(String role, int x, int y, int z,
                                    int width, int height, int depth, RhiVolumeSubresource subresource) {
        if (x > subresource.width() - width || y > subresource.height() - height || z > subresource.depth() - depth) {
            throw new IllegalArgumentException("Volume copy " + role + " region exceeds subresource extent "
                    + subresource.width() + "x" + subresource.height() + "x" + subresource.depth());
        }
    }
}
