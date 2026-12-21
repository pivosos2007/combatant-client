/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class NativeShaderDeclarationValidationTest {
    @Test
    void emptyLayoutsHaveNoDeclarations() {
        assertEquals(ShaderResourceLayout.EMPTY, new ShaderResourceLayout(null));
        assertEquals(ShaderResourceLayout.EMPTY, new ShaderResourceLayout(List.of()));
        assertNull(ShaderResourceLayout.EMPTY.slot(0));
        assertEquals(0, ShaderResourceLayout.EMPTY.count(ShaderResourceKind.STORAGE_BUFFER));
    }

    @Test
    void singletonLayoutRetainsItsBindingNumber() {
        var slot = slot(1024, ShaderResourceKind.STORAGE_BUFFER);
        var layout = new ShaderResourceLayout(List.of(slot));

        assertSame(slot, layout.slot(1024));
        assertNull(layout.slot(0));
        assertEquals(1, layout.count(ShaderResourceKind.STORAGE_BUFFER));
    }

    @Test
    void sparseBindingsPreserveDeclarationOrderAndSnapshotTheList() {
        var high = slot(Integer.MAX_VALUE, ShaderResourceKind.STORAGE_BUFFER);
        var zero = slot(0, ShaderResourceKind.UNIFORM_BUFFER);
        var middle = slot(4096, ShaderResourceKind.STORAGE_BUFFER);
        var declarations = new ArrayList<>(List.of(high, zero, middle));
        var layout = new ShaderResourceLayout(declarations);
        declarations.clear();

        assertEquals(List.of(high, zero, middle), layout.slots());
        assertSame(high, layout.slot(Integer.MAX_VALUE));
        assertSame(zero, layout.slot(0));
        assertSame(middle, layout.slot(4096));
        assertEquals(2, layout.count(ShaderResourceKind.STORAGE_BUFFER));
        assertEquals(1, layout.count(ShaderResourceKind.UNIFORM_BUFFER));
        assertEquals(0, layout.count(null));
        assertThrows(UnsupportedOperationException.class, () -> layout.slots().clear());
    }

    @Test
    void duplicateBindingsAreRejectedAcrossResourceKinds() {
        for (int binding : new int[]{0, 1024, Integer.MAX_VALUE}) {
            var first = slot(binding, ShaderResourceKind.STORAGE_BUFFER);
            var second = slot(binding, ShaderResourceKind.UNIFORM_BUFFER);
            var failure = assertThrows(IllegalArgumentException.class,
                    () -> new ShaderResourceLayout(List.of(first, second)));
            assertEquals("duplicate native shader binding " + binding, failure.getMessage());
            assertThrows(IllegalArgumentException.class,
                    () -> new ShaderResourceLayout(List.of(first, first)));
        }
    }

    @Test
    void nullSlotsAreRejectedByTheImmutableCopyEvenForSingletons() {
        var slot = slot(0, ShaderResourceKind.STORAGE_BUFFER);
        assertThrows(NullPointerException.class,
                () -> new ShaderResourceLayout(Arrays.asList((ShaderResourceSlot) null)));
        assertThrows(NullPointerException.class,
                () -> new ShaderResourceLayout(Arrays.asList(slot, null)));
    }

    private static ShaderResourceSlot slot(int binding, ShaderResourceKind kind) {
        return new ShaderResourceSlot(binding, kind, StorageAccess.READ_ONLY);
    }
}
