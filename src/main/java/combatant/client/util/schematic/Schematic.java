/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.schematic;

import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * A parsed schematic represented by a dense, y-major array of unsigned 16-bit palette indices.
 * Each horizontal layer is contiguous; x varies fastest, followed by z and then y.
 *
 * <p>The constructor takes ownership of the supplied arrays rather than copying the entire box.
 * Callers must not modify them after construction. This is required for derived statistics and
 * consumers to agree on the contents of a schematic. The warnings list is an immutable snapshot.
 */
public final class Schematic {

    private final String name;
    private final String fileName;
    private final String author;
    private final String description;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final BlockState[] palette;
    private final String[] paletteIds;
    private final short[] blocks;
    private final int totalBlocks;
    private final int regionCount;
    private final List<String> warnings;

    /**
     * Creates a schematic from an already decoded box. The caller must supply positive dimensions,
     * a cell array of exactly their product, matching palette arrays and in-range palette indices.
     * Palette index zero denotes air; the supplied block count must exclude it. These invariants
     * are not checked by this constructor.
     *
     * @param name display name, or the file name if null or blank
     * @param fileName source file name used by the caller
     * @param author author metadata, or an empty string if null
     * @param description description metadata, or an empty string if null
     * @param sizeX width in cells
     * @param sizeY height in layers
     * @param sizeZ depth in cells
     * @param palette decoded states indexed by unsigned palette ID; ownership is transferred
     * @param paletteIds corresponding textual state identifiers; ownership is transferred
     * @param blocks dense palette indices; ownership is transferred
     * @param totalBlocks number of non-air cells
     * @param regionCount number of source regions
     * @param warnings diagnostic strings, copied into an unmodifiable list; null means none
     * @throws NullPointerException if a warning element is null
     */
    public Schematic(String name, String fileName, String author, String description,
                     int sizeX, int sizeY, int sizeZ,
                     BlockState[] palette, String[] paletteIds, short[] blocks,
                     int totalBlocks, int regionCount, List<String> warnings) {
        this.name = name == null || name.isBlank() ? fileName : name;
        this.fileName = fileName;
        this.author = author == null ? "" : author;
        this.description = description == null ? "" : description;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.palette = palette;
        this.paletteIds = paletteIds;
        this.blocks = blocks;
        this.totalBlocks = totalBlocks;
        this.regionCount = regionCount;
        this.warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }

    public String name() {
        return name;
    }

    public String fileName() {
        return fileName;
    }

    public String author() {
        return author;
    }

    public String description() {
        return description;
    }

    public int sizeX() {
        return sizeX;
    }

    public int sizeY() {
        return sizeY;
    }

    public int sizeZ() {
        return sizeZ;
    }

    /**
     * @return the number of cells in one horizontal layer, including air
     */
    public int layerArea() {
        return sizeX * sizeZ;
    }

    /**
     * @return the length of the dense cell array, including air
     */
    public int volume() {
        return blocks.length;
    }

    public int totalBlocks() {
        return totalBlocks;
    }

    public int regionCount() {
        return regionCount;
    }

    /**
     * @return an unmodifiable snapshot of the decoding warnings
     */
    public List<String> warnings() {
        return warnings;
    }

    public int paletteSize() {
        return palette.length;
    }

    public BlockState paletteState(int index) {
        return palette[index];
    }

    public String paletteId(int index) {
        return paletteIds[index];
    }

    public boolean contains(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < sizeX && y < sizeY && z < sizeZ;
    }

    /**
     * Converts local coordinates to a linear cell index. Coordinates are not bounds checked;
     * callers with unchecked coordinates must use {@link #contains(int, int, int)} first.
     *
     * @param x local x coordinate
     * @param y local layer
     * @param z local z coordinate
     * @return the y-major linear index
     */
    public int index(int x, int y, int z) {
        return (y * sizeZ + z) * sizeX + x;
    }

    /**
     * @param index a valid linear cell index
     * @return the local x coordinate
     */
    public int xOf(int index) {
        return index % sizeX;
    }

    /**
     * @param index a valid linear cell index
     * @return the local z coordinate
     */
    public int zOf(int index) {
        return (index / sizeX) % sizeZ;
    }

    /**
     * @param index a valid linear cell index
     * @return the local layer
     */
    public int yOf(int index) {
        return index / (sizeX * sizeZ);
    }

    /**
     * Reads a stored short as an unsigned palette index.
     *
     * @param index linear cell index
     * @return the palette index in the range 0 to 65535
     * @throws IndexOutOfBoundsException if the cell index is outside the array
     */
    public int paletteIndexAt(int index) {
        return blocks[index] & 0xFFFF;
    }

    /**
     * @param x local x coordinate inside the box
     * @param y local layer inside the box
     * @param z local z coordinate inside the box
     * @return unsigned palette index; coordinates are not checked individually
     */
    public int paletteIndex(int x, int y, int z) {
        return blocks[index(x, y, z)] & 0xFFFF;
    }

    /**
     * @param x local x coordinate inside the box
     * @param y local layer inside the box
     * @param z local z coordinate inside the box
     * @return decoded state at the cell; coordinates are not checked individually
     */
    public BlockState state(int x, int y, int z) {
        return palette[paletteIndex(x, y, z)];
    }
}
