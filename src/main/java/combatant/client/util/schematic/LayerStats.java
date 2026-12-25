/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic;

/**
 * Counts cells by schematic layer and palette index, excluding index zero.
 *
 * <p>Whole-schematic totals are computed eagerly; individual layer histograms are
 * computed on first access and retained. The source schematic must remain unchanged
 * throughout the lifetime of this object. Histogram access is synchronized, and
 * returned arrays are independent snapshots that callers may modify.</p>
 */
public final class LayerStats {

    private final Schematic schematic;
    private final int[] blocksPerLayer;
    private final int[] paletteTotals;
    private final int[][] layerHistograms;
    private final int maxLayerBlocks;

    private LayerStats(Schematic schematic, int[] blocksPerLayer, int[] paletteTotals) {
        this.schematic = schematic;
        this.blocksPerLayer = blocksPerLayer;
        this.paletteTotals = paletteTotals;
        this.layerHistograms = new int[schematic.sizeY()][];
        int max = 0;
        for (int count : blocksPerLayer) max = Math.max(max, count);
        this.maxLayerBlocks = max;
    }

    /**
     * Scans the schematic once to compute layer counts and palette totals.
     *
     * @param schematic the source schematic, with valid dimensions and palette indices
     * @return the statistics associated with the source schematic
     * @throws NullPointerException if {@code schematic} is null
     */
    public static LayerStats compute(Schematic schematic) {
        int[] perLayer = new int[schematic.sizeY()];
        int[] totals = new int[schematic.paletteSize()];
        int area = schematic.layerArea();
        int volume = schematic.volume();
        for (int i = 0; i < volume; i++) {
            int palette = schematic.paletteIndexAt(i);
            if (palette == 0) continue;
            perLayer[i / area]++;
            totals[palette]++;
        }
        return new LayerStats(schematic, perLayer, totals);
    }

    /** Returns the number of Y layers, including empty layers. */
    public int layerCount() {
        return blocksPerLayer.length;
    }

    /**
     * @param y the zero-based layer index in schematic coordinates
     * @return the number of cells with a nonzero palette index, or zero for an out-of-range layer
     */
    public int blocksInLayer(int y) {
        return y < 0 || y >= blocksPerLayer.length ? 0 : blocksPerLayer[y];
    }

    /** Returns the largest layer count, or zero if there are no counted cells. */
    public int maxLayerBlocks() {
        return maxLayerBlocks;
    }

    /**
     * @return an independent copy of the whole-schematic counts, indexed by palette entry;
     *         entry zero is always zero
     */
    public int[] paletteTotals() {
        return paletteTotals.clone();
    }

    /**
     * Returns a copy of the cached layer histogram, computing it on first access.
     *
     * @param y the zero-based layer index in schematic coordinates
     * @return an independent array of palette counts, all zero for an out-of-range layer;
     *         entry zero is always zero
     */
    public synchronized int[] layerHistogram(int y) {
        if (y < 0 || y >= layerHistograms.length) return new int[schematic.paletteSize()];
        int[] cached = layerHistograms[y];
        if (cached != null) return cached.clone();
        int[] histogram = new int[schematic.paletteSize()];
        int area = schematic.layerArea();
        int start = y * area;
        for (int i = start; i < start + area; i++) {
            int palette = schematic.paletteIndexAt(i);
            if (palette != 0) histogram[palette]++;
        }
        layerHistograms[y] = histogram;
        return histogram.clone();
    }
}
