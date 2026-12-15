/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;

import java.util.List;

/**
 * Immutable binding declarations consumed by native GL validation and Vulkan descriptor creation.
 * Binding numbers share one namespace across resource kinds; sparse numbers and declaration order
 * are retained. The layout does not own resources or establish device support, shader reflection
 * compatibility or the presence of actual command bindings.
 *
 * @param slots declarations in caller-supplied order; null selects an empty layout
 */
public record ShaderResourceLayout(List<ShaderResourceSlot> slots) {
    /** Shared declaration with no resource slots. */
    public static final ShaderResourceLayout EMPTY = new ShaderResourceLayout(List.of());

    /**
     * Copies the list and rejects duplicate binding numbers, including duplicates of different kinds.
     *
     * @throws IllegalArgumentException if a binding number occurs more than once
     * @throws NullPointerException if the input list contains a null slot
     */
    public ShaderResourceLayout {
        slots = slots == null || slots.isEmpty() ? List.of() : List.copyOf(slots);
        if (slots.size() > 1) {
            IntOpenHashSet bindings = new IntOpenHashSet(slots.size());
            for (ShaderResourceSlot slot : slots) {
                if (!bindings.add(slot.binding())) {
                    throw new IllegalArgumentException("duplicate native shader binding " + slot.binding());
                }
            }
        }
    }

    /**
     * Looks up a declaration by binding number, not by list index.
     *
     * @param binding binding number to locate
     * @return the matching declaration, or null if absent
     */
    public ShaderResourceSlot slot(int binding) {
        for (ShaderResourceSlot slot : slots) if (slot.binding() == binding) return slot;
        return null;
    }

    /**
     * Counts declarations of one resource kind, irrespective of binding-number gaps.
     *
     * @param kind kind to count; null matches no declaration
     * @return number of matching slots, not the highest binding number or a hardware limit
     */
    public int count(ShaderResourceKind kind) {
        int count = 0;
        for (ShaderResourceSlot slot : slots) if (slot.kind() == kind) count++;
        return count;
    }
}
