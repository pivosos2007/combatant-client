/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.GpuFormat;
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

    /**
     * Validates a complete set of command bindings against this layout before native submission.
     * All six lists must be non-null and remain unchanged during validation. Binding numbers
     * must be unique across resource kinds;
     * every supplied binding must match a declared slot and every declared slot must be present.
     * Storage access is checked against the slot, not the backing resource descriptor.
     * Declared image and volume formats are compared when present; sampled volume views are
     * checked for logical liveness. This does not verify native ownership, device limits,
     * aliasing, shader reflection, other resource lifetimes or GPU synchronization.
     * Duplicate binding numbers are detected across all supplied lists before any slot-kind
     * checks. The outcome is declaration-level and does not prove that a backing descriptor's
     * allocation intent or shader qualifier matches the declared access.
     *
     * @param buffers storage buffer bindings
     * @param sampled sampled 2D texture bindings
     * @param images storage image bindings
     * @param volumes storage volume bindings
     * @param sampledVolumes sampled volume bindings
     * @param uniforms uniform buffer bindings
     * @throws IllegalArgumentException if a binding is duplicated, absent, undeclared, of the
     *                                  wrong kind, or violates declared access or format
     * @throws IllegalStateException if a sampled volume view is no longer valid
     * @throws NullPointerException if a binding list or an entry is null
     */
    public void validateBindings(List<StorageBinding> buffers,
                                 List<SampledTextureBinding> sampled,
                                 List<StorageImageBinding> images,
                                 List<StorageVolumeBinding> volumes,
                                 List<SampledVolumeBinding> sampledVolumes,
                                 List<NativeUniformBinding> uniforms) {
        IntOpenHashSet seen = uniqueBindings(buffers, sampled, images, volumes, sampledVolumes, uniforms);
        for (NativeUniformBinding binding : uniforms) {
            ShaderResourceSlot slot = slot(binding.binding());
            if (slot == null || slot.kind() != ShaderResourceKind.UNIFORM_BUFFER)
                throw new IllegalArgumentException("No UNIFORM_BUFFER slot declared at binding " + binding.binding());
        }
        for (StorageBinding binding : buffers) {
            ShaderResourceSlot slot = slot(binding.binding());
            if (slot == null || slot.kind() != ShaderResourceKind.STORAGE_BUFFER) {
                throw new IllegalArgumentException("No STORAGE_BUFFER slot declared at binding " + binding.binding());
            }
            validateAccess(slot, binding.access(), binding.binding());
        }
        for (SampledTextureBinding binding : sampled) {
            ShaderResourceSlot slot = slot(binding.binding());
            if (slot == null || slot.kind() != ShaderResourceKind.SAMPLED_TEXTURE) {
                throw new IllegalArgumentException("No SAMPLED_TEXTURE slot declared at binding " + binding.binding());
            }
        }
        for (SampledVolumeBinding binding : sampledVolumes) {
            ShaderResourceSlot slot = slot(binding.binding());
            if (slot == null || slot.kind() != ShaderResourceKind.SAMPLED_VOLUME) {
                throw new IllegalArgumentException("No SAMPLED_VOLUME slot declared at binding " + binding.binding());
            }
            binding.view().requireValid();
            validateExpectedFormat(slot, binding.view().volume().descriptor().format(), binding.binding());
        }
        for (StorageImageBinding binding : images) {
            ShaderResourceSlot slot = slot(binding.binding());
            if (slot == null || slot.kind() != ShaderResourceKind.STORAGE_IMAGE) {
                throw new IllegalArgumentException("No STORAGE_IMAGE slot declared at binding " + binding.binding());
            }
            validateAccess(slot, binding.access(), binding.binding());
            validateExpectedFormat(slot, binding.image().descriptor().format(), binding.binding());
        }
        for (StorageVolumeBinding binding : volumes) {
            ShaderResourceSlot slot = slot(binding.binding());
            if (slot == null || slot.kind() != ShaderResourceKind.STORAGE_VOLUME) {
                throw new IllegalArgumentException("No STORAGE_VOLUME slot declared at binding " + binding.binding());
            }
            validateAccess(slot, binding.access(), binding.binding());
            validateExpectedFormat(slot, binding.volume().descriptor().format(), binding.binding());
        }
        // A supplied binding already passed its kind check, so membership alone is sufficient.
        for (ShaderResourceSlot slot : slots) {
            if (!seen.contains(slot.binding())) {
                throw new IllegalArgumentException("Missing " + slot.kind() + " binding " + slot.binding());
            }
        }
    }

    /** Collects all binding numbers before any slot checks, preserving duplicate-first rejection. */
    private static IntOpenHashSet uniqueBindings(List<StorageBinding> buffers,
                                                List<SampledTextureBinding> sampled,
                                                List<StorageImageBinding> images,
                                                List<StorageVolumeBinding> volumes,
                                                List<SampledVolumeBinding> sampledVolumes,
                                                List<NativeUniformBinding> uniforms) {
        IntOpenHashSet seen = new IntOpenHashSet();
        for (NativeUniformBinding binding : uniforms) requireUniqueBinding(seen, binding.binding());
        for (StorageBinding binding : buffers) requireUniqueBinding(seen, binding.binding());
        for (SampledTextureBinding binding : sampled) requireUniqueBinding(seen, binding.binding());
        for (StorageImageBinding binding : images) requireUniqueBinding(seen, binding.binding());
        for (StorageVolumeBinding binding : volumes) requireUniqueBinding(seen, binding.binding());
        for (SampledVolumeBinding binding : sampledVolumes) requireUniqueBinding(seen, binding.binding());
        return seen;
    }

    private static void requireUniqueBinding(IntOpenHashSet seen, int binding) {
        if (!seen.add(binding)) {
            throw new IllegalArgumentException("Duplicate shader resource binding " + binding);
        }
    }

    private static void validateAccess(ShaderResourceSlot slot, StorageAccess actual, int binding) {
        if (!slot.access().allows(actual)) {
            throw new IllegalArgumentException("Binding " + binding + " access " + actual
                    + " exceeds declared access " + slot.access());
        }
    }

    private static void validateExpectedFormat(ShaderResourceSlot slot, GpuFormat actual, int binding) {
        if (slot.format() != null && slot.format() != actual) {
            throw new IllegalArgumentException("Binding " + binding + " format " + actual
                    + " does not match declared shader image format " + slot.format());
        }
    }
}
