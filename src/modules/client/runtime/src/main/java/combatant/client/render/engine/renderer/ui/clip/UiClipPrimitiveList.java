/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.clip;

import combatant.client.render.engine.ui.geometry.UiShape;

import java.util.AbstractList;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;

/** Immutable outer-to-inner sequence sharing the exact prefix of each nested clip. */
final class UiClipPrimitiveList extends AbstractList<UiShape> {
    private final UiClipPrimitiveList previous;
    private final UiShape primitive;
    private final int size;
    private final int recordCount;
    private final int byteSize;

    private UiClipPrimitiveList(UiClipPrimitiveList previous, UiShape primitive) {
        this.previous = previous;
        this.primitive = Objects.requireNonNull(primitive);
        size = Math.addExact(previous == null ? 0 : previous.size, 1);
        recordCount = UiClipRecords.recordCount(primitive);
        byteSize = Math.addExact(previous == null ? 0 : previous.byteSize, UiClipRecords.byteSize(recordCount));
    }

    static UiClipPrimitiveList append(List<UiShape> prefix, UiShape primitive) {
        UiClipPrimitiveList previous = null;
        if (prefix instanceof UiClipPrimitiveList chain) {
            previous = chain;
        } else {
            for (UiShape shape : prefix) previous = new UiClipPrimitiveList(previous, shape);
        }
        return new UiClipPrimitiveList(previous, primitive);
    }

    UiClipPrimitiveList previous() { return previous; }
    UiShape primitive() { return primitive; }
    int recordCount() { return recordCount; }
    int byteSize() { return byteSize; }

    @Override public int size() { return size; }

    @Override public UiShape get(int index) {
        Objects.checkIndex(index, size);
        var node = this;
        for (int i = size - 1; i > index; i--) node = node.previous;
        return node.primitive;
    }

    @Override public Iterator<UiShape> iterator() { return listIterator(0); }

    @Override public ListIterator<UiShape> listIterator(int index) {
        if (index < 0 || index > size) throw new IndexOutOfBoundsException(index);
        UiShape[] ordered = new UiShape[size];
        var node = this;
        for (int i = size - 1; i >= 0; i--, node = node.previous) ordered[i] = node.primitive;
        return List.of(ordered).listIterator(index);
    }
}
